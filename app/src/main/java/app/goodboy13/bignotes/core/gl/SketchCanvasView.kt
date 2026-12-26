package app.goodboy13.bignotes.core.gl

import android.content.Context
import android.graphics.PointF
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.InputDevice
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.VelocityTracker
import androidx.graphics.lowlatency.GLFrontBufferedRenderer
import app.goodboy13.bignotes.core.clipboard.StrokeClipboard
import app.goodboy13.bignotes.core.color.CanvasColorSampler
import app.goodboy13.bignotes.core.eraser.EraserEngine
import app.goodboy13.bignotes.core.eraser.EraserSession
import app.goodboy13.bignotes.core.eraser.SpatialStrokeIndex
import app.goodboy13.bignotes.core.geometry.DabGenerator
import app.goodboy13.bignotes.core.geometry.StrokeStabilizer
import app.goodboy13.bignotes.core.geometry.StrokeTessellator
import app.goodboy13.bignotes.core.history.CanvasAction
import app.goodboy13.bignotes.core.history.UndoRedoManager
import app.goodboy13.bignotes.core.model.*
import java.util.UUID

sealed class CanvasMutation {
    data class Added(val stroke: Stroke) : CanvasMutation()
    data class Inserted(val strokes: List<Stroke>) : CanvasMutation()
    data class Removed(val strokeIds: List<String>) : CanvasMutation()
    data class Replaced(val removedIds: List<String>, val added: List<Stroke>) : CanvasMutation()
    object Cleared : CanvasMutation()
}

data class PageCanvasState(
    val undoRedoManager: UndoRedoManager = UndoRedoManager(maxHistory = 150),
    var panX: Float = 0f,
    var panY: Float = 0f,
    var zoomScale: Float = 1.0f,
    var rotationDegrees: Float = 0f,
    var isFlippedHorizontal: Boolean = false,
    var images: MutableList<app.goodboy13.bignotes.core.model.CanvasImage> = mutableListOf()
)

data class VerticalScrollInfo(
    val scrollFraction: Float,
    val thumbRatio: Float,
    val maxScrollWorldY: Float,
    val currentScrollWorldY: Float,
    val effScale: Float,
    val totalWorldHeight: Float,
    val visibleWorldHeight: Float
)

class SketchCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : SurfaceView(context, attrs, defStyleAttr) {

    var bezierConfig = app.goodboy13.bignotes.core.model.PressureCurveDefaults.STANDARD
        set(value) {
            field = value
            renderer.updateBezierConfig(value)
        }
    val renderer = SketchCanvasRenderer(context, bezierConfig)
    val spatialIndex = SpatialStrokeIndex(cellSize = 128f)

    private val pageStates = mutableMapOf<String, PageCanvasState>()
    var currentPageId: String = ""
        private set

    val undoRedoManager: UndoRedoManager
        get() = getOrCreatePageState(currentPageId).undoRedoManager

    var onUndoRedoStateChanged: ((canUndo: Boolean, canRedo: Boolean) -> Unit)? = null

    val currentCanUndo: Boolean get() = undoRedoManager.canUndo
    val currentCanRedo: Boolean get() = undoRedoManager.canRedo

    fun getOrCreatePageState(pageId: String): PageCanvasState {
        val pid = pageId.ifEmpty { "default_page" }
        return pageStates.getOrPut(pid) {
            PageCanvasState().also { state ->
                state.undoRedoManager.onStateChanged = { canUndo, canRedo ->
                    if (currentPageId == pid || currentPageId.isEmpty()) {
                        onUndoRedoStateChanged?.invoke(canUndo, canRedo)
                    }
                }
            }
        }
    }

    fun removePageState(pageId: String) {
        pageStates.remove(pageId)
    }

    fun clearAllPageStates() {
        pageStates.clear()
        currentPageId = ""
    }

    fun syncCurrentPageStateFromRenderer() {
        if (currentPageId.isNotEmpty()) {
            val state = getOrCreatePageState(currentPageId)
            state.panX = renderer.panX
            state.panY = renderer.panY
            state.zoomScale = renderer.zoomScale
            state.rotationDegrees = renderer.rotationDegrees
            state.isFlippedHorizontal = renderer.isFlippedHorizontal
            state.images = renderer.images.toMutableList()
        }
    }

    private var frontBufferedRenderer: GLFrontBufferedRenderer<FrontBufferPacket>? = null
    private val rawSegmentPool = Array(8) { FloatArray(512 * app.goodboy13.bignotes.core.geometry.LiveSegmentGenerator.FLOATS_PER_SEGMENT) }
    private var rawSegmentPoolIdx = 0

    // Active tool and eraser state
    var activeTool: ActiveTool = ActiveTool.PENCIL
        set(value) {
            if (field != value) {
                field = value
                if (value == ActiveTool.WHOLE_STROKE_ERASER) {
                    eraserMode = EraserMode.WHOLE_STROKE
                } else if (value == ActiveTool.PRECISION_ERASER) {
                    eraserMode = EraserMode.PRECISION
                }
                if (value != ActiveTool.LASSO) {
                    clearSelection()
                }
                if (value != ActiveTool.PRECISION_ERASER && value != ActiveTool.WHOLE_STROKE_ERASER) {
                    onEraserReticleChanged?.invoke(0f, 0f, 0f, eraserMode, false)
                    onHoverReticleChanged?.invoke(0f, 0f, 0f, value, false, false)
                }
            }
        }
    var eraserMode: EraserMode = EraserMode.PRECISION
    var eraserRadius: Float = StrokePreset.MEDIUM.eraserRadiusPx // Screen pixels
    var isZoomLocked: Boolean = false
    var isRotationLocked: Boolean = true
    var isCalibrationActive: Boolean = false

    var strictStylusMode: Boolean = true
    var multiFingerGesturesEnabled: Boolean = true
    var shapeSnappingEnabled: Boolean = true
    var shapeSnapDelayMs: Long = 400L

    var holdToEraseEnabled: Boolean = true
    var holdToEraseDelayMs: Long = 350L

    var onHoverReticleChanged: ((screenX: Float, screenY: Float, radius: Float, tool: ActiveTool, isPrecisionEraser: Boolean, isVisible: Boolean) -> Unit)? = null

    var gridConfig: GridConfig
        get() = renderer.gridConfig
        set(value) {
            if (renderer.gridConfig != value) {
                renderer.gridConfig = value
                requestRedraw()
            }
        }

    var paperColor: PaperColor
        get() = renderer.paperColor
        set(value) {
            if (renderer.paperColor != value) {
                renderer.paperColor = value
                requestRedraw()
            }
        }

    var isDarkMode: Boolean
        get() = renderer.isDarkMode
        set(value) {
            if (renderer.isDarkMode != value) {
                renderer.isDarkMode = value
                requestRedraw()
            }
        }

    var basePageWidth: Float
        get() = renderer.basePageWidth
        set(value) {
            if (renderer.basePageWidth != value) {
                renderer.basePageWidth = value
                requestRedraw()
            }
        }

    var showPageSeparators: Boolean
        get() = renderer.showPageSeparators
        set(value) {
            if (renderer.showPageSeparators != value) {
                renderer.showPageSeparators = value
                requestRedraw()
            }
        }

    var inkBleedConfig: app.goodboy13.bignotes.core.model.InkBleedConfig
        get() = renderer.inkBleedConfig
        set(value) {
            if (renderer.inkBleedConfig != value) {
                renderer.inkBleedConfig = value
                requestRedraw()
            }
        }

    var worldPageHeight: Float
        get() = renderer.worldPageHeight
        set(value) {
            if (renderer.worldPageHeight != value) {
                renderer.worldPageHeight = value
                requestRedraw()
            }
        }

    var viewOffsetX: Float
        get() = renderer.viewOffsetX
        set(value) {
            updateViewportOffsets(value, renderer.viewOffsetY, anchorTopRight = true)
        }

    var viewOffsetY: Float
        get() = renderer.viewOffsetY
        set(value) {
            updateViewportOffsets(renderer.viewOffsetX, value, anchorTopRight = true)
        }

    fun updateViewportOffsets(newOffsetX: Float, newOffsetY: Float, anchorTopRight: Boolean = true) {
        val oldOffsetX = renderer.viewOffsetX
        val oldOffsetY = renderer.viewOffsetY
        if (oldOffsetX == newOffsetX && oldOffsetY == newOffsetY) return

        val viewW = if (width > 0) width.toFloat() else renderer.currentViewWidth
        if (anchorTopRight && viewW > 50f && renderer.basePageWidth > 50f) {
            val oldVisibleWidth = (viewW - oldOffsetX).coerceAtLeast(50f)
            val oldPageScale = oldVisibleWidth / renderer.basePageWidth
            val newVisibleWidth = (viewW - newOffsetX).coerceAtLeast(50f)
            val newPageScale = newVisibleWidth / renderer.basePageWidth
            val ratio = if (oldPageScale > 0.001f) newPageScale / oldPageScale else 1.0f

            val oldPanX = renderer.panX
            val oldPanY = renderer.panY

            val newPanY = oldPanY * ratio
            val newPanX = viewW - newOffsetX - (viewW - oldOffsetX - oldPanX) * ratio

            val minPanX = if (renderer.zoomScale > 1.001f) -newVisibleWidth * (renderer.zoomScale - 1.0f) else 0f
            renderer.panX = newPanX.coerceIn(minPanX, 0f)
            renderer.panY = newPanY
        }

        renderer.viewOffsetX = newOffsetX
        renderer.viewOffsetY = newOffsetY
        renderer.isFboDirty = true
        scheduleRedrawFrames(1)
        syncCurrentPageStateFromRenderer()
    }


    // Callbacks
    var onCanvasMutation: ((CanvasMutation) -> Unit)? = null
    var onStrokesChanged: ((List<Stroke>) -> Unit)? = null
    var onToolDetected: ((toolName: String, pressure: Float, x: Float, y: Float) -> Unit)? = null
    var onEraserReticleChanged: ((screenX: Float, screenY: Float, radius: Float, mode: EraserMode, isVisible: Boolean) -> Unit)? = null
    var onViewportChanged: ((zoom: Float, panX: Float, panY: Float, rotation: Float) -> Unit)? = null
    var onScrollActiveChanged: ((isScrolling: Boolean) -> Unit)? = null
    var onLassoPathChanged: ((List<PointF>) -> Unit)? = null
    var onSelectionChanged: ((List<Stroke>, RectF?) -> Unit)? = null
    var onSelectionDragDelta: ((Float, Float) -> Unit)? = null
    var onToolChanged: ((ActiveTool) -> Unit)? = null
    var onColorPicked: ((Long) -> Unit)? = null
    var onColorPickerReticleChanged: ((screenX: Float, screenY: Float, colorRgb: Long, isVisible: Boolean) -> Unit)? = null
    var onToastMessage: ((String) -> Unit)? = null
    var onStrokeStarted: (() -> String)? = null
    var onPenContactChanged: ((Boolean) -> Unit)? = null
    var onImageTapped: ((app.goodboy13.bignotes.core.model.CanvasImage?) -> Unit)? = null

    // Fountain Pen Velocity Thinning Curve (maps speedFactor [0..1] -> thinning reduction [0..1])
    var velocityBezierConfig: BezierControlPoints = app.goodboy13.bignotes.core.model.VelocityCurveDefaults.CALLIGRAPHIC
    var velocityThinning: Float = 0.60f

    // Stroke Stabilization
    var strokeStabilizationEnabled: Boolean = true
        set(value) {
            field = value
            strokeStabilizer.config = strokeStabilizer.config.copy(enabled = value)
        }
    var strokeStabilizationLevel: Float = 0.50f
        set(value) {
            field = value
            strokeStabilizer.config = strokeStabilizer.config.copy(level = value)
        }
    private val strokeStabilizer = StrokeStabilizer(
        StrokeStabilizationConfig(enabled = strokeStabilizationEnabled, level = strokeStabilizationLevel)
    )

    // AndroidX Motion Prediction for minimal stylus-to-photon lag
    var motionPredictionEnabled: Boolean = true
    private val motionEventPredictor by lazy {
        androidx.input.motionprediction.MotionEventPredictor.newInstance(this)
    }
    private val predSegmentPool = Array(4) { FloatArray(64 * app.goodboy13.bignotes.core.geometry.LiveSegmentGenerator.FLOATS_PER_SEGMENT) }
    private var predSegmentPoolIdx = 0
    private var hasPredictedTailInStroke = false
    private val predPointsScratch = ArrayList<StrokePoint>(16)
    private val worldCoordScratch = FloatArray(2)
    private var extractedTilt = 0f
    private var extractedOrientation = 0f
    private var lastHoverX = Float.NaN
    private var lastHoverY = Float.NaN
    private var lastHoverTool: ActiveTool? = null
    private var lastHoverVisible = false
    private var viewportChangedPending = false

    // Stylus Velocity Tracker for dynamic pen thinning and EMA filtering
    private var lastPointX = 0f
    private var lastPointY = 0f
    private var lastScreenX = 0f
    private var lastScreenY = 0f
    private var lastPointTimeNanos = 0L
    private var lastRecordedTimeNanos = 0L
    private var smoothedStylusSpeed = 0f

