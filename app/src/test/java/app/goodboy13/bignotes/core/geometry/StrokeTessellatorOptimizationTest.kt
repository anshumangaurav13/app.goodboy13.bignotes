package app.goodboy13.bignotes.core.geometry

import app.goodboy13.bignotes.core.model.PencilTone
import app.goodboy13.bignotes.core.model.StrokePoint
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class StrokeTessellatorOptimizationTest {

    @Test
    fun testStepDistance_inkAndPencilOptimized() {
        // Fine pen tip (baseWidth = 1.0f)
        val fineInkStep = StrokeTessellator.getStepDistance(1.0f, isInk = true)
        assertTrue("Fine ink step should be at least 0.28 to avoid overdraw bloat", fineInkStep >= 0.28f)

        // Medium pen tip (baseWidth = 2.5f)
        val medInkStep = StrokeTessellator.getStepDistance(2.5f, isInk = true)
        assertTrue("Medium ink step should be between 0.28 and 1.6", medInkStep in 0.28f..1.6f)

        // Graphite pencil (baseWidth = 2.0f)
        val pencilStep = StrokeTessellator.getStepDistance(2.0f, isInk = false)
        assertTrue("Pencil step should be >= 0.30 to halve quad density", pencilStep >= 0.30f)
    }

    @Test
    fun testDabGeneratorRaw_matchesStandardDabs() {
        val step = 0.5f
        val genStd = DabGenerator(step)
        val genRaw = DabGenerator(step)

        // Start
        val stdStart = genStd.start(10f, 20f, 0.5f)
        val rawBuf = FloatArray(256 * 3)
        val rawStartCount = genRaw.startRaw(10f, 20f, 0.5f, rawBuf, 0)

        assertEquals(1, stdStart.size)
        assertEquals(1, rawStartCount)
        assertEquals(stdStart[0].x, rawBuf[0], 0.001f)
        assertEquals(stdStart[0].y, rawBuf[1], 0.001f)
        assertEquals(stdStart[0].pressure, rawBuf[2], 0.001f)

        // Add segment
        val stdAdded = genStd.addPoint(50f, 60f, 0.8f)
        val rawAddedCount = genRaw.addPointRaw(50f, 60f, 0.8f, rawBuf, rawStartCount * 3)

        assertEquals("Dab counts must match identically between raw and standard", stdAdded.size, rawAddedCount)
        for (i in stdAdded.indices) {
            val offset = (rawStartCount + i) * 3
            assertEquals(stdAdded[i].x, rawBuf[offset], 0.001f)
            assertEquals(stdAdded[i].y, rawBuf[offset + 1], 0.001f)
            assertEquals(stdAdded[i].pressure, rawBuf[offset + 2], 0.001f)
        }
    }

    @Test
    fun testTessellateRawDabs_producesValidMesh() {
        val rawDabs = floatArrayOf(
            10f, 20f, 0.5f,
            12f, 22f, 0.6f,
            15f, 25f, 0.7f
        )
        val targetBuf = ByteBuffer.allocateDirect(3 * 6 * StrokeTessellator.STRIDE_BYTES)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()

        val mesh = StrokeTessellator.tessellateRawDabs(
            rawDabs = rawDabs,
            dabCount = 3,
            tone = PencilTone.INK_BLACK,
            baseWidth = 2.0f,
            targetBuffer = targetBuf,
            isInk = true
        )

        assertEquals(18, mesh.vertexCount) // 3 dabs * 6 vertices
        assertEquals(18 * StrokeTessellator.FLOATS_PER_VERTEX, mesh.vertexBuffer.limit())
        assertEquals(0, mesh.vertexBuffer.position())
    }

    @Test
    fun testCapsuleSegmentTessellation_encodesTrimAndTiltDynamics() {
        val points = listOf(
            StrokePoint(0f, 0f, 0.5f, 0L, tilt = 0.6f, orientation = 0.0f, speed = 0.0f),
            StrokePoint(20f, 0f, 0.7f, 10L, tilt = 0.6f, orientation = 0.0f, speed = 0.5f),
            StrokePoint(40f, 20f, 0.6f, 20L, tilt = 0.6f, orientation = 0.0f, speed = 1.0f)
        )
        val mesh = StrokeTessellator.tessellateToCachedMesh(
            points = points,
            tone = PencilTone.INK_BLACK,
            baseWidth = 6.0f,
            isInk = true
        )
        assertTrue(mesh.vertexCount >= 12)
        assertEquals(0, mesh.vertexCount % 6)
        assertEquals(mesh.vertexCount * StrokeTessellator.FLOATS_PER_VERTEX, mesh.data.size)
        // First vertex tilt attribute (offset 21) should carry stylus tilt
        assertEquals(0.6f, mesh.data[21], 1e-4f)
        // First segment dwell in alpha (offset 13) should reflect slow corner > fast end
        assertTrue(mesh.data[13] > mesh.data[mesh.data.size - StrokeTessellator.FLOATS_PER_VERTEX + 13])
    }

    @Test
    fun testEphemeralTail_doesNotMutateConfirmedGeneratorState() {
        val gen = LiveSegmentGenerator()
        val confirmedBuf = FloatArray(16 * LiveSegmentGenerator.FLOATS_PER_SEGMENT)
        val predBuf = FloatArray(4 * LiveSegmentGenerator.FLOATS_PER_SEGMENT)

        gen.startRaw(StrokePoint(0f, 0f, 0.5f, 0L), confirmedBuf, 0)
        val realSegCount = gen.addPointRaw(StrokePoint(20f, 0f, 0.5f, 10L), confirmedBuf, LiveSegmentGenerator.FLOATS_PER_SEGMENT)
        assertEquals(1, realSegCount)

        // Emit ephemeral predicted tail without mutating confirmed generator state
        val predSegs = gen.emitEphemeralTail(listOf(StrokePoint(35f, 0f, 0.5f, 18L)), predBuf, 0)
        assertEquals(1, predSegs)
        // Predicted tip terminates with zero m1 trim for rounded cap
        assertEquals(0f, predBuf[14], 1e-5f)
        assertEquals(0f, predBuf[15], 1e-5f)

        // Next real confirmed segment must still join directly from (20, 0), NOT from predicted (35, 0)
        val nextConfirmed = FloatArray(LiveSegmentGenerator.FLOATS_PER_SEGMENT)
        val nextCount = gen.addPointRaw(StrokePoint(22f, 12f, 0.5f, 20L), nextConfirmed, 0)
        assertEquals(1, nextCount)
        assertEquals(20f, nextConfirmed[0], 1e-4f)
        assertEquals(0f, nextConfirmed[1], 1e-4f)
        assertEquals(22f, nextConfirmed[6], 1e-4f)
        assertEquals(12f, nextConfirmed[7], 1e-4f)
    }

    @Test
    fun testTessellateRawSegmentsInRect_filtersByWorldBounds() {
        val stride = LiveSegmentGenerator.FLOATS_PER_SEGMENT
        val segs = FloatArray(2 * stride)
        // Segment 0 inside target rect (10,10) -> (20,20)
        segs[0] = 10f; segs[1] = 10f; segs[2] = 0.5f
        segs[6] = 20f; segs[7] = 20f; segs[8] = 0.5f
        // Segment 1 far outside target rect (500,500) -> (520,520)
        segs[stride] = 500f; segs[stride + 1] = 500f; segs[stride + 2] = 0.5f
        segs[stride + 6] = 520f; segs[stride + 7] = 520f; segs[stride + 8] = 0.5f

        val direct = ByteBuffer.allocateDirect(2 * 6 * StrokeTessellator.STRIDE_BYTES)
            .order(ByteOrder.nativeOrder())
        val targetBuf = direct.asFloatBuffer()
        val mesh = StrokeTessellator.tessellateRawSegmentsInRect(
            rawSegments = segs,
            segmentCount = 2,
            rectMinX = 0f,
            rectMinY = 0f,
            rectMaxX = 35f,
            rectMaxY = 35f,
            tone = PencilTone.INK_BLACK,
            baseWidth = 4f,
            targetBuffer = targetBuf,
            targetDirectByteBuffer = direct,
            isInk = true
        )
        assertEquals(6, mesh.vertexCount)
    }
}
