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
}
