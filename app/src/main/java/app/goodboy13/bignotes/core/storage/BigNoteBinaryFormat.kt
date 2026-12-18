package app.goodboy13.bignotes.core.storage

import app.goodboy13.bignotes.core.geometry.NativeStrokeTessellator
import app.goodboy13.bignotes.core.model.PencilTone
import app.goodboy13.bignotes.core.model.Stroke
import app.goodboy13.bignotes.core.model.StrokePoint
import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import kotlin.math.roundToInt

data class BigNoteMetadata(
    val noteId: String,
    val folderId: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val zoom: Float = 1.0f,
    val scrollY: Float = 0.0f
)

data class RecognizedTextBlock(
    val clusterId: String,
    val text: String,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
    val updatedAt: Long = System.currentTimeMillis()
)

data class BigNoteDocument(
    val noteId: String,
    val folderId: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val zoom: Float = 1.0f,
    val scrollY: Float = 0.0f,
    val strokes: List<Stroke> = emptyList(),
    val images: List<app.goodboy13.bignotes.core.model.CanvasImage> = emptyList(),
    val textBlocks: List<RecognizedTextBlock> = emptyList()
)

/**
 * Compact, high-efficiency binary serializer for .bignote files.
 * Uses 16-bit delta coordinate quantization and standard Zlib Deflater compression.
 */
object BigNoteBinaryFormat {
    private val MAGIC = byteArrayOf('B'.code.toByte(), 'N'.code.toByte(), 'O'.code.toByte(), 'T'.code.toByte(), 'E'.code.toByte())
    private const val VERSION_RAW: Byte = 2
    private const val VERSION_V1_DEFLATED: Byte = 1
    private const val VERSION_V3_DEFLATED: Byte = 3
    private const val VERSION_V4_DEFLATED: Byte = 4
    private const val VERSION_V5_DEFLATED: Byte = 5
    private const val VERSION_V6_DEFLATED: Byte = 6
    internal const val V1_QUANTIZE_SCALE = 20.0f
    private const val TWO_PI = (Math.PI * 2.0).toFloat()

    internal fun encodeOrientByte(orientRad: Float): Int {
        var norm = (orientRad / TWO_PI + 0.5f) % 1.0f
        if (norm < 0f) norm += 1.0f
        return (norm * 255f).roundToInt().coerceIn(0, 255)
    }

    internal fun decodeOrientByte(b: Int): Float {
        val norm = (b and 0xFF) / 255.0f
        return (norm - 0.5f) * TWO_PI
    }

