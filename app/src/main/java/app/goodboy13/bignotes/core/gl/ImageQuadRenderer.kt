package app.goodboy13.bignotes.core.gl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES30
import android.opengl.GLUtils
import app.goodboy13.bignotes.core.model.CanvasImage
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Collections
import java.util.LinkedHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.cos
import kotlin.math.sin

/**
 * High-performance GLES 3.0 textured quad renderer for images on the infinite canvas.
 * Renders images beneath ink strokes with bilinear texture filtering, non-destructive UV cropping,
 * off-GL-thread downsampled decoding, GL_MAX_TEXTURE_SIZE clamping, and LRU texture eviction.
 */
class ImageQuadRenderer {

    private var program = 0
    private var uMvpMatrixLoc = -1
    private var uTextureLoc = -1
    private var isInitialized = false
    private var maxTextureSize = 2048

    private val textureCache = LinkedHashMap<String, Int>(16, 0.75f, true)
    private val decodedBitmaps = ConcurrentHashMap<String, Bitmap>()
    private val pendingDecodes: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())
    private val failedFiles: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())
    private var vertexBuffer: FloatBuffer? = null

    private val executorLock = Any()

    @Volatile
    private var isReleased = false

    private var decodeExecutor: java.util.concurrent.ExecutorService? = newDecodeExecutor()

    private fun newDecodeExecutor(): java.util.concurrent.ExecutorService =
        Executors.newSingleThreadExecutor { r ->
            Thread(r, "BigNotes-ImgDecode").apply { isDaemon = true }
        }

    private fun ensureDecodeExecutor(): java.util.concurrent.ExecutorService? =
        synchronized(executorLock) {
            if (isReleased) return null
            val existing = decodeExecutor
            if (existing != null && !existing.isShutdown) existing
            else newDecodeExecutor().also { decodeExecutor = it }
        }

    companion object {
        private const val MAX_CACHED_TEXTURES = 32
        private const val MAX_DECODE_DIMENSION = 2048

        private const val VERTEX_SHADER = """#version 300 es
layout(location = 0) in vec2 a_position;
layout(location = 1) in vec2 a_texCoord;

uniform mat4 u_mvpMatrix;
out vec2 v_texCoord;

void main() {
    v_texCoord = a_texCoord;
    gl_Position = u_mvpMatrix * vec4(a_position, 0.0, 1.0);
}
"""

        private const val FRAGMENT_SHADER = """#version 300 es
precision mediump float;

uniform sampler2D u_texture;
in vec2 v_texCoord;
out vec4 fragColor;

void main() {
    // BitmapFactory decodes premultiplied bitmaps; GLUtils.texImage2D preserves premultiplied RGB.
    fragColor = texture(u_texture, v_texCoord);
}
"""

        internal fun computeInSampleSize(srcW: Int, srcH: Int, maxDim: Int): Int {
            var sampleSize = 1
            if (srcW <= 0 || srcH <= 0 || maxDim <= 0) return 1
            while ((srcW / sampleSize) > maxDim || (srcH / sampleSize) > maxDim) {
                sampleSize *= 2
            }
            return sampleSize
        }

        internal fun decodeDownsampledBitmap(file: File, maxDim: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            if (decoded.width > maxDim || decoded.height > maxDim) {
                val scale = minOf(maxDim.toFloat() / decoded.width, maxDim.toFloat() / decoded.height)
                val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
                val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
                if (scaled !== decoded) decoded.recycle()
                return scaled
            }
            return decoded
        }
    }

    fun initGl() {
        if (isInitialized) return
        synchronized(executorLock) {
            isReleased = false
            val existing = decodeExecutor
            if (existing == null || existing.isShutdown) {
                decodeExecutor = newDecodeExecutor()
            }
        }
        val maxTex = IntArray(1)
        GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, maxTex, 0)
        maxTextureSize = if (maxTex[0] > 0) maxTex[0] else 2048

        val vs = loadShader(GLES30.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fs = loadShader(GLES30.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        try {
            program = GLES30.glCreateProgram()
            GLES30.glAttachShader(program, vs)
            GLES30.glAttachShader(program, fs)
            GLES30.glLinkProgram(program)

            val linkStatus = IntArray(1)
            GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, linkStatus, 0)
            if (linkStatus[0] == 0) {
                val error = GLES30.glGetProgramInfoLog(program)
                GLES30.glDeleteProgram(program)
                program = 0
                throw RuntimeException("ImageQuadRenderer shader link error: $error")
            }
        } finally {
            GLES30.glDeleteShader(vs)
            GLES30.glDeleteShader(fs)
        }

        uMvpMatrixLoc = GLES30.glGetUniformLocation(program, "u_mvpMatrix")
        uTextureLoc = GLES30.glGetUniformLocation(program, "u_texture")

        // 6 vertices per quad * 4 floats per vertex (x, y, u, v) = 24 floats
        val bb = ByteBuffer.allocateDirect(24 * 4).order(ByteOrder.nativeOrder())
        vertexBuffer = bb.asFloatBuffer()

        isInitialized = true
    }

    private fun loadShader(type: Int, code: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, code)
        GLES30.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            val error = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            throw RuntimeException("ImageQuadRenderer compile error ($type): $error")
        }
        return shader
    }

    private fun uploadBitmapToTexture(fileName: String, bitmap: Bitmap): Int {
        val textures = IntArray(1)
        GLES30.glGenTextures(1, textures, 0)
        val texId = textures[0]
        if (texId == 0) {
            bitmap.recycle()
            return 0
        }

        // Clear any prior GL error before checking our upload
        while (GLES30.glGetError() != GLES30.GL_NO_ERROR) {
            // drain
        }

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        val err = GLES30.glGetError()
        bitmap.recycle()

        if (err != GLES30.GL_NO_ERROR) {
            GLES30.glDeleteTextures(1, intArrayOf(texId), 0)
            failedFiles.add(fileName)
            return 0
        }

        textureCache[fileName] = texId
        evictLruIfNeeded()
        return texId
    }

    private fun evictLruIfNeeded() {
        val iter = textureCache.entries.iterator()
        while (textureCache.size > MAX_CACHED_TEXTURES && iter.hasNext()) {
            val entry = iter.next()
            val id = entry.value
            iter.remove()
            if (id != 0) {
                GLES30.glDeleteTextures(1, intArrayOf(id), 0)
            }
        }
    }

    fun getTextureId(
        context: Context,
        fileName: String,
        allowSyncDecode: Boolean = false,
        onTextureReady: (() -> Unit)? = null
    ): Int {
        val cached = textureCache[fileName]
        if (cached != null && cached != 0) return cached

        val readyBitmap = decodedBitmaps.remove(fileName)
        if (readyBitmap != null) {
            return if (!readyBitmap.isRecycled) uploadBitmapToTexture(fileName, readyBitmap) else 0
        }

        if (failedFiles.contains(fileName)) return 0

        val mediaDir = File(context.filesDir, "bignotes_media")
        val file = app.goodboy13.bignotes.core.storage.SafeStoragePaths.resolveChildFile(mediaDir, fileName) ?: return 0
        if (!file.exists()) return 0

        val targetMaxDim = minOf(maxTextureSize, MAX_DECODE_DIMENSION)
        if (allowSyncDecode) {
            val bmp = decodeDownsampledBitmap(file, targetMaxDim) ?: run {
                failedFiles.add(fileName)
                return 0
            }
            return uploadBitmapToTexture(fileName, bmp)
        }

        if (isReleased || !pendingDecodes.add(fileName)) return 0
        val executor = ensureDecodeExecutor() ?: run {
            pendingDecodes.remove(fileName)
            return 0
        }
        val appFile = file
        try {
            executor.execute {
                try {
                    if (isReleased) return@execute
                    val bmp = decodeDownsampledBitmap(appFile, targetMaxDim)
                    if (bmp == null) {
                        failedFiles.add(fileName)
                    } else {
                        var accepted = false
                        synchronized(executorLock) {
                            if (!isReleased) {
                                val prev = decodedBitmaps.put(fileName, bmp)
                                if (prev != null && !prev.isRecycled) prev.recycle()
                                accepted = true
                            }
                        }
                        if (accepted) {
                            onTextureReady?.invoke()
                        } else {
                            bmp.recycle()
                        }
                    }
                } finally {
                    pendingDecodes.remove(fileName)
                }
            }
        } catch (_: Exception) {
            pendingDecodes.remove(fileName)
        }
        return 0
    }

    fun render(
        images: List<CanvasImage>,
        mvpMatrix: FloatArray,
        context: Context,
        allowSyncDecode: Boolean = false,
        onTextureReady: (() -> Unit)? = null
    ) {
        if (images.isEmpty() || !isInitialized) return

        GLES30.glUseProgram(program)
        GLES30.glUniformMatrix4fv(uMvpMatrixLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniform1i(uTextureLoc, 0)

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        val vBuf = vertexBuffer ?: return

        for (img in images) {
            val texId = getTextureId(context, img.localFileName, allowSyncDecode, onTextureReady)
            if (texId == 0) continue

            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)

            val hw = img.width * 0.5f
            val hh = img.height * 0.5f

            val rad = Math.toRadians(img.rotationDegrees.toDouble())
            val cosR = cos(rad).toFloat()
            val sinR = sin(rad).toFloat()

            // Calculate 4 corners in world space
            fun rotateX(lx: Float, ly: Float): Float = img.centerX + lx * cosR - ly * sinR
            fun rotateY(lx: Float, ly: Float): Float = img.centerY + lx * sinR + ly * cosR

            val x0 = rotateX(-hw, -hh)
            val y0 = rotateY(-hw, -hh)
            val x1 = rotateX(hw, -hh)
            val y1 = rotateY(hw, -hh)
            val x2 = rotateX(hw, hh)
            val y2 = rotateY(hw, hh)
            val x3 = rotateX(-hw, hh)
            val y3 = rotateY(-hw, hh)

            val u0 = img.cropLeft
            val v0 = img.cropTop
            val u1 = img.cropRight
            val v1 = img.cropBottom

            vBuf.clear()
            // Triangle 1: (0, 1, 2)
            vBuf.put(x0).put(y0).put(u0).put(v0)
            vBuf.put(x1).put(y1).put(u1).put(v0)
            vBuf.put(x2).put(y2).put(u1).put(v1)

            // Triangle 2: (0, 2, 3)
            vBuf.put(x0).put(y0).put(u0).put(v0)
            vBuf.put(x2).put(y2).put(u1).put(v1)
            vBuf.put(x3).put(y3).put(u0).put(v1)

            vBuf.position(0)

            GLES30.glEnableVertexAttribArray(0)
            GLES30.glEnableVertexAttribArray(1)

            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 4 * 4, vBuf)
            vBuf.position(2)
            GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 4 * 4, vBuf)

            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)

            GLES30.glDisableVertexAttribArray(0)
            GLES30.glDisableVertexAttribArray(1)
        }
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
    }

    fun releaseTextures() {
        for (texId in textureCache.values) {
            if (texId != 0) {
                GLES30.glDeleteTextures(1, intArrayOf(texId), 0)
            }
        }
        textureCache.clear()
    }

    fun cleanup() {
        val executorToStop: java.util.concurrent.ExecutorService?
        synchronized(executorLock) {
            isReleased = true
            executorToStop = decodeExecutor
            decodeExecutor = null
            for (bmp in decodedBitmaps.values) {
                if (!bmp.isRecycled) bmp.recycle()
            }
            decodedBitmaps.clear()
        }
        releaseTextures()
        if (program != 0) {
            GLES30.glDeleteProgram(program)
            program = 0
        }
        pendingDecodes.clear()
        failedFiles.clear()
        vertexBuffer = null
        uMvpMatrixLoc = -1
        uTextureLoc = -1
        isInitialized = false
        executorToStop?.shutdownNow()
    }

    /**
     * Releases CPU-side bitmaps and stops the background decode executor without issuing GL calls.
     * Safe to invoke when no EGL context is current (e.g. failed init or off-context teardown).
     */
    fun releaseWithoutGl() {
        val executorToStop: java.util.concurrent.ExecutorService?
        synchronized(executorLock) {
            isReleased = true
            executorToStop = decodeExecutor
            decodeExecutor = null
            for (bmp in decodedBitmaps.values) {
                if (!bmp.isRecycled) bmp.recycle()
            }
            decodedBitmaps.clear()
        }
        pendingDecodes.clear()
        resetGlHandles()
        executorToStop?.shutdownNow()
    }

    fun resetGlHandles() {
        textureCache.clear()
        failedFiles.clear()
        program = 0
        vertexBuffer = null
        uMvpMatrixLoc = -1
        uTextureLoc = -1
        isInitialized = false
    }
}
