package app.goodboy13.bignotes.core.geometry

import app.goodboy13.bignotes.core.model.StrokePoint
import kotlin.math.abs
import kotlin.math.sqrt

object RdpFilter {
    /**
     * Ramer-Douglas-Peucker algorithm to reduce redundant digitizer sample points within epsilon tolerance.
     */
    fun simplify(points: List<StrokePoint>, epsilon: Float = 0.8f): List<StrokePoint> {
        if (points.size <= 2 || !epsilon.isFinite() || epsilon < 0f) return points
        if (NativeStrokeTessellator.isAvailable) {
            val n = points.size
            val xy = FloatArray(n * 2)
            for (i in 0 until n) {
                val pt = points[i]
                xy[i * 2] = pt.x
                xy[i * 2 + 1] = pt.y
            }
            val indices = NativeStrokeTessellator.nativeRdpSimplify(xy, n, epsilon)
            if (indices != null && indices.isNotEmpty()) {
                val result = ArrayList<StrokePoint>(indices.size)
                for (idx in indices) {
                    if (idx in points.indices) {
                        result.add(points[idx])
                    }
                }
                if (result.isNotEmpty()) return result
            }
        }
        val n = points.size
        val keep = BooleanArray(n) { false }
        keep[0] = true
        keep[n - 1] = true

        // Iterative explicit stack prevents StackOverflowError on large strokes
        var stackStart = IntArray(64)
        var stackEnd = IntArray(64)
        var sp = 0
        stackStart[sp] = 0
        stackEnd[sp] = n - 1
        sp++

        while (sp > 0) {
            sp--
            val start = stackStart[sp]
            val end = stackEnd[sp]
            if (end <= start + 1) continue

            var maxDist = 0.0f
            var maxIndex = start

            val p1 = points[start]
            val p2 = points[end]
            val dx = p2.x - p1.x
            val dy = p2.y - p1.y
            val segLenSq = dx * dx + dy * dy
            val invLen = if (segLenSq >= 1e-6f) 1.0f / sqrt(segLenSq) else 0.0f

            for (i in start + 1 until end) {
                val p = points[i]
                val dist = if (segLenSq < 1e-6f) {
                    val ex = p.x - p1.x
                    val ey = p.y - p1.y
                    sqrt(ex * ex + ey * ey)
                } else {
                    abs(dx * (p1.y - p.y) - (p1.x - p.x) * dy) * invLen
                }

                if (dist.isFinite() && dist > maxDist) {
                    maxDist = dist
                    maxIndex = i
                }
            }

            if (maxDist > epsilon && maxIndex > start && maxIndex < end) {
                keep[maxIndex] = true
                if (sp + 2 >= stackStart.size) {
                    stackStart = stackStart.copyOf(stackStart.size * 2)
                    stackEnd = stackEnd.copyOf(stackEnd.size * 2)
                }
                stackStart[sp] = start
                stackEnd[sp] = maxIndex
                sp++
                stackStart[sp] = maxIndex
                stackEnd[sp] = end
                sp++
            }
        }

        val result = ArrayList<StrokePoint>(n)
        for (i in 0 until n) {
            if (keep[i]) {
                result.add(points[i])
            }
        }
        return result
    }
}

