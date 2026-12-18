package app.goodboy13.bignotes.core.math.spatial.detector

import app.goodboy13.bignotes.core.math.spatial.model.SpatialBounds
import app.goodboy13.bignotes.core.math.spatial.model.SpatialToken
import app.goodboy13.bignotes.core.model.Stroke
import kotlin.math.abs

/**
 * Detects base and superscript exponent stroke clusters in linear or partitioned expressions.
 */
object ExponentDetector {

    private const val MAX_EXPONENT_HEIGHT_RATIO = 0.88f
    private const val MIN_ELEVATION_RATIO = 0.18f
    private const val MIN_BOTTOM_LIFT_RATIO = 0.20f

    sealed class MathSegment {
        data class Normal(val strokes: List<Stroke>) : MathSegment()
        data class Power(val baseStrokes: List<Stroke>, val exponentStrokes: List<Stroke>) : MathSegment()
    }

    fun segmentExponents(strokes: List<Stroke>): List<MathSegment> {
        if (strokes.size < 2) {
            return if (strokes.isEmpty()) emptyList() else listOf(MathSegment.Normal(strokes))
        }

        val tokens = clusterIntoTokens(strokes)
        if (tokens.size < 2) {
            return listOf(MathSegment.Normal(strokes))
        }

        val segments = mutableListOf<MathSegment>()
        var i = 0

        while (i < tokens.size) {
            val baseToken = tokens[i]

            // Check if subsequent token is a superscript exponent
            if (i + 1 < tokens.size && isSuperscript(baseToken, tokens[i + 1])) {
                // Absorb immediately preceding baseline-aligned base digits (e.g. "10" in "10^2")
                val baseGroup = mutableListOf(baseToken)
                while (segments.isNotEmpty()) {
                    val prevSeg = segments.last()
                    if (prevSeg is MathSegment.Normal) {
                        val prevToken = SpatialToken.fromStrokes(prevSeg.strokes)
                        if (isBaselineBaseToken(prevToken, baseGroup.first())) {
                            segments.removeAt(segments.lastIndex)
                            baseGroup.add(0, prevToken)
                            continue
                        }
                    }
                    break
                }

                val expTokens = mutableListOf<SpatialToken>()
                expTokens.add(tokens[i + 1])
                var nextIdx = i + 2

                // Check for multi-character exponents (e.g. 2^10, 2^-3, 2^1.5)
                while (nextIdx < tokens.size) {
                    val candidate = tokens[nextIdx]
                    val prevExp = expTokens.last()
                    val refHeight = expTokens.maxOf { it.height }
                    if (isContinuationOfExponent(prevExp, candidate, baseToken, refHeight)) {
                        expTokens.add(candidate)
                        nextIdx++
                    } else {
                        break
                    }
                }

                val baseStrokes = baseGroup.flatMap { it.strokes }
                val expStrokes = expTokens.flatMap { it.strokes }

                segments.add(MathSegment.Power(baseStrokes, expStrokes))
                i = nextIdx
            } else {
                segments.add(MathSegment.Normal(baseToken.strokes))
                i++
            }
        }

        return mergeAdjacentNormalSegments(segments)
    }

    private fun isBaselineBaseToken(prev: SpatialToken, curr: SpatialToken): Boolean {
        val gap = curr.minX - prev.maxX
        val maxH = maxOf(prev.height, curr.height, 1f)
        val minH = minOf(prev.height, curr.height)
        if (gap < -6f || gap > maxOf(18f, maxH * 0.45f)) return false
        if (minH / maxH < 0.55f) return false
        if (abs(curr.maxY - prev.maxY) > maxOf(12f, maxH * 0.25f)) return false
        if (abs(curr.centerY - prev.centerY) > maxOf(12f, maxH * 0.25f)) return false
        return true
    }

    private fun isSmallExponentGlyph(token: SpatialToken, base: SpatialToken): Boolean {
        val aspect = token.width / maxOf(1f, token.height)
        val isMinusLike = aspect >= 2.0f && token.height <= base.height * 0.30f
        val isDotLike = maxOf(token.width, token.height) <= base.height * 0.22f
        return isMinusLike || isDotLike
    }

