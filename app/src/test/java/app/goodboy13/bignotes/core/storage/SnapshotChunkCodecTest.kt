package app.goodboy13.bignotes.core.storage

import app.goodboy13.bignotes.core.model.CanvasImage
import app.goodboy13.bignotes.core.model.PencilTone
import app.goodboy13.bignotes.core.model.Stroke
import app.goodboy13.bignotes.core.model.StrokePoint
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream

class SnapshotChunkCodecTest {

    private fun makeStroke(id: String, pointCount: Int = 8, offsetX: Float = 0f, isInk: Boolean = true): Stroke {
        val points = (0 until pointCount).map { i ->
            StrokePoint(
                x = offsetX + i * 2.5f,
                y = i * 1.5f,
                pressure = ((i % 5) + 1) / 5f,
                timeMillis = 1_700_000_000_000L + i * 16L,
                tilt = 0.2f,
                orientation = 0.5f,
                speed = 0.4f
            )
        }
        return Stroke(
            id = id,
            points = points,
            tone = PencilTone.SOFT,
            baseWidth = 3.0f,
            colorRgb = 0xFF112233L,
            paletteIndex = 2,
            isInk = isInk,
            isHighlighter = !isInk
        )
    }

    @Test
    fun testSha256_bytesAndStreamMatch() {
        val data = "BigNotes incremental backup test payload".toByteArray(Charsets.UTF_8)
        val fromBytes = SnapshotChunkCodec.sha256Hex(data)
        val fromStream = SnapshotChunkCodec.sha256Hex(ByteArrayInputStream(data))
        assertEquals(64, fromBytes.length)
        assertEquals(fromBytes, fromStream)
        assertEquals(fromBytes, SnapshotChunkCodec.extractSha256(SnapshotChunkCodec.chunkBlobId(fromBytes), SnapshotChunkCodec.CHUNK_PREFIX, SnapshotChunkCodec.CHUNK_SUFFIX))
        assertEquals(fromBytes, SnapshotChunkCodec.extractSha256(SnapshotChunkCodec.recipeBlobId(fromBytes), SnapshotChunkCodec.RECIPE_PREFIX, SnapshotChunkCodec.RECIPE_SUFFIX))
        assertEquals(fromBytes, SnapshotChunkCodec.extractSha256(SnapshotChunkCodec.mediaBlobId(fromBytes), SnapshotChunkCodec.MEDIA_PREFIX, SnapshotChunkCodec.MEDIA_SUFFIX))
        assertNull(SnapshotChunkCodec.extractSha256("chk_short.bnchunk", SnapshotChunkCodec.CHUNK_PREFIX, SnapshotChunkCodec.CHUNK_SUFFIX))
    }

    @Test
    fun testChunkRoundTrip_preservesOrderAndGeometry() {
        val original = (0 until 50).map { i -> makeStroke("stroke_$i", pointCount = 12, offsetX = i * 10f, isInk = i % 2 == 0) }
        val encoded = SnapshotChunkCodec.encodeStrokeChunk(original)
        assertTrue(SafeStoragePaths.isValidFileName(encoded.blobId))
        val decoded = SnapshotChunkCodec.decodeStrokeChunk(encoded.bytes)

        assertEquals(original.size, decoded.size)
        for (i in original.indices) {
            assertEquals(original[i].id, decoded[i].id)
            assertEquals(original[i].tone, decoded[i].tone)
            assertEquals(original[i].baseWidth, decoded[i].baseWidth, 0f)
            assertEquals(original[i].colorRgb, decoded[i].colorRgb)
            assertEquals(original[i].isInk, decoded[i].isInk)
            assertEquals(original[i].isHighlighter, decoded[i].isHighlighter)
            assertEquals(original[i].points.size, decoded[i].points.size)
            for (p in original[i].points.indices) {
                assertEquals(original[i].points[p].x, decoded[i].points[p].x, 0.06f)
                assertEquals(original[i].points[p].y, decoded[i].points[p].y, 0.06f)
                assertEquals(original[i].points[p].pressure, decoded[i].points[p].pressure, 0.01f)
                assertEquals(original[i].points[p].timeMillis, decoded[i].points[p].timeMillis)
            }
        }
    }