    private fun getEventTimeNanos(event: MotionEvent, historyIndex: Int = -1): Long {
        val rawNanos = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (historyIndex >= 0) {
                event.getHistoricalEventTimeNanos(historyIndex)
            } else {
                event.eventTimeNanos
            }
        } else {
            val ms = if (historyIndex >= 0) event.getHistoricalEventTime(historyIndex) else event.eventTime
            ms * 1_000_000L
        }
        val monotonicNanos = if (lastRecordedTimeNanos > 0L && rawNanos <= lastRecordedTimeNanos) {
            lastRecordedTimeNanos + 500_000L // Ensure strictly monotonic progression (+0.5ms) if raw millisecond didn't tick
        } else {
            rawNanos
        }
        lastRecordedTimeNanos = monotonicNanos
        return monotonicNanos
    }

    // Explicit Unified Touch State Machine
    var touchState: CanvasTouchState = CanvasTouchState.Idle
        private set

    val isHoldToEraseActive: Boolean
        get() = (touchState as? CanvasTouchState.Erasing)?.isHoldToErase == true

    val isHoldingSnappedShape: Boolean
        get() = touchState is CanvasTouchState.HoldingQuickShape

    val currentSnappedShape: app.goodboy13.bignotes.core.geometry.RecognizedShape?
        get() = (touchState as? CanvasTouchState.HoldingQuickShape)?.shape

    val isDraggingSelection: Boolean
        get() = touchState is CanvasTouchState.SelectionDragging

    val isFingerDragging: Boolean
        get() = touchState is CanvasTouchState.FingerNavigation

    val isErasingSession: Boolean
        get() = touchState is CanvasTouchState.Erasing

    // In-flight stroke points
    private val activeStrokePoints = mutableListOf<StrokePoint>()
    private var liveSegmentGenerator: app.goodboy13.bignotes.core.geometry.LiveSegmentGenerator? = null

    private fun extractStylusTiltAndOrientation(
        event: MotionEvent,
        pointerIndex: Int,
        historyIndex: Int = -1
    ) {
        val rawTilt = if (historyIndex >= 0) {
            event.getHistoricalAxisValue(MotionEvent.AXIS_TILT, pointerIndex, historyIndex)
        } else {
            event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex)
        }
        val normTilt = (rawTilt / (Math.PI.toFloat() * 0.5f)).coerceIn(0.0f, 1.0f)
        if (normTilt <= 0.01f) {
            extractedTilt = 0f
            extractedOrientation = 0f
            return
        }
        val rawOrient = if (historyIndex >= 0) {
            event.getHistoricalAxisValue(MotionEvent.AXIS_ORIENTATION, pointerIndex, historyIndex)
        } else {
            event.getAxisValue(MotionEvent.AXIS_ORIENTATION, pointerIndex)
        }
        var wxDir = kotlin.math.sin(rawOrient)
        var wyDir = -kotlin.math.cos(rawOrient)
        if (renderer.isFlippedHorizontal) {
            wxDir = -wxDir
        }
        if (renderer.rotationDegrees != 0f) {
            val rad = Math.toRadians(-renderer.rotationDegrees.toDouble())
            val c = kotlin.math.cos(rad).toFloat()
            val s = kotlin.math.sin(rad).toFloat()
            val rx = wxDir * c - wyDir * s
            val ry = wxDir * s + wyDir * c
            wxDir = rx
            wyDir = ry
        }
        extractedTilt = normTilt
        extractedOrientation = kotlin.math.atan2(wyDir, wxDir)
    }

    // Lasso & Selection State
    val activeLassoPoints = mutableListOf<PointF>()
    val selectedStrokes = mutableListOf<Stroke>()
    var selectionBounds: RectF? = null
        private set
    private var dragStartWorldX = 0f
    private var dragStartWorldY = 0f
    private var totalDragDx = 0f
    private var totalDragDy = 0f
    private var isDragMoved = false

    // Long press detector (Stylus & Finger paste from clipboard)
    private val longPressHandler = Handler(Looper.getMainLooper())
    private var longPressRunnable: Runnable? = null
    private var downScreenX = 0f
    private var downScreenY = 0f
    private var downPointerId = -1
    private var isLongPressConsumed = false

    // Shape Snapping ("QuickShape" hold-to-snap)
    private val shapeSnapHandler = Handler(Looper.getMainLooper())
    private var shapeSnapRunnable: Runnable? = null
    private var shapeHoldAnchorSx: Float = 0f
    private var shapeHoldAnchorSy: Float = 0f

    private fun scheduleShapeSnapTimer() {
        cancelShapeSnapTimer()
        val r = Runnable {
            if (touchState is CanvasTouchState.Inking && activeStrokePoints.size >= 6) {
                val recognized = app.goodboy13.bignotes.core.geometry.ShapeRecognizer.recognize(activeStrokePoints)
                if (recognized != null) {
                    cancelHoldToEraseTimer()
                    hasPredictedTailInStroke = false
                    touchState = CanvasTouchState.HoldingQuickShape(recognized, activeStrokePoints)
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)

                    val lastPt = activeStrokePoints.lastOrNull()
                    val p = lastPt?.pressure ?: 0.5f
                    val t = lastPt?.timeMillis ?: System.currentTimeMillis()
                    val densePoints = recognized.toStrokePoints(p, t, sourcePoints = activeStrokePoints)
                    frontBufferedRenderer?.renderFrontBufferedLayer(
                        FrontBufferPacket(dabs = densePoints, clearBeforeDraw = true)
                    )
                }
            }
        }
        shapeSnapRunnable = r
        shapeSnapHandler.postDelayed(r, shapeSnapDelayMs)
    }

    private fun cancelShapeSnapTimer() {
        shapeSnapRunnable?.let { shapeSnapHandler.removeCallbacks(it) }
        shapeSnapRunnable = null
    }

    // Hold-to-Erase timer & anchor state
    private val holdToEraseHandler = Handler(Looper.getMainLooper())
    private var holdToEraseRunnable: Runnable? = null
    private var holdToEraseAnchorSx: Float = 0f
    private var holdToEraseAnchorSy: Float = 0f

    private fun scheduleHoldToEraseTimer(initWx: Float, initWy: Float, initSx: Float, initSy: Float) {
        cancelHoldToEraseTimer()
        holdToEraseAnchorSx = initSx
        holdToEraseAnchorSy = initSy
        val r = Runnable {
            if (touchState is CanvasTouchState.Inking) {
                cancelShapeSnapTimer()
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                activeStrokePoints.clear()
                liveSegmentGenerator = null
                frontBufferedRenderer?.renderFrontBufferedLayer(
                    FrontBufferPacket(dabs = emptyList(), clearBeforeDraw = true)
                )
                val activeMode = if (activeTool == ActiveTool.WHOLE_STROKE_ERASER) EraserMode.WHOLE_STROKE else eraserMode
                startEraserSession(initSx, initSy, initWx, initWy, activeMode, isHoldToErase = true)
                onEraserReticleChanged?.invoke(initSx, initSy, eraserRadius, activeMode, true)
            }
        }
        holdToEraseRunnable = r
        holdToEraseHandler.postDelayed(r, holdToEraseDelayMs)
    }

    private fun cancelHoldToEraseTimer() {
        holdToEraseRunnable?.let { holdToEraseHandler.removeCallbacks(it) }
        holdToEraseRunnable = null
    }

    // Finger Pan, Zoom, Multi-touch Gestures & Inertia (architected directly from sketcher)
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var lastMidX = 0f
    private var lastMidY = 0f
    private var lastPinchDist = 0f
    private var initialPinchDist = 0f
    private var initialPinchZoom = 1.0f
    private var initialPinchAngle = 0f
    private var initialPinchRotation = 0f
    private var gestureStartTime = 0L
    private var maxPointersInGesture = 1
    private var gestureMaxFingers = 1
    private val fingerDownPositions = mutableMapOf<Int, PointF>()
    private var isMultiFingerTapDisqualified = false
    private var totalMovementDistance = 0f
    private var hasScaledInGesture = false
    private var hasMovedPointers = false

    private var velocityTracker: VelocityTracker? = null
    private var inertiaVx = 0f
    private var inertiaVy = 0f
    private var isFlingActive = false
    private var lastFlingFrameNanos = 0L
    private var pendingFocusOnLastStroke = false

    fun panBy(dx: Float, dy: Float) {
        val w = if (width > 0) width.toFloat() else (if (renderer.currentViewWidth > 0f) renderer.currentViewWidth else 1200f)
        val visibleWidth = (w - renderer.viewOffsetX).coerceAtLeast(100f)
        val effScale = renderer.zoomScale
        val minPanX = if (effScale > 1.001f) -visibleWidth * (effScale - 1.0f) else 0f
        val effDx = if (renderer.isFlippedHorizontal) -dx else dx
        renderer.panX = (renderer.panX + effDx).coerceIn(minPanX, 0f)
        renderer.panY = (renderer.panY + dy).coerceAtMost(0f)
        syncCurrentPageStateFromRenderer()
        if (kotlin.math.abs(dy) > 0.5f) {
            onScrollActiveChanged?.invoke(true)
        }
    }

    fun zoomAt(focalScreenX: Float, focalScreenY: Float, newZoom: Float) {
        panZoomAndRotate(focalScreenX, focalScreenY, focalScreenX, focalScreenY, newZoom, renderer.rotationDegrees)
    }

    fun panAndZoom(dx: Float, dy: Float, focalScreenX: Float, focalScreenY: Float, newZoom: Float) {
        panZoomAndRotate(focalScreenX, focalScreenY, focalScreenX + dx, focalScreenY + dy, newZoom, renderer.rotationDegrees)
    }

    fun panZoomAndRotate(
        prevFocalX: Float,
        prevFocalY: Float,
        curFocalX: Float,
        curFocalY: Float,
        newZoom: Float,
        newRotation: Float
    ) {
        val w = if (width > 0) width.toFloat() else (if (renderer.currentViewWidth > 0f) renderer.currentViewWidth else 1200f)
        val visibleWidth = (w - renderer.viewOffsetX).coerceAtLeast(100f)
        val targetZoom = if (isZoomLocked) renderer.zoomScale else newZoom.coerceIn(1.0f, 2.0f)
        val factor = targetZoom / renderer.zoomScale

        val effPrevX = if (renderer.isFlippedHorizontal) w + renderer.viewOffsetX - prevFocalX else prevFocalX
        val effCurX = if (renderer.isFlippedHorizontal) w + renderer.viewOffsetX - curFocalX else curFocalX

        val vx = effPrevX - renderer.viewOffsetX - renderer.panX
        val vy = prevFocalY - renderer.viewOffsetY - renderer.panY

        val rx = factor * vx
        val ry = factor * vy

        val minPanX = if (targetZoom > 1.001f) -visibleWidth * (targetZoom - 1.0f) else 0f
        renderer.panX = (effCurX - renderer.viewOffsetX - rx).coerceIn(minPanX, 0f)
        renderer.panY = (curFocalY - renderer.viewOffsetY - ry).coerceAtMost(0f)
        renderer.zoomScale = targetZoom
        renderer.rotationDegrees = if (isRotationLocked) renderer.rotationDegrees else newRotation
        syncCurrentPageStateFromRenderer()
    }

    private val flingCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isFlingActive) return
            if (lastFlingFrameNanos == 0L) {
                lastFlingFrameNanos = frameTimeNanos
                Choreographer.getInstance().postFrameCallback(this)
                return
            }
            val dt = ((frameTimeNanos - lastFlingFrameNanos) / 1_000_000_000.0f).coerceIn(0.001f, 0.05f)
            lastFlingFrameNanos = frameTimeNanos

            val w = if (width > 0) width.toFloat() else (if (renderer.currentViewWidth > 0f) renderer.currentViewWidth else 1200f)
            val visibleWidth = (w - renderer.viewOffsetX).coerceAtLeast(100f)
            val minPanX = if (renderer.zoomScale > 1.001f) -visibleWidth * (renderer.zoomScale - 1.0f) else 0f

            renderer.panX = (renderer.panX + inertiaVx * dt).coerceIn(minPanX, 0f)
            renderer.panY = (renderer.panY + inertiaVy * dt).coerceAtMost(0f)
            syncCurrentPageStateFromRenderer()

            if (renderer.panX <= minPanX || renderer.panX >= 0f) {
                inertiaVx = 0f
            }
            if (renderer.panY >= 0f && inertiaVy > 0f) {
                inertiaVy = 0f
            }

            // Quick, smooth deceleration
            val friction = kotlin.math.exp(-10.0f * dt)
            inertiaVx *= friction
            inertiaVy *= friction

            frontBufferedRenderer?.renderMultiBufferedLayer(emptyList())
            onViewportChanged?.invoke(renderer.zoomScale, renderer.panX, renderer.panY, renderer.rotationDegrees)

            val speed = kotlin.math.hypot(inertiaVx.toDouble(), inertiaVy.toDouble())
            if (speed > 60.0) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                isFlingActive = false
                renderer.isInteractiveGesture = false
                lastFlingFrameNanos = 0L
                syncCurrentPageStateFromRenderer()
                requestRedraw()
                onViewportChanged?.invoke(renderer.zoomScale, renderer.panX, renderer.panY, renderer.rotationDegrees)
                onScrollActiveChanged?.invoke(false)
            }
        }
    }

    private fun stopFling() {
        if (isFlingActive) {
            isFlingActive = false
            renderer.isInteractiveGesture = false
            lastFlingFrameNanos = 0L
            Choreographer.getInstance().removeFrameCallback(flingCallback)
            syncCurrentPageStateFromRenderer()
            requestRedraw()
            onViewportChanged?.invoke(renderer.zoomScale, renderer.panX, renderer.panY, renderer.rotationDegrees)
            onScrollActiveChanged?.invoke(false)
        }
    }

    private fun startFling(vx: Float, vy: Float) {
        stopFling()
        val w = if (width > 0) width.toFloat() else (if (renderer.currentViewWidth > 0f) renderer.currentViewWidth else 2179f)
        val isZoomed = renderer.zoomScale > 1.001f
        val effectiveVx = if (isZoomed) vx.coerceIn(-3500f, 3500f) else 0f
        val effectiveVy = vy.coerceIn(-3500f, 3500f)
        val speed = kotlin.math.hypot(effectiveVx.toDouble(), effectiveVy.toDouble()).toFloat()
        if (speed > 120f) {
            inertiaVx = effectiveVx
            inertiaVy = effectiveVy
            isFlingActive = true
            renderer.isInteractiveGesture = true
            lastFlingFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(flingCallback)
            onScrollActiveChanged?.invoke(true)
        }
    }

    fun getVerticalScrollInfo(): VerticalScrollInfo {
        val effScale = (renderer.zoomScale * renderer.pageScale).coerceAtLeast(0.001f)
        val viewH = if (height > 0) height.toFloat() else (if (renderer.currentViewHeight > 0f) renderer.currentViewHeight else (if (renderer.currentViewWidth > 0f) renderer.currentViewWidth * 1.5f else 1800f))
        val visibleWorldH = (viewH - renderer.viewOffsetY).coerceAtLeast(100f) / effScale

        val maxStrokeY = renderer.getMaxStrokeY()
        val currentScrollWorldY = (-renderer.panY / effScale).coerceAtLeast(0f)

        val baseDocHeight = maxOf(1800f, visibleWorldH * 1.25f)
        val pageH = worldPageHeight.coerceAtLeast(600f)
        val contentH = maxOf(maxStrokeY + 400f, 0f)
        val numContentPages = kotlin.math.max(1, kotlin.math.ceil(contentH / pageH).toInt())
        val numScrolledPages = kotlin.math.max(1, kotlin.math.ceil((currentScrollWorldY + visibleWorldH) / pageH).toInt())
        val totalPages = maxOf(numContentPages, numScrolledPages)
        val totalWorldHeight = maxOf(baseDocHeight, totalPages * pageH)

        val maxScrollWorldY = maxOf(1f, totalWorldHeight - visibleWorldH)
        val scrollFraction = (currentScrollWorldY / maxScrollWorldY).coerceIn(0f, 1f)
        val thumbRatio = (visibleWorldH / totalWorldHeight).coerceIn(0.06f, 1.0f)

        return VerticalScrollInfo(
            scrollFraction = scrollFraction,
            thumbRatio = thumbRatio,
            maxScrollWorldY = maxScrollWorldY,
            currentScrollWorldY = currentScrollWorldY,
            effScale = effScale,
            totalWorldHeight = totalWorldHeight,
            visibleWorldHeight = visibleWorldH
        )
    }

    fun scrollToFraction(fraction: Float) {
        val info = getVerticalScrollInfo()
        val targetWorldY = fraction.coerceIn(0f, 1f) * info.maxScrollWorldY
        renderer.panY = (-targetWorldY * info.effScale).coerceAtMost(0f)
        renderer.isInteractiveGesture = true
        syncCurrentPageStateFromRenderer()
        requestInteractiveRedraw()
        onViewportChanged?.invoke(renderer.zoomScale, renderer.panX, renderer.panY, renderer.rotationDegrees)
        onScrollActiveChanged?.invoke(true)
    }

    fun finishScrollScrubbing() {
        renderer.isInteractiveGesture = false
        syncCurrentPageStateFromRenderer()
        requestRedraw()
        onViewportChanged?.invoke(renderer.zoomScale, renderer.panX, renderer.panY, renderer.rotationDegrees)
        onScrollActiveChanged?.invoke(false)
    }

    /**
     * Programmatically scrolls the canvas to position targetWorldY in the upper third of the viewport.
     */
    fun scrollToWorldY(targetWorldY: Float) {
        val effScale = (renderer.zoomScale * renderer.pageScale).coerceAtLeast(0.001f)
        val viewH = if (height > 0) height.toFloat() else (if (renderer.currentViewHeight > 0f) renderer.currentViewHeight else (if (renderer.currentViewWidth > 0f) renderer.currentViewWidth * 1.5f else 1800f))
        val targetScreenOffset = viewH * 0.25f
        renderer.panY = (-targetWorldY * effScale + targetScreenOffset).coerceAtMost(0f)
        syncCurrentPageStateFromRenderer()
        requestRedraw()
        onViewportChanged?.invoke(renderer.zoomScale, renderer.panX, renderer.panY, renderer.rotationDegrees)
    }

    init {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            isAutoHandwritingEnabled = false
        }
        frontBufferedRenderer = GLFrontBufferedRenderer(this, renderer)
        renderer.onAsyncAssetReady = {
            post { requestRedraw() }
        }

        holder.addCallback(object : android.view.SurfaceHolder.Callback {
            override fun surfaceCreated(holder: android.view.SurfaceHolder) {
                post {
                    renderer.markDirty()
                    scheduleRedrawFrames(3)
                }
            }

            override fun surfaceChanged(holder: android.view.SurfaceHolder, format: Int, w: Int, h: Int) {
                post {
                    if (w > 0) {
                        renderer.currentViewWidth = w.toFloat()
                        val visibleWidth = (w.toFloat() - renderer.viewOffsetX).coerceAtLeast(100f)
                        val minPanX = if (renderer.zoomScale > 1.001f) -visibleWidth * (renderer.zoomScale - 1.0f) else 0f
                        renderer.panX = renderer.panX.coerceIn(minPanX, 0f)
                    }
                    if (h > 0) {
                        renderer.currentViewHeight = h.toFloat()
                    }
                    if (pendingFocusOnLastStroke && h > 0) {
                        pendingFocusOnLastStroke = false
                        scrollToLastStroke()
                    }
                    renderer.markDirty()
                    scheduleRedrawFrames(3)
                }
            }

            override fun surfaceDestroyed(holder: android.view.SurfaceHolder) {}
        })
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            renderer.currentViewWidth = w.toFloat()
            renderer.currentViewHeight = h.toFloat()
            val visibleWidth = (w.toFloat() - renderer.viewOffsetX).coerceAtLeast(100f)
            val minPanX = if (renderer.zoomScale > 1.001f) -visibleWidth * (renderer.zoomScale - 1.0f) else 0f
            renderer.panX = renderer.panX.coerceIn(minPanX, 0f)
            if (pendingFocusOnLastStroke) {
                pendingFocusOnLastStroke = false
                scrollToLastStroke()
            }
            renderer.markDirty()
            scheduleRedrawFrames(3)
        }
    }

    /**
     * Converts raw screen pixel coordinates to canvas world coordinates without heap allocation.
     */
    private fun screenToWorldInto(screenX: Float, screenY: Float, out: FloatArray) {
        val effectiveScreenX = if (renderer.isFlippedHorizontal) {
            val w = if (width > 0) width.toFloat() else (if (renderer.currentViewWidth > 0f) renderer.currentViewWidth else 1200f)
            w + renderer.viewOffsetX - screenX
        } else {
            screenX
        }
        val effScale = renderer.zoomScale * renderer.pageScale
        val dx = (effectiveScreenX - renderer.viewOffsetX - renderer.panX) / effScale
        val dy = (screenY - renderer.viewOffsetY - renderer.panY) / effScale
        if (renderer.rotationDegrees == 0f) {
            out[0] = dx
            out[1] = dy
            return
        }
        val rad = Math.toRadians(-renderer.rotationDegrees.toDouble())
        val cos = kotlin.math.cos(rad).toFloat()
        val sin = kotlin.math.sin(rad).toFloat()
        out[0] = dx * cos - dy * sin
        out[1] = dx * sin + dy * cos
    }

    /**
     * Converts raw screen pixel coordinates to canvas world coordinates.
     */
    fun screenToWorld(screenX: Float, screenY: Float): Pair<Float, Float> {
        screenToWorldInto(screenX, screenY, worldCoordScratch)
        return Pair(worldCoordScratch[0], worldCoordScratch[1])
    }

    /**
     * Converts canvas world coordinates to raw screen pixel coordinates.
     */
    fun worldToScreen(worldX: Float, worldY: Float): Pair<Float, Float> {
        val (rx, ry) = if (renderer.rotationDegrees == 0f) {
            Pair(worldX, worldY)
        } else {
            val rad = Math.toRadians(renderer.rotationDegrees.toDouble())
            val cos = kotlin.math.cos(rad).toFloat()
            val sin = kotlin.math.sin(rad).toFloat()
            Pair(worldX * cos - worldY * sin, worldX * sin + worldY * cos)
        }
        val effScale = renderer.zoomScale * renderer.pageScale
        val effX = rx * effScale + renderer.viewOffsetX + renderer.panX
        val effY = ry * effScale + renderer.viewOffsetY + renderer.panY
        val screenX = if (renderer.isFlippedHorizontal) {
            val w = if (width > 0) width.toFloat() else (if (renderer.currentViewWidth > 0f) renderer.currentViewWidth else 1200f)
            w + renderer.viewOffsetX - effX
        } else {
            effX
        }
        return Pair(screenX, effY)
    }

    /**
     * Samples the true composite visual color visible to the user at world coordinates (wx, wy).
     * Performs multi-layer Porter-Duff Over alpha compositing over paper background.
     */
    fun sampleColorAt(wx: Float, wy: Float): Long {
        return CanvasColorSampler.sampleColorAt(
            wx = wx,
            wy = wy,
            zoomScale = renderer.zoomScale * renderer.pageScale,
            spatialIndex = spatialIndex,
            paperColor = renderer.paperColor
        )
    }

    private var lastSampledColor: Long = renderer.paperColor.colorHex

    /**
     * Reads the real rendered pixel color from the GPU committedFbo with analytical fallback.
     */
    fun samplePixelAt(screenX: Float, screenY: Float, onSampled: (Long) -> Unit) {
        val fbr = frontBufferedRenderer
        val viewW = width
        val viewH = height

        if (fbr == null || !fbr.isValid() || viewW <= 0 || viewH <= 0) {
            val (wx, wy) = screenToWorld(screenX, screenY)
            val fallback = sampleColorAt(wx, wy)
            lastSampledColor = fallback
            onSampled(fallback)
            return
        }

        fbr.execute {
            val sampled = renderer.sampleRenderedPixel(screenX, screenY, viewW, viewH)
            post {
                lastSampledColor = sampled
                onSampled(sampled)
            }
        }
    }

    override fun setEnabled(enabled: Boolean) {
        val wasEnabled = isEnabled
        super.setEnabled(enabled)
        if (wasEnabled && !enabled) {
            resetInteractionStateOnDisable()
        }
    }

    private fun resetInteractionStateOnDisable() {
        longPressRunnable?.let { longPressHandler.removeCallbacks(it) }
        longPressRunnable = null
        cancelHoldToEraseTimer()
        cancelShapeSnapTimer()
        activeStrokePoints.clear()
        liveSegmentGenerator = null
        clearSelection()
        touchState = CanvasTouchState.Idle
        onEraserReticleChanged?.invoke(0f, 0f, 0f, eraserMode, false)
        onHoverReticleChanged?.invoke(0f, 0f, 0f, activeTool, false, false)
        onColorPickerReticleChanged?.invoke(0f, 0f, 0L, false)
        frontBufferedRenderer?.renderFrontBufferedLayer(
            FrontBufferPacket(dabs = emptyList(), clearBeforeDraw = true)
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) {
            if (touchState !is CanvasTouchState.Idle) {
                resetInteractionStateOnDisable()
            }
            return false
        }
        // COLOR PICKER / EYEDROPPER TOOL PIPELINE
        if (activeTool == ActiveTool.COLOR_PICKER) {
            val sx = event.x
            val sy = event.y
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    val (wx, wy) = screenToWorld(sx, sy)
                    lastSampledColor = sampleColorAt(wx, wy)
                    touchState = CanvasTouchState.ColorSampling(sx, sy, lastSampledColor)
                    onColorPickerReticleChanged?.invoke(sx, sy, lastSampledColor, true)
                    samplePixelAt(sx, sy) { sampled ->
                        touchState = CanvasTouchState.ColorSampling(sx, sy, sampled)
                        onColorPickerReticleChanged?.invoke(sx, sy, sampled, true)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    touchState = CanvasTouchState.ColorSampling(sx, sy, lastSampledColor)
                    onColorPickerReticleChanged?.invoke(sx, sy, lastSampledColor, true)
                    samplePixelAt(sx, sy) { sampled ->
                        touchState = CanvasTouchState.ColorSampling(sx, sy, sampled)
                        onColorPickerReticleChanged?.invoke(sx, sy, sampled, true)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    touchState = CanvasTouchState.Idle
                    samplePixelAt(sx, sy) { sampled ->
                        onColorPickerReticleChanged?.invoke(sx, sy, sampled, false)
                        onColorPicked?.invoke(sampled)
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    touchState = CanvasTouchState.Idle
                    onColorPickerReticleChanged?.invoke(sx, sy, 0L, false)
                }
            }
            return true
        }

        // Long-press paste detector (only fires when idle or finger-navigating so active drawing/erasing is never clobbered)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downScreenX = event.x
                downScreenY = event.y
                downPointerId = event.getPointerId(0)
                isLongPressConsumed = false
                longPressRunnable?.let { longPressHandler.removeCallbacks(it) }
                if (StrokeClipboard.hasContent && (touchState is CanvasTouchState.Idle || touchState is CanvasTouchState.FingerNavigation)) {
                    longPressRunnable = Runnable {
                        val canPaste = touchState is CanvasTouchState.Idle || touchState is CanvasTouchState.FingerNavigation
                        if (canPaste && StrokeClipboard.hasContent) {
                            isLongPressConsumed = true
                            cancelHoldToEraseTimer()
                            cancelShapeSnapTimer()
                            onPenContactChanged?.invoke(false)
                            onEraserReticleChanged?.invoke(0f, 0f, 0f, eraserMode, false)
                            touchState = CanvasTouchState.Idle
                            val pastedCount = StrokeClipboard.count
                            val (wx, wy) = screenToWorld(downScreenX, downScreenY)
                            pasteFromClipboard(wx, wy)
                            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            if (pastedCount > 0) {
                                onToastMessage?.invoke("Pasted $pastedCount stroke${if (pastedCount == 1) "" else "s"}")
                            }
                        }
                    }
                    longPressHandler.postDelayed(longPressRunnable!!, 450L)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val pIdx = if (downPointerId != -1) event.findPointerIndex(downPointerId) else 0
                val px = if (pIdx >= 0) event.getX(pIdx) else event.x
                val py = if (pIdx >= 0) event.getY(pIdx) else event.y
                val dist = kotlin.math.hypot((px - downScreenX).toDouble(), (py - downScreenY).toDouble())
                if (dist > 16.0 || event.pointerCount > 1) {
                    longPressRunnable?.let {
                        longPressHandler.removeCallbacks(it)
                        longPressRunnable = null
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_DOWN -> {
                longPressRunnable?.let {
                    longPressHandler.removeCallbacks(it)
                    longPressRunnable = null
                }
                if (isLongPressConsumed) {
                    isLongPressConsumed = false
                    downPointerId = -1
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                longPressRunnable?.let {
                    longPressHandler.removeCallbacks(it)
                    longPressRunnable = null
                }
                downPointerId = -1
                if (isLongPressConsumed) {
                    isLongPressConsumed = false
                    cancelHoldToEraseTimer()
                    cancelShapeSnapTimer()
                    onPenContactChanged?.invoke(false)
                    onEraserReticleChanged?.invoke(0f, 0f, 0f, eraserMode, false)
                    touchState = CanvasTouchState.Idle
                    return true
                }
            }
        }

        // Check for stylus, mouse, or physical eraser tip
        var stylusPointerIndex = -1
        for (i in 0 until event.pointerCount) {
            val t = event.getToolType(i)
            if (t == MotionEvent.TOOL_TYPE_STYLUS || t == MotionEvent.TOOL_TYPE_ERASER || t == MotionEvent.TOOL_TYPE_MOUSE) {
                stylusPointerIndex = i
                break
            }
        }
        val isEraserTool = activeTool == ActiveTool.PRECISION_ERASER || activeTool == ActiveTool.WHOLE_STROKE_ERASER
        val isFingerNavInProgress = touchState is CanvasTouchState.FingerNavigation
        if (!strictStylusMode && stylusPointerIndex == -1 && event.pointerCount == 1 && !isFingerNavInProgress) {
            // When strict stylus mode is disabled, permit single finger drawing/erasing
            stylusPointerIndex = 0
        }
        val hasStylus = stylusPointerIndex != -1

        if (hasStylus) {
            // STYLUS DRAWING / ERASING PIPELINE (WITH HARDWARE PALM REJECTION)
            stopFling()
            renderer.isInteractiveGesture = false
            if (touchState is CanvasTouchState.FingerNavigation) {
                velocityTracker?.recycle()
                velocityTracker = null
                onScrollActiveChanged?.invoke(false)
                touchState = CanvasTouchState.Idle
                requestInteractiveRedraw()
            }

            val sx = event.getX(stylusPointerIndex)
            val sy = event.getY(stylusPointerIndex)
            val sPressure = event.getPressure(stylusPointerIndex)
            val effPressure = bezierConfig.solveY(sPressure.coerceIn(0.0f, 1.0f))

            val toolType = event.getToolType(stylusPointerIndex)
            val isBarrelButtonPressed = (event.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
            val isHardwareEraser = toolType == MotionEvent.TOOL_TYPE_ERASER

            val isErasing = isHardwareEraser || isBarrelButtonPressed ||
                    isHoldToEraseActive ||
                    activeTool == ActiveTool.PRECISION_ERASER ||
                    activeTool == ActiveTool.WHOLE_STROKE_ERASER

            val effectiveEraserMode = when {
                isHoldToEraseActive -> (touchState as? CanvasTouchState.Erasing)?.mode ?: (if (activeTool == ActiveTool.WHOLE_STROKE_ERASER) EraserMode.WHOLE_STROKE else eraserMode)
                activeTool == ActiveTool.WHOLE_STROKE_ERASER -> EraserMode.WHOLE_STROKE
                else -> eraserMode
            }

            if (isCalibrationActive) {
                val toolLabel = when {
                    isErasing && effectiveEraserMode == EraserMode.PRECISION -> "ERASER (PRECISION)"
                    isErasing -> "ERASER (STROKE)"
                    activeTool == ActiveTool.LASSO -> "STYLUS (LASSO)"
                    activeTool == ActiveTool.HIGHLIGHTER -> "STYLUS (HIGHLIGHTER)"
                    activeTool == ActiveTool.FOUNTAIN_PEN -> "STYLUS (FOUNTAIN PEN)"
                    else -> "STYLUS (GRAPHITE)"
                }
                onToolDetected?.invoke(toolLabel, sPressure, sx, sy)
            }

            screenToWorldInto(sx, sy, worldCoordScratch)
            val wx = worldCoordScratch[0]
            val wy = worldCoordScratch[1]

            // LASSO TOOL (STYLUS) — latch mode in touchState so mid-stroke tool/barrel flips cannot abandon active gestures
            val inLassoGesture = touchState is CanvasTouchState.LassoTracing || touchState is CanvasTouchState.SelectionDragging
            val shouldStartLasso = (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) &&
                !isErasing && activeTool == ActiveTool.LASSO &&
                (touchState is CanvasTouchState.Idle || touchState is CanvasTouchState.FingerNavigation)
            if (inLassoGesture || shouldStartLasso) {
                val bounds = selectionBounds
                val isInsideSelection = if (bounds != null && selectedStrokes.isNotEmpty()) {
                    val pad = 24f / renderer.zoomScale
                    wx >= bounds.left - pad && wx <= bounds.right + pad &&
                    wy >= bounds.top - pad && wy <= bounds.bottom + pad
                } else false

                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                        parent?.requestDisallowInterceptTouchEvent(true)
                        if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionIndex == stylusPointerIndex) {
                            if (isInsideSelection) {
                                touchState = CanvasTouchState.SelectionDragging(wx, wy)
                                dragStartWorldX = wx
                                dragStartWorldY = wy
                                totalDragDx = 0f
                                totalDragDy = 0f
                                isDragMoved = false
                                renderer.updateSelectionDragDelta(0f, 0f)
                                requestInteractiveRedraw()
                            } else {
                                if (selectedStrokes.isNotEmpty()) {
                                    clearSelection()
                                } else {
                                    activeLassoPoints.clear()
                                    activeLassoPoints.add(PointF(wx, wy))
                                    touchState = CanvasTouchState.LassoTracing(activeLassoPoints)
                                    onLassoPathChanged?.invoke(activeLassoPoints.toList())
                                }
                            }
                        }
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (isDraggingSelection) {
                            totalDragDx = wx - dragStartWorldX
                            totalDragDy = wy - dragStartWorldY
                            if (kotlin.math.hypot(totalDragDx.toDouble(), totalDragDy.toDouble()) > 2.0) {
                                isDragMoved = true
                            }
                            renderer.updateSelectionDragDelta(totalDragDx, totalDragDy)
                            requestInteractiveRedraw()
                            onSelectionDragDelta?.invoke(totalDragDx, totalDragDy)
                        } else {
                            val last = activeLassoPoints.lastOrNull()
                            if (last == null || kotlin.math.hypot((wx - last.x).toDouble(), (wy - last.y).toDouble()) > 12f) {
                                activeLassoPoints.add(PointF(wx, wy))
                                onLassoPathChanged?.invoke(activeLassoPoints.toList())
                            }
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionIndex == stylusPointerIndex) {
                            if (isDraggingSelection) {
                                touchState = CanvasTouchState.Idle
                                if (isDragMoved && kotlin.math.hypot(totalDragDx.toDouble(), totalDragDy.toDouble()) > 2.0) {
                                    translateSelectedStrokes(totalDragDx, totalDragDy)
                                } else {
                                    renderer.updateSelectionDragDelta(0f, 0f)
                                    requestRedraw()
                                }
                                totalDragDx = 0f
                                totalDragDy = 0f
                                onSelectionDragDelta?.invoke(0f, 0f)
                            } else if (activeLassoPoints.size >= 3) {
                                val found = spatialIndex.queryPolygon(activeLassoPoints)
                                activeLassoPoints.clear()
                                touchState = CanvasTouchState.Idle
                                onLassoPathChanged?.invoke(emptyList())
                                if (found.isNotEmpty()) {
                                    selectedStrokes.clear()
                                    selectedStrokes.addAll(found)
                                    selectionBounds = computeBounds(found)
                                    renderer.setSelectedStrokes(found)
                                    onSelectionChanged?.invoke(selectedStrokes.toList(), selectionBounds)
                                    requestRedraw()
                                } else {
                                    clearSelection()
                                }
                            } else {
                                activeLassoPoints.clear()
                                touchState = CanvasTouchState.Idle
                                onLassoPathChanged?.invoke(emptyList())
                            }
                        }
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        if (isDraggingSelection) {
                            touchState = CanvasTouchState.Idle
                            renderer.updateSelectionDragDelta(0f, 0f)
                            totalDragDx = 0f
                            totalDragDy = 0f
                            onSelectionDragDelta?.invoke(0f, 0f)
                            requestRedraw()
                        } else {
                            activeLassoPoints.clear()
                            touchState = CanvasTouchState.Idle
                            onLassoPathChanged?.invoke(emptyList())
                        }
                        return true
                    }
                }
                return true
            }

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    // Request unbuffered hardware dispatch once at gesture start (avoids per-move binder overhead)
                    try {
                        requestUnbufferedDispatch(event)
                    } catch (_: Exception) {}
                    parent?.requestDisallowInterceptTouchEvent(true)
                    if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionIndex == stylusPointerIndex) {
                        cancelHoldToEraseTimer()
                        lastHoverVisible = false
                        onHoverReticleChanged?.invoke(0f, 0f, 0f, activeTool, false, false)
                        if (isErasing) {
                            startEraserSession(sx, sy, wx, wy, effectiveEraserMode)
                        } else {
                            if (motionPredictionEnabled) {
                                motionEventPredictor.record(event)
                            }
                            hasPredictedTailInStroke = false
                            if (holdToEraseEnabled) {
                                scheduleHoldToEraseTimer(wx, wy, sx, sy)
                            }
                            val timeNanos = getEventTimeNanos(event)
                            extractStylusTiltAndOrientation(event, stylusPointerIndex)
                            startStylusStroke(wx, wy, sx, sy, effPressure, event.eventTime, timeNanos, extractedTilt, extractedOrientation)
                        }
                    }
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    when (val state = touchState) {
                        is CanvasTouchState.Erasing -> {
                            performEraserMove(sx, sy, wx, wy, state.mode)
                        }
                        is CanvasTouchState.Inking, is CanvasTouchState.HoldingQuickShape -> {
                            if (holdToEraseRunnable != null) {
                                val dist = kotlin.math.hypot((sx - holdToEraseAnchorSx).toDouble(), (sy - holdToEraseAnchorSy).toDouble())
                                if (dist > 14.0) {
                                    cancelHoldToEraseTimer()
                                }
                            }
                            if (motionPredictionEnabled) {
                                motionEventPredictor.record(event)
                            }
                            performPencilMove(event, stylusPointerIndex, effPressure, wx, wy)
                        }
                        else -> {}
                    }
                    return true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                    if (event.actionMasked == MotionEvent.ACTION_UP || event.actionIndex == stylusPointerIndex) {
                        cancelHoldToEraseTimer()
                        cancelShapeSnapTimer()
                        val state = touchState
                        if (state !is CanvasTouchState.Erasing && motionPredictionEnabled) {
                            motionEventPredictor.record(event)
                        }

                        when (state) {
                            is CanvasTouchState.Erasing -> {
                                finalizeEraserSession(state.mode)
                            }
                            is CanvasTouchState.HoldingQuickShape -> {
                                val lastPoint = activeStrokePoints.lastOrNull()
                                val commitPressure = lastPoint?.pressure ?: effPressure
                                val time = lastPoint?.timeMillis ?: event.eventTime
                                val snappedPoints = state.shape.toStrokePoints(commitPressure, time, sourcePoints = activeStrokePoints)
                                activeStrokePoints.clear()
                                activeStrokePoints.addAll(snappedPoints)
                                finalizeCurrentStroke()
                            }
                            is CanvasTouchState.Inking -> {
                                val lastPoint = activeStrokePoints.lastOrNull()
                                val commitPressure = lastPoint?.pressure ?: effPressure
                                val curTimeNanos = getEventTimeNanos(event)
                                extractStylusTiltAndOrientation(event, stylusPointerIndex)
                                val curTilt = extractedTilt
                                val curOrient = extractedOrientation
                                val endSpeed = lastPoint?.speed ?: 0f
                                val stride = app.goodboy13.bignotes.core.geometry.LiveSegmentGenerator.FLOATS_PER_SEGMENT
                                if (strokeStabilizationEnabled) {
                                    val catchUps = strokeStabilizer.finish(wx, wy, commitPressure, curTimeNanos, curTilt, curOrient, endSpeed)
                                    val gen = liveSegmentGenerator
                                    val poolBuf = rawSegmentPool[rawSegmentPoolIdx]
                                    rawSegmentPoolIdx = (rawSegmentPoolIdx + 1) % rawSegmentPool.size
                                    var catchUpSegs = 0
                                    for (idx in catchUps.indices) {
                                        val p = catchUps[idx]
                                        activeStrokePoints.add(p)
                                        if (gen != null) {
                                            val isFinal = idx == catchUps.lastIndex
                                            catchUpSegs += gen.addPointRaw(p, poolBuf, catchUpSegs * stride, isFinal = isFinal)
                                        }
                                    }
                                    if (catchUpSegs > 0 || hasPredictedTailInStroke) {
                                        hasPredictedTailInStroke = false
                                        val segsCopy = if (catchUpSegs > 0) poolBuf.copyOf(catchUpSegs * stride) else null
                                        frontBufferedRenderer?.renderFrontBufferedLayer(
                                            FrontBufferPacket(
                                                rawSegments = segsCopy,
                                                rawSegmentCount = catchUpSegs,
                                                clearBeforeDraw = false,
                                                tone = renderer.currentTone,
                                                colorRgb = renderer.currentColorRgb,
                                                baseWidth = renderer.currentBaseWidth,
                                                isInk = renderer.isCurrentInk,
                                                isHighlighter = renderer.isCurrentHighlighter
                                            )
                                        )
                                    }
                                } else {
                                    if (lastPoint == null) {
                                        activeStrokePoints.add(StrokePoint(wx, wy, commitPressure, event.eventTime, curTimeNanos, curTilt, curOrient, 0f))
                                        if (hasPredictedTailInStroke) {
                                            hasPredictedTailInStroke = false
                                            frontBufferedRenderer?.renderFrontBufferedLayer(
                                                FrontBufferPacket(clearBeforeDraw = false)
                                            )
                                        }
                                    } else {
                                        val dist = kotlin.math.hypot((wx - lastPoint.x).toDouble(), (wy - lastPoint.y).toDouble()).toFloat()
                                        if (dist >= 0.5f) {
                                            val curPt = StrokePoint(wx, wy, commitPressure, event.eventTime, curTimeNanos, curTilt, curOrient, endSpeed)
                                            activeStrokePoints.add(curPt)
                                            val gen = liveSegmentGenerator
                                            if (gen != null) {
                                                val poolBuf = rawSegmentPool[rawSegmentPoolIdx]
                                                rawSegmentPoolIdx = (rawSegmentPoolIdx + 1) % rawSegmentPool.size
                                                val finalSegCount = gen.addPointRaw(curPt, poolBuf, 0, isFinal = true)
                                                if (finalSegCount > 0 || hasPredictedTailInStroke) {
                                                    hasPredictedTailInStroke = false
                                                    val segsCopy = if (finalSegCount > 0) poolBuf.copyOf(finalSegCount * stride) else null
                                                    frontBufferedRenderer?.renderFrontBufferedLayer(
                                                        FrontBufferPacket(
                                                            rawSegments = segsCopy,
                                                            rawSegmentCount = finalSegCount,
                                                            clearBeforeDraw = false,
                                                            tone = renderer.currentTone,
                                                            colorRgb = renderer.currentColorRgb,
                                                            baseWidth = renderer.currentBaseWidth,
                                                            isInk = renderer.isCurrentInk,
                                                            isHighlighter = renderer.isCurrentHighlighter
                                                        )
                                                    )
                                                }
                                            }
                                        } else if (hasPredictedTailInStroke) {
                                            hasPredictedTailInStroke = false
                                            frontBufferedRenderer?.renderFrontBufferedLayer(
                                                FrontBufferPacket(clearBeforeDraw = false)
                                            )
                                        }
                                    }
                                }
                                finalizeCurrentStroke()
                            }
                            else -> {
                                onPenContactChanged?.invoke(false)
                            }
                        }
                    }
                    return true
                }

                MotionEvent.ACTION_CANCEL -> {
                    val state = touchState
                    if (state !is CanvasTouchState.Erasing && motionPredictionEnabled) {
                        motionEventPredictor.record(event)
                    }
                    hasPredictedTailInStroke = false
                    cancelHoldToEraseTimer()
                    cancelShapeSnapTimer()
                    strokeStabilizer.reset()
                    if (state is CanvasTouchState.Erasing) {
                        finalizeEraserSession(state.mode)
                    } else {
                        lastPointTimeNanos = 0L
                        lastRecordedTimeNanos = 0L
                        activeStrokePoints.clear()
                        liveSegmentGenerator = null
                        touchState = CanvasTouchState.Idle
                        onPenContactChanged?.invoke(false)
                        frontBufferedRenderer?.renderFrontBufferedLayer(
                            FrontBufferPacket(clearBeforeDraw = true)
                        )
                        frontBufferedRenderer?.commit()
                    }
                    return true
                }

            }
            return true
        } else {
            // FINGER NAVIGATION (PAN & ZOOM & MULTI-TOUCH UNDO/REDO)
            if (isCalibrationActive) {
                onToolDetected?.invoke("FINGER (NAVIGATION)", 0f, event.x, event.y)
            }

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    stopFling()
                    renderer.isInteractiveGesture = true
                    velocityTracker?.recycle()
                    velocityTracker = VelocityTracker.obtain()
                    velocityTracker?.addMovement(event)
                    lastTouchX = event.x
                    lastTouchY = event.y
                    lastMidX = event.x
                    lastMidY = event.y
                    touchState = CanvasTouchState.FingerNavigation(1)
                    gestureStartTime = System.currentTimeMillis()
                    maxPointersInGesture = 1
                    gestureMaxFingers = 1
                    fingerDownPositions.clear()
                    fingerDownPositions[event.getPointerId(0)] = PointF(event.x, event.y)
                    isMultiFingerTapDisqualified = false
                    totalMovementDistance = 0f
                    hasScaledInGesture = false
                    hasMovedPointers = false
                    initialPinchDist = 0f
                    initialPinchZoom = renderer.zoomScale

                    // Immediately clear front buffer to eliminate stale stroke flicker during navigation
                    frontBufferedRenderer?.renderFrontBufferedLayer(
                        FrontBufferPacket(emptyList(), clearBeforeDraw = true)
                    )
                }

                MotionEvent.ACTION_POINTER_DOWN -> {
                    val prevState = touchState
                    if (prevState is CanvasTouchState.Erasing) {
                        cancelHoldToEraseTimer()
                        cancelShapeSnapTimer()
                        strokeStabilizer.reset()
                        finalizeEraserSession(prevState.mode)
                    } else if (prevState is CanvasTouchState.Inking || activeStrokePoints.isNotEmpty()) {
                        hasPredictedTailInStroke = false
                        cancelHoldToEraseTimer()
                        cancelShapeSnapTimer()
                        strokeStabilizer.reset()
                        finalizeCurrentStroke()
                        frontBufferedRenderer?.renderFrontBufferedLayer(
                            FrontBufferPacket(clearBeforeDraw = true)
                        )
                        frontBufferedRenderer?.commit()
                    } else if (prevState is CanvasTouchState.SelectionDragging) {
                        touchState = CanvasTouchState.Idle
                        renderer.updateSelectionDragDelta(0f, 0f)
                        totalDragDx = 0f
                        totalDragDy = 0f
                        onSelectionDragDelta?.invoke(0f, 0f)
                        requestRedraw()
                    }
                    touchState = CanvasTouchState.FingerNavigation(event.pointerCount)
                    parent?.requestDisallowInterceptTouchEvent(true)
                    stopFling()
                    renderer.isInteractiveGesture = true
                    velocityTracker?.addMovement(event)
                    val actionIdx = event.actionIndex
                    val pid = event.getPointerId(actionIdx)
                    fingerDownPositions[pid] = PointF(event.getX(actionIdx), event.getY(actionIdx))
                    gestureMaxFingers = maxOf(gestureMaxFingers, event.pointerCount)
                    maxPointersInGesture = maxOf(maxPointersInGesture, event.pointerCount)
                    if (event.pointerCount >= 2) {
                        val p0x = event.getX(0)
                        val p0y = event.getY(0)
                        val p1x = event.getX(1)
                        val p1y = event.getY(1)
                        lastMidX = (p0x + p1x) * 0.5f
                        lastMidY = (p0y + p1y) * 0.5f
                        lastTouchX = lastMidX
                        lastTouchY = lastMidY
                        lastPinchDist = kotlin.math.hypot((p1x - p0x).toDouble(), (p1y - p0y).toDouble()).toFloat()
                        initialPinchDist = lastPinchDist
                        initialPinchZoom = renderer.zoomScale
                        initialPinchAngle = Math.toDegrees(kotlin.math.atan2((p1y - p0y).toDouble(), (p1x - p0x).toDouble())).toFloat()
                        initialPinchRotation = renderer.rotationDegrees
                    }
                }

                MotionEvent.ACTION_MOVE -> {
                    if (isDraggingSelection) {
                        if (event.pointerCount == 1) {
                            val (curWx, curWy) = screenToWorld(event.x, event.y)
                            totalDragDx = curWx - dragStartWorldX
                            totalDragDy = curWy - dragStartWorldY
                            if (kotlin.math.hypot(totalDragDx.toDouble(), totalDragDy.toDouble()) > 2f) {
                                isDragMoved = true
                            }
                            renderer.updateSelectionDragDelta(totalDragDx, totalDragDy)
                            requestInteractiveRedraw()
                            onSelectionDragDelta?.invoke(totalDragDx, totalDragDy)
                        }
                        return true
                    }
                    velocityTracker?.addMovement(event)
                    if (!isMultiFingerTapDisqualified) {
                        for (i in 0 until event.pointerCount) {
                            val pId = event.getPointerId(i)
                            val startPos = fingerDownPositions[pId]
                            if (startPos != null) {
                                val d = kotlin.math.hypot((event.getX(i) - startPos.x).toDouble(), (event.getY(i) - startPos.y).toDouble()).toFloat()
                                if (d > 28f) {
                                    isMultiFingerTapDisqualified = true
                                    break
                                }
                            }
                        }
                    }
                    if (isFingerDragging) {
                        renderer.isInteractiveGesture = true
                        if (event.pointerCount == 1) {
                            val curX = event.x
                            val curY = event.y
                            val dx = curX - lastTouchX
                            val dy = curY - lastTouchY
                            val moveDist = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                            totalMovementDistance += moveDist
                            if (totalMovementDistance > 12f) {
                                hasMovedPointers = true
                            }
                            panBy(dx, dy)
                            lastTouchX = curX
                            lastTouchY = curY
                            viewportChangedPending = true
                            requestInteractiveRedraw()
                        } else if (event.pointerCount >= 2) {
                            val p0x = event.getX(0)
                            val p0y = event.getY(0)
                            val p1x = event.getX(1)
                            val p1y = event.getY(1)
                            val curDist = kotlin.math.hypot((p1x - p0x).toDouble(), (p1y - p0y).toDouble()).toFloat()
                            val curAngle = Math.toDegrees(kotlin.math.atan2((p1y - p0y).toDouble(), (p1x - p0x).toDouble())).toFloat()
                            val curMidX = (p0x + p1x) * 0.5f
                            val curMidY = (p0y + p1y) * 0.5f
                            val dx = curMidX - lastMidX
                            val dy = curMidY - lastMidY
                            val moveDist = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                            totalMovementDistance += moveDist
                            val distChange = kotlin.math.abs(curDist - initialPinchDist)

                            var deltaAngle = curAngle - initialPinchAngle
                            while (deltaAngle > 180f) deltaAngle -= 360f
                            while (deltaAngle < -180f) deltaAngle += 360f

                            if (distChange > 12f || kotlin.math.abs(deltaAngle) > 3f || totalMovementDistance > 12f) {
                                hasMovedPointers = true
                                hasScaledInGesture = true
                            }

                            val scale = if (initialPinchDist > 5f) curDist / initialPinchDist else 1.0f
                            val targetZoom = initialPinchZoom * scale

                            val targetRotation = if (isRotationLocked) {
                                renderer.rotationDegrees
                            } else {
                                val effectiveDeltaAngle = if (renderer.isFlippedHorizontal) -deltaAngle else deltaAngle
                                var rawRot = initialPinchRotation + effectiveDeltaAngle
                                while (rawRot > 180f) rawRot -= 360f
                                while (rawRot < -180f) rawRot += 360f
                                if (kotlin.math.abs(rawRot) < 2.5f) 0f else rawRot
                            }

                            panZoomAndRotate(lastMidX, lastMidY, curMidX, curMidY, targetZoom, targetRotation)

                            lastMidX = curMidX
                            lastMidY = curMidY
                            lastTouchX = curMidX
                            lastTouchY = curMidY
                            viewportChangedPending = true
                            requestInteractiveRedraw()
                        }
                    }
                }

                MotionEvent.ACTION_POINTER_UP -> {
                    touchState = CanvasTouchState.FingerNavigation(maxOf(1, event.pointerCount - 1))
                    val liftedIndex = event.actionIndex
                    var r0 = -1
                    var r1 = -1
                    for (i in 0 until event.pointerCount) {
                        if (i != liftedIndex) {
                            if (r0 == -1) r0 = i
                            else if (r1 == -1) { r1 = i; break }
                        }
                    }
                    if (r0 != -1 && r1 != -1) {
                        val p0x = event.getX(r0)
                        val p0y = event.getY(r0)
                        val p1x = event.getX(r1)
                        val p1y = event.getY(r1)
                        lastMidX = (p0x + p1x) * 0.5f
                        lastMidY = (p0y + p1y) * 0.5f
                        lastTouchX = lastMidX
                        lastTouchY = lastMidY
                        lastPinchDist = kotlin.math.hypot((p1x - p0x).toDouble(), (p1y - p0y).toDouble()).toFloat()
                        initialPinchDist = lastPinchDist
                        initialPinchZoom = renderer.zoomScale
                        initialPinchAngle = Math.toDegrees(kotlin.math.atan2((p1y - p0y).toDouble(), (p1x - p0x).toDouble())).toFloat()
                        initialPinchRotation = renderer.rotationDegrees
                    } else if (r0 != -1) {
                        lastTouchX = event.getX(r0)
                        lastTouchY = event.getY(r0)
                        lastMidX = lastTouchX
                        lastMidY = lastTouchY
                        initialPinchDist = 0f
                        initialPinchZoom = renderer.zoomScale
                        initialPinchAngle = 0f
                        initialPinchRotation = renderer.rotationDegrees
                    }
                }

                MotionEvent.ACTION_UP -> {
                    if (touchState is CanvasTouchState.SelectionDragging) {
                        touchState = CanvasTouchState.Idle
                        if (isDragMoved && kotlin.math.hypot(totalDragDx.toDouble(), totalDragDy.toDouble()) > 2f) {
                            translateSelectedStrokes(totalDragDx, totalDragDy)
                        } else {
                            renderer.updateSelectionDragDelta(0f, 0f)
                            requestRedraw()
                        }
                        totalDragDx = 0f
                        totalDragDy = 0f
                        onSelectionDragDelta?.invoke(0f, 0f)
                        return true
                    }
                    velocityTracker?.addMovement(event)
                    velocityTracker?.computeCurrentVelocity(1000)
                    val vx = velocityTracker?.xVelocity ?: 0f
                    val vy = velocityTracker?.yVelocity ?: 0f
                    velocityTracker?.recycle()
                    velocityTracker = null

                    touchState = CanvasTouchState.Idle
                    val duration = System.currentTimeMillis() - gestureStartTime

                    // Multi-touch tap: strictly requires stationary two/three finger tap with NO excessive dragging
                    val isMultiTap = multiFingerGesturesEnabled && !isMultiFingerTapDisqualified && duration in 45L..450L
                    val finalFingers = maxOf(gestureMaxFingers, maxPointersInGesture)
                    val isSingleTap = finalFingers == 1 && totalMovementDistance < 14f && duration < 350L
                    if (isMultiTap && finalFingers == 2) {
                        renderer.isInteractiveGesture = false
                        onScrollActiveChanged?.invoke(false)
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        undo()
                    } else if (isMultiTap && finalFingers == 3) {
                        renderer.isInteractiveGesture = false
                        onScrollActiveChanged?.invoke(false)
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        redo()
                    } else if (isSingleTap) {
                        renderer.isInteractiveGesture = false
                        onScrollActiveChanged?.invoke(false)
                        val (wx, wy) = screenToWorld(event.x, event.y)
                        val hitImage = renderer.images.asReversed().find { it.containsPoint(wx, wy) }
                        onImageTapped?.invoke(hitImage)
                    } else {
                        val speed = kotlin.math.hypot(vx.toDouble(), vy.toDouble()).toFloat()
                        if (speed > 150f) {
                            startFling(vx, vy)
                        } else {
                            renderer.isInteractiveGesture = false
                            syncCurrentPageStateFromRenderer()
                            requestRedraw()
                            onViewportChanged?.invoke(renderer.zoomScale, renderer.panX, renderer.panY, renderer.rotationDegrees)
                            onScrollActiveChanged?.invoke(false)
                        }
                    }
                }

                MotionEvent.ACTION_CANCEL -> {
                    if (touchState is CanvasTouchState.SelectionDragging) {
                        touchState = CanvasTouchState.Idle
                        renderer.updateSelectionDragDelta(0f, 0f)
                        totalDragDx = 0f
                        totalDragDy = 0f
                        onSelectionDragDelta?.invoke(0f, 0f)
                        requestRedraw()
                        return true
                    }
                    stopFling()
                    velocityTracker?.recycle()
                    velocityTracker = null
                    touchState = CanvasTouchState.Idle
                    syncCurrentPageStateFromRenderer()
                    requestRedraw()
                    onViewportChanged?.invoke(renderer.zoomScale, renderer.panX, renderer.panY, renderer.rotationDegrees)
                    onScrollActiveChanged?.invoke(false)
                }
            }
            return true
        }
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (!isEnabled) {
            return false
        }
        val toolType = if (event.pointerCount > 0) event.getToolType(0) else MotionEvent.TOOL_TYPE_UNKNOWN
        val isStylusOrMouse = toolType == MotionEvent.TOOL_TYPE_STYLUS ||
                toolType == MotionEvent.TOOL_TYPE_ERASER ||
                toolType == MotionEvent.TOOL_TYPE_MOUSE ||
                event.isFromSource(InputDevice.SOURCE_STYLUS)

        if (isStylusOrMouse) {
            val isHwEraser = toolType == MotionEvent.TOOL_TYPE_ERASER
            val currentTool = if (isHwEraser) {
                if (eraserMode == EraserMode.WHOLE_STROKE) ActiveTool.WHOLE_STROKE_ERASER else ActiveTool.PRECISION_ERASER
            } else {
                activeTool
            }
            val isEraser = currentTool == ActiveTool.PRECISION_ERASER || currentTool == ActiveTool.WHOLE_STROKE_ERASER
            val isPrecision = currentTool == ActiveTool.PRECISION_ERASER
            val effMode = if (currentTool == ActiveTool.WHOLE_STROKE_ERASER) EraserMode.WHOLE_STROKE else eraserMode

            when (event.actionMasked) {
                MotionEvent.ACTION_HOVER_MOVE, MotionEvent.ACTION_HOVER_ENTER -> {
                    val hx = event.x
                    val hy = event.y
                    if (event.actionMasked == MotionEvent.ACTION_HOVER_MOVE &&
                        lastHoverVisible &&
                        lastHoverTool == currentTool &&
                        kotlin.math.abs(hx - lastHoverX) < 0.25f &&
                        kotlin.math.abs(hy - lastHoverY) < 0.25f
                    ) {
                        return true
                    }
                    lastHoverX = hx
                    lastHoverY = hy
                    lastHoverTool = currentTool
                    lastHoverVisible = true
                    if (isEraser && isPrecision) {
                        onEraserReticleChanged?.invoke(hx, hy, eraserRadius, effMode, true)
                    } else {
                        onEraserReticleChanged?.invoke(0f, 0f, 0f, effMode, false)
                    }
                    onHoverReticleChanged?.invoke(hx, hy, eraserRadius, currentTool, isPrecision, true)
                    return true
                }
                MotionEvent.ACTION_HOVER_EXIT -> {
                    lastHoverVisible = false
                    lastHoverX = Float.NaN
                    lastHoverY = Float.NaN
                    if (isEraser) {
                        onEraserReticleChanged?.invoke(0f, 0f, 0f, effMode, false)
                    }
                    onHoverReticleChanged?.invoke(0f, 0f, 0f, currentTool, isPrecision, false)
                    return true
                }
            }
        }
        return super.onGenericMotionEvent(event)
    }

    private fun startStylusStroke(
        wx: Float,
        wy: Float,
        sx: Float,
        sy: Float,
        pressure: Float,
        time: Long,
        timeNanos: Long,
        tilt: Float = 0f,
        orientation: Float = 0f
    ) {
        onPenContactChanged?.invoke(true)
        val targetPageId = onStrokeStarted?.invoke()
        if (!targetPageId.isNullOrEmpty() && targetPageId != currentPageId) {
            currentPageId = targetPageId
        }
        activeStrokePoints.clear()
        lastPointX = wx
        lastPointY = wy
        lastScreenX = sx
        lastScreenY = sy
        lastPointTimeNanos = timeNanos
        lastRecordedTimeNanos = timeNanos
        smoothedStylusSpeed = 0f

        val pt = if (strokeStabilizationEnabled) {
            strokeStabilizer.start(wx, wy, pressure, timeNanos, tilt, orientation, speed = 0f)
        } else {
            StrokePoint(wx, wy, pressure, time, timeNanos, tilt, orientation, speed = 0f)
        }
        activeStrokePoints.add(pt)

        shapeSnapRunnable?.let { shapeSnapHandler.removeCallbacks(it) }
        shapeSnapRunnable = null
        touchState = CanvasTouchState.Inking(activeStrokePoints)
        shapeHoldAnchorSx = sx
        shapeHoldAnchorSy = sy
        if (shapeSnappingEnabled) {
            scheduleShapeSnapTimer()
        }

        val isHighlighter = activeTool == ActiveTool.HIGHLIGHTER
        val isInk = if (isHighlighter) false else (activeTool == ActiveTool.FOUNTAIN_PEN || renderer.currentTone.isInk)
        renderer.isCurrentInk = isInk
        renderer.isCurrentHighlighter = isHighlighter
        val gen = app.goodboy13.bignotes.core.geometry.LiveSegmentGenerator()
        liveSegmentGenerator = gen
        val poolBuf = rawSegmentPool[rawSegmentPoolIdx]
        rawSegmentPoolIdx = (rawSegmentPoolIdx + 1) % rawSegmentPool.size
        val stride = app.goodboy13.bignotes.core.geometry.LiveSegmentGenerator.FLOATS_PER_SEGMENT
        val segCount = gen.startRaw(pt, poolBuf, 0)
        val segsCopy = if (segCount > 0) poolBuf.copyOf(segCount * stride) else null
        frontBufferedRenderer?.renderFrontBufferedLayer(
            FrontBufferPacket(
                rawSegments = segsCopy,
                rawSegmentCount = segCount,
                clearBeforeDraw = true,
                tone = renderer.currentTone,
                colorRgb = renderer.currentColorRgb,
                baseWidth = renderer.currentBaseWidth,
                isInk = isInk,
                isHighlighter = isHighlighter
            )
        )
    }

    private fun performPencilMove(
        event: MotionEvent,
        stylusPointerIndex: Int,
        effPressure: Float,
        wx: Float,
        wy: Float
    ) {
        val curSx = event.getX(stylusPointerIndex)
        val curSy = event.getY(stylusPointerIndex)

        if (activeStrokePoints.isEmpty()) {
            val timeNanos = getEventTimeNanos(event)
            extractStylusTiltAndOrientation(event, stylusPointerIndex)
            startStylusStroke(wx, wy, curSx, curSy, effPressure, event.eventTime, timeNanos, extractedTilt, extractedOrientation)
            return
        }

        val holdingShapeState = touchState as? CanvasTouchState.HoldingQuickShape
        val holdingShape = holdingShapeState?.shape
        if (holdingShape != null) {
            val (curWx, curWy) = screenToWorld(curSx, curSy)
            val lastPoint = activeStrokePoints.lastOrNull()
            val p = lastPoint?.pressure ?: effPressure
            val t = event.eventTime
            val adjusted = holdingShape.adjustWithDrag(StrokePoint(curWx, curWy, p, t))
            touchState = CanvasTouchState.HoldingQuickShape(adjusted, holdingShapeState.points)
            val densePoints = adjusted.toStrokePoints(p, t, sourcePoints = holdingShapeState.points)
            frontBufferedRenderer?.renderFrontBufferedLayer(
                FrontBufferPacket(dabs = densePoints, clearBeforeDraw = true)
            )
            return
        }

        val moveDistFromAnchor = kotlin.math.hypot(
            (curSx - shapeHoldAnchorSx).toDouble(),
            (curSy - shapeHoldAnchorSy).toDouble()
        ).toFloat()

        if (moveDistFromAnchor > 14f) {
            shapeHoldAnchorSx = curSx
            shapeHoldAnchorSy = curSy
            if (shapeSnappingEnabled) {
                scheduleShapeSnapTimer()
            }
        }

        val isHighlighter = activeTool == ActiveTool.HIGHLIGHTER
        val isInk = if (isHighlighter) false else (activeTool == ActiveTool.FOUNTAIN_PEN || renderer.currentTone.isInk)
        renderer.isCurrentInk = isInk
        renderer.isCurrentHighlighter = isHighlighter
        val gen = liveSegmentGenerator ?: run {
            val g = app.goodboy13.bignotes.core.geometry.LiveSegmentGenerator()
            liveSegmentGenerator = g
            val first = activeStrokePoints.first()
            val scratch = FloatArray(app.goodboy13.bignotes.core.geometry.LiveSegmentGenerator.FLOATS_PER_SEGMENT)
            g.startRaw(first, scratch, 0)
            g
        }

        val stride = app.goodboy13.bignotes.core.geometry.LiveSegmentGenerator.FLOATS_PER_SEGMENT
        val poolBuf = rawSegmentPool[rawSegmentPoolIdx]
        rawSegmentPoolIdx = (rawSegmentPoolIdx + 1) % rawSegmentPool.size
        var totalRawSegments = 0

        for (h in 0 until event.historySize) {
            val hsx = event.getHistoricalX(stylusPointerIndex, h)
            val hsy = event.getHistoricalY(stylusPointerIndex, h)
            val hTime = event.getHistoricalEventTime(h)
            val hTimeNanos = getEventTimeNanos(event, h)
            screenToWorldInto(hsx, hsy, worldCoordScratch)
            val hwx = worldCoordScratch[0]
            val hwy = worldCoordScratch[1]
            val hRawPressure = event.getHistoricalPressure(stylusPointerIndex, h).coerceIn(0.0f, 1.0f)
            val hBakedPressure = bezierConfig.solveY(hRawPressure)
            extractStylusTiltAndOrientation(event, stylusPointerIndex, h)
            val hTilt = extractedTilt
            val hOrient = extractedOrientation

            val dtNanos = if (lastPointTimeNanos > 0L && hTimeNanos > lastPointTimeNanos) {
                hTimeNanos - lastPointTimeNanos
            } else {
                2_777_778L
            }
            val dtMs = (dtNanos.toFloat() / 1_000_000f).coerceIn(0.2f, 50f)
            val screenDist = kotlin.math.hypot((hsx - lastScreenX).toDouble(), (hsy - lastScreenY).toDouble()).toFloat()
            val speed = screenDist / dtMs
            smoothedStylusSpeed = smoothedStylusSpeed * 0.40f + speed * 0.60f
            lastScreenX = hsx
            lastScreenY = hsy
            lastPointX = hwx
            lastPointY = hwy
            lastPointTimeNanos = hTimeNanos

            val speedFactor = (smoothedStylusSpeed / (smoothedStylusSpeed + 1.5f)).coerceIn(0.0f, 1.0f)
            val reduction = velocityBezierConfig.solveY(speedFactor)
            val thinning = if (isInk) {
                (1.0f - 0.88f * reduction).coerceIn(0.06f, 1.0f)
            } else {
                1.0f
            }
            val finalBakedPressure = (hBakedPressure * (thinning * thinning)).coerceIn(0.01f, 1.0f)

            val ptToAdd = if (strokeStabilizationEnabled) {
                strokeStabilizer.update(hwx, hwy, finalBakedPressure, hTimeNanos, hTilt, hOrient, speedFactor)
            } else {
                StrokePoint(hwx, hwy, finalBakedPressure, hTime, hTimeNanos, hTilt, hOrient, speedFactor)
            }

            activeStrokePoints.add(ptToAdd)
            totalRawSegments += gen.addPointRaw(ptToAdd, poolBuf, totalRawSegments * stride)
        }

        // Current event point
        val curTimeNanos = getEventTimeNanos(event)
        extractStylusTiltAndOrientation(event, stylusPointerIndex)
        val curTilt = extractedTilt
        val curOrient = extractedOrientation
        val dtNanos = if (lastPointTimeNanos > 0L && curTimeNanos > lastPointTimeNanos) {
            curTimeNanos - lastPointTimeNanos
        } else {
            2_777_778L
        }
        val dtMs = (dtNanos.toFloat() / 1_000_000f).coerceIn(0.2f, 50f)
        val screenDist = kotlin.math.hypot((curSx - lastScreenX).toDouble(), (curSy - lastScreenY).toDouble()).toFloat()
        val speed = screenDist / dtMs
        smoothedStylusSpeed = smoothedStylusSpeed * 0.40f + speed * 0.60f
        lastScreenX = curSx
        lastScreenY = curSy
        lastPointX = wx
        lastPointY = wy
        lastPointTimeNanos = curTimeNanos

        val speedFactor = (smoothedStylusSpeed / (smoothedStylusSpeed + 1.5f)).coerceIn(0.0f, 1.0f)
        val reduction = velocityBezierConfig.solveY(speedFactor)
        val thinning = if (isHighlighter) {
            1.0f
        } else if (isInk) {
            (1.0f - 0.88f * reduction).coerceIn(0.06f, 1.0f)
        } else {
            1.0f
        }
        val finalEffPressure = (effPressure * (thinning * thinning)).coerceIn(0.01f, 1.0f)

        val ptToAdd = if (strokeStabilizationEnabled) {
            strokeStabilizer.update(wx, wy, finalEffPressure, curTimeNanos, curTilt, curOrient, speedFactor)
        } else {
            StrokePoint(wx, wy, finalEffPressure, event.eventTime, curTimeNanos, curTilt, curOrient, speedFactor)
        }

        activeStrokePoints.add(ptToAdd)
        totalRawSegments += gen.addPointRaw(ptToAdd, poolBuf, totalRawSegments * stride)

        var predBuf: FloatArray? = null
        var predSegCount = 0
        if (motionPredictionEnabled) {
            val predEvent = motionEventPredictor.predict()
            if (predEvent != null) {
                try {
                    val targetPtrId = event.getPointerId(stylusPointerIndex)
                    var predIdx = predEvent.findPointerIndex(targetPtrId)
                    if (predIdx < 0 && predEvent.pointerCount > 0) {
                        predIdx = 0
                    }
                    if (predIdx >= 0) {
                        val predPoints = predPointsScratch
                        predPoints.clear()
                        val histCount = predEvent.historySize
                        for (h in 0 until histCount) {
                            screenToWorldInto(predEvent.getHistoricalX(predIdx, h), predEvent.getHistoricalY(predIdx, h), worldCoordScratch)
                            val pwx = worldCoordScratch[0]
                            val pwy = worldCoordScratch[1]
                            val predHistMs = predEvent.getHistoricalEventTime(h)
                            val predHistNanos = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                predEvent.getHistoricalEventTimeNanos(h)
                            } else {
                                predHistMs * 1_000_000L
                            }
                            predPoints.add(
                                StrokePoint(
                                    x = pwx,
                                    y = pwy,
                                    pressure = finalEffPressure,
                                    timeMillis = predHistMs,
                                    timeNanos = predHistNanos,
                                    tilt = curTilt,
                                    orientation = curOrient,
                                    speed = speedFactor
                                )
                            )
                        }
                        screenToWorldInto(predEvent.getX(predIdx), predEvent.getY(predIdx), worldCoordScratch)
                        val pwx = worldCoordScratch[0]
                        val pwy = worldCoordScratch[1]
                        predPoints.add(
                            StrokePoint(
                                x = pwx,
                                y = pwy,
                                pressure = finalEffPressure,
                                timeMillis = predEvent.eventTime,
                                timeNanos = curTimeNanos + 8_000_000L,
                                tilt = curTilt,
                                orientation = curOrient,
                                speed = speedFactor
                            )
                        )
                        val buf = predSegmentPool[predSegmentPoolIdx]
                        predSegmentPoolIdx = (predSegmentPoolIdx + 1) % predSegmentPool.size
                        predSegCount = gen.emitEphemeralTail(predPoints, buf, 0)
                        if (predSegCount > 0) {
                            predBuf = buf
                        }
                    }
                } finally {
                    predEvent.recycle()
                }
            }
        }

        if (totalRawSegments > 0 || predSegCount > 0 || hasPredictedTailInStroke) {
            hasPredictedTailInStroke = predSegCount > 0
            val rawCopy = if (totalRawSegments > 0) poolBuf.copyOf(totalRawSegments * stride) else null
            val predCopy = if (predSegCount > 0 && predBuf != null) predBuf.copyOf(predSegCount * stride) else null
            frontBufferedRenderer?.renderFrontBufferedLayer(
                FrontBufferPacket(
                    rawSegments = rawCopy,
                    rawSegmentCount = totalRawSegments,
                    predictedSegments = predCopy,
                    predictedSegmentCount = predSegCount,
                    clearBeforeDraw = false,
                    tone = renderer.currentTone,
                    colorRgb = renderer.currentColorRgb,
                    baseWidth = renderer.currentBaseWidth,
                    isInk = isInk,
                    isHighlighter = isHighlighter
                )
            )
        }
    }

    private fun finalizeCurrentStroke() {
        lastPointTimeNanos = 0L
        lastRecordedTimeNanos = 0L
        strokeStabilizer.reset()
        onPenContactChanged?.invoke(false)
        if (activeStrokePoints.isNotEmpty()) {
            val isHighlighter = activeTool == ActiveTool.HIGHLIGHTER
            val isInk = if (isHighlighter) false else (activeTool == ActiveTool.FOUNTAIN_PEN || renderer.currentTone.isInk)
            val finalized = Stroke(
                id = UUID.randomUUID().toString(),
                points = activeStrokePoints.toList(),
                tone = renderer.currentTone,
                baseWidth = renderer.currentBaseWidth,
                colorRgb = renderer.currentColorRgb,
                paletteIndex = renderer.currentPaletteIndex,
                isInk = isInk,
                isHighlighter = isHighlighter
            )
            renderer.addCommittedStroke(finalized)
            spatialIndex.insert(finalized)
            undoRedoManager.pushAction(CanvasAction.AddStroke(finalized))

            onCanvasMutation?.invoke(CanvasMutation.Added(finalized))
            onStrokesChanged?.invoke(renderer.getCommittedStrokes())

            activeStrokePoints.clear()
            liveSegmentGenerator = null
            touchState = CanvasTouchState.Idle

            frontBufferedRenderer?.commit()
        } else {
            touchState = CanvasTouchState.Idle
        }
    }

    private fun startEraserSession(sx: Float, sy: Float, wx: Float, wy: Float, mode: EraserMode, isHoldToErase: Boolean = false) {
        onPenContactChanged?.invoke(true)
        val session = EraserSession(mode)
        touchState = CanvasTouchState.Erasing(session, mode, isHoldToErase)
        onEraserReticleChanged?.invoke(sx, sy, eraserRadius, mode, true)
        executeEraserAt(wx, wy, session)
    }

    private fun performEraserMove(sx: Float, sy: Float, wx: Float, wy: Float, mode: EraserMode = eraserMode) {
        val session = (touchState as? CanvasTouchState.Erasing)?.session ?: run {
            val s = EraserSession(mode)
            touchState = CanvasTouchState.Erasing(s, mode, isHoldToErase = false)
            s
        }
        onEraserReticleChanged?.invoke(sx, sy, eraserRadius, session.mode, true)
        executeEraserAt(wx, wy, session)
    }

    private fun executeEraserAt(wx: Float, wy: Float, session: EraserSession) {
        val effScale = renderer.zoomScale * renderer.pageScale
        val worldRadius = eraserRadius / effScale
        val candidates = spatialIndex.queryCircle(wx, wy, worldRadius)
        if (candidates.isEmpty()) return

        var hasModified = false

        if (session.mode == EraserMode.WHOLE_STROKE) {
            val removedIds = HashSet<String>()
            for (stroke in candidates) {
                if (EraserEngine.doesStrokeIntersectCircle(stroke, wx, wy, worldRadius)) {
                    session.recordWholeStrokeErased(stroke)
                    spatialIndex.remove(stroke.id)
                    removedIds.add(stroke.id)
                    hasModified = true
                }
            }
            if (removedIds.isNotEmpty()) {
                renderer.removeStrokes(removedIds)
            }
        } else {
            // Precision Eraser — batch all removals and replacements into a single renderer update
            val removedIds = HashSet<String>()
            val addedSubStrokes = ArrayList<Stroke>()
            for (stroke in candidates) {
                if (!EraserEngine.doesStrokeIntersectCircle(stroke, wx, wy, worldRadius)) continue

                val subStrokes = EraserEngine.clipStrokeByCircle(stroke, wx, wy, worldRadius)
                val wasCut = subStrokes.isEmpty() || subStrokes.size != 1 || subStrokes[0] !== stroke

                if (wasCut) {
                    session.recordPrecisionCut(stroke, subStrokes)
                    spatialIndex.remove(stroke.id)
                    removedIds.add(stroke.id)
                    addedSubStrokes.addAll(subStrokes)
                    for (sub in subStrokes) {
                        spatialIndex.insert(sub)
                    }
                    hasModified = true
                }
            }
            if (removedIds.isNotEmpty()) {
                renderer.replaceStrokes(removedIds, addedSubStrokes)
            }
        }

        if (hasModified) {
            requestRedraw()
        }
    }

    private fun finalizeEraserSession(mode: EraserMode = eraserMode) {
        val session = (touchState as? CanvasTouchState.Erasing)?.session
        onPenContactChanged?.invoke(false)
        val effMode = session?.mode ?: mode
        onEraserReticleChanged?.invoke(0f, 0f, 0f, effMode, false)

        if (session != null) {
            val action = session.createFinalAction()
            val mutation = session.createFinalMutation()
            if (action != null && mutation != null) {
                undoRedoManager.pushAction(action)
                onCanvasMutation?.invoke(mutation)
                onStrokesChanged?.invoke(renderer.getCommittedStrokes())
            }
        }

        if (touchState is CanvasTouchState.Erasing) {
            touchState = CanvasTouchState.Idle
        }
    }

    fun computeBounds(strokes: List<Stroke>): RectF? {
        if (strokes.isEmpty()) return null
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (s in strokes) {
            val pad = s.baseWidth * 0.5f
            for (p in s.points) {
                if (p.x - pad < minX) minX = p.x - pad
                if (p.x + pad > maxX) maxX = p.x + pad
                if (p.y - pad < minY) minY = p.y - pad
                if (p.y + pad > maxY) maxY = p.y + pad
            }
        }
        if (minX > maxX || minY > maxY) return null
        return RectF(minX, minY, maxX, maxY)
    }

    fun clearSelection() {
        if (touchState is CanvasTouchState.SelectionDragging) {
            touchState = CanvasTouchState.Idle
        }
        renderer.clearSelection()
        selectedStrokes.clear()
        selectionBounds = null
        activeLassoPoints.clear()
        totalDragDx = 0f
        totalDragDy = 0f
        onLassoPathChanged?.invoke(emptyList())
        onSelectionChanged?.invoke(emptyList(), null)
        onSelectionDragDelta?.invoke(0f, 0f)
        requestRedraw()
    }

    fun cutSelection() {
        if (selectedStrokes.isEmpty()) return
        val toCut = selectedStrokes.toList()
        StrokeClipboard.copy(toCut, isCut = true)
        val ids = toCut.map { it.id }.toSet()
        renderer.removeStrokes(ids)
        for (id in ids) spatialIndex.remove(id)
        onCanvasMutation?.invoke(CanvasMutation.Removed(ids.toList()))
        undoRedoManager.pushAction(CanvasAction.RemoveStrokes(toCut))
        clearSelection()
        requestRedraw()
        onStrokesChanged?.invoke(renderer.getCommittedStrokes())
    }

    fun copySelection() {
        if (selectedStrokes.isEmpty()) return
        StrokeClipboard.copy(selectedStrokes.toList(), isCut = false)
    }

    fun duplicateSelection() {
        if (selectedStrokes.isEmpty()) return
        val offset = 32f
        val duplicated = selectedStrokes.map { s ->
            s.copy(
                id = UUID.randomUUID().toString(),
                points = s.points.map { pt ->
                    pt.copy(x = pt.x + offset, y = pt.y + offset)
                }
            )
        }
        renderer.addCommittedStrokes(duplicated)
        for (s in duplicated) spatialIndex.insert(s)
        onCanvasMutation?.invoke(CanvasMutation.Inserted(duplicated))
        undoRedoManager.pushAction(CanvasAction.InsertStrokes(duplicated))

        selectedStrokes.clear()
        selectedStrokes.addAll(duplicated)
        selectionBounds = computeBounds(duplicated)
        renderer.setSelectedStrokes(duplicated)
        onSelectionChanged?.invoke(selectedStrokes.toList(), selectionBounds)

        requestRedraw()
        onStrokesChanged?.invoke(renderer.getCommittedStrokes())
    }

    fun deleteSelection() {
        if (selectedStrokes.isEmpty()) return
        val toDelete = selectedStrokes.toList()
        val ids = toDelete.map { it.id }.toSet()
        renderer.removeStrokes(ids)
        for (id in ids) spatialIndex.remove(id)
        onCanvasMutation?.invoke(CanvasMutation.Removed(ids.toList()))
        undoRedoManager.pushAction(CanvasAction.RemoveStrokes(toDelete))
        clearSelection()
        requestRedraw()
        onStrokesChanged?.invoke(renderer.getCommittedStrokes())
    }

    fun pasteFromClipboard(worldX: Float, worldY: Float) {
        if (!StrokeClipboard.hasContent) return
        val source = StrokeClipboard.getStrokes()
        if (source.isEmpty()) return

        val srcBounds = computeBounds(source) ?: return
        val srcCenterX = (srcBounds.left + srcBounds.right) * 0.5f
        val srcCenterY = (srcBounds.top + srcBounds.bottom) * 0.5f
        val offsetX = worldX - srcCenterX
        val offsetY = worldY - srcCenterY

        val pasted = source.map { s ->
            s.copy(
                id = UUID.randomUUID().toString(),
                points = s.points.map { pt ->
                    pt.copy(x = pt.x + offsetX, y = pt.y + offsetY)
                }
            )
        }

        renderer.addCommittedStrokes(pasted)
        for (s in pasted) spatialIndex.insert(s)
        onCanvasMutation?.invoke(CanvasMutation.Inserted(pasted))
        undoRedoManager.pushAction(CanvasAction.InsertStrokes(pasted))

        activeTool = ActiveTool.LASSO
        onToolChanged?.invoke(ActiveTool.LASSO)

        selectedStrokes.clear()
        selectedStrokes.addAll(pasted)
        selectionBounds = computeBounds(pasted)
        renderer.setSelectedStrokes(pasted)
        onSelectionChanged?.invoke(selectedStrokes.toList(), selectionBounds)

        StrokeClipboard.onPasted()

        requestRedraw()
        onStrokesChanged?.invoke(renderer.getCommittedStrokes())
    }

    /**
     * Programmatically inserts new strokes (e.g. math solver output), records undo action,
     * updates spatial indexing, and triggers redraw.
     */
    fun insertStrokes(strokes: List<Stroke>, selectAfterAdd: Boolean = false) {
        if (strokes.isEmpty()) return
        renderer.addCommittedStrokes(strokes)
        for (s in strokes) spatialIndex.insert(s)
        undoRedoManager.pushAction(CanvasAction.InsertStrokes(strokes))
        onCanvasMutation?.invoke(CanvasMutation.Inserted(strokes))

        if (selectAfterAdd) {
            activeTool = ActiveTool.LASSO
            onToolChanged?.invoke(ActiveTool.LASSO)
            selectedStrokes.clear()
            selectedStrokes.addAll(strokes)
            selectionBounds = computeBounds(strokes)
            renderer.setSelectedStrokes(strokes)
            onSelectionChanged?.invoke(selectedStrokes.toList(), selectionBounds)
        }

        requestRedraw()
        onStrokesChanged?.invoke(renderer.getCommittedStrokes())
    }

    fun translateSelectedStrokes(dx: Float, dy: Float) {
        if (selectedStrokes.isEmpty()) return
        val oldStrokes = selectedStrokes.toList()
        val oldIds = oldStrokes.map { it.id }.toSet()

        val movedStrokes = oldStrokes.map { s ->
            s.copy(
                id = UUID.randomUUID().toString(),
                points = s.points.map { pt ->
                    pt.copy(x = pt.x + dx, y = pt.y + dy)
                }
            )
        }

        renderer.replaceStrokes(oldIds, movedStrokes)
        for (id in oldIds) spatialIndex.remove(id)
        for (s in movedStrokes) spatialIndex.insert(s)

        undoRedoManager.pushAction(CanvasAction.ReplaceStrokes(oldStrokes, movedStrokes))
        onCanvasMutation?.invoke(CanvasMutation.Replaced(oldIds.toList(), movedStrokes))

        selectedStrokes.clear()
        selectedStrokes.addAll(movedStrokes)
        selectionBounds = computeBounds(movedStrokes)
        renderer.updateSelectionDragDelta(0f, 0f)
        renderer.setSelectedStrokes(movedStrokes)
        onSelectionChanged?.invoke(selectedStrokes.toList(), selectionBounds)

        requestRedraw()
        onStrokesChanged?.invoke(renderer.getCommittedStrokes())
    }

    var onImagesChanged: ((List<app.goodboy13.bignotes.core.model.CanvasImage>) -> Unit)? = null

    fun addImage(image: app.goodboy13.bignotes.core.model.CanvasImage) {
        renderer.addImage(image)
        undoRedoManager.pushAction(CanvasAction.AddImage(image))
        requestRedraw()
        onImagesChanged?.invoke(renderer.images.toList())
    }

    fun removeImage(imageId: String) {
        val target = renderer.images.find { it.id == imageId } ?: return
        renderer.removeImage(imageId)
        undoRedoManager.pushAction(CanvasAction.RemoveImage(target))
        requestRedraw()
        onImagesChanged?.invoke(renderer.images.toList())
    }

    fun updateImage(previous: app.goodboy13.bignotes.core.model.CanvasImage, current: app.goodboy13.bignotes.core.model.CanvasImage) {
        renderer.updateImage(current)
        undoRedoManager.pushAction(CanvasAction.UpdateImage(previous, current))
        requestRedraw()
        onImagesChanged?.invoke(renderer.images.toList())
    }

    fun updateImageLive(current: app.goodboy13.bignotes.core.model.CanvasImage) {
        renderer.updateImage(current)
        requestInteractiveRedraw()
        onImagesChanged?.invoke(renderer.images.toList())
    }

    fun setImages(images: List<app.goodboy13.bignotes.core.model.CanvasImage>) {
        renderer.setImages(images)
        requestRedraw()
        onImagesChanged?.invoke(renderer.images.toList())
    }

    fun getImages(): List<app.goodboy13.bignotes.core.model.CanvasImage> = renderer.images.toList()

    fun undo() {
        clearSelection()
        val action = undoRedoManager.undo() ?: return
        when (action) {
            is CanvasAction.AddStroke -> {
                renderer.removeStrokes(setOf(action.stroke.id))
                spatialIndex.remove(action.stroke.id)
                onCanvasMutation?.invoke(CanvasMutation.Removed(listOf(action.stroke.id)))
            }
            is CanvasAction.InsertStrokes -> {
                val ids = action.strokes.map { it.id }.toSet()
                renderer.removeStrokes(ids)
                for (id in ids) spatialIndex.remove(id)
                onCanvasMutation?.invoke(CanvasMutation.Removed(ids.toList()))
            }
            is CanvasAction.RemoveStrokes -> {
                for (s in action.strokes) {
                    renderer.addCommittedStroke(s)
                    spatialIndex.insert(s)
                }
                onCanvasMutation?.invoke(CanvasMutation.Inserted(action.strokes))
            }
            is CanvasAction.ReplaceStrokes -> {
                val addedIds = action.added.map { it.id }.toSet()
                renderer.removeStrokes(addedIds)
                for (id in addedIds) spatialIndex.remove(id)
                for (s in action.removed) {
                    renderer.addCommittedStroke(s)
                    spatialIndex.insert(s)
                }
                onCanvasMutation?.invoke(CanvasMutation.Replaced(addedIds.toList(), action.removed))
            }
            is CanvasAction.ClearCanvas -> {
                for (s in action.previousStrokes) {
                    renderer.addCommittedStroke(s)
                    spatialIndex.insert(s)
                }
                if (action.previousImages.isNotEmpty()) {
                    renderer.setImages(action.previousImages)
                    onImagesChanged?.invoke(renderer.images.toList())
                }
                syncCurrentPageStateFromRenderer()
                onCanvasMutation?.invoke(CanvasMutation.Inserted(action.previousStrokes))
            }
            is CanvasAction.AddImage -> {
                renderer.removeImage(action.image.id)
                onImagesChanged?.invoke(renderer.images.toList())
            }
            is CanvasAction.RemoveImage -> {
                renderer.addImage(action.image)
                onImagesChanged?.invoke(renderer.images.toList())
            }
            is CanvasAction.UpdateImage -> {
                renderer.updateImage(action.previous)
                onImagesChanged?.invoke(renderer.images.toList())
            }
        }
        requestRedraw()
        onStrokesChanged?.invoke(renderer.getCommittedStrokes())
    }

    fun redo() {
        clearSelection()
        val action = undoRedoManager.redo() ?: return
        when (action) {
            is CanvasAction.AddStroke -> {
                renderer.addCommittedStroke(action.stroke)
                spatialIndex.insert(action.stroke)
                onCanvasMutation?.invoke(CanvasMutation.Added(action.stroke))
            }
            is CanvasAction.InsertStrokes -> {
                renderer.addCommittedStrokes(action.strokes)
                for (s in action.strokes) spatialIndex.insert(s)
                onCanvasMutation?.invoke(CanvasMutation.Inserted(action.strokes))
            }
            is CanvasAction.RemoveStrokes -> {
                val ids = action.strokes.map { it.id }.toSet()
                renderer.removeStrokes(ids)
                for (id in ids) spatialIndex.remove(id)
                onCanvasMutation?.invoke(CanvasMutation.Removed(ids.toList()))
            }
            is CanvasAction.ReplaceStrokes -> {
                val removedIds = action.removed.map { it.id }.toSet()
                renderer.removeStrokes(removedIds)
                for (id in removedIds) spatialIndex.remove(id)
                for (s in action.added) {
                    renderer.addCommittedStroke(s)
                    spatialIndex.insert(s)
                }
                onCanvasMutation?.invoke(CanvasMutation.Replaced(removedIds.toList(), action.added))
            }
            is CanvasAction.ClearCanvas -> {
                renderer.clearCanvas()
                spatialIndex.clear()
                syncCurrentPageStateFromRenderer()
                onImagesChanged?.invoke(emptyList())
                onCanvasMutation?.invoke(CanvasMutation.Cleared)
            }
            is CanvasAction.AddImage -> {
                renderer.addImage(action.image)
                onImagesChanged?.invoke(renderer.images.toList())
            }
            is CanvasAction.RemoveImage -> {
                renderer.removeImage(action.image.id)
                onImagesChanged?.invoke(renderer.images.toList())
            }
            is CanvasAction.UpdateImage -> {
                renderer.updateImage(action.current)
                onImagesChanged?.invoke(renderer.images.toList())
            }
        }
        requestRedraw()
        onStrokesChanged?.invoke(renderer.getCommittedStrokes())
    }


    fun loadPage(
        pageId: String,
        strokes: List<Stroke>,
        initialPanX: Float = 0f,
        initialPanY: Float = 0f,
        initialZoom: Float = 1.0f,
        initialRotation: Float = 0f,
        focusOnLastStroke: Boolean = true,
        images: List<app.goodboy13.bignotes.core.model.CanvasImage> = emptyList()
    ) {
        clearSelection()
        syncCurrentPageStateFromRenderer()
        val isNewPage = !pageStates.containsKey(pageId)
        currentPageId = pageId
        val state = pageStates.getOrPut(pageId) {
            var panY = initialPanY
            if (focusOnLastStroke && strokes.isNotEmpty() && panY == 0f) {
                if (height > 0) {
                    val lastPt = strokes.lastOrNull { it.points.isNotEmpty() }?.points?.lastOrNull()
                    if (lastPt != null) {
                        val h = height.toFloat()
                        val visibleHeight = (h - renderer.viewOffsetY).coerceAtLeast(100f)
                        val effScale = initialZoom * renderer.pageScale
                        val targetScreenY = visibleHeight * 0.40f
                        panY = (targetScreenY - lastPt.y * effScale).coerceAtMost(0f)
                    }
                } else {
                    pendingFocusOnLastStroke = true
                }
            }
            PageCanvasState(
                panX = initialPanX,
                panY = panY,
                zoomScale = initialZoom,
                rotationDegrees = initialRotation,
                images = images.toMutableList()
            ).also { s ->
                s.undoRedoManager.onStateChanged = { canUndo, canRedo ->
                    if (currentPageId == pageId) {
                        onUndoRedoStateChanged?.invoke(canUndo, canRedo)
                    }
                }
            }
        }

        if (!isNewPage && images.isNotEmpty() && state.images.isEmpty()) {
            state.images.addAll(images)
        }

        renderer.panX = state.panX
        renderer.panY = state.panY
        renderer.zoomScale = state.zoomScale
        renderer.rotationDegrees = state.rotationDegrees
        renderer.isFlippedHorizontal = state.isFlippedHorizontal

        renderer.setStrokes(strokes)
        renderer.setImages(state.images)
        spatialIndex.rebuild(strokes)
        requestRedraw()

        onImagesChanged?.invoke(renderer.images.toList())
        onViewportChanged?.invoke(renderer.zoomScale, renderer.panX, renderer.panY, renderer.rotationDegrees)
        onUndoRedoStateChanged?.invoke(state.undoRedoManager.canUndo, state.undoRedoManager.canRedo)
    }

    fun scrollToLastStroke() {
        val strokes = renderer.getCommittedStrokes()
        if (strokes.isEmpty()) return
        val lastPt = strokes.lastOrNull { it.points.isNotEmpty() }?.points?.lastOrNull() ?: return
        val h = if (height > 0) height.toFloat() else context.resources.displayMetrics.heightPixels.toFloat()
        val visibleHeight = (h - renderer.viewOffsetY).coerceAtLeast(100f)
        val effScale = renderer.zoomScale * renderer.pageScale
        val targetScreenY = visibleHeight * 0.40f
        renderer.panY = (targetScreenY - lastPt.y * effScale).coerceAtMost(0f)
        syncCurrentPageStateFromRenderer()
        requestRedraw()
        onViewportChanged?.invoke(renderer.zoomScale, renderer.panX, renderer.panY, renderer.rotationDegrees)
    }

    fun loadPageStrokes(strokes: List<Stroke>, images: List<app.goodboy13.bignotes.core.model.CanvasImage> = emptyList()) {
        loadPage(currentPageId.ifEmpty { "default_page" }, strokes, images = images)
    }

    private var pendingRedrawFrames = 0
    private val vsyncRedrawCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (viewportChangedPending) {
                viewportChangedPending = false
                onViewportChanged?.invoke(renderer.zoomScale, renderer.panX, renderer.panY, renderer.rotationDegrees)
            }
            frontBufferedRenderer?.renderMultiBufferedLayer(emptyList())
            pendingRedrawFrames--
            if (pendingRedrawFrames > 0) {
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    fun requestRedraw() {
        renderer.isInteractiveGesture = false
        renderer.markDirty()
        scheduleRedrawFrames(1)
    }

    fun scheduleRedrawFrames(count: Int = 3) {
        val wasIdle = pendingRedrawFrames <= 0
        pendingRedrawFrames = maxOf(pendingRedrawFrames, count)
        if (wasIdle) {
            Choreographer.getInstance().postFrameCallback(vsyncRedrawCallback)
        }
    }

    private fun requestInteractiveRedraw() {
        scheduleRedrawFrames(1)
    }

    fun clearCanvas() {
        val existing = renderer.getCommittedStrokes()
        val existingImages = renderer.images.toList()
        if (existing.isNotEmpty() || existingImages.isNotEmpty()) {
            undoRedoManager.pushAction(CanvasAction.ClearCanvas(existing, existingImages))
        }
        renderer.clearCanvas()
        spatialIndex.clear()
        syncCurrentPageStateFromRenderer()
        requestRedraw()
        onCanvasMutation?.invoke(CanvasMutation.Cleared)
        onStrokesChanged?.invoke(emptyList())
        onImagesChanged?.invoke(emptyList())
    }

    fun resetViewport() {
        renderer.panX = 0f
        renderer.panY = 0f
        renderer.zoomScale = 1.0f
        renderer.rotationDegrees = 0f
        renderer.isFlippedHorizontal = false
        syncCurrentPageStateFromRenderer()
        requestRedraw()
        onViewportChanged?.invoke(renderer.zoomScale, renderer.panX, renderer.panY, renderer.rotationDegrees)
    }

    fun resetRotation() {
        renderer.rotationDegrees = 0f
        syncCurrentPageStateFromRenderer()
        requestRedraw()
        onViewportChanged?.invoke(renderer.zoomScale, renderer.panX, renderer.panY, renderer.rotationDegrees)
    }

    fun resetZoom() {
        val w = if (width > 0) width.toFloat() else (if (renderer.currentViewWidth > 0f) renderer.currentViewWidth else 1200f)
        val h = if (height > 0) height.toFloat() else (if (renderer.currentViewHeight > 0f) renderer.currentViewHeight else 1800f)
        val focalX = w * 0.5f
        val focalY = h * 0.5f
        val targetZoom = 1.0f
        val factor = if (renderer.zoomScale > 0.001f) targetZoom / renderer.zoomScale else 1.0f

        val vx = focalX - renderer.viewOffsetX - renderer.panX
        val vy = focalY - renderer.viewOffsetY - renderer.panY

        val rx = factor * vx
        val ry = factor * vy

        renderer.panX = 0f
        renderer.panY = (focalY - renderer.viewOffsetY - ry).coerceAtMost(0f)
        renderer.zoomScale = targetZoom
        renderer.rotationDegrees = 0f
        syncCurrentPageStateFromRenderer()
        requestRedraw()
        onViewportChanged?.invoke(renderer.zoomScale, renderer.panX, renderer.panY, renderer.rotationDegrees)
    }

    fun setCanvasRotation(angle: Float) {
        renderer.rotationDegrees = angle
        syncCurrentPageStateFromRenderer()
        requestRedraw()
        onViewportChanged?.invoke(renderer.zoomScale, renderer.panX, renderer.panY, renderer.rotationDegrees)
    }

    fun toggleHorizontalFlip() {
        renderer.isFlippedHorizontal = !renderer.isFlippedHorizontal
        syncCurrentPageStateFromRenderer()
        requestRedraw()
        onViewportChanged?.invoke(renderer.zoomScale, renderer.panX, renderer.panY, renderer.rotationDegrees)
    }

    override fun onDetachedFromWindow() {
        stopFling()
        cancelHoldToEraseTimer()
        cancelShapeSnapTimer()
        longPressHandler.removeCallbacksAndMessages(null)
        longPressRunnable = null
        shapeSnapHandler.removeCallbacksAndMessages(null)
        shapeSnapRunnable = null
        holdToEraseHandler.removeCallbacksAndMessages(null)
        holdToEraseRunnable = null
        if (pendingRedrawFrames > 0) {
            pendingRedrawFrames = 0
            Choreographer.getInstance().removeFrameCallback(vsyncRedrawCallback)
        }
        super.onDetachedFromWindow()
    }

    fun release() {
        stopFling()
        cancelHoldToEraseTimer()
        cancelShapeSnapTimer()
        longPressHandler.removeCallbacksAndMessages(null)
        longPressRunnable = null
        shapeSnapHandler.removeCallbacksAndMessages(null)
        shapeSnapRunnable = null
        holdToEraseHandler.removeCallbacksAndMessages(null)
        holdToEraseRunnable = null
        renderer.onAsyncAssetReady = null
        if (pendingRedrawFrames > 0) {
            pendingRedrawFrames = 0
            Choreographer.getInstance().removeFrameCallback(vsyncRedrawCallback)
        }
        velocityTracker?.recycle()
        velocityTracker = null
        spatialIndex.close()
        val fbr = frontBufferedRenderer
        frontBufferedRenderer = null
        if (fbr != null && fbr.isValid()) {
            // Run GL resource deletions on the owning EGL thread before releasing the renderer
            fbr.execute { renderer.cleanup() }
            fbr.release(false)
        } else {
            fbr?.release(true)
            renderer.cleanup()
        }
    }
}

