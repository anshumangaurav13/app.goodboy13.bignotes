package app.goodboy13.bignotes.core.storage

import app.goodboy13.bignotes.core.model.CanvasImage
import app.goodboy13.bignotes.core.model.PencilTone
import app.goodboy13.bignotes.core.model.Stroke
import app.goodboy13.bignotes.core.model.StrokePoint
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import kotlin.math.roundToInt

/**
 * Decoupled, content-addressed note recipe stored in `objects/rcp_<sha256>.json`.
 * Separates note metadata, images, and recognized text blocks from stroke chunk blobs
 * so metadata-only edits never rewrite stroke geometry.
 */
data class SnapshotNoteRecipe(
    val version: Int = 2,
    val noteId: String,
    val folderId: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val zoom: Float = 1.0f,
    val scrollY: Float = 0.0f,
    val previewText: String = "",
    val strokeCount: Int = 0,
    val maxY: Float = 0f,
    val strokeChunks: List<String> = emptyList(),
    val images: List<CanvasImage> = emptyList(),
    val textBlocks: List<RecognizedTextBlock> = emptyList()
)

data class EncodedChunk(
    val blobId: String,
    val sha256: String,
    val bytes: ByteArray
)

/**
 * Pure content-defined stroke chunking, SHA-256 addressing, and recipe serialization
 * for incremental/delta backup snapshots.
 *
 * Boundaries are derived from stable stroke ID hashes (preserving exact z-order), so
 * appending strokes only rewrites the trailing chunk and deleting/editing a stroke in
 * the middle leaves all other chunks byte-for-byte identical.
 */
object SnapshotChunkCodec {
    private val CHUNK_MAGIC = byteArrayOf('B'.code.toByte(), 'N'.code.toByte(), 'C'.code.toByte(), 'H'.code.toByte())
    private const val CHUNK_VERSION: Byte = 1

    const val CHUNK_PREFIX = "chk_"
    const val CHUNK_SUFFIX = ".bnchunk"
    const val RECIPE_PREFIX = "rcp_"
    const val RECIPE_SUFFIX = ".json"
    const val MEDIA_PREFIX = "med_"
    const val MEDIA_SUFFIX = ".bin"

    // Average ~64 strokes per chunk with hard caps against degenerate huge chunks.
    private const val BOUNDARY_MASK = 0x3FL
    private const val MAX_CHUNK_STROKES = 256
    private const val MAX_CHUNK_POINTS = 24_576

