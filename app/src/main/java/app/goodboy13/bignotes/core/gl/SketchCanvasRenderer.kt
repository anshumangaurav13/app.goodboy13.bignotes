package app.goodboy13.bignotes.core.gl

import android.content.Context
import android.opengl.GLES30
import android.opengl.Matrix
import androidx.graphics.lowlatency.BufferInfo
import androidx.graphics.lowlatency.GLFrontBufferedRenderer
import androidx.graphics.opengl.egl.EGLManager
import app.goodboy13.bignotes.core.geometry.CachedStrokeMesh
import app.goodboy13.bignotes.core.geometry.StrokeTessellator
import app.goodboy13.bignotes.core.geometry.TessellatedMesh
import app.goodboy13.bignotes.core.model.BezierControlPoints
import app.goodboy13.bignotes.core.model.GridConfig
import app.goodboy13.bignotes.core.model.PaperColor
import app.goodboy13.bignotes.core.model.PencilTone
import app.goodboy13.bignotes.core.model.Stroke
import app.goodboy13.bignotes.core.model.StrokePoint
import java.lang.ref.SoftReference
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class FrontBufferPacket(
    val dabs: List<StrokePoint> = emptyList(),
    val clearBeforeDraw: Boolean = false,
    val rawDabs: FloatArray? = null,
    val rawDabCount: Int = 0,
    val rawSegments: FloatArray? = null,
    val rawSegmentCount: Int = 0,
    val predictedSegments: FloatArray? = null,
    val predictedSegmentCount: Int = 0,
    val tone: PencilTone? = null,
    val colorRgb: Long? = null,
    val baseWidth: Float? = null,
    val isInk: Boolean? = null,
    val isHighlighter: Boolean? = null
)

private data class CameraSnapshot(
    val panX: Float,
    val panY: Float,
    val viewOffsetX: Float,
    val viewOffsetY: Float,
    val zoomScale: Float,
    val pageScale: Float,
    val rotationDegrees: Float,
    val isFlippedHorizontal: Boolean
)

