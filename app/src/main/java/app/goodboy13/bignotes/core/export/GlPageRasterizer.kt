package app.goodboy13.bignotes.core.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.opengl.*
import app.goodboy13.bignotes.core.geometry.StrokeTessellator
import app.goodboy13.bignotes.core.gl.GraphiteShader
import app.goodboy13.bignotes.core.gl.NoiseTextureGenerator
import app.goodboy13.bignotes.core.model.InkBleedConfig
import app.goodboy13.bignotes.core.model.Stroke
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.roundToInt

/**
 * Headless, offscreen OpenGL ES 3.0 page rasterizer for high-resolution 300 DPI PDF export.
 * Renders notes using the exact GPU GraphiteShader (with 10% ink dilution, outward capillary bleed,
 * and continuous paper tooth noise) into an offscreen FBO, guaranteeing 100% visual parity
 * with the on-screen canvas.
 */
class GlPageRasterizer(
    private val context: Context,
    private val inkBleedConfig: InkBleedConfig = InkBleedConfig.DEFAULT
) : AutoCloseable {

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var shader: GraphiteShader? = null
    private var noiseTextureId: Int = 0
    private var imageQuadRenderer: app.goodboy13.bignotes.core.gl.ImageQuadRenderer? = null

    private var fboId: Int = 0
    private var fboTextureId: Int = 0
    private var fboWidth: Int = 0
    private var fboHeight: Int = 0

    private val mvpMatrix = FloatArray(16)
    private var directMeshBuffer: FloatBuffer = ByteBuffer.allocateDirect(128 * 1024 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    private var readbackBuffer: ByteBuffer? = null

    private var maxTextureSize: Int = 2048

    init {
        try {
            initEgl()
            initGl()
        } catch (t: Throwable) {
            close()
            throw t
        }
    }

    private fun initEgl() {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) {
            throw RuntimeException("EGL14: Failed to get default display")
        }

        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
            throw RuntimeException("EGL14: Failed to initialize display")
        }

        val configAttribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_NONE
        )

        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
            throw RuntimeException("EGL14: Failed to choose GLES3 config")
        }
        val eglConfig = configs[0]!!

        val contextAttribs = intArrayOf(
            EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
            EGL14.EGL_NONE
        )
        eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
        if (eglContext == EGL14.EGL_NO_CONTEXT) {
            throw RuntimeException("EGL14: Failed to create GLES3 context")
        }

        val pbufferAttribs = intArrayOf(
            EGL14.EGL_WIDTH, 1,
            EGL14.EGL_HEIGHT, 1,
            EGL14.EGL_NONE
        )
        eglSurface = EGL14.eglCreatePbufferSurface(eglDisplay, eglConfig, pbufferAttribs, 0)
        if (eglSurface == EGL14.EGL_NO_SURFACE) {
            throw RuntimeException("EGL14: Failed to create pbuffer surface")
        }

        if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
            throw RuntimeException("EGL14: Failed to make context current on export thread")
        }
    }

    private fun initGl() {
        val s = GraphiteShader(context)
        s.init()
        s.bleedRatio = inkBleedConfig.bleedRatio
        s.bleedPower = inkBleedConfig.bleedPower
        s.coreShiftRatio = inkBleedConfig.coreShiftRatio
        s.bleedBaseOpacity = inkBleedConfig.bleedBaseOpacity
        s.aaWidth = inkBleedConfig.aaWidth
        s.paperGrainMix = inkBleedConfig.paperGrainMix
        s.inkDilution = inkBleedConfig.inkDilution
        s.fiberFeathering = inkBleedConfig.fiberFeathering
        s.meniscusRim = inkBleedConfig.meniscusRim
        s.chromaHalo = inkBleedConfig.chromaHalo
        shader = s

        val maxTex = IntArray(1)
        GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, maxTex, 0)
        maxTextureSize = if (maxTex[0] > 0) maxTex[0] else 2048

        noiseTextureId = NoiseTextureGenerator.createPaperToothTexture()
        // ImageQuadRenderer is initialized lazily only when a page partition actually renders images
    }

    private fun ensureFbo(width: Int, height: Int) {
        if (fboId != 0 && fboWidth >= width && fboHeight >= height) return

        cleanupFbo()

        fboWidth = width
        fboHeight = height

        val fbos = IntArray(1)
        GLES30.glGenFramebuffers(1, fbos, 0)
        fboId = fbos[0]

        val textures = IntArray(1)
        GLES30.glGenTextures(1, textures, 0)
        fboTextureId = textures[0]

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fboTextureId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        while (GLES30.glGetError() != GLES30.GL_NO_ERROR) {
            // drain prior errors
        }
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8,
            fboWidth, fboHeight, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null
        )
        val texErr = GLES30.glGetError()
        if (texErr != GLES30.GL_NO_ERROR) {
            cleanupFbo()
            throw RuntimeException("GlPageRasterizer: glTexImage2D failed with error $texErr (${fboWidth}x${fboHeight})")
        }

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D, fboTextureId, 0
        )

        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            cleanupFbo()
            throw RuntimeException("GlPageRasterizer: FBO incomplete status $status")
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun getDirectMeshBuffer(requiredFloats: Int): FloatBuffer {
        if (directMeshBuffer.capacity() < requiredFloats) {
            val newCap = maxOf(directMeshBuffer.capacity() * 2, requiredFloats + 4096)
            directMeshBuffer = ByteBuffer.allocateDirect(newCap * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
        }
        directMeshBuffer.clear()
        return directMeshBuffer
    }

    private fun getReadbackBuffer(requiredBytes: Int): ByteBuffer {
        val current = readbackBuffer
        if (current == null || current.capacity() < requiredBytes) {
            val newBuf = ByteBuffer.allocateDirect(requiredBytes).order(ByteOrder.nativeOrder())
            readbackBuffer = newBuf
            return newBuf
        }
        current.clear()
        return current
    }

    /**
     * Renders a partition page of strokes at 300 DPI directly onto the target PDF page Canvas.
     * Divides the page into two vertical memory-safe tiles to guarantee compatibility across
     * all GPU texture limit constraints.
     */
    fun renderPagePartition(
        pageCanvas: Canvas,
        partition: PdfPagePartition,
        pageFormat: PageFormat,
        colorResolver: (Stroke) -> Int,
        filterStroke: (Stroke) -> Boolean = { true },
        clearWhite: Boolean = true,
        images: List<app.goodboy13.bignotes.core.model.CanvasImage> = emptyList(),
        marginPt: Float = PdfPagePaginator.MARGIN_PT
    ) {
        val usableWidthPt = pageFormat.widthPt - (2 * marginPt)
        val usableHeightPt = pageFormat.heightPt - (2 * marginPt)
        val scale = usableWidthPt / PdfPagePaginator.CANONICAL_WIDTH

        val worldMarginX = marginPt / scale
        val worldMarginY = marginPt / scale

        val pageWorldLeft = -worldMarginX
        val pageWorldRight = PdfPagePaginator.CANONICAL_WIDTH + worldMarginX
        val pageWorldTop = partition.worldTopY - worldMarginY
        val pageWorldBottom = pageWorldTop + (pageFormat.heightPt / scale)

        // 300 DPI raster scale: 300 / 72 = 4.166667
        val dpiScale = 300f / 72f
        val pagePixelWidth = (pageFormat.widthPt * dpiScale).roundToInt().coerceAtLeast(1)
        val pagePixelHeight = (pageFormat.heightPt * dpiScale).roundToInt().coerceAtLeast(1)
        // 2D tile grid keeps every FBO strictly <= min(GL_MAX_TEXTURE_SIZE, 1024) px (~4 MB per tile)
        val maxTileDim = minOf(maxTextureSize, 1024).coerceAtLeast(256)
        val numCols = (pagePixelWidth + maxTileDim - 1) / maxTileDim
        val numRows = (pagePixelHeight + maxTileDim - 1) / maxTileDim
        val pageWorldWidth = pageWorldRight - pageWorldLeft
        val pageWorldHeightSpan = pageWorldBottom - pageWorldTop

        val targetStrokes = partition.strokes.filter(filterStroke).sortedBy { if (it.isHighlighter) 0 else if (!it.isInk && !it.tone.isInk) 1 else 2 }

        for (row in 0 until numRows) {
            val tileTopPx = row * maxTileDim
            val tileBottomPx = minOf(pagePixelHeight, (row + 1) * maxTileDim)
            val tileHeightPx = tileBottomPx - tileTopPx
            if (tileHeightPx <= 0) continue

            val tileTopFrac = tileTopPx.toFloat() / pagePixelHeight.toFloat()
            val tileBottomFrac = tileBottomPx.toFloat() / pagePixelHeight.toFloat()
            val tileTopPt = tileTopFrac * pageFormat.heightPt.toFloat()
            val tileBottomPt = tileBottomFrac * pageFormat.heightPt.toFloat()
            val tileWorldTop = pageWorldTop + tileTopFrac * pageWorldHeightSpan
            val tileWorldBottom = pageWorldTop + tileBottomFrac * pageWorldHeightSpan

            for (col in 0 until numCols) {
                val tileLeftPx = col * maxTileDim
                val tileRightPx = minOf(pagePixelWidth, (col + 1) * maxTileDim)
                val tileWidthPx = tileRightPx - tileLeftPx
                if (tileWidthPx <= 0) continue

                val tileLeftFrac = tileLeftPx.toFloat() / pagePixelWidth.toFloat()
                val tileRightFrac = tileRightPx.toFloat() / pagePixelWidth.toFloat()
                val tileLeftPt = tileLeftFrac * pageFormat.widthPt.toFloat()
                val tileRightPt = tileRightFrac * pageFormat.widthPt.toFloat()
                val tileWorldLeft = pageWorldLeft + tileLeftFrac * pageWorldWidth
                val tileWorldRight = pageWorldLeft + tileRightFrac * pageWorldWidth

                ensureFbo(tileWidthPx, tileHeightPx)

                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
                GLES30.glViewport(0, 0, tileWidthPx, tileHeightPx)

                if (clearWhite) {
                    GLES30.glClearColor(1.0f, 1.0f, 1.0f, 1.0f)
                    GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                } else {
                    GLES30.glClearColor(0.0f, 0.0f, 0.0f, 0.0f)
                    GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                }

                GLES30.glEnable(GLES30.GL_BLEND)
                GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                GLES30.glBlendEquation(GLES30.GL_FUNC_ADD)

                Matrix.orthoM(
                    mvpMatrix, 0,
                    tileWorldLeft, tileWorldRight,
                    tileWorldTop, tileWorldBottom,
                    -1f, 1f
                )

                if (images.isNotEmpty()) {
                    val tileImages = images.filter { img ->
                        val hw = img.width * 0.5f
                        val hh = img.height * 0.5f
                        val rad = Math.toRadians(img.rotationDegrees.toDouble())
                        val absCos = kotlin.math.abs(kotlin.math.cos(rad)).toFloat()
                        val absSin = kotlin.math.abs(kotlin.math.sin(rad)).toFloat()
                        val rotHalfW = hw * absCos + hh * absSin
                        val rotHalfH = hw * absSin + hh * absCos
                        img.centerX + rotHalfW >= tileWorldLeft && img.centerX - rotHalfW <= tileWorldRight &&
                            img.centerY + rotHalfH >= tileWorldTop && img.centerY - rotHalfH <= tileWorldBottom
                    }.sortedBy { it.zIndex }
                    if (tileImages.isNotEmpty()) {
                        val imgRenderer = imageQuadRenderer ?: app.goodboy13.bignotes.core.gl.ImageQuadRenderer().also {
                        it.initGl()
                        imageQuadRenderer = it
                    }
                    imgRenderer.render(tileImages, mvpMatrix, context, allowSyncDecode = true)
                    }
                }
                GLES30.glEnable(GLES30.GL_BLEND)
                GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)

                val currentShader = shader ?: return
                currentShader.use(mvpMatrix, noiseTextureId)

                for (stroke in targetStrokes) {
                    val pts = stroke.points
                    if (pts.isEmpty()) continue

                    var strokeMinX = Float.MAX_VALUE
                    var strokeMaxX = -Float.MAX_VALUE
                    var strokeMinY = Float.MAX_VALUE
                    var strokeMaxY = -Float.MAX_VALUE
                    for (i in pts.indices) {
                        val p = pts[i]
                        if (p.x < strokeMinX) strokeMinX = p.x
                        if (p.x > strokeMaxX) strokeMaxX = p.x
                        if (p.y < strokeMinY) strokeMinY = p.y
                        if (p.y > strokeMaxY) strokeMaxY = p.y
                    }
                    val margin = stroke.baseWidth * 2.5f + 4.0f
                    if (strokeMaxX < tileWorldLeft - margin || strokeMinX > tileWorldRight + margin ||
                        strokeMaxY < tileWorldTop - margin || strokeMinY > tileWorldBottom + margin
                    ) {
                        continue
                    }

                    val strokeColor = colorResolver(stroke)
                    val mesh = StrokeTessellator.tessellateToCachedMesh(
                        points = stroke.points,
                        tone = stroke.tone,
                        baseWidth = stroke.baseWidth,
                        colorRgb = (strokeColor.toLong() and 0xFFFFFFFFL),
                        isInk = stroke.isInk || stroke.tone.isInk,
                        isHighlighter = stroke.isHighlighter,
                        quadMarginRatio = inkBleedConfig.quadMarginRatio
                    )

                    if (mesh.vertexCount > 0) {
                        val isFountainPen = (stroke.isInk || stroke.tone.isInk) && !stroke.isHighlighter
                        if (isFountainPen && clearWhite) {
                            GLES30.glBlendFunc(GLES30.GL_DST_COLOR, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                        } else {
                            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                        }
                        val buf = getDirectMeshBuffer(mesh.data.size)
                        buf.put(mesh.data, 0, mesh.data.size)
                        buf.position(0)
                        currentShader.renderMesh(buf, mesh.vertexCount)
                    }
                }

                // Read pixels back into Bitmap
                val bufferBytes = tileWidthPx * tileHeightPx * 4
                val readBuf = getReadbackBuffer(bufferBytes)
                GLES30.glReadPixels(0, 0, tileWidthPx, tileHeightPx, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, readBuf)
                readBuf.position(0)

                val tileBitmap = Bitmap.createBitmap(tileWidthPx, tileHeightPx, Bitmap.Config.ARGB_8888)
                try {
                    tileBitmap.copyPixelsFromBuffer(readBuf)
                    val dstRect = RectF(tileLeftPt, tileTopPt, tileRightPt, tileBottomPt)
                    pageCanvas.drawBitmap(tileBitmap, null, dstRect, null)
                } finally {
                    tileBitmap.recycle()
                }
            }
        }

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun cleanupFbo() {
        if (fboTextureId != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(fboTextureId), 0)
            fboTextureId = 0
        }
        if (fboId != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
            fboId = 0
        }
        fboWidth = 0
        fboHeight = 0
    }

    override fun close() {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            val canMakeCurrent = eglSurface != EGL14.EGL_NO_SURFACE && eglContext != EGL14.EGL_NO_CONTEXT
            if (canMakeCurrent && EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                cleanupFbo()
                imageQuadRenderer?.cleanup()
                imageQuadRenderer = null

                if (noiseTextureId != 0) {
                    GLES30.glDeleteTextures(1, intArrayOf(noiseTextureId), 0)
                    noiseTextureId = 0
                }

                shader?.let {
                    it.cleanup()
                }
                shader = null

                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            } else {
                imageQuadRenderer?.releaseWithoutGl()
                imageQuadRenderer = null
                shader = null
                noiseTextureId = 0
                fboId = 0
                fboTextureId = 0
                fboWidth = 0
                fboHeight = 0
            }
            if (eglSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
                eglSurface = EGL14.EGL_NO_SURFACE
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(eglDisplay, eglContext)
                eglContext = EGL14.EGL_NO_CONTEXT
            }
            EGL14.eglTerminate(eglDisplay)
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
    }
}