    fun isSuperscript(base: SpatialToken, candidate: SpatialToken): Boolean {
        // 1. Horizontal ordering: candidate must be to the right of base start
        if (candidate.minX < base.minX + base.width * 0.35f) return false

        // Horizontal gap should be reasonable (adjacent)
        val maxAllowedGap = maxOf(24.0f, base.height * 0.75f)
        if (candidate.minX > base.maxX + maxAllowedGap) return false

        // 2. Scale: exponent height is smaller than base height
        val heightRatio = candidate.height / maxOf(1f, base.height)
        if (heightRatio > MAX_EXPONENT_HEIGHT_RATIO) return false

        // 3. Vertical elevation relative to base
        val isSmallGlyph = isSmallExponentGlyph(candidate, base)
        if (candidate.centerY > base.minY + base.height * 0.45f) return false

        // Exponent bottom baseline must be lifted above base bottom baseline
        val bottomDiff = base.maxY - candidate.maxY
        if (bottomDiff < base.height * if (isSmallGlyph) MIN_BOTTOM_LIFT_RATIO else 0.25f) return false

        // Exponent top reaches near or above the base top (relaxed for thin '-' in e.g. 2^-3)
        val topDiff = candidate.minY - base.minY
        val maxTopDiff = base.height * if (isSmallGlyph) 0.40f else 0.15f
        if (topDiff > maxTopDiff) return false

        return true
    }

    private fun isBaselineMinusOperator(candidate: SpatialToken, originalBase: SpatialToken): Boolean {
        val aspect = candidate.width / maxOf(1f, candidate.height)
        val isMinusLike = aspect >= 2.0f && candidate.height <= originalBase.height * 0.30f
        if (!isMinusLike) return false
        // A binary '-' sits near the vertical center of the original base, not raised into the upper superscript band
        return candidate.centerY >= originalBase.minY + originalBase.height * 0.35f
    }

    private fun isContinuationOfExponent(
        prevExp: SpatialToken,
        candidate: SpatialToken,
        originalBase: SpatialToken,
        refExpHeight: Float
    ): Boolean {
        if (isBaselineMinusOperator(candidate, originalBase)) return false

        val gap = candidate.minX - prevExp.maxX
        val maxGap = maxOf(24f, maxOf(refExpHeight, originalBase.height * 0.5f) * 0.85f)
        if (gap < -10f || gap > maxGap) return false

        // Anchor vertical band to the ORIGINAL base so small glyphs ('-', '.') do not skew the band
        val expBandTop = originalBase.minY - originalBase.height * 0.65f
        val expBandBottom = originalBase.maxY - originalBase.height * MIN_BOTTOM_LIFT_RATIO
        if (candidate.centerY < expBandTop || candidate.centerY > expBandBottom) return false
        if (candidate.maxY > originalBase.maxY - originalBase.height * (MIN_BOTTOM_LIFT_RATIO * 0.75f)) return false

        val isSmall = isSmallExponentGlyph(candidate, originalBase) || isSmallExponentGlyph(prevExp, originalBase)
        if (!isSmall) {
            val heightDiff = abs(candidate.height - refExpHeight)
            if (heightDiff > maxOf(16f, refExpHeight * 0.6f)) return false
        } else {
            if (candidate.height > originalBase.height * MAX_EXPONENT_HEIGHT_RATIO) return false
        }

        return true
    }

    fun clusterIntoTokens(strokes: List<Stroke>): List<SpatialToken> {
        if (strokes.isEmpty()) return emptyList()

        val boundsList = strokes.map { it to SpatialBounds.of(it) }.sortedBy { it.second.minX }
        val tokenClusters = mutableListOf<MutableList<Pair<Stroke, SpatialBounds>>>()

        for (item in boundsList) {
            if (tokenClusters.isEmpty()) {
                tokenClusters.add(mutableListOf(item))
                continue
            }

            val lastCluster = tokenClusters.last()
            val lastMaxX = lastCluster.maxOf { it.second.maxX }
            val lastAvgHeight = lastCluster.map { it.second.height }.average().toFloat()
            val lastAvgCenterY = lastCluster.map { it.second.centerY }.average().toFloat()

            val gap = item.second.minX - lastMaxX
            val isVerticallyAligned = abs(item.second.centerY - lastAvgCenterY) <= maxOf(10f, lastAvgHeight * 0.35f)

            // Merge into same token only if horizontally overlapping and vertically aligned
            if (gap <= 4f && isVerticallyAligned) {
                lastCluster.add(item)
            } else {
                tokenClusters.add(mutableListOf(item))
            }
        }

        return tokenClusters.map { cluster ->
            SpatialToken.fromStrokes(cluster.map { it.first })
        }
    }

    private fun mergeAdjacentNormalSegments(segments: List<MathSegment>): List<MathSegment> {
        if (segments.size <= 1) return segments
        val merged = mutableListOf<MathSegment>()

        for (seg in segments) {
            val last = merged.lastOrNull()
            if (last is MathSegment.Normal && seg is MathSegment.Normal) {
                merged[merged.size - 1] = MathSegment.Normal(last.strokes + seg.strokes)
            } else {
                merged.add(seg)
            }
        }
        return merged
    }
}
