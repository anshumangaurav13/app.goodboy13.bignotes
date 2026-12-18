package app.goodboy13.bignotes.core.eraser

import app.goodboy13.bignotes.core.geometry.NativeStrokeTessellator
import app.goodboy13.bignotes.core.model.Stroke
import app.goodboy13.bignotes.core.model.StrokePoint
import java.util.UUID
import kotlin.math.sqrt

object EraserEngine {

    /**
     * Calculates squared distance from point (px, py) to line segment (x1, y1)-(x2, y2).
     */
    fun distSqPointToSegment(px: Float, py: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        if (!px.isFinite() || !py.isFinite() || !x1.isFinite() || !y1.isFinite() || !x2.isFinite() || !y2.isFinite()) {
            return Float.POSITIVE_INFINITY
        }
        val dx = x2 - x1
        val dy = y2 - y1
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-6f) {
            val sx = px - x1
            val sy = py - y1
            return sx * sx + sy * sy
        }
        val t = ((px - x1) * dx + (py - y1) * dy) / lenSq
        val clampedT = t.coerceIn(0.0f, 1.0f)
        val projX = x1 + clampedT * dx
        val projY = y1 + clampedT * dy
        val diffX = px - projX
        val diffY = py - projY
        return diffX * diffX + diffY * diffY
    }

    /**
     * Checks if any segment of a stroke intersects the circular eraser area.
     */
    fun doesStrokeIntersectCircle(stroke: Stroke, cx: Float, cy: Float, radius: Float): Boolean {
        val pts = stroke.points
        if (pts.isEmpty()) return false
        if (NativeStrokeTessellator.isAvailable && pts.size >= 4) {
            val coords = FloatArray(pts.size * 2)
            var idx = 0
            for (i in pts.indices) {
                val p = pts[i]
                coords[idx++] = p.x
                coords[idx++] = p.y
            }
            return NativeStrokeTessellator.nativeDoesStrokeIntersectCircle(
                coords, pts.size, cx, cy, radius, stroke.baseWidth
            )
        }
        val threshold = radius + stroke.baseWidth * 0.5f
        val threshSq = threshold * threshold
        if (pts.size == 1) {
            val dx = pts[0].x - cx
            val dy = pts[0].y - cy
            return (dx * dx + dy * dy) <= threshSq
        }
        for (i in 0 until pts.size - 1) {
            val p1 = pts[i]
            val p2 = pts[i + 1]
            if (distSqPointToSegment(cx, cy, p1.x, p1.y, p2.x, p2.y) <= threshSq) {
                return true
            }
        }
        return false
    }

    private fun interpolate(p1: StrokePoint, p2: StrokePoint, t: Float): StrokePoint {
        val clampedT = t.coerceIn(0.0f, 1.0f)
        return StrokePoint(
            x = p1.x + clampedT * (p2.x - p1.x),
            y = p1.y + clampedT * (p2.y - p1.y),
            pressure = p1.pressure + clampedT * (p2.pressure - p1.pressure),
            timeMillis = p1.timeMillis + (clampedT * (p2.timeMillis - p1.timeMillis)).toLong()
        )
    }

    private fun addPointDeduplicated(list: MutableList<StrokePoint>, pt: StrokePoint) {
        val last = list.lastOrNull()
        if (last != null) {
            val dx = pt.x - last.x
            val dy = pt.y - last.y
            if ((dx * dx + dy * dy) < 1e-4f) {
                return
            }
        }
        list.add(pt)
    }

    /**
     * Precision Vector Eraser:
     * Mathematically intersects every stroke segment with the circular eraser boundary.
     * Computes exact boundary entry/exit points and splits the stroke into clean, continuous sub-strokes
     * that terminate flush against the circular eraser reticle.
     */
    fun clipStrokeByCircle(stroke: Stroke, cx: Float, cy: Float, radius: Float): List<Stroke> {
        val pts = stroke.points
        if (pts.isEmpty()) return emptyList()
        if (!cx.isFinite() || !cy.isFinite() || !radius.isFinite() || radius <= 0.0f) {
            return listOf(stroke)
        }

        if (NativeStrokeTessellator.isAvailable && pts.size >= 4) {
            val baseTimeMs = pts[0].timeMillis
            val packed = FloatArray(pts.size * NativeStrokeTessellator.ERASER_FLOATS_PER_POINT)
            var idx = 0
            for (i in pts.indices) {
                val p = pts[i]
                packed[idx++] = p.x
                packed[idx++] = p.y
                packed[idx++] = p.pressure
                packed[idx++] = (p.timeMillis - baseTimeMs).toFloat()
                packed[idx++] = p.tilt
                packed[idx++] = p.orientation
                packed[idx++] = p.speed
            }
            // 3-way JNI contract: null = JNI/input error (fallback to Kotlin), empty = no hit, [subCount, ...] = clipped
            val res = NativeStrokeTessellator.nativeClipStrokeByCircle(packed, pts.size, cx, cy, radius)
            if (res == null) {
                android.util.Log.w("EraserEngine", "nativeClipStrokeByCircle returned null (JNI error); falling back to Kotlin")
            } else if (res.isEmpty()) {
                return listOf(stroke)
            } else {
                val parsed = decodeNativeClipResult(stroke, baseTimeMs, res)
                if (parsed != null) return parsed
                android.util.Log.w("EraserEngine", "nativeClipStrokeByCircle returned malformed buffer; falling back to Kotlin")
            }
        }

        val radSq = radius * radius
        if (!radSq.isFinite()) return listOf(stroke)

        if (pts.size == 1) {
            val dx = pts[0].x - cx
            val dy = pts[0].y - cy
            val d2 = dx * dx + dy * dy
            return if (d2.isFinite() && d2 <= radSq) emptyList() else listOf(stroke)
        }

        var hasIntersected = false
        val subStrokes = mutableListOf<Stroke>()
        var currentCluster = mutableListOf<StrokePoint>()

        // Check if initial point is outside
        val firstPt = pts[0]
        val firstDx = firstPt.x - cx
        val firstDy = firstPt.y - cy
        val firstD2 = firstDx * firstDx + firstDy * firstDy
        if (!firstD2.isFinite() || firstD2 > radSq) {
            currentCluster.add(firstPt)
        } else {
            hasIntersected = true
        }

        for (i in 0 until pts.size - 1) {
            val p1 = pts[i]
            val p2 = pts[i + 1]

            if (!p1.x.isFinite() || !p1.y.isFinite() || !p2.x.isFinite() || !p2.y.isFinite()) {
                if (p2.x.isFinite() && p2.y.isFinite()) {
                    val fx = p2.x - cx
                    val fy = p2.y - cy
                    if ((fx * fx + fy * fy) > radSq) {
                        addPointDeduplicated(currentCluster, p2)
                    }
                }
                continue
            }

            val dx = p2.x - p1.x
            val dy = p2.y - p1.y
            val a = dx * dx + dy * dy

            val f1x = p1.x - cx
            val f1y = p1.y - cy
            val p1DistSq = f1x * f1x + f1y * f1y
            val p1Inside = p1DistSq <= radSq

            val f2x = p2.x - cx
            val f2y = p2.y - cy
            val p2DistSq = f2x * f2x + f2y * f2y
            val p2Inside = p2DistSq <= radSq

            if (p1Inside || p2Inside) {
                hasIntersected = true
            }

            if (a < 1e-8f) {
                // Degenerate segment (coincident points)
                if (!p2Inside) {
                    addPointDeduplicated(currentCluster, p2)
                }
                continue
            }

            val b = 2.0f * (f1x * dx + f1y * dy)
            val c = p1DistSq - radSq
            val discriminant = b * b - 4.0f * a * c

            if (!discriminant.isFinite() || discriminant < 0.0f) {
                if (!p1Inside && !p2Inside) {
                    addPointDeduplicated(currentCluster, p2)
                } else if (p1Inside && !p2Inside) {
                    addPointDeduplicated(currentCluster, p1)
                    addPointDeduplicated(currentCluster, p2)
                } else if (!p1Inside && p2Inside && currentCluster.isNotEmpty()) {
                    subStrokes.add(
                        stroke.copy(
                            id = UUID.randomUUID().toString(),
                            points = currentCluster.toList()
                        )
                    )
                    currentCluster = mutableListOf()
                }
            } else {
                val sqrtDisc = sqrt(discriminant)
                val t1 = (-b - sqrtDisc) / (2.0f * a)
                val t2 = (-b + sqrtDisc) / (2.0f * a)

                if (!t1.isFinite() || !t2.isFinite() || t2 < 0.0f || t1 > 1.0f) {
                    if (!p1Inside && !p2Inside) {
                        addPointDeduplicated(currentCluster, p2)
                    } else if (p1Inside && !p2Inside) {
                        addPointDeduplicated(currentCluster, p1)
                        addPointDeduplicated(currentCluster, p2)
                    } else if (!p1Inside && p2Inside && currentCluster.isNotEmpty()) {
                        subStrokes.add(
                            stroke.copy(
                                id = UUID.randomUUID().toString(),
                                points = currentCluster.toList()
                            )
                        )
                        currentCluster = mutableListOf()
                    }
                } else {
                    hasIntersected = true
                    var handledExit = false
                    if (t1 in 0.0f..1.0f && !p1Inside) {
                        val entryPt = interpolate(p1, p2, t1)
                        addPointDeduplicated(currentCluster, entryPt)

                        if (currentCluster.isNotEmpty()) {
                            subStrokes.add(
                                stroke.copy(
                                    id = UUID.randomUUID().toString(),
                                    points = currentCluster.toList()
                                )
                            )
                        }
                        currentCluster = mutableListOf()
                    }

                    if (t2 in 0.0f..1.0f && !p2Inside) {
                        val exitPt = interpolate(p1, p2, t2)
                        addPointDeduplicated(currentCluster, exitPt)
                        addPointDeduplicated(currentCluster, p2)
                        handledExit = true
                    }
                    // Preserve exterior segments when FP drift hits boundary t2 == 0 or t1 == 1
                    if (!handledExit && p1Inside && !p2Inside) {
                        addPointDeduplicated(currentCluster, p1)
                        addPointDeduplicated(currentCluster, p2)
                    } else if (!p1Inside && p2Inside && currentCluster.isNotEmpty()) {
                        subStrokes.add(
                            stroke.copy(
                                id = UUID.randomUUID().toString(),
                                points = currentCluster.toList()
                            )
                        )
                        currentCluster = mutableListOf()
                    }
                }
            }
        }

        if (currentCluster.isNotEmpty()) {
            subStrokes.add(
                stroke.copy(
                    id = UUID.randomUUID().toString(),
                    points = currentCluster.toList()
                )
            )
        }

        if (!hasIntersected) {
            return listOf(stroke)
        }

        return subStrokes
    }

    private fun decodeNativeClipResult(stroke: Stroke, baseTimeMs: Long, res: FloatArray): List<Stroke>? {
        val rawSubCount = res[0]
        if (!rawSubCount.isFinite()) return null
        val subCount = rawSubCount.toInt()
        if (subCount < 0) return null
        val out = ArrayList<Stroke>(subCount)
        var pos = 1
        val stride = NativeStrokeTessellator.ERASER_FLOATS_PER_POINT
        for (s in 0 until subCount) {
            if (pos >= res.size) return null
            val rawLen = res[pos++]
            if (!rawLen.isFinite()) return null
            val len = rawLen.toInt()
            if (len < 0) return null
            val floatsNeeded = len.toLong() * stride.toLong()
            if (pos.toLong() + floatsNeeded > res.size.toLong()) return null
            val subPts = ArrayList<StrokePoint>(len)
            for (k in 0 until len) {
                val x = res[pos++]
                val y = res[pos++]
                val pressure = res[pos++]
                val dtMs = res[pos++].toLong()
                val tilt = res[pos++]
                val orientation = res[pos++]
                val speed = res[pos++]
                val tm = baseTimeMs + dtMs
                subPts.add(
                    StrokePoint(
                        x = x,
                        y = y,
                        pressure = pressure,
                        timeMillis = tm,
                        timeNanos = tm * 1_000_000L,
                        tilt = tilt,
                        orientation = orientation,
                        speed = speed
                    )
                )
            }
            out.add(stroke.copy(id = UUID.randomUUID().toString(), points = subPts))
        }
        return out
    }
}
