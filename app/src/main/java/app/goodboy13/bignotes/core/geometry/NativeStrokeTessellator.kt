package app.goodboy13.bignotes.core.geometry

import android.util.Log
import java.nio.ByteBuffer

/**
 * High-performance native Rust computational geometry & tessellation bridge.
 * Executes Catmull-Rom spline interpolation, stylus tilt/velocity metadata propagation,
 * direct-buffer live capsule SDF mesh packing, precision circle erasing, stroke clustering,
 * and polygon batch culling in compiled native Rust.
 */
object NativeStrokeTessellator {
    private const val TAG = "NativeTessellator"
    const val FLOATS_PER_INPUT_POINT = 6
    const val ERASER_FLOATS_PER_POINT = 7
    val isAvailable: Boolean

    init {
        var loaded = false
        try {
            System.loadLibrary("bignotes_core")
            loaded = true
            Log.i(TAG, "Successfully loaded libbignotes_core.so")
        } catch (t: Throwable) {
            // Graceful fallback for host JVM tests or unsupported targets
            loaded = false
        }
        isAvailable = loaded
    }

    @JvmStatic
    external fun nativeTessellateStroke(
        pointsArray: FloatArray,
        pointCount: Int,
        baseWidth: Float,
        colorRgb: Long,
        isInk: Boolean,
        isHighlighter: Boolean,
        quadMarginRatio: Float
    ): FloatArray?

    @JvmStatic
    external fun nativeTessellateRawSegments(
        rawSegmentsArray: FloatArray,
        segmentCount: Int,
        baseWidth: Float,
        colorRgb: Long,
        isInk: Boolean,
        isHighlighter: Boolean,
        quadMarginRatio: Float,
        outDirectBuffer: ByteBuffer
    ): Int

    @JvmStatic
    external fun nativeTessellateRawSegmentsInRect(
        rawSegmentsArray: FloatArray,
        segmentCount: Int,
        rectMinX: Float,
        rectMinY: Float,
        rectMaxX: Float,
        rectMaxY: Float,
        baseWidth: Float,
        colorRgb: Long,
        isInk: Boolean,
        isHighlighter: Boolean,
        quadMarginRatio: Float,
        outDirectBuffer: ByteBuffer
    ): Int

    @JvmStatic
    external fun nativeDoesStrokeIntersectCircle(
        pointsXy: FloatArray,
        pointCount: Int,
        cx: Float,
        cy: Float,
        radius: Float,
        baseWidth: Float
    ): Boolean

    @JvmStatic
    external fun nativeClipStrokeByCircle(
        packedPoints: FloatArray,
        pointCount: Int,
        cx: Float,
        cy: Float,
        radius: Float
    ): FloatArray?

    @JvmStatic
    external fun nativeClusterStrokeBounds(
        minX: FloatArray,
        minY: FloatArray,
        maxX: FloatArray,
        maxY: FloatArray,
        count: Int
    ): IntArray?

    @JvmStatic
    external fun nativeFilterStrokesInPolygon(
        polyXy: FloatArray,
        polyVertexCount: Int,
        probes: FloatArray,
        candidateCount: Int
    ): IntArray?

    @JvmStatic
    external fun nativeGeneratePaperNoise(
        outDirectBuffer: java.nio.ByteBuffer,
        isMultiScaleRg: Boolean
    ): Boolean

    @JvmStatic
    external fun nativeGeneratePaperNoiseBytes(
        isMultiScaleRg: Boolean
    ): ByteArray?

    @JvmStatic
    external fun nativeRdpSimplify(
        xyArray: FloatArray,
        pointCount: Int,
        epsilon: Float
    ): IntArray?

    @JvmStatic
    external fun nativeRecognizeShape(
        xyArray: FloatArray,
        pointCount: Int
    ): FloatArray?

    @JvmStatic
    external fun nativeStabilizerStart(
        fstate: FloatArray,
        lstate: LongArray,
        x: Float,
        y: Float,
        pressure: Float,
        timeNanos: Long,
        tilt: Float,
        orientation: Float,
        speed: Float,
        outPt: FloatArray
    ): Boolean

    @JvmStatic
    external fun nativeStabilizerUpdate(
        fstate: FloatArray,
        lstate: LongArray,
        enabled: Boolean,
        level: Float,
        rawX: Float,
        rawY: Float,
        rawPressure: Float,
        timeNanos: Long,
        rawTilt: Float,
        rawOrientation: Float,
        rawSpeed: Float,
        outPt: FloatArray
    ): Boolean

    @JvmStatic
    external fun nativeStabilizerFinish(
        fstate: FloatArray,
        lstate: LongArray,
        enabled: Boolean,
        level: Float,
        rawX: Float,
        rawY: Float,
        rawPressure: Float,
        timeNanos: Long,
        rawTilt: Float,
        rawOrientation: Float,
        rawSpeed: Float,
        outPts: FloatArray,
        outNanos: LongArray
    ): Int

    @JvmStatic
    external fun nativeBvhCreate(initialCapacity: Int): Long

    @JvmStatic
    external fun nativeBvhDestroy(handle: Long)

    @JvmStatic
    external fun nativeBvhClear(handle: Long)

    @JvmStatic
    external fun nativeBvhInsert(
        handle: Long,
        slotId: Int,
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
        probe8: FloatArray
    )

    @JvmStatic
    external fun nativeBvhRemove(handle: Long, slotId: Int)

    @JvmStatic
    external fun nativeBvhRebuild(
        handle: Long,
        slotIds: IntArray,
        bounds: FloatArray,
        probes: FloatArray,
        count: Int
    )

    @JvmStatic
    external fun nativeBvhQueryCircle(
        handle: Long,
        cx: Float,
        cy: Float,
        radius: Float
    ): IntArray?

    @JvmStatic
    external fun nativeBvhQueryRect(
        handle: Long,
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float
    ): IntArray?

    @JvmStatic
    external fun nativeBvhQueryPolygon(
        handle: Long,
        polyXy: FloatArray,
        vertCount: Int
    ): IntArray?

    @JvmStatic
    external fun nativeCompressStrokesV6(
        strokeCount: Int,
        idUtf8: ByteArray,
        idLens: IntArray,
        metaInts: IntArray,
        baseWidths: FloatArray,
        colorRgbs: LongArray,
        pointFloats: FloatArray,
        pointTimes: LongArray
    ): ByteArray?

    @JvmStatic
    external fun nativeDecompressStrokesBlock(
        compressed: ByteArray,
        version: Int
    ): ByteArray?
}