class SketchCanvasRenderer(
    private val context: Context,
    var bezierConfig: BezierControlPoints = BezierControlPoints()
) : GLFrontBufferedRenderer.Callback<FrontBufferPacket> {

    private val highlighterStore = ChunkedVboStore()
    private val pencilStore = ChunkedVboStore()
    private val penStore = ChunkedVboStore()
    private var graphiteShader: GraphiteShader? = null
    private var noiseTextureId: Int = 0
    private val pageSeparatorRenderer = PageSeparatorRenderer()
    private val gridRenderer = GridBackgroundRenderer()
    private val imageQuadRenderer = ImageQuadRenderer()
    private val stateLock = Any()
    @Volatile
    private var imagesSnapshot: List<app.goodboy13.bignotes.core.model.CanvasImage> = emptyList()
    val images: List<app.goodboy13.bignotes.core.model.CanvasImage>
        get() = imagesSnapshot

    @Volatile
    var gridConfig: GridConfig = GridConfig()
        set(value) {
            if (field != value) {
                field = value
                isFboDirty = true
            }
        }


    @Volatile
    var showPageSeparators: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                isFboDirty = true
            }
        }
    @Volatile
    var worldPageHeight: Float = 1698.15f
        set(value) {
            if (field != value) {
                field = value
                isFboDirty = true
            }
        }

    @Volatile var currentTone: PencilTone = PencilTone.SOFT
    @Volatile var currentColorRgb: Long = PencilTone.SOFT.colorRgb
    @Volatile var currentPaletteIndex: Int = 0
    @Volatile var currentBaseWidth: Float = 5.0f
    @Volatile var isCurrentInk: Boolean = false
    @Volatile var isCurrentHighlighter: Boolean = false

    @Volatile
    var paperColor: PaperColor = PaperColor.PARCHMENT
        set(value) {
            if (field != value) {
                field = value
                isFboDirty = true
            }
        }

    @Volatile
    var isDarkMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                isFboDirty = true
            }
        }

    // Viewport transform (volatile for thread-safe GL reads)
    @Volatile
    var panX: Float = 0f
    @Volatile
    var panY: Float = 0f
    @Volatile
    var viewOffsetX: Float = 0f
    @Volatile
    var viewOffsetY: Float = 0f
    @Volatile
    var zoomScale: Float = 1.0f
    @Volatile
    var rotationDegrees: Float = 0f
    @Volatile
    var isFlippedHorizontal: Boolean = false

    // Relative page scaling: expands drawing when canvas expands (e.g. sidebar hidden)
    @Volatile
    var basePageWidth: Float = 1200f
    @Volatile
    var currentViewWidth: Float = 0f
    @Volatile
    var currentViewHeight: Float = 0f

    val pageScale: Float
        get() {
            val base = basePageWidth
            val visibleWidth = currentViewWidth - viewOffsetX
            return if (base > 50f && visibleWidth > 50f) visibleWidth / base else 1.0f
        }

    // Viewport state when FBO layer was last committed/rendered
    @Volatile
    var fboPanX: Float = 0f
    @Volatile
    var fboPanY: Float = 0f
    @Volatile
    var fboViewOffsetX: Float = 0f
    @Volatile
    var fboViewOffsetY: Float = 0f
    @Volatile
    var fboZoom: Float = 1.0f
    @Volatile
    var fboPageScale: Float = 1.0f
    @Volatile
    var fboRotation: Float = 0f
    @Volatile
    var fboFlipped: Boolean = false
    @Volatile
    var fboRenderedWidth: Int = 0
    @Volatile
    var fboRenderedHeight: Int = 0
    var onAsyncAssetReady: (() -> Unit)? = null
    private var lastEglContext: android.opengl.EGLContext? = null
    private var patchRawSegments = FloatArray(1024 * 16)

    // Monotonic scene generation prevents UI-thread mutations from being overwritten by in-flight GL FBO renders.
    private val sceneGeneration = AtomicLong(1L)
    @Volatile
    private var fboRenderedGeneration: Long = 0L

    var isFboDirty: Boolean
        get() = fboRenderedGeneration != sceneGeneration.get()
        set(value) {
            if (value) {
                sceneGeneration.incrementAndGet()
            } else {
                fboRenderedGeneration = sceneGeneration.get()
            }
        }

    // Instantaneous gesture state for UI debounce
    @Volatile
    var isInteractiveGesture: Boolean = false
    @Volatile
    var inkBleedConfig: app.goodboy13.bignotes.core.model.InkBleedConfig = app.goodboy13.bignotes.core.model.InkBleedConfig.DEFAULT
        set(value) {
            val clamped = value.clamped()
            val marginChanged = field.quadMarginRatio != clamped.quadMarginRatio
            field = clamped
            StrokeTessellator.activeInkConfig = clamped
            if (marginChanged) {
                meshCache.clear()
                penStore.markAllDirty()
            }
            isFboDirty = true
        }

    fun applyInkShaderParams(config: app.goodboy13.bignotes.core.model.InkBleedConfig = inkBleedConfig) {
        graphiteShader?.let { shader ->
            shader.bleedRatio = config.bleedRatio
            shader.bleedPower = config.bleedPower
            shader.coreShiftRatio = config.coreShiftRatio
            shader.bleedBaseOpacity = config.bleedBaseOpacity
            shader.aaWidth = config.aaWidth
            shader.paperGrainMix = config.paperGrainMix
            shader.inkDilution = config.inkDilution
            shader.fiberFeathering = config.fiberFeathering
            shader.meniscusRim = config.meniscusRim
            shader.chromaHalo = config.chromaHalo
        }
    }

    val overscanFactor: Float = 1.35f
    var fboWidth: Int = 0
        private set
    var fboHeight: Int = 0
        private set

    private var committedFbo: FboLayer? = null
    private var blitShader: BlitShader? = null

    // FBO rendering and affine blit matrices (allocated once)
    private val fboOrthoMatrix = FloatArray(16)
    private val fboWorldToViewMatrix = FloatArray(16)
    private val fboMvpMatrix = FloatArray(16)
    private val invFboMvpMatrix = FloatArray(16)
    private val invFboWorldToViewMatrix = FloatArray(16)
    private val affineMatrix = FloatArray(16)
    private val finalBlitMatrix = FloatArray(16)

    // Viewport and screen projection matrices (allocated once)
    private val screenOrthoMatrix = FloatArray(16)
    private val screenProjectionMatrix = FloatArray(16)
    private val currentWorldToViewMatrix = FloatArray(16)
    private val frontBufferMvpMatrix = FloatArray(16)
    private val directScreenMvpMatrix = FloatArray(16)
    private val invDirectScreenMvpMatrix = FloatArray(16)
    private val invWorldToViewMatrix = FloatArray(16)

    // Frustum culling corner vectors (allocated once, zero per-frame garbage)
    private val cornerIn = FloatArray(4)
    private val cornerOut = FloatArray(4)
    private val corners = FloatArray(8)

    // Selection state & matrices (immutable snapshots published for lock-free GL-thread reads)
    @Volatile private var selectedStrokeIdsSnapshot: Set<String> = emptySet()
    @Volatile private var selectedStrokesSnapshot: List<Stroke> = emptyList()
    @Volatile var selectionDragDx: Float = 0f
    @Volatile var selectionDragDy: Float = 0f
    private val selectionWorldToViewMatrix = FloatArray(16)
    private val selectionMvpMatrix = FloatArray(16)

    private var isGlInitialized = false
    private var cachedMaxTexDim = 4096
    private var lastInitViewWidth = 0
    private var lastInitViewHeight = 0

    private val meshCache = ConcurrentHashMap<String, SoftReference<CachedStrokeMesh>>()

    private var frontBufferDirectByteBuffer: ByteBuffer? = null
    private var frontBufferFloatBuffer: FloatBuffer? = null
    private var frontBufferCapacityVertices = 4096

    // Ephemeral Motion Prediction scissor-restore tracking for front buffer
    private var activeConfirmedSegments = FloatArray(512 * 16)
    private var activeConfirmedSegCount = 0
    private var hasLastPrediction = false
    private var lastPredWorldMinX = 0f
    private var lastPredWorldMinY = 0f
    private var lastPredWorldMaxX = 0f
    private var lastPredWorldMaxY = 0f
    private val predWorldToBufferMatrix = FloatArray(16)
    private val predCornerWx = FloatArray(4)
    private val predCornerWy = FloatArray(4)

    fun getOrCreateMesh(stroke: Stroke): CachedStrokeMesh {
        val cached = meshCache[stroke.id]?.get()
        if (cached != null) return cached
        val created = StrokeTessellator.tessellateToCachedMesh(
            stroke.points,
            stroke.tone,
            stroke.baseWidth,
            colorRgb = stroke.colorRgb,
            isInk = stroke.isInk,
            isHighlighter = stroke.isHighlighter,
            quadMarginRatio = inkBleedConfig.quadMarginRatio
        )
        meshCache[stroke.id] = SoftReference(created)
        return created
    }

    fun markDirty() {
        isFboDirty = true
    }

    fun markBatchDirty() {
        isFboDirty = true
    }

    fun updateBezierConfig(newConfig: BezierControlPoints) {
        bezierConfig = newConfig
    }

    fun prewarmMeshCache(strokes: List<Stroke>) {
        // Softly prewarm visible strokes without hard-pinning heap
        for (stroke in strokes.take(128)) {
            getOrCreateMesh(stroke)
        }
    }

    fun setStrokes(strokes: List<Stroke>) {
        // Clear meshCache BEFORE rebuilding stores so strokes are only tessellated once
        meshCache.clear()
        val highlighters = strokes.filter { it.isHighlighter }
        val pencils = strokes.filter { !it.isHighlighter && !it.isInk }
        val pens = strokes.filter { !it.isHighlighter && it.isInk }
        highlighterStore.setAllStrokes(highlighters, ::getOrCreateMesh)
        pencilStore.setAllStrokes(pencils, ::getOrCreateMesh)
        penStore.setAllStrokes(pens, ::getOrCreateMesh)
        isFboDirty = true
    }

    fun addCommittedStroke(stroke: Stroke) {
        if (stroke.isHighlighter) {
            highlighterStore.appendStroke(stroke, ::getOrCreateMesh)
        } else if (!stroke.isInk) {
            pencilStore.appendStroke(stroke, ::getOrCreateMesh)
        } else {
            penStore.appendStroke(stroke, ::getOrCreateMesh)
        }
        isFboDirty = true
    }

    fun addCommittedStrokes(strokes: List<Stroke>) {
        if (strokes.isEmpty()) return
        val highlighters = strokes.filter { it.isHighlighter }
        val pencils = strokes.filter { !it.isHighlighter && !it.isInk }
        val pens = strokes.filter { !it.isHighlighter && it.isInk }
        if (highlighters.isNotEmpty()) highlighterStore.appendStrokes(highlighters, ::getOrCreateMesh)
        if (pencils.isNotEmpty()) pencilStore.appendStrokes(pencils, ::getOrCreateMesh)
        if (pens.isNotEmpty()) penStore.appendStrokes(pens, ::getOrCreateMesh)
        isFboDirty = true
    }

    fun setSelectedStrokes(strokes: List<Stroke>) {
        synchronized(stateLock) {
            selectionDragDx = 0f
            selectionDragDy = 0f
            if (strokes.isNotEmpty()) {
                val copy = strokes.toList()
                selectedStrokesSnapshot = copy
                selectedStrokeIdsSnapshot = copy.mapTo(HashSet()) { it.id }
                for (s in copy) getOrCreateMesh(s)
            } else {
                selectedStrokesSnapshot = emptyList()
                selectedStrokeIdsSnapshot = emptySet()
            }
        }
        isFboDirty = true
    }

    fun updateSelectionDragDelta(dx: Float, dy: Float) {
        selectionDragDx = dx
        selectionDragDy = dy
    }

    fun clearSelection() {
        val changed = synchronized(stateLock) {
            if (selectedStrokesSnapshot.isNotEmpty() || selectedStrokeIdsSnapshot.isNotEmpty() || selectionDragDx != 0f || selectionDragDy != 0f) {
                selectedStrokesSnapshot = emptyList()
                selectedStrokeIdsSnapshot = emptySet()
                selectionDragDx = 0f
                selectionDragDy = 0f
                true
            } else {
                false
            }
        }
        if (changed) isFboDirty = true
    }

    fun removeStrokes(strokeIds: Set<String>) {
        highlighterStore.removeStrokes(strokeIds, ::getOrCreateMesh)
        pencilStore.removeStrokes(strokeIds, ::getOrCreateMesh)
        penStore.removeStrokes(strokeIds, ::getOrCreateMesh)
        synchronized(stateLock) {
            val remaining = selectedStrokesSnapshot.filter { it.id !in strokeIds }
            selectedStrokesSnapshot = remaining
            selectedStrokeIdsSnapshot = remaining.mapTo(HashSet()) { it.id }
        }
        strokeIds.forEach { meshCache.remove(it) }
        isFboDirty = true
    }

    fun replaceStrokes(removedIds: Set<String>, added: List<Stroke>) {
        highlighterStore.removeStrokes(removedIds, ::getOrCreateMesh)
        pencilStore.removeStrokes(removedIds, ::getOrCreateMesh)
        penStore.removeStrokes(removedIds, ::getOrCreateMesh)
        val highlighters = added.filter { it.isHighlighter }
        val pencils = added.filter { !it.isHighlighter && !it.isInk }
        val pens = added.filter { !it.isHighlighter && it.isInk }
        if (highlighters.isNotEmpty()) highlighterStore.appendStrokes(highlighters, ::getOrCreateMesh)
        if (pencils.isNotEmpty()) pencilStore.appendStrokes(pencils, ::getOrCreateMesh)
        if (pens.isNotEmpty()) penStore.appendStrokes(pens, ::getOrCreateMesh)
        synchronized(stateLock) {
            val remaining = selectedStrokesSnapshot.filter { it.id !in removedIds }
            selectedStrokesSnapshot = remaining
            selectedStrokeIdsSnapshot = remaining.mapTo(HashSet()) { it.id }
        }
        removedIds.forEach { meshCache.remove(it) }
        isFboDirty = true
    }

    fun clearCanvas() {
        highlighterStore.clear()
        pencilStore.clear()
        penStore.clear()
        synchronized(stateLock) {
            imagesSnapshot = emptyList()
            selectedStrokesSnapshot = emptyList()
            selectedStrokeIdsSnapshot = emptySet()
            selectionDragDx = 0f
            selectionDragDy = 0f
        }
        meshCache.clear()
        isFboDirty = true
    }

    fun setImages(newImages: List<app.goodboy13.bignotes.core.model.CanvasImage>) {
        synchronized(stateLock) {
            imagesSnapshot = newImages.toList()
        }
        isFboDirty = true
    }

    fun addImage(image: app.goodboy13.bignotes.core.model.CanvasImage) {
        synchronized(stateLock) {
            imagesSnapshot = imagesSnapshot + image
        }
        isFboDirty = true
    }

    fun removeImage(imageId: String) {
        synchronized(stateLock) {
            imagesSnapshot = imagesSnapshot.filter { it.id != imageId }
        }
        isFboDirty = true
    }

    fun updateImage(image: app.goodboy13.bignotes.core.model.CanvasImage) {
        val updated = synchronized(stateLock) {
            val idx = imagesSnapshot.indexOfFirst { it.id == image.id }
            if (idx >= 0) {
                imagesSnapshot = imagesSnapshot.toMutableList().apply { this[idx] = image }
                true
            } else {
                false
            }
        }
        if (updated) isFboDirty = true
    }

    private fun getFrontBuffer(vertexCount: Int): FloatBuffer {
        val requiredBytes = vertexCount * StrokeTessellator.STRIDE_BYTES
        val currentBuf = frontBufferDirectByteBuffer
        if (currentBuf == null || currentBuf.capacity() < requiredBytes) {
            val newCapVertices = maxOf(frontBufferCapacityVertices, vertexCount * 2)
            val newBytes = newCapVertices * StrokeTessellator.STRIDE_BYTES
            val byteBuf = ByteBuffer.allocateDirect(newBytes).order(ByteOrder.nativeOrder())
            frontBufferDirectByteBuffer = byteBuf
            frontBufferFloatBuffer = byteBuf.asFloatBuffer()
            frontBufferCapacityVertices = newCapVertices
        }
        val fb = frontBufferFloatBuffer!!
        fb.clear()
        return fb
    }

    fun getCommittedStrokes(): List<Stroke> {
        val h = highlighterStore.getAllStrokes()
        val p = pencilStore.getAllStrokes()
        val ink = penStore.getAllStrokes()
        val total = h.size + p.size + ink.size
        if (total == 0) return emptyList()
        val all = ArrayList<Stroke>(total)
        all.addAll(h)
        all.addAll(p)
        all.addAll(ink)
        if (total > 1) all.sortBy { it.zIndex }
        return all
    }

    fun getMaxStrokeY(): Float = maxOf(highlighterStore.getMaxStrokeY(), maxOf(pencilStore.getMaxStrokeY(), penStore.getMaxStrokeY()))

    private fun resetAllGlHandlesForContextLoss() {
        graphiteShader = null
        blitShader = null
        committedFbo = null
        noiseTextureId = 0
        fboWidth = 0
        fboHeight = 0
        pageSeparatorRenderer.resetGlHandles()
        gridRenderer.resetGlHandles()
        imageQuadRenderer.resetGlHandles()
        highlighterStore.resetGlHandles()
        pencilStore.resetGlHandles()
        penStore.resetGlHandles()
        isGlInitialized = false
        cachedMaxTexDim = 4096
        lastInitViewWidth = 0
        lastInitViewHeight = 0
        isFboDirty = true
    }

    private fun ensureGlInitialized(width: Int, height: Int) {
        val curCtx = android.opengl.EGL14.eglGetCurrentContext()
        if (curCtx == null || curCtx == android.opengl.EGL14.EGL_NO_CONTEXT) {
            return
        }
        if (lastEglContext != null && lastEglContext != curCtx) {
            resetAllGlHandlesForContextLoss()
        }
        lastEglContext = curCtx

        if (isGlInitialized &&
            width == lastInitViewWidth &&
            height == lastInitViewHeight &&
            committedFbo != null &&
            fboWidth >= width &&
            fboHeight >= height
        ) {
            return
        }

        if (!isGlInitialized) {
            val shader = GraphiteShader(context)
            shader.init()
            graphiteShader = shader
            applyInkShaderParams()

            val blit = BlitShader()
            blit.init()
            blitShader = blit

            pageSeparatorRenderer.initGl()
            gridRenderer.initGl()
            imageQuadRenderer.initGl()

            noiseTextureId = NoiseTextureGenerator.createPaperToothTexture()
            val maxTexSize = IntArray(1)
            GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, maxTexSize, 0)
            cachedMaxTexDim = if (maxTexSize[0] > 0) maxTexSize[0] else 4096
            isGlInitialized = true
        }

        val maxDim = cachedMaxTexDim
        val rawW = (width * overscanFactor).toInt()
        val rawH = (height * overscanFactor).toInt()
        val targetFboWidth = (((rawW + 15) / 16) * 16).coerceIn(width, maxDim)
        val targetFboHeight = (((rawH + 15) / 16) * 16).coerceIn(height, maxDim)

        if (committedFbo == null) {
            committedFbo = FboLayer()
        }
        val fbo = committedFbo!!
        if (fbo.width < targetFboWidth || fbo.height < targetFboHeight) {
            val allocW = maxOf(fbo.width, targetFboWidth).coerceIn(width, maxDim)
            val allocH = maxOf(fbo.height, targetFboHeight).coerceIn(height, maxDim)
            fbo.init(allocW, allocH)
            fboWidth = allocW
            fboHeight = allocH
            isFboDirty = true
        }
        lastInitViewWidth = width
        lastInitViewHeight = height
    }

    private fun computeWorldToViewMatrix(
        matrix: FloatArray,
        viewWidth: Float,
        panX: Float,
        panY: Float,
        zoom: Float,
        rotation: Float,
        isFlipped: Boolean,
        worldOffsetX: Float = 0f,
        worldOffsetY: Float = 0f,
        offsetX: Float = viewOffsetX,
        offsetY: Float = viewOffsetY,
        pScale: Float = pageScale
    ) {
        Matrix.setIdentityM(matrix, 0)
        if (isFlipped) {
            val flipCenterX = offsetX + (viewWidth - offsetX) * 0.5f
            Matrix.translateM(matrix, 0, flipCenterX, 0f, 0f)
            Matrix.scaleM(matrix, 0, -1f, 1f, 1f)
            Matrix.translateM(matrix, 0, -flipCenterX, 0f, 0f)
        }
        Matrix.translateM(matrix, 0, panX + offsetX, panY + offsetY, 0f)
        val effScale = zoom * pScale
        Matrix.scaleM(matrix, 0, effScale, effScale, 1.0f)
        if (rotation != 0f) {
            Matrix.rotateM(matrix, 0, rotation, 0f, 0f, 1f)
        }
        if (worldOffsetX != 0f || worldOffsetY != 0f) {
            Matrix.translateM(matrix, 0, worldOffsetX, worldOffsetY, 0f)
        }
    }

    // --- GLFrontBufferedRenderer.Callback Implementation ---

    private fun renderSceneBackground(
        viewWidth: Float,
        viewHeight: Float,
        mvpMatrix: FloatArray,
        worldToViewMatrix: FloatArray
    ) {
        // Clear target surface to current PaperColor
        GLES30.glClearColor(paperColor.r, paperColor.g, paperColor.b, paperColor.a)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        val shader = graphiteShader ?: return

        // Viewport AABB Frustum Culling (only visible chunks are drawn)
        var visMinX = Float.POSITIVE_INFINITY
        var visMinY = Float.POSITIVE_INFINITY
        var visMaxX = Float.NEGATIVE_INFINITY
        var visMaxY = Float.NEGATIVE_INFINITY

        if (Matrix.invertM(invWorldToViewMatrix, 0, worldToViewMatrix, 0)) {
            val w = viewWidth
            val h = viewHeight
            corners[0] = 0f; corners[1] = 0f
            corners[2] = w; corners[3] = 0f
            corners[4] = w; corners[5] = h
            corners[6] = 0f; corners[7] = h

            cornerIn[2] = 0f
            cornerIn[3] = 1f
            for (ci in 0 until 4) {
                cornerIn[0] = corners[ci * 2]
                cornerIn[1] = corners[ci * 2 + 1]
                Matrix.multiplyMV(cornerOut, 0, invWorldToViewMatrix, 0, cornerIn, 0)
                val invW = 1.0f / cornerOut[3]
                val wx = cornerOut[0] * invW
                val wy = cornerOut[1] * invW
                if (wx < visMinX) visMinX = wx
                if (wy < visMinY) visMinY = wy
                if (wx > visMaxX) visMaxX = wx
                if (wy > visMaxY) visMaxY = wy
            }
            val margin = 64f
            visMinX -= margin
            visMinY -= margin
            visMaxX += margin
            visMaxY += margin
        } else {
            visMinX = Float.NEGATIVE_INFINITY
            visMinY = Float.NEGATIVE_INFINITY
            visMaxX = Float.POSITIVE_INFINITY
            visMaxY = Float.POSITIVE_INFINITY
        }

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        // 3.4 Render procedural background grid (Dots or Squares)
        if (gridConfig.enabled) {
            if (Matrix.invertM(invDirectScreenMvpMatrix, 0, mvpMatrix, 0)) {
                gridRenderer.draw(
                    invDirectScreenMvpMatrix,
                    paperColor,
                    gridConfig,
                    zoomScale * pageScale
                )
            }
        }

        // 3.5 Render page separator lines beneath strokes with zero latency
        if (showPageSeparators) {
            pageSeparatorRenderer.draw(
                mvpMatrix,
                visMinY, visMaxY,
                paperColor,
                basePageWidth,
                worldPageHeight
            )
        }

        // 3.6 Render inserted images directly on paper, beneath strokes
        val imgsSnap = imagesSnapshot
        val selIdsSnap = selectedStrokeIdsSnapshot
        if (imgsSnap.isNotEmpty()) {
            val visibleImages = imgsSnap.filter { img ->
                val halfW = img.width * 0.5f
                val halfH = img.height * 0.5f
                img.centerX + halfW >= visMinX && img.centerX - halfW <= visMaxX &&
                img.centerY + halfH >= visMinY && img.centerY - halfH <= visMaxY
            }.sortedBy { it.zIndex }
            imageQuadRenderer.render(visibleImages, mvpMatrix, context)
        }

        val inkCfg = inkBleedConfig
        val darkMode = isDarkMode
        GLES30.glEnable(GLES30.GL_BLEND)
        applyInkShaderParams(inkCfg)
        shader.invertColors = darkMode
        shader.use(mvpMatrix, noiseTextureId)

        // 4. Render visible highlighters FIRST (behind everything)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        highlighterStore.renderVisibleChunks(
            shader,
            visMinX, visMinY, visMaxX, visMaxY,
            selIdsSnap,
            ::getOrCreateMesh
        )

        // 4.1. Render visible graphite pencil strokes (standard alpha blending, NO subtractive multiply!)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        pencilStore.renderVisibleChunks(
            shader,
            visMinX, visMinY, visMaxX, visMaxY,
            selIdsSnap,
            ::getOrCreateMesh
        )

        // 4.2. Render visible fountain pen strokes (subtractive multiply for real wet ink)
        if (darkMode) {
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        } else {
            GLES30.glBlendFunc(GLES30.GL_DST_COLOR, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        }
        penStore.renderVisibleChunks(
            shader,
            visMinX, visMinY, visMaxX, visMaxY,
            selIdsSnap,
            ::getOrCreateMesh
        )
    }

    override fun onDrawFrontBufferedLayer(
        eglManager: EGLManager,
        width: Int,
        height: Int,
        bufferInfo: BufferInfo,
        transform: FloatArray,
        param: FrontBufferPacket
    ) {
        currentViewWidth = width.toFloat()
        currentViewHeight = height.toFloat()
        ensureGlInitialized(width, height)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bufferInfo.frameBufferId)
        GLES30.glViewport(0, 0, bufferInfo.width, bufferInfo.height)

        // 1. screenOrthoMatrix: maps buffer pixels [0..bufW, 0..bufH] to buffer NDC [-1, 1]
        Matrix.orthoM(screenOrthoMatrix, 0, 0f, bufferInfo.width.toFloat(), 0f, bufferInfo.height.toFloat(), -1f, 1f)
        // 2. screenProjectionMatrix: maps view pixels -> buffer pixels -> buffer NDC
        Matrix.multiplyMM(screenProjectionMatrix, 0, screenOrthoMatrix, 0, transform, 0)

        // 3. currentWorldToViewMatrix: maps canvas world coordinates -> view pixels
        computeWorldToViewMatrix(
            currentWorldToViewMatrix,
            width.toFloat(),
            panX, panY, zoomScale, rotationDegrees, isFlippedHorizontal
        )

        // 4. Final MVP: world coordinates -> view pixels -> buffer NDC
        Matrix.multiplyMM(frontBufferMvpMatrix, 0, screenProjectionMatrix, 0, currentWorldToViewMatrix, 0)

        val hasRawSegments = param.rawSegments != null && param.rawSegmentCount > 0
        val hasPredictedSegments = param.predictedSegments != null && param.predictedSegmentCount > 0
        val hasRawDabs = param.rawDabs != null && param.rawDabCount > 0
        val hasListDabs = param.dabs.isNotEmpty()
        var shaderAlreadyBound = false
        if (param.clearBeforeDraw) {
            activeConfirmedSegCount = 0
            hasLastPrediction = false
            if (!hasRawSegments && !hasPredictedSegments && !hasRawDabs && !hasListDabs) {
                GLES30.glClearColor(0.0f, 0.0f, 0.0f, 0.0f)
                GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                return
            }
            // Prime the front buffer from cached FBO in a single quad when valid, avoiding full-scene re-draw on every ACTION_DOWN
            if (!blitOrRefreshCommittedFbo(width, height, bufferInfo.width, bufferInfo.height, screenProjectionMatrix, allowInteractiveWarp = false)) {
                renderSceneBackground(
                    width.toFloat(),
                    height.toFloat(),
                    frontBufferMvpMatrix,
                    currentWorldToViewMatrix
                )
            }
        } else if (hasLastPrediction) {
            // Erase only the tiny dirty scissor rect around the previous frame's predicted tip before drawing new segments
            shaderAlreadyBound = restorePredictionScissorPatch(width, height, bufferInfo.width, bufferInfo.height, transform)
        }

        if (!hasRawSegments && !hasPredictedSegments && !hasRawDabs && !hasListDabs) return

        val shader = graphiteShader ?: return

        val pktTone = param.tone ?: currentTone
        val pktColorRgb = param.colorRgb ?: currentColorRgb
        val pktBaseWidth = param.baseWidth ?: currentBaseWidth
        val pktIsInk = param.isInk ?: isCurrentInk
        val pktIsHighlighter = param.isHighlighter ?: isCurrentHighlighter
        val inkCfg = inkBleedConfig
        val darkMode = isDarkMode

        GLES30.glEnable(GLES30.GL_BLEND)
        if (pktIsInk) {
            if (darkMode) {
                GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            } else {
                GLES30.glBlendFunc(GLES30.GL_DST_COLOR, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            }
        } else {
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        }

        if (!shaderAlreadyBound) {
            applyInkShaderParams(inkCfg)
            shader.invertColors = darkMode
            shader.use(frontBufferMvpMatrix, noiseTextureId)
        }

        if (hasRawSegments) {
            val segs = param.rawSegments!!
            val count = param.rawSegmentCount
            appendConfirmedFrontSegments(segs, count)
            val targetBuf = getFrontBuffer(count * 6)
            val mesh = StrokeTessellator.tessellateRawSegments(
                segs,
                count,
                pktTone,
                pktBaseWidth,
                targetBuf,
                colorRgb = pktColorRgb,
                isInk = pktIsInk,
                isHighlighter = pktIsHighlighter,
                targetDirectByteBuffer = frontBufferDirectByteBuffer,
                quadMarginRatio = inkCfg.quadMarginRatio
            )
            shader.renderMesh(mesh.vertexBuffer, mesh.vertexCount)
        } else if (hasRawDabs) {
            val targetBuf = getFrontBuffer(param.rawDabCount * 6)
            val mesh = StrokeTessellator.tessellateRawDabs(
                param.rawDabs!!,
                param.rawDabCount,
                pktTone,
                pktBaseWidth,
                targetBuf,
                colorRgb = pktColorRgb,
                isInk = pktIsInk,
                isHighlighter = pktIsHighlighter
            )
            shader.renderMesh(mesh.vertexBuffer, mesh.vertexCount)
        } else if (hasListDabs) {
            val targetBuf = getFrontBuffer(param.dabs.size * 6)
            val mesh = StrokeTessellator.tessellateDabs(
                param.dabs,
                pktTone,
                pktBaseWidth,
                targetBuf,
                colorRgb = pktColorRgb,
                isInk = pktIsInk,
                isHighlighter = pktIsHighlighter
            )
            shader.renderMesh(mesh.vertexBuffer, mesh.vertexCount)
        }

        if (hasPredictedSegments) {
            val predSegs = param.predictedSegments!!
            val predCount = param.predictedSegmentCount
            updateLastPredictionWorldBounds(predSegs, predCount)
            val predBuf = getFrontBuffer(predCount * 6)
            val predMesh = StrokeTessellator.tessellateRawSegments(
                predSegs,
                predCount,
                pktTone,
                pktBaseWidth,
                predBuf,
                colorRgb = pktColorRgb,
                isInk = pktIsInk,
                isHighlighter = pktIsHighlighter,
                targetDirectByteBuffer = frontBufferDirectByteBuffer,
                quadMarginRatio = inkCfg.quadMarginRatio
            )
            shader.renderMesh(predMesh.vertexBuffer, predMesh.vertexCount)
        }
    }

    private fun appendConfirmedFrontSegments(segments: FloatArray, count: Int) {
        val needed = (activeConfirmedSegCount + count) * 16
        if (needed > activeConfirmedSegments.size) {
            var newCap = activeConfirmedSegments.size * 2
            while (newCap < needed) newCap *= 2
            activeConfirmedSegments = activeConfirmedSegments.copyOf(newCap)
        }
        System.arraycopy(segments, 0, activeConfirmedSegments, activeConfirmedSegCount * 16, count * 16)
        activeConfirmedSegCount += count
    }

    private fun updateLastPredictionWorldBounds(segments: FloatArray, count: Int) {
        val margin = inkBleedConfig.quadMarginRatio
        val maxAniso = if (isCurrentHighlighter || isCurrentInk) 1.0f else 2.25f
        val pad = when {
            isCurrentHighlighter -> maxOf(currentBaseWidth * 2.5f, 6.0f) + 4.0f
            isCurrentInk -> (currentBaseWidth * 0.5f) * (1.0f + margin) + 4.0f
            else -> maxOf(currentBaseWidth * 0.5f, 0.8f) * maxAniso + 4.0f
        }
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var off = 0
        for (i in 0 until count) {
            val x0 = segments[off]
            val y0 = segments[off + 1]
            val x1 = segments[off + 6]
            val y1 = segments[off + 7]
            if (x0 < minX) minX = x0
            if (x1 < minX) minX = x1
            if (x0 > maxX) maxX = x0
            if (x1 > maxX) maxX = x1
            if (y0 < minY) minY = y0
            if (y1 < minY) minY = y1
            if (y0 > maxY) maxY = y0
            if (y1 > maxY) maxY = y1
            off += 16
        }
        if (minX <= maxX && minY <= maxY) {
            lastPredWorldMinX = minX - pad
            lastPredWorldMinY = minY - pad
            lastPredWorldMaxX = maxX + pad
            lastPredWorldMaxY = maxY + pad
            hasLastPrediction = true
        }
    }

    private fun restorePredictionScissorPatch(
        viewWidth: Int,
        viewHeight: Int,
        bufW: Int,
        bufH: Int,
        transform: FloatArray
    ): Boolean {
        hasLastPrediction = false
        Matrix.multiplyMM(predWorldToBufferMatrix, 0, transform, 0, currentWorldToViewMatrix, 0)

        var bMinX = Float.POSITIVE_INFINITY
        var bMinY = Float.POSITIVE_INFINITY
        var bMaxX = Float.NEGATIVE_INFINITY
        var bMaxY = Float.NEGATIVE_INFINITY
        predCornerWx[0] = lastPredWorldMinX; predCornerWy[0] = lastPredWorldMinY
        predCornerWx[1] = lastPredWorldMaxX; predCornerWy[1] = lastPredWorldMinY
        predCornerWx[2] = lastPredWorldMaxX; predCornerWy[2] = lastPredWorldMaxY
        predCornerWx[3] = lastPredWorldMinX; predCornerWy[3] = lastPredWorldMaxY
        val m = predWorldToBufferMatrix
        for (i in 0 until 4) {
            val bx = m[0] * predCornerWx[i] + m[4] * predCornerWy[i] + m[12]
            val by = m[1] * predCornerWx[i] + m[5] * predCornerWy[i] + m[13]
            if (bx < bMinX) bMinX = bx
            if (by < bMinY) bMinY = by
            if (bx > bMaxX) bMaxX = bx
            if (by > bMaxY) bMaxY = by
        }

        val sx0 = (kotlin.math.floor(bMinX.toDouble()).toInt() - 4).coerceIn(0, bufW)
        val sy0 = (kotlin.math.floor(bMinY.toDouble()).toInt() - 4).coerceIn(0, bufH)
        val sx1 = (kotlin.math.ceil(bMaxX.toDouble()).toInt() + 4).coerceIn(0, bufW)
        val sy1 = (kotlin.math.ceil(bMaxY.toDouble()).toInt() + 4).coerceIn(0, bufH)
        val sw = sx1 - sx0
        val sh = sy1 - sy0
        if (sw <= 0 || sh <= 0) return false

        // Refresh committedFbo BEFORE enabling GL_SCISSOR_TEST so FBO clears/draws cover full viewport
        val fboReady = ensureCommittedFboReady(viewWidth, height = viewHeight, bufW = bufW, bufH = bufH, allowInteractiveWarp = false)

        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        GLES30.glScissor(sx0, sy0, sw, sh)

        if (!fboReady || !blitCommittedFboOnly(screenProjectionMatrix)) {
            renderSceneBackground(viewWidth.toFloat(), viewHeight.toFloat(), frontBufferMvpMatrix, currentWorldToViewMatrix)
        }

        var shaderBound = false
        val shader = graphiteShader
        if (shader != null && activeConfirmedSegCount > 0) {
            val inkCfg = inkBleedConfig
            val maxAniso = if (isCurrentHighlighter || isCurrentInk) 1.0f else 2.25f
            val pad = when {
                isCurrentHighlighter -> maxOf(currentBaseWidth * 2.5f, 6.0f) + 1.0f
                isCurrentInk -> (currentBaseWidth * 0.5f) * (1.0f + inkCfg.quadMarginRatio) + 1.5f
                else -> maxOf(currentBaseWidth * 0.5f, 0.8f) * maxAniso + 1.5f
            }
            // Pre-filter only intersecting segments into a bounded scratch slice so direct buffer
            // allocation stays proportional to the dirty patch instead of total stroke length.
            val maxPatchSegs = 1024
            var patchCount = 0
            var srcOff = 0
            for (i in 0 until activeConfirmedSegCount) {
                val x0 = activeConfirmedSegments[srcOff]
                val y0 = activeConfirmedSegments[srcOff + 1]
                val x1 = activeConfirmedSegments[srcOff + 6]
                val y1 = activeConfirmedSegments[srcOff + 7]
                if (maxOf(x0, x1) + pad >= lastPredWorldMinX && minOf(x0, x1) - pad <= lastPredWorldMaxX &&
                    maxOf(y0, y1) + pad >= lastPredWorldMinY && minOf(y0, y1) - pad <= lastPredWorldMaxY
                ) {
                    if (patchCount >= maxPatchSegs) break
                    System.arraycopy(activeConfirmedSegments, srcOff, patchRawSegments, patchCount * 16, 16)
                    patchCount++
                }
                srcOff += 16
            }
            if (patchCount > 0) {
                GLES30.glEnable(GLES30.GL_BLEND)
                if (isCurrentInk && !isDarkMode) {
                    GLES30.glBlendFunc(GLES30.GL_DST_COLOR, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                } else {
                    GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                }
                applyInkShaderParams(inkCfg)
                shader.invertColors = isDarkMode
                shader.use(frontBufferMvpMatrix, noiseTextureId)
                shaderBound = true
                val targetBuf = getFrontBuffer(patchCount * 6)
                val mesh = StrokeTessellator.tessellateRawSegmentsInRect(
                    patchRawSegments,
                    patchCount,
                    lastPredWorldMinX,
                    lastPredWorldMinY,
                    lastPredWorldMaxX,
                    lastPredWorldMaxY,
                    currentTone,
                    currentBaseWidth,
                    targetBuf,
                    frontBufferDirectByteBuffer,
                    colorRgb = currentColorRgb,
                    isInk = isCurrentInk,
                    isHighlighter = isCurrentHighlighter,
                    quadMarginRatio = inkCfg.quadMarginRatio
                )
                if (mesh.vertexCount > 0) {
                    shader.renderMesh(mesh.vertexBuffer, mesh.vertexCount)
                }
            }
        }

        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        return shaderBound
    }

    override fun onDrawMultiBufferedLayer(
        eglManager: EGLManager,
        width: Int,
        height: Int,
        bufferInfo: BufferInfo,
        transform: FloatArray,
        params: Collection<FrontBufferPacket>
    ) {
        currentViewWidth = width.toFloat()
        currentViewHeight = height.toFloat()
        ensureGlInitialized(width, height)

        val shader = graphiteShader ?: return

        // 1. Direct bind to target screen buffer (SurfaceFlinger front-buffered swapchain)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bufferInfo.frameBufferId)
        GLES30.glViewport(0, 0, bufferInfo.width, bufferInfo.height)

        // 2. Compute screen projection & world-to-view matrices
        Matrix.orthoM(screenOrthoMatrix, 0, 0f, bufferInfo.width.toFloat(), 0f, bufferInfo.height.toFloat(), -1f, 1f)
        Matrix.multiplyMM(screenProjectionMatrix, 0, screenOrthoMatrix, 0, transform, 0)

        computeWorldToViewMatrix(
            currentWorldToViewMatrix,
            width.toFloat(),
            panX, panY, zoomScale, rotationDegrees, isFlippedHorizontal
        )

        Matrix.multiplyMM(directScreenMvpMatrix, 0, screenProjectionMatrix, 0, currentWorldToViewMatrix, 0)

        if (!blitOrRefreshCommittedFbo(width, height, bufferInfo.width, bufferInfo.height, screenProjectionMatrix, allowInteractiveWarp = isInteractiveGesture)) {
            renderSceneBackground(
                width.toFloat(),
                height.toFloat(),
                directScreenMvpMatrix,
                currentWorldToViewMatrix
            )
            isFboDirty = true
        }

        // 5. Render lasso-selected strokes directly with real-time translation offset
        val selStrokesSnap = selectedStrokesSnapshot
        if (selStrokesSnap.isNotEmpty()) {
            computeWorldToViewMatrix(
                selectionWorldToViewMatrix,
                width.toFloat(),
                panX, panY, zoomScale, rotationDegrees, isFlippedHorizontal,
                worldOffsetX = selectionDragDx,
                worldOffsetY = selectionDragDy
            )
            Matrix.multiplyMM(selectionMvpMatrix, 0, screenProjectionMatrix, 0, selectionWorldToViewMatrix, 0)
            val inkCfg = inkBleedConfig
            val darkMode = isDarkMode
            // BlitShader.blit(..., enableBlend = false) disables GL_BLEND; re-enable before selected strokes
            GLES30.glEnable(GLES30.GL_BLEND)
            applyInkShaderParams(inkCfg)
            shader.invertColors = darkMode
            shader.use(selectionMvpMatrix, noiseTextureId)
            val selHighlighters = selStrokesSnap.filter { it.isHighlighter }
            val selPencils = selStrokesSnap.filter { !it.isHighlighter && !it.isInk }
            val selPens = selStrokesSnap.filter { !it.isHighlighter && it.isInk }
            if (selHighlighters.isNotEmpty()) {
                GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                highlighterStore.renderStrokesDirect(shader, selHighlighters, ::getOrCreateMesh)
            }
            if (selPencils.isNotEmpty()) {
                GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                pencilStore.renderStrokesDirect(shader, selPencils, ::getOrCreateMesh)
            }
            if (selPens.isNotEmpty()) {
                if (darkMode) {
                    GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                } else {
                    GLES30.glBlendFunc(GLES30.GL_DST_COLOR, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                }
                penStore.renderStrokesDirect(shader, selPens, ::getOrCreateMesh)
            }
        }
    }

    private fun ensureCommittedFboReady(
        viewWidth: Int,
        height: Int,
        bufW: Int,
        bufH: Int,
        allowInteractiveWarp: Boolean
    ): Boolean {
        val fbo = committedFbo ?: return false
        if (fbo.fboId == 0 || fbo.width <= 0 || fbo.height <= 0 || viewWidth <= 0 || height <= 0) {
            return false
        }
        if (!canBlitCommittedFbo(fbo, viewWidth, height, allowInteractiveWarp)) {
            renderCommittedFbo(viewWidth, height)
            GLES30.glViewport(0, 0, bufW, bufH)
            if (isFboDirty || !Matrix.invertM(invFboWorldToViewMatrix, 0, fboWorldToViewMatrix, 0)) {
                return false
            }
        }
        return true
    }

    private fun blitCommittedFboOnly(targetScreenProjection: FloatArray): Boolean {
        val fbo = committedFbo ?: return false
        val blit = blitShader ?: return false
        if (fbo.fboId == 0 || fboRenderedWidth <= 0 || fboRenderedHeight <= 0) return false

        val offsetX = (fbo.width - fboRenderedWidth) * 0.5f
        val offsetY = (fbo.height - fboRenderedHeight) * 0.5f

        Matrix.multiplyMM(affineMatrix, 0, currentWorldToViewMatrix, 0, invFboWorldToViewMatrix, 0)
        Matrix.multiplyMM(finalBlitMatrix, 0, targetScreenProjection, 0, affineMatrix, 0)

        blit.blit(
            textureId = fbo.textureId,
            transformMatrix = finalBlitMatrix,
            x0 = -offsetX,
            y0 = -offsetY,
            x1 = fboRenderedWidth.toFloat() + offsetX,
            y1 = fboRenderedHeight.toFloat() + offsetY,
            enableBlend = false
        )
        return true
    }

    /**
     * Checks whether the cached overscan FBO accurately covers the current viewport and blits it
     * in a single textured quad; otherwise refreshes committedFbo once and blits it.
     * Returns false only if FBO resources, scene generation concurrency, or matrix inversion fail.
     */
    private fun blitOrRefreshCommittedFbo(
        viewWidth: Int,
        viewHeight: Int,
        bufferWidth: Int,
        bufferHeight: Int,
        targetScreenProjection: FloatArray,
        allowInteractiveWarp: Boolean
    ): Boolean {
        if (!ensureCommittedFboReady(viewWidth, viewHeight, bufferWidth, bufferHeight, allowInteractiveWarp)) {
            return false
        }
        return blitCommittedFboOnly(targetScreenProjection)
    }

    private fun canBlitCommittedFbo(
        fbo: FboLayer,
        viewWidth: Int,
        viewHeight: Int,
        allowInteractiveWarp: Boolean
    ): Boolean {
        if (isFboDirty) return false
        if (fboRenderedWidth != viewWidth || fboRenderedHeight != viewHeight) return false
        if (isFlippedHorizontal != fboFlipped) return false

        val fboEffScale = fboZoom * fboPageScale
        val curEffScale = zoomScale * pageScale
        val scaleRatio = if (fboEffScale > 1e-4f) curEffScale / fboEffScale else 1f
        val rotDiff = kotlin.math.abs(rotationDegrees - fboRotation)

        if (!allowInteractiveWarp) {
            // Static / pen-down frame: require pixel-aligned 1:1 match to preserve crisp vector edges
            return scaleRatio in 0.998f..1.002f &&
                rotDiff < 0.01f &&
                kotlin.math.abs(panX - fboPanX) < 0.05f &&
                kotlin.math.abs(panY - fboPanY) < 0.05f &&
                kotlin.math.abs(viewOffsetX - fboViewOffsetX) < 0.05f &&
                kotlin.math.abs(viewOffsetY - fboViewOffsetY) < 0.05f
        }

        // Interactive pan/zoom/fling: reuse overscan FBO within comfortable sharpness & coverage bounds
        if (scaleRatio < 0.65f || scaleRatio > 1.65f) return false
        if (kotlin.math.abs(viewOffsetX - fboViewOffsetX) > 0.5f || kotlin.math.abs(viewOffsetY - fboViewOffsetY) > 0.5f) {
            return false
        }
        if (!Matrix.invertM(invWorldToViewMatrix, 0, currentWorldToViewMatrix, 0)) return false

        // Map current view corners [0..w, 0..h] into fbo view space via (fboWorldToView * inv(currentWorldToView))
        Matrix.multiplyMM(affineMatrix, 0, fboWorldToViewMatrix, 0, invWorldToViewMatrix, 0)

        val offsetX = (fbo.width - fboRenderedWidth) * 0.5f
        val offsetY = (fbo.height - fboRenderedHeight) * 0.5f
        val minAllowedX = -offsetX + 2f
        val maxAllowedX = fboRenderedWidth.toFloat() + offsetX - 2f
        val minAllowedY = -offsetY + 2f
        val maxAllowedY = fboRenderedHeight.toFloat() + offsetY - 2f

        val m00 = affineMatrix[0]
        val m01 = affineMatrix[4]
        val m03 = affineMatrix[12]
        val m10 = affineMatrix[1]
        val m11 = affineMatrix[5]
        val m13 = affineMatrix[13]

        val vw = viewWidth.toFloat()
        val vh = viewHeight.toFloat()

        for (cornerIdx in 0 until 4) {
            val sx = if (cornerIdx == 1 || cornerIdx == 2) vw else 0f
            val sy = if (cornerIdx >= 2) vh else 0f
            val fx = m00 * sx + m01 * sy + m03
            val fy = m10 * sx + m11 * sy + m13
            if (fx < minAllowedX || fx > maxAllowedX || fy < minAllowedY || fy > maxAllowedY) {
                return false
            }
        }
        return true
    }

    /**
     * Re-renders all visible committed strokes into the committedFbo layer at current camera transform.
     */
    fun renderCommittedFbo(width: Int, height: Int) {
        val fbo = committedFbo ?: return
        val shader = graphiteShader ?: return

        // Capture generation and immutable camera snapshot BEFORE rendering so concurrent UI updates cannot tear FBO metadata
        val renderStartGen = sceneGeneration.get()
        val cam = CameraSnapshot(
            panX = panX,
            panY = panY,
            viewOffsetX = viewOffsetX,
            viewOffsetY = viewOffsetY,
            zoomScale = zoomScale,
            pageScale = pageScale,
            rotationDegrees = rotationDegrees,
            isFlippedHorizontal = isFlippedHorizontal
        )

        val offsetX = (fbo.width - width) * 0.5f
        val offsetY = (fbo.height - height) * 0.5f

        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        fbo.bind()
        fbo.clearColor(paperColor.r, paperColor.g, paperColor.b, paperColor.a)

        Matrix.orthoM(
            fboOrthoMatrix, 0,
            -offsetX, width.toFloat() + offsetX,
            -offsetY, height.toFloat() + offsetY,
            -1f, 1f
        )

        computeWorldToViewMatrix(
            fboWorldToViewMatrix,
            width.toFloat(),
            cam.panX, cam.panY, cam.zoomScale, cam.rotationDegrees, cam.isFlippedHorizontal,
            offsetX = cam.viewOffsetX,
            offsetY = cam.viewOffsetY,
            pScale = cam.pageScale
        )

        Matrix.multiplyMM(fboMvpMatrix, 0, fboOrthoMatrix, 0, fboWorldToViewMatrix, 0)

        // Compute visible world bounds for frustum culling
        var visMinX = Float.POSITIVE_INFINITY
        var visMinY = Float.POSITIVE_INFINITY
        var visMaxX = Float.NEGATIVE_INFINITY
        var visMaxY = Float.NEGATIVE_INFINITY

        if (Matrix.invertM(invFboWorldToViewMatrix, 0, fboWorldToViewMatrix, 0)) {
            val x0 = -offsetX
            val y0 = -offsetY
            val x1 = width.toFloat() + offsetX
            val y1 = height.toFloat() + offsetY

            corners[0] = x0; corners[1] = y0
            corners[2] = x1; corners[3] = y0
            corners[4] = x1; corners[5] = y1
            corners[6] = x0; corners[7] = y1

            cornerIn[2] = 0f
            cornerIn[3] = 1f
            for (ci in 0 until 4) {
                cornerIn[0] = corners[ci * 2]
                cornerIn[1] = corners[ci * 2 + 1]
                Matrix.multiplyMV(cornerOut, 0, invFboWorldToViewMatrix, 0, cornerIn, 0)
                val invW = 1.0f / cornerOut[3]
                val wx = cornerOut[0] * invW
                val wy = cornerOut[1] * invW
                if (wx < visMinX) visMinX = wx
                if (wy < visMinY) visMinY = wy
                if (wx > visMaxX) visMaxX = wx
                if (wy > visMaxY) visMaxY = wy
            }
            val margin = 64f
            visMinX -= margin
            visMinY -= margin
            visMaxX += margin
            visMaxY += margin
        } else {
            visMinX = Float.NEGATIVE_INFINITY
            visMinY = Float.NEGATIVE_INFINITY
            visMaxX = Float.POSITIVE_INFINITY
            visMaxY = Float.POSITIVE_INFINITY
        }

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        // Render procedural background grid into FBO
        if (gridConfig.enabled) {
            if (Matrix.invertM(invFboMvpMatrix, 0, fboMvpMatrix, 0)) {
                gridRenderer.draw(
                    invFboMvpMatrix,
                    paperColor,
                    gridConfig,
                    zoomScale * pageScale
                )
            }
        }

        if (showPageSeparators) {
            pageSeparatorRenderer.draw(
                fboMvpMatrix,
                visMinY, visMaxY,
                paperColor,
                basePageWidth,
                worldPageHeight
            )
        }

        // Render inserted images directly on paper, beneath strokes
        val imgsSnap = imagesSnapshot
        val selIdsSnap = selectedStrokeIdsSnapshot
        if (imgsSnap.isNotEmpty()) {
            val visibleImages = imgsSnap.filter { img ->
                val halfW = img.width * 0.5f
                val halfH = img.height * 0.5f
                img.centerX + halfW >= visMinX && img.centerX - halfW <= visMaxX &&
                img.centerY + halfH >= visMinY && img.centerY - halfH <= visMaxY
            }.sortedBy { it.zIndex }
            imageQuadRenderer.render(
                visibleImages,
                fboMvpMatrix,
                context,
                allowSyncDecode = false,
                onTextureReady = {
                    markDirty()
                    onAsyncAssetReady?.invoke()
                }
            )
        }

        val inkCfg = inkBleedConfig
        val darkMode = isDarkMode
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        applyInkShaderParams(inkCfg)
        shader.invertColors = darkMode
        shader.use(fboMvpMatrix, noiseTextureId)


        // Render visible highlighters first
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        highlighterStore.renderVisibleChunks(
            shader,
            visMinX, visMinY, visMaxX, visMaxY,
            selIdsSnap,
            ::getOrCreateMesh
        )
        // Render visible graphite pencil strokes (standard alpha blending, NO subtractive multiply!)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        pencilStore.renderVisibleChunks(
            shader,
            visMinX, visMinY, visMaxX, visMaxY,
            selIdsSnap,
            ::getOrCreateMesh
        )
        // Render visible fountain pen strokes with subtractive multiply
        if (darkMode) {
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        } else {
            GLES30.glBlendFunc(GLES30.GL_DST_COLOR, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        }
        penStore.renderVisibleChunks(
            shader,
            visMinX, visMinY, visMaxX, visMaxY,
            selIdsSnap,
            ::getOrCreateMesh
        )

        fbo.unbind()

        fboPanX = cam.panX
        fboPanY = cam.panY
        fboViewOffsetX = cam.viewOffsetX
        fboViewOffsetY = cam.viewOffsetY
        fboZoom = cam.zoomScale
        fboPageScale = cam.pageScale
        fboRotation = cam.rotationDegrees
        fboFlipped = cam.isFlippedHorizontal
        fboRenderedWidth = width
        fboRenderedHeight = height
        fboRenderedGeneration = renderStartGen
    }

    // Pre-allocated direct buffer for 5x5 pixel sampling (100 bytes, allocated once)
    private val sampleBuffer: ByteBuffer = ByteBuffer.allocateDirect(5 * 5 * 4).order(ByteOrder.nativeOrder())
    private val prevFboBinding = IntArray(1)
    private val pixelR = IntArray(25)
    private val pixelG = IntArray(25)
    private val pixelB = IntArray(25)
    private val kernelWeights = floatArrayOf(
        0.125f, 0.25f, 0.5f, 0.25f, 0.125f,
        0.25f,  1.0f,  2.0f, 1.0f,  0.25f,
        0.5f,   2.0f,  4.0f, 2.0f,  0.5f,
        0.25f,  1.0f,  2.0f, 1.0f,  0.25f,
        0.125f, 0.25f, 0.5f, 0.25f, 0.125f
    )

    /**
     * Reads a 5x5 window of actual rendered pixels from committedFbo around the given screen coordinates,
     * computing the optical average color visible to the user.
     * Uses distance-weighted pigment discrimination to prevent thin lines and shading from being diluted by paper.
     * Must be called on the GL thread where the OpenGL context is current.
     */
    fun sampleRenderedPixel(screenX: Float, screenY: Float, viewWidth: Int, viewHeight: Int): Long {
        val curCtx = android.opengl.EGL14.eglGetCurrentContext()
        if (curCtx == null || curCtx == android.opengl.EGL14.EGL_NO_CONTEXT) {
            android.util.Log.e("SketchCanvasRenderer", "sampleRenderedPixel: EGL context is NOT current!")
            return paperColor.colorHex
        }

        ensureGlInitialized(viewWidth, viewHeight)
        val fbo = committedFbo ?: return paperColor.colorHex
        if (fbo.fboId == 0 || fbo.width <= 0 || fbo.height <= 0) {
            return paperColor.colorHex
        }

        // If FBO is dirty or camera drifted, re-render FBO immediately so committedFbo matches display 1:1
        val panDx = kotlin.math.abs(panX - fboPanX)
        val panDy = kotlin.math.abs(panY - fboPanY)
        val offsetDx = kotlin.math.abs(viewOffsetX - fboViewOffsetX)
        val offsetDy = kotlin.math.abs(viewOffsetY - fboViewOffsetY)
        val zoomDrift = if (fboZoom > 0f) kotlin.math.abs(zoomScale - fboZoom) / fboZoom else 0f
        val rotDrift = kotlin.math.abs(rotationDegrees - fboRotation)
        val flipChanged = isFlippedHorizontal != fboFlipped

        if (isFboDirty || flipChanged || panDx > 0.5f || panDy > 0.5f || offsetDx > 0.5f || offsetDy > 0.5f || zoomDrift > 0.001f || rotDrift > 0.05f) {
            renderCommittedFbo(viewWidth, viewHeight)
        }

        val offsetX = (fbo.width - viewWidth) * 0.5f
        val offsetY = (fbo.height - viewHeight) * 0.5f

        val centerGlX = (screenX + offsetX).toInt()
        val centerGlY = (screenY + offsetY).toInt()

        val sampleSize = 5
        val halfSize = sampleSize / 2
        val x0 = (centerGlX - halfSize).coerceIn(0, fbo.width - sampleSize)
        val y0 = (centerGlY - halfSize).coerceIn(0, fbo.height - sampleSize)

        GLES30.glGetIntegerv(GLES30.GL_FRAMEBUFFER_BINDING, prevFboBinding, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo.fboId)

        sampleBuffer.position(0)
        GLES30.glReadPixels(x0, y0, sampleSize, sampleSize, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, sampleBuffer)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, prevFboBinding[0])

        val paperR = (paperColor.r * 255f + 0.5f).toInt()
        val paperG = (paperColor.g * 255f + 0.5f).toInt()
        val paperB = (paperColor.b * 255f + 0.5f).toInt()

        sampleBuffer.position(0)
        for (i in 0 until 25) {
            pixelR[i] = sampleBuffer.get().toInt() and 0xFF
            pixelG[i] = sampleBuffer.get().toInt() and 0xFF
            pixelB[i] = sampleBuffer.get().toInt() and 0xFF
            sampleBuffer.get() // skip alpha
        }

        // Center pixel (directly under pen/reticle) is at row 2, col 2: index = 12
        val centerIndex = 12
        val centerR = pixelR[centerIndex]
        val centerG = pixelG[centerIndex]
        val centerB = pixelB[centerIndex]

        val centerDistToPaper = kotlin.math.abs(centerR - paperR) +
                kotlin.math.abs(centerG - paperG) +
                kotlin.math.abs(centerB - paperB)

        var pigmentCount = 0
        for (i in 0 until 25) {
            val d = kotlin.math.abs(pixelR[i] - paperR) +
                    kotlin.math.abs(pixelG[i] - paperG) +
                    kotlin.math.abs(pixelB[i] - paperB)
            if (d > 15) {
                pigmentCount++
            }
        }

        // If pen is on bare paper and no pigment cluster in 5x5 window, return paper color
        if (centerDistToPaper <= 15 && pigmentCount < 3) {
            return paperColor.colorHex
        }

        // Threshold to ignore bare paper gaps in textured pencil shading or surrounding thin lines
        val paperThreshold = if (centerDistToPaper > 20) 12 else 6

        var totalWeight = 0f
        var sumR = 0f
        var sumG = 0f
        var sumB = 0f

        for (i in 0 until 25) {
            val distToPaper = kotlin.math.abs(pixelR[i] - paperR) +
                    kotlin.math.abs(pixelG[i] - paperG) +
                    kotlin.math.abs(pixelB[i] - paperB)

            // Include pigment pixels with kernel weights, excluding bare paper background
            if (distToPaper >= paperThreshold) {
                val w = kernelWeights[i]
                sumR += pixelR[i] * w
                sumG += pixelG[i] * w
                sumB += pixelB[i] * w
                totalWeight += w
            }
        }

        if (totalWeight <= 0f) {
            return paperColor.colorHex
        }

        val avgR = (sumR / totalWeight + 0.5f).toInt().coerceIn(0, 255)
        val avgG = (sumG / totalWeight + 0.5f).toInt().coerceIn(0, 255)
        val avgB = (sumB / totalWeight + 0.5f).toInt().coerceIn(0, 255)

        return 0xFF000000L or (avgR.toLong() shl 16) or (avgG.toLong() shl 8) or avgB.toLong()
    }

    fun cleanup() {
        val curCtx = android.opengl.EGL14.eglGetCurrentContext()
        val hasContext = curCtx != null && curCtx != android.opengl.EGL14.EGL_NO_CONTEXT
        if (hasContext) {
            graphiteShader?.cleanup()
            blitShader?.cleanup()
            committedFbo?.cleanup()
            pageSeparatorRenderer.cleanup()
            gridRenderer.destroyGl()
            if (noiseTextureId != 0) {
                GLES30.glDeleteTextures(1, intArrayOf(noiseTextureId), 0)
            }
            highlighterStore.cleanup()
            pencilStore.cleanup()
            penStore.cleanup()
            imageQuadRenderer.cleanup()
        } else {
            pageSeparatorRenderer.resetGlHandles()
            gridRenderer.resetGlHandles()
            imageQuadRenderer.releaseWithoutGl()
            highlighterStore.resetGlHandles()
            pencilStore.resetGlHandles()
            penStore.resetGlHandles()
        }
        graphiteShader = null
        blitShader = null
        committedFbo = null
        noiseTextureId = 0
        lastEglContext = null
        frontBufferDirectByteBuffer = null
        frontBufferFloatBuffer = null
        meshCache.clear()
        isGlInitialized = false
        cachedMaxTexDim = 4096
        lastInitViewWidth = 0
        lastInitViewHeight = 0
    }

}