    @Test
    fun testContentDefinedChunking_appendReusesPriorChunks() {
        val baseStrokes = (0 until 400).map { i -> makeStroke("s_$i", pointCount = 6, offsetX = i.toFloat()) }
        val baseChunks = SnapshotChunkCodec.partitionStrokes(baseStrokes).map { SnapshotChunkCodec.encodeStrokeChunk(it).blobId }
        assertTrue("Expected multiple chunks for 400 strokes, got ${baseChunks.size}", baseChunks.size >= 3)

        val appendedStrokes = baseStrokes + makeStroke("s_400_new", pointCount = 6, offsetX = 999f)
        val appendedChunks = SnapshotChunkCodec.partitionStrokes(appendedStrokes).map { SnapshotChunkCodec.encodeStrokeChunk(it).blobId }

        val reusedPrefixCount = baseChunks.zip(appendedChunks).takeWhile { (a, b) -> a == b }.count()
        assertTrue(
            "Appending one stroke must reuse almost all prior chunks (reused $reusedPrefixCount of ${baseChunks.size})",
            reusedPrefixCount >= baseChunks.size - 1
        )
    }

    @Test
    fun testContentDefinedChunking_middleDeleteKeepsSurroundingsIdentical() {
        val baseStrokes = (0 until 500).map { i -> makeStroke("id_$i", pointCount = 5, offsetX = i.toFloat()) }
        val baseChunks = SnapshotChunkCodec.partitionStrokes(baseStrokes).map { SnapshotChunkCodec.encodeStrokeChunk(it).blobId }
        assertTrue("Expected >= 4 chunks, got ${baseChunks.size}", baseChunks.size >= 4)

        val deletedStrokes = baseStrokes.filterIndexed { index, _ -> index != 250 }
        val deletedChunks = SnapshotChunkCodec.partitionStrokes(deletedStrokes).map { SnapshotChunkCodec.encodeStrokeChunk(it).blobId }

        val sharedChunks = baseChunks.toSet().intersect(deletedChunks.toSet()).size
        assertTrue(
            "Deleting one middle stroke must leave nearly all chunks unchanged ($sharedChunks/${baseChunks.size} reused)",
            sharedChunks >= baseChunks.size - 1
        )
    }

    @Test
    fun testCrossNoteDeduplication_identicalStrokesSameChunkHashes() {
        val strokes = (0 until 120).map { i -> makeStroke("dup_$i", pointCount = 4) }
        val chunksA = SnapshotChunkCodec.partitionStrokes(strokes).map { SnapshotChunkCodec.encodeStrokeChunk(it).blobId }
        val chunksB = SnapshotChunkCodec.partitionStrokes(strokes).map { SnapshotChunkCodec.encodeStrokeChunk(it).blobId }
        assertEquals(chunksA, chunksB)
    }

    @Test
    fun testRecipeSerialization_roundTripWithImagesAndTextBlocks() {
        val recipe = SnapshotNoteRecipe(
            version = 2,
            noteId = "note_42",
            folderId = "folder_main",
            title = "Linear Algebra",
            createdAt = 100L,
            updatedAt = 200L,
            zoom = 1.5f,
            scrollY = 320.5f,
            previewText = "3 strokes",
            strokeCount = 3,
            maxY = 850f,
            strokeChunks = listOf(SnapshotChunkCodec.chunkBlobId("a".repeat(64))),
            images = listOf(
                CanvasImage(
                    id = "img_1",
                    localFileName = "img_123.jpg",
                    centerX = 100f,
                    centerY = 200f,
                    width = 300f,
                    height = 150f,
                    rotationDegrees = 15f,
                    cropLeft = 0.1f,
                    cropTop = 0.0f,
                    cropRight = 0.9f,
                    cropBottom = 1.0f,
                    zIndex = 5L
                )
            ),
            textBlocks = listOf(
                RecognizedTextBlock(
                    clusterId = "c1",
                    text = "eigenvalues",
                    minX = 10f,
                    minY = 20f,
                    maxX = 100f,
                    maxY = 50f,
                    updatedAt = 199L
                )
            )
        )

        val json = SnapshotChunkCodec.serializeRecipe(recipe)
        val parsed = SnapshotChunkCodec.deserializeRecipe(json)
        assertNotNull(parsed)
        assertEquals(recipe.noteId, parsed!!.noteId)
        assertEquals(recipe.title, parsed.title)
        assertEquals(recipe.zoom, parsed.zoom, 0.001f)
        assertEquals(recipe.strokeChunks, parsed.strokeChunks)
        assertEquals(1, parsed.images.size)
        assertEquals("img_123.jpg", parsed.images[0].localFileName)
        assertEquals(15f, parsed.images[0].rotationDegrees, 0.001f)
        assertEquals(1, parsed.textBlocks.size)
        assertEquals("eigenvalues", parsed.textBlocks[0].text)
    }

    @Test(expected = IllegalArgumentException::class)
    fun testDecodeStrokeChunk_rejectsInvalidCompressedSize() {
        val bad = byteArrayOf(
            'B'.code.toByte(), 'N'.code.toByte(), 'C'.code.toByte(), 'H'.code.toByte(),
            1,
            0x7F, 0x7F, 0x7F, 0x7F
        )
        SnapshotChunkCodec.decodeStrokeChunk(bad)
    }
}