    fun serialize(doc: BigNoteDocument): ByteArray {
        val byteOut = ByteArrayOutputStream(1024)
        val out = DataOutputStream(BufferedOutputStream(byteOut, 16384))

        // 1. Header (Magic + Version 6: Quantized + Deflater Zlib + Tilt/Orient/Speed + Images + Text Blocks)
        out.write(MAGIC)
        out.writeByte(VERSION_V6_DEFLATED.toInt())


        // 2. Metadata Block
        out.writeUTF(doc.noteId)
        out.writeUTF(doc.folderId)
        out.writeUTF(doc.title)
        out.writeLong(doc.createdAt)
        out.writeLong(doc.updatedAt)
        out.writeFloat(doc.zoom)
        out.writeFloat(doc.scrollY)

        // 3. Compress Strokes with 16-bit Delta Quantization + Zlib Deflater
        val nativeCompressed = if (NativeStrokeTessellator.isAvailable) {
            compressStrokesNative(doc.strokes)
        } else {
            null
        }
        val compressedBytes = if (nativeCompressed != null) {
            nativeCompressed
        } else {
            val strokeByteOut = ByteArrayOutputStream()
            val deflater = Deflater(Deflater.BEST_SPEED)
            val deflaterOut = DeflaterOutputStream(strokeByteOut, deflater)
            val strokeDataOut = DataOutputStream(deflaterOut)

            strokeDataOut.writeInt(doc.strokes.size)
            for (stroke in doc.strokes) {
                strokeDataOut.writeUTF(stroke.id)
                strokeDataOut.writeInt(stroke.tone.id)
                strokeDataOut.writeFloat(stroke.baseWidth)
                strokeDataOut.writeLong(stroke.colorRgb)
                strokeDataOut.writeInt(stroke.paletteIndex)
                strokeDataOut.writeBoolean(stroke.isInk)
                strokeDataOut.writeBoolean(stroke.isHighlighter)

                val points = stroke.points
                strokeDataOut.writeInt(points.size)
                if (points.isNotEmpty()) {
                    var lastX = points[0].x
                    var lastY = points[0].y
                    var lastTime = points[0].timeMillis

                    strokeDataOut.writeFloat(lastX)
                    strokeDataOut.writeFloat(lastY)
                    strokeDataOut.writeByte((points[0].pressure.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255))
                    strokeDataOut.writeLong(lastTime)
                    strokeDataOut.writeByte((points[0].tilt.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255))
                    strokeDataOut.writeByte(encodeOrientByte(points[0].orientation))
                    strokeDataOut.writeByte((points[0].speed.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255))

                    for (p in 1 until points.size) {
                        val pt = points[p]
                        val dxQuant = ((pt.x - lastX) * V1_QUANTIZE_SCALE).roundToInt().coerceIn(-32768, 32767).toShort()
                        val dyQuant = ((pt.y - lastY) * V1_QUANTIZE_SCALE).roundToInt().coerceIn(-32768, 32767).toShort()
                        val rawP = (pt.pressure.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255).toByte()
                        val dt = (pt.timeMillis - lastTime).toInt()

                        strokeDataOut.writeShort(dxQuant.toInt())
                        strokeDataOut.writeShort(dyQuant.toInt())
                        strokeDataOut.writeByte(rawP.toInt())
                        strokeDataOut.writeInt(dt)
                        strokeDataOut.writeByte((pt.tilt.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255))
                        strokeDataOut.writeByte(encodeOrientByte(pt.orientation))
                        strokeDataOut.writeByte((pt.speed.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255))

                        // Accumulate exact reconstructed steps to prevent floating drift
                        lastX += dxQuant.toFloat() / V1_QUANTIZE_SCALE
                        lastY += dyQuant.toFloat() / V1_QUANTIZE_SCALE
                        lastTime += dt
                    }
                }
            }
            strokeDataOut.flush()
            deflaterOut.finish()
            deflater.end()

            strokeByteOut.toByteArray()
        }
        out.writeInt(compressedBytes.size)
        out.write(compressedBytes)

        // 4. Images Block (Version 4+)
        out.writeInt(doc.images.size)
        for (img in doc.images) {
            out.writeUTF(img.id)
            out.writeUTF(img.localFileName)
            out.writeFloat(img.centerX)
            out.writeFloat(img.centerY)
            out.writeFloat(img.width)
            out.writeFloat(img.height)
            out.writeFloat(img.rotationDegrees)
            out.writeFloat(img.cropLeft)
            out.writeFloat(img.cropTop)
            out.writeFloat(img.cropRight)
            out.writeFloat(img.cropBottom)
            out.writeLong(img.zIndex)
        }

        // 5. Recognized Text Clusters Block (Version 5+)
        out.writeInt(doc.textBlocks.size)
        for (block in doc.textBlocks) {
            out.writeUTF(block.clusterId)
            out.writeUTF(block.text)
            out.writeFloat(block.minX)
            out.writeFloat(block.minY)
            out.writeFloat(block.maxX)
            out.writeFloat(block.maxY)
            out.writeLong(block.updatedAt)
        }

        out.flush()
        return byteOut.toByteArray()
    }