    private const val SHA256_LENGTH = 64

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return toHex(digest.digest(bytes))
    }

    fun sha256Hex(stream: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
        return toHex(digest.digest())
    }

    private fun toHex(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        val digits = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = digits[v ushr 4]
            chars[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(chars)
    }

    fun chunkBlobId(sha256: String): String = "$CHUNK_PREFIX$sha256$CHUNK_SUFFIX"
    fun recipeBlobId(sha256: String): String = "$RECIPE_PREFIX$sha256$RECIPE_SUFFIX"
    fun mediaBlobId(sha256: String): String = "$MEDIA_PREFIX$sha256$MEDIA_SUFFIX"

    fun extractSha256(blobId: String, prefix: String, suffix: String): String? {
        if (!blobId.startsWith(prefix) || !blobId.endsWith(suffix)) return null
        val hash = blobId.substring(prefix.length, blobId.length - suffix.length)
        if (hash.length != SHA256_LENGTH) return null
        for (c in hash) {
            val ok = (c in '0'..'9') || (c in 'a'..'f') || (c in 'A'..'F')
            if (!ok) return null
        }
        return hash.lowercase()
    }

    /**
     * FNV-1a 64-bit hash for deterministic, platform-independent chunk boundary selection.
     */
    internal fun fnv1a64(value: String): Long {
        var hash = -0x340d631b7bdddcdbL // 14695981039346656037 unsigned
        val bytes = value.toByteArray(Charsets.UTF_8)
        for (b in bytes) {
            hash = hash xor (b.toLong() and 0xFFL)
            hash *= 0x100000001b3L
        }
        return hash
    }

    /**
     * Partitions [strokes] into ordered content-defined groups while preserving exact z-order.
     */
    fun partitionStrokes(strokes: List<Stroke>): List<List<Stroke>> {
        if (strokes.isEmpty()) return emptyList()
        val chunks = mutableListOf<List<Stroke>>()
        var current = mutableListOf<Stroke>()
        var currentPoints = 0

        for (stroke in strokes) {
            val pts = stroke.points.size
            // Respect hard caps before adding a stroke (unless current chunk is empty)
            if (current.isNotEmpty() &&
                (current.size >= MAX_CHUNK_STROKES || currentPoints + pts > MAX_CHUNK_POINTS)
            ) {
                chunks.add(current)
                current = mutableListOf()
                currentPoints = 0
            }

            current.add(stroke)
            currentPoints += pts

            if ((fnv1a64(stroke.id) and BOUNDARY_MASK) == 0L) {
                chunks.add(current)
                current = mutableListOf()
                currentPoints = 0
            }
        }

        if (current.isNotEmpty()) {
            chunks.add(current)
        }
        return chunks
    }

    /**
     * Encodes a single chunk of strokes with exact V6 quantization and zlib compression.
     * Contains zero note metadata so duplicated notes share identical chunk hashes.
     */
    fun encodeStrokeChunk(strokes: List<Stroke>): EncodedChunk {
        val rawOut = ByteArrayOutputStream(1024)
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
        try {
            DeflaterOutputStream(rawOut, deflater).use { deflaterOut ->
                val out = DataOutputStream(deflaterOut)
                out.writeInt(strokes.size)
                for (stroke in strokes) {
                    out.writeUTF(stroke.id)
                    out.writeInt(stroke.tone.id)
                    out.writeFloat(stroke.baseWidth)
                    out.writeLong(stroke.colorRgb)
                    out.writeInt(stroke.paletteIndex)
                    out.writeBoolean(stroke.isInk)
                    out.writeBoolean(stroke.isHighlighter)

                    val points = stroke.points
                    out.writeInt(points.size)
                    if (points.isNotEmpty()) {
                        var lastX = points[0].x
                        var lastY = points[0].y
                        var lastTime = points[0].timeMillis

                        out.writeFloat(lastX)
                        out.writeFloat(lastY)
                        out.writeByte((points[0].pressure.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255))
                        out.writeLong(lastTime)
                        out.writeByte((points[0].tilt.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255))
                        out.writeByte(BigNoteBinaryFormat.encodeOrientByte(points[0].orientation))
                        out.writeByte((points[0].speed.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255))

                        for (p in 1 until points.size) {
                            val pt = points[p]
                            val dxQuant = ((pt.x - lastX) * BigNoteBinaryFormat.V1_QUANTIZE_SCALE)
                                .roundToInt().coerceIn(-32768, 32767).toShort()
                            val dyQuant = ((pt.y - lastY) * BigNoteBinaryFormat.V1_QUANTIZE_SCALE)
                                .roundToInt().coerceIn(-32768, 32767).toShort()
                            val rawP = (pt.pressure.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
                            val dt = (pt.timeMillis - lastTime).toInt()

                            out.writeShort(dxQuant.toInt())
                            out.writeShort(dyQuant.toInt())
                            out.writeByte(rawP)
                            out.writeInt(dt)
                            out.writeByte((pt.tilt.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255))
                            out.writeByte(BigNoteBinaryFormat.encodeOrientByte(pt.orientation))
                            out.writeByte((pt.speed.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255))

                            lastX += dxQuant.toFloat() / BigNoteBinaryFormat.V1_QUANTIZE_SCALE
                            lastY += dyQuant.toFloat() / BigNoteBinaryFormat.V1_QUANTIZE_SCALE
                            lastTime += dt
                        }
                    }
                }
                out.flush()
            }
        } finally {
            deflater.end()
        }

        val compressed = rawOut.toByteArray()
        val packet = ByteArrayOutputStream(5 + 4 + compressed.size)
        val headerOut = DataOutputStream(packet)
        headerOut.write(CHUNK_MAGIC)
        headerOut.writeByte(CHUNK_VERSION.toInt())
        headerOut.writeInt(compressed.size)
        headerOut.write(compressed)
        headerOut.flush()

        val bytes = packet.toByteArray()
        val sha = sha256Hex(bytes)
        return EncodedChunk(blobId = chunkBlobId(sha), sha256 = sha, bytes = bytes)
    }

    /**
     * Decodes and bounds-checks a stroke chunk blob produced by [encodeStrokeChunk].
     */
    fun decodeStrokeChunk(bytes: ByteArray): List<Stroke> {
        val headerIn = DataInputStream(ByteArrayInputStream(bytes))
        val magic = ByteArray(4)
        headerIn.readFully(magic)
        if (!magic.contentEquals(CHUNK_MAGIC)) {
            throw IOException("Invalid chunk magic")
        }
        val version = headerIn.readByte()
        if (version != CHUNK_VERSION) {
            throw IOException("Unsupported chunk version: $version")
        }
        val compressedSize = headerIn.readInt()
        if (compressedSize < 0 || compressedSize > BigNoteBinaryFormat.MAX_COMPRESSED_BYTES || compressedSize > bytes.size - 9) {
            throw IllegalArgumentException("Invalid chunk compressed size: $compressedSize")
        }
        val compressed = ByteArray(compressedSize)
        headerIn.readFully(compressed)

        val inflater = Inflater()
        return try {
            InflaterInputStream(ByteArrayInputStream(compressed), inflater).use { inflaterIn ->
                val dataIn = DataInputStream(inflaterIn)
                val strokeCount = dataIn.readInt()
                if (strokeCount < 0 || strokeCount > BigNoteBinaryFormat.MAX_STROKES) {
                    throw IllegalArgumentException("Invalid chunk stroke count: $strokeCount")
                }
                val list = ArrayList<Stroke>(strokeCount.coerceAtMost(4096))
                var totalPoints = 0L

                for (s in 0 until strokeCount) {
                    if (inflater.bytesWritten > BigNoteBinaryFormat.MAX_INFLATED_BYTES) {
                        throw IllegalArgumentException("Decompressed chunk exceeds limit")
                    }
                    val strokeId = dataIn.readUTF()
                    val toneId = dataIn.readInt()
                    val tone = PencilTone.entries.find { it.id == toneId } ?: PencilTone.SOFT
                    val baseWidth = dataIn.readFloat()
                    val colorRgb = dataIn.readLong()
                    val paletteIndex = dataIn.readInt()
                    val isInk = dataIn.readBoolean()
                    val isHighlighter = dataIn.readBoolean()

                    val pointCount = dataIn.readInt()
                    if (pointCount < 0 || pointCount > BigNoteBinaryFormat.MAX_POINTS_PER_STROKE) {
                        throw IllegalArgumentException("Invalid chunk point count: $pointCount")
                    }
                    totalPoints += pointCount.toLong()
                    if (totalPoints > BigNoteBinaryFormat.MAX_TOTAL_POINTS) {
                        throw IllegalArgumentException("Total chunk point count exceeds limit: $totalPoints")
                    }
                    val points = ArrayList<StrokePoint>(pointCount.coerceAtMost(4096))

                    if (pointCount > 0) {
                        var curX = dataIn.readFloat()
                        var curY = dataIn.readFloat()
                        var curP = (dataIn.readByte().toInt() and 0xFF) / 255.0f
                        var curTime = dataIn.readLong()
                        val initTilt = (dataIn.readByte().toInt() and 0xFF) / 255.0f
                        val initOrient = BigNoteBinaryFormat.decodeOrientByte(dataIn.readByte().toInt())
                        val initSpeed = (dataIn.readByte().toInt() and 0xFF) / 255.0f
                        points.add(StrokePoint(curX, curY, curP, curTime, tilt = initTilt, orientation = initOrient, speed = initSpeed))

                        for (p in 1 until pointCount) {
                            if ((p and 1023) == 0 && inflater.bytesWritten > BigNoteBinaryFormat.MAX_INFLATED_BYTES) {
                                throw IllegalArgumentException("Decompressed chunk exceeds limit")
                            }
                            val dx = dataIn.readShort()
                            val dy = dataIn.readShort()
                            val rawP = dataIn.readByte()
                            val dt = dataIn.readInt()
                            val ptTilt = (dataIn.readByte().toInt() and 0xFF) / 255.0f
                            val ptOrient = BigNoteBinaryFormat.decodeOrientByte(dataIn.readByte().toInt())
                            val ptSpeed = (dataIn.readByte().toInt() and 0xFF) / 255.0f

                            curX += dx.toFloat() / BigNoteBinaryFormat.V1_QUANTIZE_SCALE
                            curY += dy.toFloat() / BigNoteBinaryFormat.V1_QUANTIZE_SCALE
                            curP = (rawP.toInt() and 0xFF) / 255.0f
                            curTime += dt

                            points.add(StrokePoint(curX, curY, curP, curTime, tilt = ptTilt, orientation = ptOrient, speed = ptSpeed))
                        }
                    }

                    list.add(
                        Stroke(
                            id = strokeId,
                            points = points,
                            tone = tone,
                            baseWidth = baseWidth,
                            colorRgb = colorRgb,
                            paletteIndex = paletteIndex,
                            isInk = isInk,
                            isHighlighter = isHighlighter
                        )
                    )
                }
                list
            }
        } finally {
            inflater.end()
        }
    }

    fun computeMaxY(strokes: List<Stroke>): Float {
        var maxY = 0f
        for (s in strokes) {
            val halfBase = s.baseWidth * 0.5f
            for (p in s.points) {
                val ptY = p.y + halfBase * p.pressure
                if (ptY > maxY) maxY = ptY
            }
        }
        return maxY
    }

    fun serializeRecipe(recipe: SnapshotNoteRecipe): String {
        val root = JSONObject()
        root.put("version", recipe.version)
        root.put("noteId", recipe.noteId)
        root.put("folderId", recipe.folderId)
        root.put("title", recipe.title)
        root.put("createdAt", recipe.createdAt)
        root.put("updatedAt", recipe.updatedAt)
        root.put("zoom", recipe.zoom.toDouble())
        root.put("scrollY", recipe.scrollY.toDouble())
        root.put("previewText", recipe.previewText)
        root.put("strokeCount", recipe.strokeCount)
        root.put("maxY", recipe.maxY.toDouble())

        val chunksArray = JSONArray()
        for (chunkId in recipe.strokeChunks) {
            chunksArray.put(chunkId)
        }
        root.put("strokeChunks", chunksArray)

        val imagesArray = JSONArray()
        for (img in recipe.images) {
            val obj = JSONObject()
            obj.put("id", img.id)
            obj.put("localFileName", img.localFileName)
            obj.put("centerX", img.centerX.toDouble())
            obj.put("centerY", img.centerY.toDouble())
            obj.put("width", img.width.toDouble())
            obj.put("height", img.height.toDouble())
            obj.put("rotationDegrees", img.rotationDegrees.toDouble())
            obj.put("cropLeft", img.cropLeft.toDouble())
            obj.put("cropTop", img.cropTop.toDouble())
            obj.put("cropRight", img.cropRight.toDouble())
            obj.put("cropBottom", img.cropBottom.toDouble())
            obj.put("zIndex", img.zIndex)
            imagesArray.put(obj)
        }
        root.put("images", imagesArray)

        val textArray = JSONArray()
        for (block in recipe.textBlocks) {
            val obj = JSONObject()
            obj.put("clusterId", block.clusterId)
            obj.put("text", block.text)
            obj.put("minX", block.minX.toDouble())
            obj.put("minY", block.minY.toDouble())
            obj.put("maxX", block.maxX.toDouble())
            obj.put("maxY", block.maxY.toDouble())
            obj.put("updatedAt", block.updatedAt)
            textArray.put(obj)
        }
        root.put("textBlocks", textArray)

        return root.toString()
    }

    fun deserializeRecipe(jsonStr: String): SnapshotNoteRecipe? {
        return try {
            val root = JSONObject(jsonStr)
            val noteId = root.getString("noteId")
            if (!SafeStoragePaths.isValidId(noteId)) return null

            val chunks = mutableListOf<String>()
            val chunksArray = root.optJSONArray("strokeChunks")
            if (chunksArray != null) {
                for (i in 0 until chunksArray.length()) {
                    val chunkId = chunksArray.getString(i)
                    if (!SafeStoragePaths.isValidFileName(chunkId)) return null
                    chunks.add(chunkId)
                }
            }

            val images = mutableListOf<CanvasImage>()
            val imagesArray = root.optJSONArray("images")
            if (imagesArray != null) {
                for (i in 0 until imagesArray.length()) {
                    val obj = imagesArray.getJSONObject(i)
                    val fileName = obj.getString("localFileName")
                    if (!SafeStoragePaths.isValidFileName(fileName)) return null
                    images.add(
                        CanvasImage(
                            id = obj.getString("id"),
                            localFileName = fileName,
                            centerX = obj.getDouble("centerX").toFloat(),
                            centerY = obj.getDouble("centerY").toFloat(),
                            width = obj.getDouble("width").toFloat(),
                            height = obj.getDouble("height").toFloat(),
                            rotationDegrees = obj.optDouble("rotationDegrees", 0.0).toFloat(),
                            cropLeft = obj.optDouble("cropLeft", 0.0).toFloat(),
                            cropTop = obj.optDouble("cropTop", 0.0).toFloat(),
                            cropRight = obj.optDouble("cropRight", 1.0).toFloat(),
                            cropBottom = obj.optDouble("cropBottom", 1.0).toFloat(),
                            zIndex = obj.optLong("zIndex", 0L)
                        )
                    )
                }
            }

            val textBlocks = mutableListOf<RecognizedTextBlock>()
            val textArray = root.optJSONArray("textBlocks")
            if (textArray != null) {
                for (i in 0 until textArray.length()) {
                    val obj = textArray.getJSONObject(i)
                    textBlocks.add(
                        RecognizedTextBlock(
                            clusterId = obj.getString("clusterId"),
                            text = obj.getString("text"),
                            minX = obj.getDouble("minX").toFloat(),
                            minY = obj.getDouble("minY").toFloat(),
                            maxX = obj.getDouble("maxX").toFloat(),
                            maxY = obj.getDouble("maxY").toFloat(),
                            updatedAt = obj.optLong("updatedAt", 0L)
                        )
                    )
                }
            }

            SnapshotNoteRecipe(
                version = root.optInt("version", 2),
                noteId = noteId,
                folderId = root.optString("folderId", "folder_main"),
                title = root.optString("title", "Untitled Note"),
                createdAt = root.optLong("createdAt", 0L),
                updatedAt = root.optLong("updatedAt", 0L),
                zoom = root.optDouble("zoom", 1.0).toFloat(),
                scrollY = root.optDouble("scrollY", 0.0).toFloat(),
                previewText = root.optString("previewText", ""),
                strokeCount = root.optInt("strokeCount", 0),
                maxY = root.optDouble("maxY", 0.0).toFloat(),
                strokeChunks = chunks,
                images = images,
                textBlocks = textBlocks
            )
        } catch (_: Exception) {
            null
        }
    }

    fun reconstructDocument(recipe: SnapshotNoteRecipe, strokes: List<Stroke>): BigNoteDocument {
        return BigNoteDocument(
            noteId = recipe.noteId,
            folderId = recipe.folderId,
            title = recipe.title,
            createdAt = recipe.createdAt,
            updatedAt = recipe.updatedAt,
            zoom = recipe.zoom,
            scrollY = recipe.scrollY,
            strokes = strokes,
            images = recipe.images,
            textBlocks = recipe.textBlocks
        )
    }
}