    fun deserializeMetadata(bytes: ByteArray): BigNoteMetadata {
        val byteIn = ByteArrayInputStream(bytes)
        val `in` = DataInputStream(byteIn)

        val magic = ByteArray(5)
        `in`.readFully(magic)
        if (!magic.contentEquals(MAGIC)) {
            throw IOException("Invalid .bignote file magic: ${String(magic)}")
        }

        val version = `in`.readByte()
        val noteId = `in`.readUTF()
        val folderId = `in`.readUTF()
        val title = `in`.readUTF()
        val createdAt = `in`.readLong()
        val updatedAt = `in`.readLong()
        val zoom = `in`.readFloat()
        val scrollY = `in`.readFloat()

        return BigNoteMetadata(
            noteId = noteId,
            folderId = folderId,
            title = title,
            createdAt = createdAt,
            updatedAt = updatedAt,
            zoom = zoom,
            scrollY = scrollY
        )
    }

    fun deserialize(bytes: ByteArray): BigNoteDocument {
        val byteIn = ByteArrayInputStream(bytes)
        val `in` = DataInputStream(BufferedInputStream(byteIn, 32768))

        // 1. Verify Magic
        val magic = ByteArray(5)
        `in`.readFully(magic)
        if (!magic.contentEquals(MAGIC)) {
            throw IOException("Invalid .bignote file magic: ${String(magic)}")
        }

        // 2. Version
        val version = `in`.readByte()

        // 3. Metadata
        val noteId = `in`.readUTF()
        val folderId = `in`.readUTF()
        val title = `in`.readUTF()
        val createdAt = `in`.readLong()
        val updatedAt = `in`.readLong()
        val zoom = `in`.readFloat()
        val scrollY = `in`.readFloat()

        return when (version) {
            VERSION_RAW -> {
                // Version 2: Raw Instantaneous Binary Dump
                val strokeCount = `in`.readInt()
                if (strokeCount < 0 || strokeCount > MAX_STROKES) {
                    throw IllegalArgumentException("Invalid stroke count: $strokeCount")
                }
                val strokes = ArrayList<Stroke>(strokeCount.coerceAtMost(4096))

                for (s in 0 until strokeCount) {
                    val strokeId = `in`.readUTF()
                    val toneId = `in`.readInt()
                    val tone = PencilTone.entries.find { it.id == toneId } ?: PencilTone.SOFT
                    val baseWidth = `in`.readFloat()
                    val colorRgb = `in`.readLong()
                    val paletteIndex = `in`.readInt()
                    val isInk = `in`.readBoolean()

                    val pointCount = `in`.readInt()
                    if (pointCount < 0 || pointCount > MAX_POINTS_PER_STROKE) {
                        throw IllegalArgumentException("Invalid point count: $pointCount")
                    }
                    val points = ArrayList<StrokePoint>(pointCount.coerceAtMost(4096))
                    for (p in 0 until pointCount) {
                        val x = `in`.readFloat()
                        val y = `in`.readFloat()
                        val pressure = `in`.readFloat()
                        val timeMillis = `in`.readLong()
                        points.add(StrokePoint(x, y, pressure, timeMillis))
                    }

                    strokes.add(
                        Stroke(
                            id = strokeId,
                            points = points,
                            tone = tone,
                            baseWidth = baseWidth,
                            colorRgb = colorRgb,
                            paletteIndex = paletteIndex,
                            isInk = isInk
                        )
                    )
                }

                BigNoteDocument(
                    noteId = noteId,
                    folderId = folderId,
                    title = title,
                    createdAt = createdAt,
                    updatedAt = updatedAt,
                    zoom = zoom,
                    scrollY = scrollY,
                    strokes = strokes
                )
            }
            VERSION_V1_DEFLATED, VERSION_V3_DEFLATED, VERSION_V4_DEFLATED, VERSION_V5_DEFLATED, VERSION_V6_DEFLATED -> {
                // Version 1 / Version 3 / Version 4 / Version 5 / Version 6
                val compressedSize = `in`.readInt()
                if (compressedSize < 0 || compressedSize > MAX_COMPRESSED_BYTES || compressedSize > bytes.size) {
                    throw IllegalArgumentException("Invalid compressed block size: $compressedSize")
                }
                val compressedBytes = ByteArray(compressedSize)
                `in`.readFully(compressedBytes)

                val strokes = decompressStrokesNative(compressedBytes, version.toInt()) ?: run {
                    val strokeByteIn = ByteArrayInputStream(compressedBytes)
                    val inflater = Inflater()
                    try {
                        InflaterInputStream(strokeByteIn, inflater).use { inflaterIn ->
                            val strokeDataIn = DataInputStream(inflaterIn)

                            val strokeCount = strokeDataIn.readInt()
                            if (strokeCount < 0 || strokeCount > MAX_STROKES) {
                                throw IllegalArgumentException("Invalid stroke count: $strokeCount")
                            }
                            val list = ArrayList<Stroke>(strokeCount.coerceAtMost(4096))
                            var totalPoints = 0L

                            for (s in 0 until strokeCount) {
                                if (inflater.bytesWritten > MAX_INFLATED_BYTES) {
                                    throw IllegalArgumentException("Decompressed stroke block exceeds limit")
                                }
                                val strokeId = strokeDataIn.readUTF()
                                val toneId = strokeDataIn.readInt()
                                val tone = PencilTone.entries.find { it.id == toneId } ?: PencilTone.SOFT
                                val baseWidth = strokeDataIn.readFloat()
                                val colorRgb = strokeDataIn.readLong()
                                val paletteIndex = strokeDataIn.readInt()
                                val isInk = strokeDataIn.readBoolean()
                                val isHighlighter = if (version >= VERSION_V3_DEFLATED) strokeDataIn.readBoolean() else false

                                val pointCount = strokeDataIn.readInt()
                                if (pointCount < 0 || pointCount > MAX_POINTS_PER_STROKE) {
                                    throw IllegalArgumentException("Invalid point count: $pointCount")
                                }
                                totalPoints += pointCount.toLong()
                                if (totalPoints > MAX_TOTAL_POINTS) {
                                    throw IllegalArgumentException("Total point count exceeds limit: $totalPoints")
                                }
                                val points = ArrayList<StrokePoint>(pointCount.coerceAtMost(4096))

                                if (pointCount > 0) {
                                    var curX = strokeDataIn.readFloat()
                                    var curY = strokeDataIn.readFloat()
                                    var curP = (strokeDataIn.readByte().toInt() and 0xFF) / 255.0f
                                    var curTime = strokeDataIn.readLong()
                                    val initTilt = if (version >= VERSION_V6_DEFLATED) (strokeDataIn.readByte().toInt() and 0xFF) / 255.0f else 0f
                                    val initOrient = if (version >= VERSION_V6_DEFLATED) decodeOrientByte(strokeDataIn.readByte().toInt()) else 0f
                                    val initSpeed = if (version >= VERSION_V6_DEFLATED) (strokeDataIn.readByte().toInt() and 0xFF) / 255.0f else 0f
                                    points.add(StrokePoint(curX, curY, curP, curTime, tilt = initTilt, orientation = initOrient, speed = initSpeed))

                                    for (p in 1 until pointCount) {
                                        if ((p and 1023) == 0 && inflater.bytesWritten > MAX_INFLATED_BYTES) {
                                            throw IllegalArgumentException("Decompressed stroke block exceeds limit")
                                        }
                                        val dx = strokeDataIn.readShort()
                                        val dy = strokeDataIn.readShort()
                                        val rawP = strokeDataIn.readByte()
                                        val dt = strokeDataIn.readInt()
                                        val ptTilt = if (version >= VERSION_V6_DEFLATED) (strokeDataIn.readByte().toInt() and 0xFF) / 255.0f else 0f
                                        val ptOrient = if (version >= VERSION_V6_DEFLATED) decodeOrientByte(strokeDataIn.readByte().toInt()) else 0f
                                        val ptSpeed = if (version >= VERSION_V6_DEFLATED) (strokeDataIn.readByte().toInt() and 0xFF) / 255.0f else 0f

                                        curX += dx.toFloat() / V1_QUANTIZE_SCALE
                                        curY += dy.toFloat() / V1_QUANTIZE_SCALE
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

                val images = if (version >= VERSION_V4_DEFLATED) {
                    val imgCount = `in`.readInt()
                    if (imgCount < 0 || imgCount > MAX_IMAGES) {
                        throw IllegalArgumentException("Invalid image count: $imgCount")
                    }
                    val list = ArrayList<app.goodboy13.bignotes.core.model.CanvasImage>(imgCount.coerceAtMost(256))
                    for (i in 0 until imgCount) {
                        list.add(
                            app.goodboy13.bignotes.core.model.CanvasImage(
                                id = `in`.readUTF(),
                                localFileName = `in`.readUTF(),
                                centerX = `in`.readFloat(),
                                centerY = `in`.readFloat(),
                                width = `in`.readFloat(),
                                height = `in`.readFloat(),
                                rotationDegrees = `in`.readFloat(),
                                cropLeft = `in`.readFloat(),
                                cropTop = `in`.readFloat(),
                                cropRight = `in`.readFloat(),
                                cropBottom = `in`.readFloat(),
                                zIndex = `in`.readLong()
                            )
                        )
                    }
                    list
                } else {
                    emptyList()
                }

                val textBlocks = if (version >= VERSION_V5_DEFLATED) {
                    val count = `in`.readInt()
                    if (count < 0 || count > MAX_TEXT_BLOCKS) {
                        throw IllegalArgumentException("Invalid text block count: $count")
                    }
                    val list = ArrayList<RecognizedTextBlock>(count.coerceAtMost(1024))
                    for (i in 0 until count) {
                        list.add(
                            RecognizedTextBlock(
                                clusterId = `in`.readUTF(),
                                text = `in`.readUTF(),
                                minX = `in`.readFloat(),
                                minY = `in`.readFloat(),
                                maxX = `in`.readFloat(),
                                maxY = `in`.readFloat(),
                                updatedAt = `in`.readLong()
                            )
                        )
                    }
                    list
                } else {
                    emptyList()
                }

                BigNoteDocument(
                    noteId = noteId,
                    folderId = folderId,
                    title = title,
                    createdAt = createdAt,
                    updatedAt = updatedAt,
                    zoom = zoom,
                    scrollY = scrollY,
                    strokes = strokes,
                    images = images,
                    textBlocks = textBlocks
                )

            }
            else -> throw IOException("Unsupported .bignote version: $version")
        }
    }

    private fun compressStrokesNative(strokes: List<Stroke>): ByteArray? {
        val sc = strokes.size
        var totalPts = 0
        var totalIdBytes = 0
        val encodedIds = ArrayList<ByteArray>(sc)
        val idLens = IntArray(sc)
        val metaInts = IntArray(sc * 5)
        val baseWidths = FloatArray(sc)
        val colorRgbs = LongArray(sc)

        for (i in 0 until sc) {
            val s = strokes[i]
            val idBytes = s.id.toByteArray(Charsets.UTF_8)
            encodedIds.add(idBytes)
            idLens[i] = idBytes.size
            totalIdBytes += idBytes.size

            val pts = s.points
            val mBase = i * 5
            metaInts[mBase] = s.tone.id
            metaInts[mBase + 1] = s.paletteIndex
            metaInts[mBase + 2] = if (s.isInk) 1 else 0
            metaInts[mBase + 3] = if (s.isHighlighter) 1 else 0
            metaInts[mBase + 4] = pts.size
            baseWidths[i] = s.baseWidth
            colorRgbs[i] = s.colorRgb
            totalPts += pts.size
        }

        val idUtf8 = ByteArray(totalIdBytes)
        var idCursor = 0
        for (bytes in encodedIds) {
            bytes.copyInto(idUtf8, idCursor)
            idCursor += bytes.size
        }

        val pointFloats = FloatArray(totalPts * 6)
        val pointTimes = LongArray(totalPts)
        var ptCursor = 0
        for (i in 0 until sc) {
            val pts = strokes[i].points
            for (p in pts.indices) {
                val pt = pts[p]
                val fb = ptCursor * 6
                pointFloats[fb] = pt.x
                pointFloats[fb + 1] = pt.y
                pointFloats[fb + 2] = pt.pressure
                pointFloats[fb + 3] = pt.tilt
                pointFloats[fb + 4] = pt.orientation
                pointFloats[fb + 5] = pt.speed
                pointTimes[ptCursor] = pt.timeMillis
                ptCursor++
            }
        }

        return NativeStrokeTessellator.nativeCompressStrokesV6(
            strokeCount = sc,
            idUtf8 = idUtf8,
            idLens = idLens,
            metaInts = metaInts,
            baseWidths = baseWidths,
            colorRgbs = colorRgbs,
            pointFloats = pointFloats,
            pointTimes = pointTimes
        )
    }

    internal const val MAX_COMPRESSED_BYTES = 32 * 1024 * 1024
    internal const val MAX_INFLATED_BYTES = 64L * 1024L * 1024L
    internal const val MAX_STROKES = 500_000
    internal const val MAX_POINTS_PER_STROKE = 2_000_000
    internal const val MAX_TOTAL_POINTS = 10_000_000L
    internal const val MAX_IMAGES = 10_000
    internal const val MAX_TEXT_BLOCKS = 100_000

    private fun decompressStrokesNative(compressedBytes: ByteArray, version: Int): ArrayList<Stroke>? {
        if (!NativeStrokeTessellator.isAvailable) return null
        val unpacked = NativeStrokeTessellator.nativeDecompressStrokesBlock(compressedBytes, version) ?: return null
        val buf = ByteBuffer.wrap(unpacked).order(ByteOrder.LITTLE_ENDIAN)
        if (buf.remaining() < 4) return null
        val strokeCount = buf.int
        if (strokeCount < 0 || strokeCount > MAX_STROKES) return null
        val strokes = ArrayList<Stroke>(strokeCount.coerceAtMost(4096))

        for (s in 0 until strokeCount) {
            if (buf.remaining() < 4) return null
            val idLen = buf.int
            if (idLen < 0 || idLen > buf.remaining()) return null
            val idBytes = ByteArray(idLen)
            buf.get(idBytes)
            val strokeId = String(idBytes, Charsets.UTF_8)
            // toneId(4) + baseWidth(4) + colorRgb(8) + paletteIndex(4) + isInk(1) + isHighlighter(1) + pointCount(4) = 26
            if (buf.remaining() < 26) return null
            val toneId = buf.int
            val tone = PencilTone.entries.find { it.id == toneId } ?: PencilTone.SOFT
            val baseWidth = buf.float
            val colorRgb = buf.long
            val paletteIndex = buf.int
            val isInk = buf.get().toInt() != 0
            val isHighlighter = buf.get().toInt() != 0
            val pointCount = buf.int
            if (pointCount < 0 || pointCount > MAX_POINTS_PER_STROKE) return null
            if (pointCount.toLong() * 32L > buf.remaining().toLong()) return null
            val points = ArrayList<StrokePoint>(pointCount.coerceAtMost(4096))

            for (p in 0 until pointCount) {
                val x = buf.float
                val y = buf.float
                val pressure = buf.float
                val timeMillis = buf.long
                val tilt = buf.float
                val orient = buf.float
                val speed = buf.float
                points.add(
                    StrokePoint(
                        x = x,
                        y = y,
                        pressure = pressure,
                        timeMillis = timeMillis,
                        tilt = tilt,
                        orientation = orient,
                        speed = speed
                    )
                )
            }

            strokes.add(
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
        return strokes
    }
}
