package app.goodboy13.bignotes.core.storage

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.goodboy13.bignotes.core.model.Stroke
import app.goodboy13.bignotes.ui.model.FolderItem
import app.goodboy13.bignotes.ui.model.NoteItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.CRC32

data class SnapshotNoteEntry(
    val id: String,
    val folderId: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val previewText: String = "",
    val blobId: String = "",
    val recipeBlobId: String = ""
)

data class SnapshotMediaEntry(
    val fileName: String,
    val blobId: String
)

data class SnapshotManifest(
    val id: String,
    val timestamp: Long,
    val formattedDate: String,
    val trigger: String, // e.g. "Manual Backup", "Auto (App Minimized)"
    val folders: List<FolderItem>,
    val notes: List<SnapshotNoteEntry>,
    val media: List<SnapshotMediaEntry> = emptyList(),
    val version: Int = SnapshotManifest.VERSION_V1
) {
    companion object {
        const val VERSION_V1 = 1
        const val VERSION_V2 = 2
    }
}

data class TimelineSnapshotSummary(
    val id: String,
    val timestamp: Long,
    val formattedDate: String,
    val trigger: String,
    val totalNotes: Int,
    val totalFolders: Int,
    val summary: String = ""
)

data class TimelineIndex(
    val version: Int = 2,
    val lastUpdated: Long,
    val snapshots: List<TimelineSnapshotSummary>
)

data class BackupResult(
    val success: Boolean,
    val snapshotId: String? = null,
    val notesBackedUp: Int = 0,
    val newBlobsWritten: Int = 0,
    val autoPrunedCount: Int = 0,
    val message: String,
    val error: String? = null
)

data class RestoreResult(
    val success: Boolean,
    val snapshotId: String? = null,
    val notesRestored: Int = 0,
    val foldersRestored: Int = 0,
    val message: String,
    val restoredFolders: List<FolderItem> = emptyList(),
    val restoredNotes: List<NoteItem> = emptyList(),
    val error: String? = null
)

data class CherryPickResult(
    val success: Boolean,
    val restoredNote: NoteItem? = null,
    val restoredFolder: FolderItem? = null,
    val message: String,
    val error: String? = null
)

data class PruneResult(
    val success: Boolean,
    val deletedSnapshotsCount: Int = 0,
    val deletedBlobsCount: Int = 0,
    val message: String,
    val error: String? = null
)

data class MigrationResult(
    val success: Boolean,
    val migratedSnapshotsCount: Int = 0,
    val newObjectsWritten: Int = 0,
    val deletedLegacyBlobsCount: Int = 0,
    val message: String,
    val error: String? = null
)

object BackupManager {
    const val TIMELINE_INDEX_FILE = "timeline.json"
    const val SNAPSHOTS_DIR = "snapshots"
    const val OBJECTS_DIR = "objects"

    private const val MIME_BINARY = "application/octet-stream"
    private const val MIME_JSON = "application/json"
    private val backupLock = Any()

    private data class CachedNoteBackup(
        val fileSize: Long,
        val lastModified: Long,
        val contentSha256: String,
        val entry: SnapshotNoteEntry,
        val strokeChunks: List<String>,
        val mediaRefs: List<SnapshotMediaEntry>
    )

    private val noteBackupCache = ConcurrentHashMap<String, CachedNoteBackup>()

    private data class ValidatedNote(
        val entry: SnapshotNoteEntry,
        val serializedBytes: ByteArray,
        val document: BigNoteDocument
    )

    private fun extractExpectedCrc(blobId: String, prefix: String, suffix: String): String? {
        if (!blobId.startsWith(prefix) || !blobId.endsWith(suffix)) return null
        val crc = blobId.substring(prefix.length, blobId.length - suffix.length)
        return crc.takeIf { it.isNotEmpty() && it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' } }
    }

    private fun writeSafBytes(context: Context, doc: DocumentFile, bytes: ByteArray): Boolean {
        return try {
            val out = try {
                context.contentResolver.openOutputStream(doc.uri, "wt")
            } catch (_: Exception) {
                context.contentResolver.openOutputStream(doc.uri, "w")
            } ?: return false
            out.use {
                it.write(bytes)
                it.flush()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun copyFileToSaf(context: Context, source: File, doc: DocumentFile): Boolean {
        return try {
            val out = try {
                context.contentResolver.openOutputStream(doc.uri, "wt")
            } catch (_: Exception) {
                context.contentResolver.openOutputStream(doc.uri, "w")
            } ?: return false
            out.use { output ->
                source.inputStream().use { input ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
                output.flush()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun writeSafFileAtomically(
        context: Context,
        parentDir: DocumentFile,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): Boolean {
        val existing = parentDir.findFile(fileName)
        val tmpName = "$fileName.tmp"
        parentDir.findFile(tmpName)?.delete()

        val tmpDoc = parentDir.createFile(mimeType, tmpName)
        if (tmpDoc != null && writeSafBytes(context, tmpDoc, bytes)) {
            if (existing != null) {
                val backupName = "$fileName.bak"
                parentDir.findFile(backupName)?.delete()
                val renamedOld = existing.renameTo(backupName)
                if (tmpDoc.renameTo(fileName)) {
                    if (renamedOld) parentDir.findFile(backupName)?.delete()
                    return true
                }
                if (renamedOld) {
                    existing.renameTo(fileName)
                }
            } else if (tmpDoc.renameTo(fileName)) {
                return true
            }
            tmpDoc.delete()
        } else {
            tmpDoc?.delete()
        }

        // Fallback for SAF providers that reject renameTo()
        val target = existing ?: parentDir.createFile(mimeType, fileName) ?: return false
        return writeSafBytes(context, target, bytes)
    }

    private fun writeObjectIfAbsent(
        context: Context,
        objectsDir: DocumentFile,
        existingBlobs: MutableMap<String, DocumentFile>,
        blobId: String,
        mimeType: String,
        bytes: ByteArray
    ): Boolean? {
        val existing = existingBlobs[blobId]
        if (existing != null && existing.length() > 0L) {
            return false // already present, no write needed
        }
        existing?.delete()
        val newDoc = objectsDir.createFile(mimeType, blobId) ?: return null
        if (!writeSafBytes(context, newDoc, bytes)) {
            newDoc.delete()
            return null
        }
        existingBlobs[blobId] = newDoc
        return true
    }

    private fun writeObjectFileIfAbsent(
        context: Context,
        objectsDir: DocumentFile,
        existingBlobs: MutableMap<String, DocumentFile>,
        blobId: String,
        sourceFile: File
    ): Boolean? {
        val existing = existingBlobs[blobId]
        if (existing != null && existing.length() > 0L) {
            return false
        }
        existing?.delete()
        val newDoc = objectsDir.createFile(MIME_BINARY, blobId) ?: return null
        if (!copyFileToSaf(context, sourceFile, newDoc)) {
            newDoc.delete()
            return null
        }
        existingBlobs[blobId] = newDoc
        return true
    }

    private fun readSafBytes(context: Context, doc: DocumentFile): ByteArray? {
        return try {
            context.contentResolver.openInputStream(doc.uri)?.use { it.readBytes() }
        } catch (_: Exception) {
            null
        }
    }

    private fun readSafText(context: Context, doc: DocumentFile): String? {
        return try {
            context.contentResolver.openInputStream(doc.uri)?.use { it.bufferedReader(Charsets.UTF_8).readText() }
        } catch (_: Exception) {
            null
        }
    }

    fun formatTimestamp(epochMillis: Long): String {
        return try {
            val sdf = SimpleDateFormat("MMM d, yyyy, h:mm a", Locale.getDefault())
            sdf.format(Date(epochMillis))
        } catch (_: Exception) {
            "Unknown date"
        }
    }

    fun computeCrc32(bytes: ByteArray): String {
        val crc = CRC32()
        crc.update(bytes)
        return java.lang.Long.toHexString(crc.value)
    }

    fun getFolderDisplayName(context: Context, treeUri: Uri): String {
        return try {
            val docFile = DocumentFile.fromTreeUri(context, treeUri)
            val name = docFile?.name
            if (!name.isNullOrBlank()) return name

            val path = treeUri.path ?: return "Backup Folder"
            val lastPart = path.substringAfterLast(':').substringAfterLast('/')
            if (lastPart.isNotBlank()) lastPart else "Backup Folder"
        } catch (_: Exception) {
            "Backup Folder"
        }
    }

    private fun getOrCreateSubdirectory(parent: DocumentFile, dirName: String): DocumentFile? {
        val existing = parent.findFile(dirName)
        if (existing != null && existing.isDirectory) return existing
        return parent.createDirectory(dirName)
    }

    fun serializeTimelineIndex(index: TimelineIndex): String {
        val root = JSONObject()
        root.put("version", index.version)
        root.put("lastUpdated", index.lastUpdated)

        val array = JSONArray()
        for (item in index.snapshots) {
            val obj = JSONObject()
            obj.put("id", item.id)
            obj.put("timestamp", item.timestamp)
            obj.put("formattedDate", item.formattedDate)
            obj.put("trigger", item.trigger)
            obj.put("totalNotes", item.totalNotes)
            obj.put("totalFolders", item.totalFolders)
            obj.put("summary", item.summary)
            array.put(obj)
        }
        root.put("snapshots", array)
        return root.toString()
    }

    fun deserializeTimelineIndex(jsonStr: String): TimelineIndex? {
        return try {
            val root = JSONObject(jsonStr)
            val version = root.optInt("version", 1)
            val lastUpdated = root.optLong("lastUpdated", System.currentTimeMillis())
            val array = root.optJSONArray("snapshots") ?: JSONArray()

            val list = mutableListOf<TimelineSnapshotSummary>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    TimelineSnapshotSummary(
                        id = obj.getString("id"),
                        timestamp = obj.optLong("timestamp", 0L),
                        formattedDate = obj.optString("formattedDate", ""),
                        trigger = obj.optString("trigger", "Manual Backup"),
                        totalNotes = obj.optInt("totalNotes", 0),
                        totalFolders = obj.optInt("totalFolders", 0),
                        summary = obj.optString("summary", "")
                    )
                )
            }
            TimelineIndex(version = version, lastUpdated = lastUpdated, snapshots = list)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun serializeSnapshot(manifest: SnapshotManifest): String {
        val root = JSONObject()
        root.put("version", manifest.version)
        root.put("id", manifest.id)
        root.put("timestamp", manifest.timestamp)
        root.put("formattedDate", manifest.formattedDate)
        root.put("trigger", manifest.trigger)

        val foldersArray = JSONArray()
        for (f in manifest.folders) {
            val obj = JSONObject()
            obj.put("id", f.id)
            obj.put("name", f.name)
            foldersArray.put(obj)
        }
        root.put("folders", foldersArray)

        val notesArray = JSONArray()
        for (n in manifest.notes) {
            val obj = JSONObject()
            obj.put("id", n.id)
            obj.put("folderId", n.folderId)
            obj.put("title", n.title)
            obj.put("createdAt", n.createdAt)
            obj.put("updatedAt", n.updatedAt)
            obj.put("previewText", n.previewText)
            if (n.blobId.isNotBlank()) obj.put("blobId", n.blobId)
            if (n.recipeBlobId.isNotBlank()) obj.put("recipeBlobId", n.recipeBlobId)
            notesArray.put(obj)
        }
        root.put("notes", notesArray)

        val mediaArray = JSONArray()
        for (m in manifest.media) {
            val obj = JSONObject()
            obj.put("fileName", m.fileName)
            obj.put("blobId", m.blobId)
            mediaArray.put(obj)
        }
        root.put("media", mediaArray)

        return root.toString()
    }

    fun deserializeSnapshot(jsonStr: String): SnapshotManifest? {
        return try {
            val root = JSONObject(jsonStr)
            val id = root.getString("id")
            val version = root.optInt("version", SnapshotManifest.VERSION_V1)
            val timestamp = root.optLong("timestamp", System.currentTimeMillis())
            val formattedDate = root.optString("formattedDate", formatTimestamp(timestamp))
            val trigger = root.optString("trigger", "Manual Backup")

            val foldersList = mutableListOf<FolderItem>()
            val foldersArray = root.optJSONArray("folders")
            if (foldersArray != null) {
                for (i in 0 until foldersArray.length()) {
                    val obj = foldersArray.getJSONObject(i)
                    foldersList.add(
                        FolderItem(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            noteCount = 0
                        )
                    )
                }
            }

            val notesList = mutableListOf<SnapshotNoteEntry>()
            val notesArray = root.optJSONArray("notes")
            if (notesArray != null) {
                for (i in 0 until notesArray.length()) {
                    val obj = notesArray.getJSONObject(i)
                    val noteId = obj.getString("id")
                    val recipeBlobId = obj.optString("recipeBlobId", "")
                    val defaultBlob = if (recipeBlobId.isNotBlank()) "" else "$noteId.bignote"
                    notesList.add(
                        SnapshotNoteEntry(
                            id = noteId,
                            folderId = obj.optString("folderId", "folder_main"),
                            title = obj.optString("title", "Untitled Note"),
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                            previewText = obj.optString("previewText", ""),
                            blobId = obj.optString("blobId", defaultBlob),
                            recipeBlobId = recipeBlobId
                        )
                    )
                }
            }

            val mediaList = mutableListOf<SnapshotMediaEntry>()
            val mediaArray = root.optJSONArray("media")
            if (mediaArray != null) {
                for (i in 0 until mediaArray.length()) {
                    val obj = mediaArray.getJSONObject(i)
                    val fileName = obj.getString("fileName")
                    val blobId = obj.getString("blobId")
                    if (SafeStoragePaths.isValidFileName(fileName) && SafeStoragePaths.isValidFileName(blobId)) {
                        mediaList.add(SnapshotMediaEntry(fileName = fileName, blobId = blobId))
                    }
                }
            }

            SnapshotManifest(
                id = id,
                timestamp = timestamp,
                formattedDate = formattedDate,
                trigger = trigger,
                folders = foldersList,
                notes = notesList,
                media = mediaList,
                version = version
            )
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private data class StoredNoteResult(
        val entry: SnapshotNoteEntry,
        val strokeChunks: List<String>,
        val mediaRefs: List<SnapshotMediaEntry>,
        val writtenObjectsCount: Int
    )

    private fun storeNoteAsV2Recipe(
        context: Context,
        objectsDir: DocumentFile,
        existingBlobs: MutableMap<String, DocumentFile>,
        parsedDoc: BigNoteDocument,
        fallbackEntry: SnapshotNoteEntry,
        storageManager: NoteStorageManager?,
        mediaLookup: (String) -> ByteArray?
    ): StoredNoteResult? {
        val chunkPartitions = SnapshotChunkCodec.partitionStrokes(parsedDoc.strokes)
        val chunkBlobIds = ArrayList<String>(chunkPartitions.size)
        var writtenCount = 0

        for (partition in chunkPartitions) {
            val encoded = SnapshotChunkCodec.encodeStrokeChunk(partition)
            val wrote = writeObjectIfAbsent(
                context = context,
                objectsDir = objectsDir,
                existingBlobs = existingBlobs,
                blobId = encoded.blobId,
                mimeType = MIME_BINARY,
                bytes = encoded.bytes
            ) ?: return null
            if (wrote) writtenCount++
            chunkBlobIds.add(encoded.blobId)
        }

        val strokesCount = parsedDoc.strokes.size
        val preview = if (strokesCount == 0) {
            if (fallbackEntry.previewText.isNotBlank()) fallbackEntry.previewText else "Empty note"
        } else {
            "$strokesCount stroke${if (strokesCount == 1) "" else "s"}"
        }
        val recipe = SnapshotNoteRecipe(
            version = 2,
            noteId = parsedDoc.noteId,
            folderId = parsedDoc.folderId,
            title = parsedDoc.title,
            createdAt = parsedDoc.createdAt,
            updatedAt = parsedDoc.updatedAt,
            zoom = parsedDoc.zoom,
            scrollY = parsedDoc.scrollY,
            previewText = preview,
            strokeCount = strokesCount,
            maxY = SnapshotChunkCodec.computeMaxY(parsedDoc.strokes),
            strokeChunks = chunkBlobIds,
            images = parsedDoc.images,
            textBlocks = parsedDoc.textBlocks
        )

        val recipeBytes = SnapshotChunkCodec.serializeRecipe(recipe).toByteArray(Charsets.UTF_8)
        val recipeSha = SnapshotChunkCodec.sha256Hex(recipeBytes)
        val recipeBlobId = SnapshotChunkCodec.recipeBlobId(recipeSha)
        val wroteRecipe = writeObjectIfAbsent(
            context = context,
            objectsDir = objectsDir,
            existingBlobs = existingBlobs,
            blobId = recipeBlobId,
            mimeType = MIME_JSON,
            bytes = recipeBytes
        ) ?: return null
        if (wroteRecipe) writtenCount++

        val mediaRefs = mutableListOf<SnapshotMediaEntry>()
        val seenMediaNames = mutableSetOf<String>()
        for (img in parsedDoc.images) {
            val safeName = img.localFileName
            if (!SafeStoragePaths.isValidFileName(safeName) || !seenMediaNames.add(safeName)) continue

            val mediaFile = storageManager?.resolveImageFileOrNull(safeName)?.takeIf { it.exists() }
            if (mediaFile != null) {
                val mediaSha = try {
                    mediaFile.inputStream().use { SnapshotChunkCodec.sha256Hex(it) }
                } catch (_: Exception) {
                    return null
                }
                val mediaBlobId = SnapshotChunkCodec.mediaBlobId(mediaSha)
                val wroteMedia = writeObjectFileIfAbsent(
                    context = context,
                    objectsDir = objectsDir,
                    existingBlobs = existingBlobs,
                    blobId = mediaBlobId,
                    sourceFile = mediaFile
                ) ?: return null
                if (wroteMedia) writtenCount++
                mediaRefs.add(SnapshotMediaEntry(fileName = safeName, blobId = mediaBlobId))
            } else {
                val mediaBytes = mediaLookup(safeName) ?: return null
                val mediaSha = SnapshotChunkCodec.sha256Hex(mediaBytes)
                val mediaBlobId = SnapshotChunkCodec.mediaBlobId(mediaSha)
                val wroteMedia = writeObjectIfAbsent(
                    context = context,
                    objectsDir = objectsDir,
                    existingBlobs = existingBlobs,
                    blobId = mediaBlobId,
                    mimeType = MIME_BINARY,
                    bytes = mediaBytes
                ) ?: return null
                if (wroteMedia) writtenCount++
                mediaRefs.add(SnapshotMediaEntry(fileName = safeName, blobId = mediaBlobId))
            }
        }

        val updatedEntry = fallbackEntry.copy(
            previewText = preview,
            blobId = "",
            recipeBlobId = recipeBlobId
        )
        return StoredNoteResult(updatedEntry, chunkBlobIds, mediaRefs, writtenCount)
    }

    fun createSnapshot(
        context: Context,
        treeUri: Uri,
        folders: List<FolderItem>,
        notes: List<NoteItem>,
        storageManager: NoteStorageManager,
        trigger: String = "Manual Backup"
    ): BackupResult = synchronized(backupLock) {
        return try {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                ?: return BackupResult(false, message = "Cannot access backup folder", error = "DocumentFile null")

            if (!rootDoc.canWrite()) {
                return BackupResult(false, message = "Backup folder is read-only", error = "Not writable")
            }

            val objectsDir = getOrCreateSubdirectory(rootDoc, OBJECTS_DIR)
                ?: return BackupResult(false, message = "Cannot create objects pool", error = "Objects dir null")

            val snapshotsDir = getOrCreateSubdirectory(rootDoc, SNAPSHOTS_DIR)
                ?: return BackupResult(false, message = "Cannot create snapshots directory", error = "Snapshots dir null")

            val existingBlobs = objectsDir.listFiles().associateBy { it.name ?: "" }.toMutableMap()

            var newBlobsWritten = 0
            val snapshotNotes = mutableListOf<SnapshotNoteEntry>()
            val snapshotMediaMap = LinkedHashMap<String, SnapshotMediaEntry>()
            val cachePrefix = treeUri.toString()

            for (note in notes) {
                if (!SafeStoragePaths.isValidId(note.id)) {
                    return BackupResult(false, message = "Invalid note ID in workspace", error = "Invalid noteId: ${note.id}")
                }
                val localFile = storageManager.getFileForNote(note.id)
                if (!localFile.exists()) continue

                val fileSize = localFile.length()
                val fileMtime = localFile.lastModified()
                val bytes = try {
                    localFile.readBytes()
                } catch (e: Exception) {
                    return BackupResult(
                        false,
                        message = "Failed to read note '${note.title}' for backup",
                        error = "Read failed: ${e.message}"
                    )
                }
                val contentSha256 = SnapshotChunkCodec.sha256Hex(bytes)
                val cacheKey = "$cachePrefix|${note.id}"
                val cached = noteBackupCache[cacheKey]

                if (cached != null &&
                    cached.fileSize == fileSize &&
                    cached.lastModified == fileMtime &&
                    cached.contentSha256 == contentSha256 &&
                    cached.entry.title == note.title &&
                    cached.entry.folderId == note.folderId &&
                    existingBlobs[cached.entry.recipeBlobId]?.let { it.length() > 0L } == true &&
                    cached.strokeChunks.all { existingBlobs[it]?.let { doc -> doc.length() > 0L } == true } &&
                    cached.mediaRefs.all { existingBlobs[it.blobId]?.let { doc -> doc.length() > 0L } == true }
                ) {
                    snapshotNotes.add(
                        cached.entry.copy(
                            folderId = note.folderId,
                            title = note.title,
                            createdAt = note.createdAt,
                            updatedAt = note.updatedAt
                        )
                    )
                    for (m in cached.mediaRefs) {
                        snapshotMediaMap.putIfAbsent(m.fileName, m)
                    }
                    continue
                }

                val parsedDoc = try {
                    BigNoteBinaryFormat.deserialize(bytes)
                } catch (e: Exception) {
                    return BackupResult(
                        false,
                        message = "Failed to read note '${note.title}' for backup",
                        error = "Deserialize failed: ${e.message}"
                    )
                }

                val baseEntry = SnapshotNoteEntry(
                    id = note.id,
                    folderId = note.folderId,
                    title = note.title,
                    createdAt = note.createdAt,
                    updatedAt = note.updatedAt,
                    previewText = note.previewText
                )

                val stored = storeNoteAsV2Recipe(
                    context = context,
                    objectsDir = objectsDir,
                    existingBlobs = existingBlobs,
                    parsedDoc = parsedDoc,
                    fallbackEntry = baseEntry,
                    storageManager = storageManager,
                    mediaLookup = { null }
                ) ?: return BackupResult(
                    false,
                    message = "Failed to write incremental backup chunks for '${note.title}'",
                    error = "Chunk/recipe write failed: ${note.id}"
                )

                newBlobsWritten += stored.writtenObjectsCount
                val entry = stored.entry
                val chunkIds = stored.strokeChunks
                val mediaRefs = stored.mediaRefs
                snapshotNotes.add(entry)
                for (m in mediaRefs) {
                    snapshotMediaMap.putIfAbsent(m.fileName, m)
                }

                noteBackupCache[cacheKey] = CachedNoteBackup(
                    fileSize = fileSize,
                    lastModified = fileMtime,
                    contentSha256 = contentSha256,
                    entry = entry,
                    strokeChunks = chunkIds,
                    mediaRefs = mediaRefs
                )
            }

            val now = System.currentTimeMillis()
            val snapshotId = "snap_$now"
            val formattedDate = formatTimestamp(now)

            val manifest = SnapshotManifest(
                id = snapshotId,
                timestamp = now,
                formattedDate = formattedDate,
                trigger = trigger,
                folders = folders,
                notes = snapshotNotes,
                media = snapshotMediaMap.values.toList(),
                version = SnapshotManifest.VERSION_V2
            )

            val snapshotFileName = "$snapshotId.json"
            val manifestBytes = serializeSnapshot(manifest).toByteArray(Charsets.UTF_8)
            if (!writeSafFileAtomically(context, snapshotsDir, snapshotFileName, MIME_JSON, manifestBytes)) {
                return BackupResult(false, message = "Failed to write snapshot descriptor", error = "Write failed: $snapshotFileName")
            }

            // Update timeline index safely (never wipe existing history if timeline.json exists but fails to parse)
            val timelineFileExists = rootDoc.findFile(TIMELINE_INDEX_FILE) != null
            val existingTimeline = getTimelineIndex(context, rootDoc)
            if (timelineFileExists && existingTimeline == null) {
                return BackupResult(
                    false,
                    message = "Existing backup timeline index is unreadable; aborted index update to preserve history.",
                    error = "Timeline index parse failed"
                )
            }

            val titlesSummary = if (snapshotNotes.isEmpty()) {
                "0 notes (Empty state)"
            } else {
                snapshotNotes.take(3).joinToString(", ") { it.title } + if (snapshotNotes.size > 3) " +${snapshotNotes.size - 3} more" else ""
            }

            val newSummary = TimelineSnapshotSummary(
                id = snapshotId,
                timestamp = now,
                formattedDate = formattedDate,
                trigger = trigger,
                totalNotes = snapshotNotes.size,
                totalFolders = folders.size,
                summary = titlesSummary
            )

            val updatedSnapshots = listOf(newSummary) + (existingTimeline?.snapshots ?: emptyList())
            val updatedTimeline = TimelineIndex(
                version = 2,
                lastUpdated = now,
                snapshots = updatedSnapshots
            )

            if (!writeSafFileAtomically(
                    context,
                    rootDoc,
                    TIMELINE_INDEX_FILE,
                    MIME_JSON,
                    serializeTimelineIndex(updatedTimeline).toByteArray(Charsets.UTF_8)
                )
            ) {
                return BackupResult(
                    false,
                    message = "Failed to update backup timeline index",
                    error = "Timeline write failed"
                )
            }

            // Apply GFS retention automatically for auto-backups (never touches manual snapshots)
            var autoPruned = 0
            if (AutoRetentionPolicy.isAutoTrigger(trigger)) {
                val idsToDelete = AutoRetentionPolicy.selectAutoSnapshotsToDelete(updatedSnapshots, nowMillis = now)
                if (idsToDelete.isNotEmpty()) {
                    val pruneRes = pruneSnapshotsInternalLocked(context, rootDoc, snapshotsDir, updatedTimeline) { id, _, _ ->
                        idsToDelete.contains(id)
                    }
                    if (pruneRes.success) {
                        autoPruned = pruneRes.deletedSnapshotsCount
                    }
                }
            }

            val prunedSuffix = if (autoPruned > 0) " Pruned $autoPruned old auto-snapshot${if (autoPruned == 1) "" else "s"}." else ""
            BackupResult(
                success = true,
                snapshotId = snapshotId,
                notesBackedUp = snapshotNotes.size,
                newBlobsWritten = newBlobsWritten,
                autoPrunedCount = autoPruned,
                message = "Snapshot created: ${snapshotNotes.size} note${if (snapshotNotes.size == 1) "" else "s"} ($newBlobsWritten new object${if (newBlobsWritten == 1) "" else "s"}).$prunedSuffix"
            )
        } catch (e: Exception) {
            e.printStackTrace()
            BackupResult(false, message = "Snapshot failed: ${e.localizedMessage}", error = e.message)
        }
    }

    private fun getTimelineIndex(context: Context, rootDoc: DocumentFile): TimelineIndex? {
        val fileDoc = rootDoc.findFile(TIMELINE_INDEX_FILE) ?: return null
        return try {
            val text = readSafText(context, fileDoc) ?: return null
            deserializeTimelineIndex(text)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun getTimeline(context: Context, treeUri: Uri): List<TimelineSnapshotSummary> {
        return try {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
            val index = getTimelineIndex(context, rootDoc)
            if (index != null && index.snapshots.isNotEmpty()) {
                return index.snapshots
            }

            // Fallback: scan snapshots directory if timeline.json missing
            val snapshotsDir = rootDoc.findFile(SNAPSHOTS_DIR)
            if (snapshotsDir != null && snapshotsDir.isDirectory) {
                val files = snapshotsDir.listFiles().filter { it.name?.endsWith(".json") == true }
                val summaries = mutableListOf<TimelineSnapshotSummary>()
                for (f in files) {
                    val text = readSafText(context, f) ?: continue
                    val manifest = deserializeSnapshot(text) ?: continue
                    val titlesSummary = manifest.notes.take(3).joinToString(", ") { it.title }
                    summaries.add(
                        TimelineSnapshotSummary(
                            id = manifest.id,
                            timestamp = manifest.timestamp,
                            formattedDate = manifest.formattedDate,
                            trigger = manifest.trigger,
                            totalNotes = manifest.notes.size,
                            totalFolders = manifest.folders.size,
                            summary = titlesSummary
                        )
                    )
                }
                summaries.sortedByDescending { it.timestamp }
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    fun getSnapshotDetail(context: Context, treeUri: Uri, snapshotId: String): SnapshotManifest? {
        if (!SafeStoragePaths.isValidId(snapshotId)) return null
        return try {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return null
            val snapshotsDir = rootDoc.findFile(SNAPSHOTS_DIR) ?: return null
            val snapDoc = snapshotsDir.findFile("$snapshotId.json") ?: return null
            val text = readSafText(context, snapDoc) ?: return null
            deserializeSnapshot(text)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun loadAndValidateNote(
        context: Context,
        entry: SnapshotNoteEntry,
        objectFiles: Map<String, DocumentFile>,
        recipeCache: MutableMap<String, SnapshotNoteRecipe> = mutableMapOf(),
        chunkCache: MutableMap<String, List<Stroke>> = mutableMapOf()
    ): Pair<ValidatedNote?, String?> {
        if (!SafeStoragePaths.isValidId(entry.id)) {
            return null to "Invalid note ID: ${entry.id}"
        }

        // V2 content-addressed incremental recipe path
        if (entry.recipeBlobId.isNotBlank()) {
            if (!SafeStoragePaths.isValidFileName(entry.recipeBlobId)) {
                return null to "Invalid recipe blob ID: ${entry.recipeBlobId}"
            }
            val recipe = recipeCache[entry.recipeBlobId] ?: run {
                val recipeDoc = objectFiles[entry.recipeBlobId]
                    ?: return null to "Missing recipe blob: ${entry.recipeBlobId}"
                val recipeBytes = readSafBytes(context, recipeDoc)
                    ?: return null to "Failed to read recipe blob: ${entry.recipeBlobId}"
                val expectedSha = SnapshotChunkCodec.extractSha256(
                    entry.recipeBlobId,
                    SnapshotChunkCodec.RECIPE_PREFIX,
                    SnapshotChunkCodec.RECIPE_SUFFIX
                )
                if (expectedSha != null && !SnapshotChunkCodec.sha256Hex(recipeBytes).equals(expectedSha, ignoreCase = true)) {
                    return null to "Recipe checksum mismatch: ${entry.recipeBlobId}"
                }
                val parsed = SnapshotChunkCodec.deserializeRecipe(String(recipeBytes, Charsets.UTF_8))
                    ?: return null to "Corrupt recipe blob: ${entry.recipeBlobId}"
                recipeCache[entry.recipeBlobId] = parsed
                parsed
            }

            val allStrokes = mutableListOf<Stroke>()
            var totalPoints = 0L
            for (chunkBlobId in recipe.strokeChunks) {
                if (!SafeStoragePaths.isValidFileName(chunkBlobId)) {
                    return null to "Invalid chunk blob ID: $chunkBlobId"
                }
                val chunkStrokes = chunkCache[chunkBlobId] ?: run {
                    val chunkDoc = objectFiles[chunkBlobId]
                        ?: return null to "Missing chunk blob: $chunkBlobId"
                    val chunkBytes = readSafBytes(context, chunkDoc)
                        ?: return null to "Failed to read chunk blob: $chunkBlobId"
                    val expectedChunkSha = SnapshotChunkCodec.extractSha256(
                        chunkBlobId,
                        SnapshotChunkCodec.CHUNK_PREFIX,
                        SnapshotChunkCodec.CHUNK_SUFFIX
                    )
                    if (expectedChunkSha != null && !SnapshotChunkCodec.sha256Hex(chunkBytes).equals(expectedChunkSha, ignoreCase = true)) {
                        return null to "Chunk checksum mismatch: $chunkBlobId"
                    }
                    val decoded = try {
                        SnapshotChunkCodec.decodeStrokeChunk(chunkBytes)
                    } catch (e: Exception) {
                        return null to "Corrupt chunk blob $chunkBlobId: ${e.message}"
                    }
                    chunkCache[chunkBlobId] = decoded
                    decoded
                }
                allStrokes.addAll(chunkStrokes)
                if (allStrokes.size > BigNoteBinaryFormat.MAX_STROKES) {
                    return null to "Reconstructed stroke count exceeds limit"
                }
                for (s in chunkStrokes) {
                    totalPoints += s.points.size.toLong()
                    if (totalPoints > BigNoteBinaryFormat.MAX_TOTAL_POINTS) {
                        return null to "Reconstructed point count exceeds limit"
                    }
                }
            }

            val doc = SnapshotChunkCodec.reconstructDocument(recipe, allStrokes)
            val serializedBytes = try {
                BigNoteBinaryFormat.serialize(doc)
            } catch (e: Exception) {
                return null to "Failed to serialize restored note: ${e.message}"
            }
            return ValidatedNote(entry, serializedBytes, doc) to null
        }

        // V1 legacy whole-file blob path
        if (!SafeStoragePaths.isValidFileName(entry.blobId)) {
            return null to "Invalid blob ID: ${entry.blobId}"
        }
        val blobDoc = objectFiles[entry.blobId] ?: objectFiles["${entry.id}.bignote"]
            ?: return null to "Blob missing: ${entry.blobId}"
        val bytes = readSafBytes(context, blobDoc)
            ?: return null to "Read error: ${entry.blobId}"
        val expectedCrc = extractExpectedCrc(entry.blobId, "${entry.id}_", ".bignote")
        if (expectedCrc != null && blobDoc.name == entry.blobId && !computeCrc32(bytes).equals(expectedCrc, ignoreCase = true)) {
            return null to "CRC mismatch: ${entry.blobId}"
        }
        val parsedDoc = try {
            BigNoteBinaryFormat.deserialize(bytes)
        } catch (e: Exception) {
            return null to "Deserialize failed: ${e.message}"
        }
        return ValidatedNote(entry, bytes, parsedDoc) to null
    }

    private fun validateMediaBytes(entry: SnapshotMediaEntry, bytes: ByteArray): Boolean {
        val expectedSha = SnapshotChunkCodec.extractSha256(
            entry.blobId,
            SnapshotChunkCodec.MEDIA_PREFIX,
            SnapshotChunkCodec.MEDIA_SUFFIX
        )
        if (expectedSha != null) {
            return SnapshotChunkCodec.sha256Hex(bytes).equals(expectedSha, ignoreCase = true)
        }
        val expectedCrc = extractExpectedCrc(entry.blobId, "media_", "_${entry.fileName}")
        if (expectedCrc != null) {
            return computeCrc32(bytes).equals(expectedCrc, ignoreCase = true)
        }
        return true
    }

    fun restoreSnapshot(
        context: Context,
        treeUri: Uri,
        snapshotId: String,
        storageManager: NoteStorageManager
    ): RestoreResult = synchronized(backupLock) {
        return try {
            if (!SafeStoragePaths.isValidId(snapshotId)) {
                return RestoreResult(false, message = "Invalid snapshot ID", error = "Invalid snapshotId")
            }
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                ?: return RestoreResult(false, message = "Cannot access backup folder", error = "DocumentFile null")

            val manifest = getSnapshotDetail(context, treeUri, snapshotId)
                ?: return RestoreResult(false, message = "Snapshot descriptor not found", error = "Manifest null")

            val objectsDir = rootDoc.findFile(OBJECTS_DIR)
                ?: return RestoreResult(false, message = "Objects directory not found", error = "Objects dir missing")

            val objectFiles = objectsDir.listFiles().associateBy { it.name ?: "" }

            // 1. Pre-validate all note entries (v1 CRC/blob or v2 SHA-256 recipe/chunks) BEFORE writing anything locally
            val validatedNotes = mutableListOf<ValidatedNote>()
            val recipeCache = mutableMapOf<String, SnapshotNoteRecipe>()
            val chunkCache = mutableMapOf<String, List<Stroke>>()
            for (entry in manifest.notes) {
                val (validated, error) = loadAndValidateNote(context, entry, objectFiles, recipeCache, chunkCache)
                if (validated == null) {
                    return RestoreResult(
                        false,
                        message = "Backup verification failed for '${entry.title}'",
                        error = error
                    )
                }
                validatedNotes.add(validated)
            }

            // 2. Pre-validate all media blobs referenced in manifest AND verify every note's images are covered
            val mediaByName = manifest.media.associateBy { it.fileName }
            for (validated in validatedNotes) {
                for (img in validated.document.images) {
                    if (!SafeStoragePaths.isValidFileName(img.localFileName) || !mediaByName.containsKey(img.localFileName)) {
                        return RestoreResult(
                            false,
                            message = "Missing backup media '${img.localFileName}' for '${validated.entry.title}'",
                            error = "Media entry missing: ${img.localFileName}"
                        )
                    }
                }
            }
            val validatedMedia = mutableListOf<Pair<SnapshotMediaEntry, ByteArray>>()
            for (mediaEntry in manifest.media) {
                if (!SafeStoragePaths.isValidFileName(mediaEntry.fileName) || !SafeStoragePaths.isValidFileName(mediaEntry.blobId)) {
                    return RestoreResult(false, message = "Backup contains invalid media entry", error = "Invalid media entry")
                }
                val mediaBlobDoc = objectFiles[mediaEntry.blobId]
                    ?: return RestoreResult(false, message = "Missing backup media '${mediaEntry.fileName}'", error = "Media blob missing: ${mediaEntry.blobId}")
                val mediaBytes = readSafBytes(context, mediaBlobDoc)
                    ?: return RestoreResult(false, message = "Failed to read backup media '${mediaEntry.fileName}'", error = "Media read error: ${mediaEntry.blobId}")
                if (!validateMediaBytes(mediaEntry, mediaBytes)) {
                    return RestoreResult(false, message = "Media checksum mismatch for '${mediaEntry.fileName}'", error = "Media checksum mismatch: ${mediaEntry.blobId}")
                }
                validatedMedia.add(mediaEntry to mediaBytes)
            }

            // 3. Commit validated media and note files atomically
            for ((mediaEntry, mediaBytes) in validatedMedia) {
                storageManager.writeMediaBytes(mediaEntry.fileName, mediaBytes)
            }

            val restoredNotes = mutableListOf<NoteItem>()
            for (validated in validatedNotes) {
                val entry = validated.entry
                val parsedDoc = validated.document
                storageManager.writeValidatedNoteBytes(entry.id, validated.serializedBytes)

                val strokesCount = parsedDoc.strokes.size
                val preview = if (strokesCount == 0) "Empty note" else "$strokesCount stroke${if (strokesCount == 1) "" else "s"}"
                val maxY = SnapshotChunkCodec.computeMaxY(parsedDoc.strokes)

                restoredNotes.add(
                    NoteItem(
                        id = entry.id,
                        folderId = parsedDoc.folderId,
                        title = parsedDoc.title,
                        previewText = preview,
                        createdAt = parsedDoc.createdAt,
                        updatedAt = parsedDoc.updatedAt,
                        maxY = maxY,
                        strokeCount = strokesCount
                    )
                )
            }

            val folderMap = manifest.folders.associateBy { it.id }.toMutableMap()
            if (!folderMap.containsKey("folder_main")) {
                folderMap["folder_main"] = FolderItem(id = "folder_main", name = "Main", noteCount = 0)
            }

            for (n in restoredNotes) {
                if (!folderMap.containsKey(n.folderId)) {
                    folderMap[n.folderId] = FolderItem(id = n.folderId, name = "Restored Folder", noteCount = 0)
                }
            }

            val folderCounts = restoredNotes.groupingBy { it.folderId }.eachCount()
            val finalFolders = folderMap.values.map { f ->
                f.copy(noteCount = folderCounts[f.id] ?: 0)
            }

            if (!storageManager.saveFolders(finalFolders)) {
                return RestoreResult(false, message = "Failed to save restored folders", error = "saveFolders failed")
            }

            if (!storageManager.saveNotesIndex(restoredNotes)) {
                return RestoreResult(false, message = "Failed to save restored notes index", error = "saveNotesIndex failed")
            }

            // Remove stale local .bignote files absent from the restored snapshot so next launch cannot resurrect them
            val restoredIds = restoredNotes.map { it.id }.toSet()
            for (localId in storageManager.listSavedNoteIds()) {
                if (!restoredIds.contains(localId)) {
                    storageManager.deleteNote(localId)
                }
            }

            RestoreResult(
                success = true,
                snapshotId = snapshotId,
                notesRestored = restoredNotes.size,
                foldersRestored = finalFolders.size,
                restoredFolders = finalFolders,
                restoredNotes = restoredNotes,
                message = "Restored entire state to ${manifest.formattedDate} (${restoredNotes.size} notes)."
            )
        } catch (e: Exception) {
            e.printStackTrace()
            RestoreResult(false, message = "Restore failed: ${e.localizedMessage}", error = e.message)
        }
    }

    fun cherryPickNote(
        context: Context,
        treeUri: Uri,
        snapshotId: String,
        noteId: String,
        storageManager: NoteStorageManager
    ): CherryPickResult = synchronized(backupLock) {
        return try {
            if (!SafeStoragePaths.isValidId(snapshotId) || !SafeStoragePaths.isValidId(noteId)) {
                return CherryPickResult(false, message = "Invalid snapshot or note ID", error = "Invalid ID")
            }
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                ?: return CherryPickResult(false, message = "Cannot access backup folder", error = "DocumentFile null")

            val manifest = getSnapshotDetail(context, treeUri, snapshotId)
                ?: return CherryPickResult(false, message = "Snapshot descriptor not found", error = "Manifest null")

            val noteEntry = manifest.notes.find { it.id == noteId }
                ?: return CherryPickResult(false, message = "Note not found in this snapshot", error = "Note missing")

            val objectsDir = rootDoc.findFile(OBJECTS_DIR)
                ?: return CherryPickResult(false, message = "Objects directory not found", error = "Objects dir missing")

            val objectFiles = objectsDir.listFiles().associateBy { it.name ?: "" }
            val (validated, error) = loadAndValidateNote(context, noteEntry, objectFiles)
            if (validated == null) {
                return CherryPickResult(false, message = "Failed to verify note backup", error = error)
            }
            val parsedDoc = validated.document

            // Validate and restore any embedded media referenced by this note before saving the note
            val mediaByName = manifest.media.associateBy { it.fileName }
            val validatedMedia = mutableListOf<Pair<SnapshotMediaEntry, ByteArray>>()
            for (img in parsedDoc.images) {
                val mediaEntry = mediaByName[img.localFileName]
                    ?: return CherryPickResult(false, message = "Missing backup media '${img.localFileName}'", error = "Media entry missing")
                if (!SafeStoragePaths.isValidFileName(mediaEntry.fileName) || !SafeStoragePaths.isValidFileName(mediaEntry.blobId)) {
                    return CherryPickResult(false, message = "Backup contains invalid media entry", error = "Invalid media entry")
                }
                val mediaBlobDoc = objectFiles[mediaEntry.blobId]
                    ?: return CherryPickResult(false, message = "Missing backup media '${mediaEntry.fileName}'", error = "Media blob missing: ${mediaEntry.blobId}")
                val mediaBytes = readSafBytes(context, mediaBlobDoc)
                    ?: return CherryPickResult(false, message = "Failed to read backup media '${mediaEntry.fileName}'", error = "Media read error: ${mediaEntry.blobId}")
                if (!validateMediaBytes(mediaEntry, mediaBytes)) {
                    return CherryPickResult(false, message = "Media checksum mismatch for '${mediaEntry.fileName}'", error = "Media checksum mismatch: ${mediaEntry.blobId}")
                }
                validatedMedia.add(mediaEntry to mediaBytes)
            }
            for ((mediaEntry, mediaBytes) in validatedMedia) {
                storageManager.writeMediaBytes(mediaEntry.fileName, mediaBytes)
            }

            storageManager.writeValidatedNoteBytes(noteEntry.id, validated.serializedBytes)

            val strokesCount = parsedDoc.strokes.size
            val preview = if (strokesCount == 0) "Empty note" else "$strokesCount stroke${if (strokesCount == 1) "" else "s"}"
            val maxY = SnapshotChunkCodec.computeMaxY(parsedDoc.strokes)

            val restoredNote = NoteItem(
                id = noteEntry.id,
                folderId = parsedDoc.folderId,
                title = parsedDoc.title,
                previewText = preview,
                createdAt = parsedDoc.createdAt,
                updatedAt = parsedDoc.updatedAt,
                maxY = maxY,
                strokeCount = strokesCount
            )

            if (!storageManager.upsertNoteIndexEntry(restoredNote, prependIfNew = true)) {
                return CherryPickResult(false, message = "Failed to update notes index", error = "upsertNoteIndexEntry failed")
            }

            val restoredFolder = manifest.folders.find { it.id == parsedDoc.folderId }
                ?: FolderItem(id = parsedDoc.folderId, name = "Restored Folder", noteCount = 1)

            if (!storageManager.ensureFolderExists(restoredFolder)) {
                return CherryPickResult(false, message = "Failed to update folders index", error = "ensureFolderExists failed")
            }

            CherryPickResult(
                success = true,
                restoredNote = restoredNote,
                restoredFolder = restoredFolder,
                message = "Successfully restored '${restoredNote.title}'."
            )
        } catch (e: Exception) {
            e.printStackTrace()
            CherryPickResult(false, message = "Cherry-pick failed: ${e.localizedMessage}", error = e.message)
        }
    }

    fun hasLegacySnapshots(context: Context, treeUri: Uri): Boolean {
        return try {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return false
            val index = getTimelineIndex(context, rootDoc)
            if (index != null && index.version < 2) return true
            val snapshotsDir = rootDoc.findFile(SNAPSHOTS_DIR) ?: return false
            val files = snapshotsDir.listFiles().filter { it.name?.endsWith(".json") == true }
            files.any { f ->
                val text = readSafText(context, f) ?: return@any false
                val manifest = deserializeSnapshot(text) ?: return@any false
                manifest.version < SnapshotManifest.VERSION_V2 || manifest.notes.any { it.recipeBlobId.isBlank() }
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Migrates all legacy v1 whole-file snapshots in [treeUri] into v2 content-addressed
     * chunked snapshots, preserves every snapshot's metadata/timeline entry, and removes
     * unreferenced legacy blobs only after every migrated manifest is written safely.
     */
    fun migrateLegacySnapshots(
        context: Context,
        treeUri: Uri
    ): MigrationResult = synchronized(backupLock) {
        return try {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                ?: return MigrationResult(false, message = "Cannot access backup folder", error = "DocumentFile null")
            if (!rootDoc.canWrite()) {
                return MigrationResult(false, message = "Backup folder is read-only", error = "Not writable")
            }
            val snapshotsDir = rootDoc.findFile(SNAPSHOTS_DIR)
                ?: return MigrationResult(false, message = "Snapshots directory not found", error = "Snapshots dir missing")
            val objectsDir = rootDoc.findFile(OBJECTS_DIR)
                ?: return MigrationResult(false, message = "Objects directory not found", error = "Objects dir missing")

            val timelineIndex = getTimelineIndex(context, rootDoc)
                ?: return MigrationResult(false, message = "Timeline index not found", error = "Index missing")

            val existingBlobs = objectsDir.listFiles().associateBy { it.name ?: "" }.toMutableMap()
            val snapshotFiles = snapshotsDir.listFiles().associateBy { it.name ?: "" }

            val convertedV1NoteCache = mutableMapOf<String, StoredNoteResult>()
            var migratedCount = 0
            var newObjectsWritten = 0

            for (snapSummary in timelineIndex.snapshots) {
                val snapDoc = snapshotFiles["${snapSummary.id}.json"]
                    ?: return MigrationResult(false, message = "Missing snapshot '${snapSummary.id}'", error = "Snapshot file missing")
                val manifestText = readSafText(context, snapDoc)
                    ?: return MigrationResult(false, message = "Cannot read snapshot '${snapSummary.id}'", error = "Snapshot read error")
                val manifest = deserializeSnapshot(manifestText)
                    ?: return MigrationResult(false, message = "Cannot parse snapshot '${snapSummary.id}'", error = "Snapshot parse error")

                if (manifest.version >= SnapshotManifest.VERSION_V2 && manifest.notes.all { it.recipeBlobId.isNotBlank() }) {
                    continue
                }

                // Pre-load legacy media map for this snapshot so embedded images can be re-addressed by SHA-256
                val legacyMediaByName = manifest.media.associateBy { it.fileName }
                val newNotes = mutableListOf<SnapshotNoteEntry>()
                val newMediaMap = LinkedHashMap<String, SnapshotMediaEntry>()

                for (entry in manifest.notes) {
                    if (entry.recipeBlobId.isNotBlank()) {
                        newNotes.add(entry)
                        continue
                    }

                    val cached = convertedV1NoteCache[entry.blobId]
                    if (cached != null) {
                        newNotes.add(
                            entry.copy(
                                previewText = cached.entry.previewText,
                                blobId = "",
                                recipeBlobId = cached.entry.recipeBlobId
                            )
                        )
                        for (m in cached.mediaRefs) {
                            newMediaMap.putIfAbsent(m.fileName, m)
                        }
                        continue
                    }

                    val (validated, err) = loadAndValidateNote(context, entry, existingBlobs)
                    if (validated == null) {
                        return MigrationResult(
                            false,
                            message = "Cannot migrate note '${entry.title}' in ${snapSummary.formattedDate}",
                            error = err
                        )
                    }

                    val stored = storeNoteAsV2Recipe(
                        context = context,
                        objectsDir = objectsDir,
                        existingBlobs = existingBlobs,
                        parsedDoc = validated.document,
                        fallbackEntry = entry,
                        storageManager = null,
                        mediaLookup = { fileName ->
                            val legacyEntry = legacyMediaByName[fileName] ?: return@storeNoteAsV2Recipe null
                            val doc = existingBlobs[legacyEntry.blobId] ?: return@storeNoteAsV2Recipe null
                            readSafBytes(context, doc)
                        }
                    ) ?: return MigrationResult(
                        false,
                        message = "Failed writing v2 objects for '${entry.title}'",
                        error = "Object write failed"
                    )

                    newObjectsWritten += stored.writtenObjectsCount
                    convertedV1NoteCache[entry.blobId] = stored
                    newNotes.add(stored.entry)
                    for (m in stored.mediaRefs) {
                        newMediaMap.putIfAbsent(m.fileName, m)
                    }
                }

                // Preserve any extra media entries in manifest not referenced in parsedDoc.images
                for (m in manifest.media) {
                    if (newMediaMap.containsKey(m.fileName)) continue
                    val doc = existingBlobs[m.blobId] ?: continue
                    val bytes = readSafBytes(context, doc) ?: continue
                    val sha = SnapshotChunkCodec.sha256Hex(bytes)
                    val newBlobId = SnapshotChunkCodec.mediaBlobId(sha)
                    val wrote = writeObjectIfAbsent(context, objectsDir, existingBlobs, newBlobId, MIME_BINARY, bytes)
                        ?: return MigrationResult(false, message = "Failed writing media object", error = "Media write failed")
                    if (wrote) newObjectsWritten++
                    newMediaMap[m.fileName] = SnapshotMediaEntry(fileName = m.fileName, blobId = newBlobId)
                }

                val v2Manifest = manifest.copy(
                    version = SnapshotManifest.VERSION_V2,
                    notes = newNotes,
                    media = newMediaMap.values.toList()
                )
                val v2Bytes = serializeSnapshot(v2Manifest).toByteArray(Charsets.UTF_8)
                if (!writeSafFileAtomically(context, snapshotsDir, "${manifest.id}.json", MIME_JSON, v2Bytes)) {
                    return MigrationResult(false, message = "Failed updating snapshot '${manifest.id}'", error = "Manifest rewrite failed")
                }
                migratedCount++
            }

            // Bump timeline index to version 2 (compact JSON)
            val updatedTimeline = timelineIndex.copy(version = 2, lastUpdated = System.currentTimeMillis())
            if (!writeSafFileAtomically(
                    context,
                    rootDoc,
                    TIMELINE_INDEX_FILE,
                    MIME_JSON,
                    serializeTimelineIndex(updatedTimeline).toByteArray(Charsets.UTF_8)
                )
            ) {
                return MigrationResult(false, message = "Failed updating timeline index", error = "Timeline rewrite failed")
            }

            val deletedLegacy = garbageCollectObjects(context, rootDoc, snapshotsDir, updatedTimeline.snapshots)
            noteBackupCache.clear()

            MigrationResult(
                success = true,
                migratedSnapshotsCount = migratedCount,
                newObjectsWritten = newObjectsWritten,
                deletedLegacyBlobsCount = deletedLegacy,
                message = "Migrated $migratedCount snapshot${if (migratedCount == 1) "" else "s"} to incremental v2 ($newObjectsWritten new object${if (newObjectsWritten == 1) "" else "s"}, removed $deletedLegacy legacy blob${if (deletedLegacy == 1) "" else "s"})."
            )
        } catch (e: Exception) {
            e.printStackTrace()
            MigrationResult(false, message = "Migration failed: ${e.localizedMessage}", error = e.message)
        }
    }

    fun deleteSnapshot(
        context: Context,
        treeUri: Uri,
        snapshotId: String
    ): PruneResult {
        return pruneSnapshotsInternal(context, treeUri) { id, _, _ -> id == snapshotId }
    }

    fun applySmartRetention(
        context: Context,
        treeUri: Uri
    ): PruneResult = synchronized(backupLock) {
        return try {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                ?: return PruneResult(false, message = "Cannot access backup folder", error = "DocumentFile null")
            val snapshotsDir = rootDoc.findFile(SNAPSHOTS_DIR)
                ?: return PruneResult(false, message = "Snapshots directory not found", error = "Snapshots dir null")
            val timelineIndex = getTimelineIndex(context, rootDoc)
                ?: return PruneResult(false, message = "Timeline index not found", error = "Index null")

            val idsToDelete = AutoRetentionPolicy.selectAutoSnapshotsToDelete(
                snapshots = timelineIndex.snapshots,
                nowMillis = System.currentTimeMillis()
            )
            if (idsToDelete.isEmpty()) {
                return PruneResult(true, 0, 0, "All snapshots are within smart retention limits.")
            }
            pruneSnapshotsInternalLocked(context, rootDoc, snapshotsDir, timelineIndex) { id, _, _ ->
                idsToDelete.contains(id)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            PruneResult(false, message = "Retention prune failed: ${e.localizedMessage}", error = e.message)
        }
    }

    fun pruneSnapshots(
        context: Context,
        treeUri: Uri,
        keepLatestCount: Int? = null,
        olderThanDays: Int? = null
    ): PruneResult {
        if (keepLatestCount != null && keepLatestCount < 0) {
            return PruneResult(false, message = "Invalid keepLatestCount: must be non-negative", error = "Negative keepLatestCount")
        }
        if (olderThanDays != null && olderThanDays < 0) {
            return PruneResult(false, message = "Invalid olderThanDays: must be non-negative", error = "Negative olderThanDays")
        }
        val now = System.currentTimeMillis()
        val cutoffMillis = olderThanDays?.let { days ->
            val maxSafeDays = Long.MAX_VALUE / (24L * 60L * 60L * 1000L)
            val clampedDays = days.toLong().coerceAtMost(maxSafeDays)
            val ageMs = clampedDays * 24L * 60L * 60L * 1000L
            (now - ageMs).coerceAtLeast(0L)
        }

        return pruneSnapshotsInternal(context, treeUri) { _, index, timestamp ->
            var shouldDelete = false
            if (keepLatestCount != null && index >= keepLatestCount) {
                shouldDelete = true
            }
            if (cutoffMillis != null && timestamp < cutoffMillis) {
                shouldDelete = true
            }
            shouldDelete
        }
    }

    private fun pruneSnapshotsInternal(
        context: Context,
        treeUri: Uri,
        shouldDeletePredicate: (id: String, index: Int, timestamp: Long) -> Boolean
    ): PruneResult = synchronized(backupLock) {
        return try {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                ?: return PruneResult(false, message = "Cannot access backup folder", error = "DocumentFile null")
            val snapshotsDir = rootDoc.findFile(SNAPSHOTS_DIR)
                ?: return PruneResult(false, message = "Snapshots directory not found", error = "Snapshots dir null")
            val timelineIndex = getTimelineIndex(context, rootDoc)
                ?: return PruneResult(false, message = "Timeline index not found", error = "Index null")

            pruneSnapshotsInternalLocked(context, rootDoc, snapshotsDir, timelineIndex, shouldDeletePredicate)
        } catch (e: Exception) {
            e.printStackTrace()
            PruneResult(false, message = "Prune failed: ${e.localizedMessage}", error = e.message)
        }
    }

    internal fun partitionSnapshotsForPrune(
        snapshots: List<TimelineSnapshotSummary>,
        shouldDeletePredicate: (id: String, index: Int, timestamp: Long) -> Boolean
    ): Pair<List<TimelineSnapshotSummary>, List<TimelineSnapshotSummary>> {
        val toKeep = mutableListOf<TimelineSnapshotSummary>()
        val toDelete = mutableListOf<TimelineSnapshotSummary>()
        snapshots.forEachIndexed { index, summary ->
            if (shouldDeletePredicate(summary.id, index, summary.timestamp)) {
                toDelete.add(summary)
            } else {
                toKeep.add(summary)
            }
        }
        return toKeep to toDelete
    }

    internal fun findOrphanedBlobNames(
        objectNames: Iterable<String>,
        activeBlobIds: Set<String>
    ): List<String> {
        return objectNames.filter { !activeBlobIds.contains(it) }
    }

    private fun pruneSnapshotsInternalLocked(
        context: Context,
        rootDoc: DocumentFile,
        snapshotsDir: DocumentFile,
        timelineIndex: TimelineIndex,
        shouldDeletePredicate: (id: String, index: Int, timestamp: Long) -> Boolean
    ): PruneResult {
        val (toKeep, toDelete) = partitionSnapshotsForPrune(timelineIndex.snapshots, shouldDeletePredicate)

        if (toDelete.isEmpty()) {
            return PruneResult(true, deletedSnapshotsCount = 0, deletedBlobsCount = 0, message = "No snapshots matched prune criteria.")
        }

        // Update timeline.json BEFORE deleting snapshot descriptor files so a write failure never orphans/loses descriptors
        val updatedTimeline = timelineIndex.copy(
            lastUpdated = System.currentTimeMillis(),
            snapshots = toKeep
        )
        if (!writeSafFileAtomically(
                context,
                rootDoc,
                TIMELINE_INDEX_FILE,
                MIME_JSON,
                serializeTimelineIndex(updatedTimeline).toByteArray(Charsets.UTF_8)
            )
        ) {
            return PruneResult(
                false,
                deletedSnapshotsCount = 0,
                message = "Failed to update timeline index; aborted snapshot deletion.",
                error = "Timeline write failed"
            )
        }

        val snapshotFiles = snapshotsDir.listFiles().associateBy { it.name ?: "" }
        var deletedSnapsCount = 0
        val failedDeletes = mutableListOf<TimelineSnapshotSummary>()
        for (snap in toDelete) {
            val fileName = "${snap.id}.json"
            val fileDoc = snapshotFiles[fileName]
            if (fileDoc == null || fileDoc.delete()) {
                deletedSnapsCount++
            } else {
                failedDeletes.add(snap)
            }
        }
        val finalKept = if (failedDeletes.isNotEmpty()) {
            val merged = (toKeep + failedDeletes).sortedByDescending { it.timestamp }
            writeSafFileAtomically(
                context,
                rootDoc,
                TIMELINE_INDEX_FILE,
                MIME_JSON,
                serializeTimelineIndex(timelineIndex.copy(lastUpdated = System.currentTimeMillis(), snapshots = merged)).toByteArray(Charsets.UTF_8)
            )
            merged
        } else {
            toKeep
        }

        val deletedBlobs = garbageCollectObjects(context, rootDoc, snapshotsDir, finalKept)

        return PruneResult(
            success = true,
            deletedSnapshotsCount = deletedSnapsCount,
            deletedBlobsCount = deletedBlobs,
            message = "Pruned $deletedSnapsCount snapshot${if (deletedSnapsCount == 1) "" else "s"} and removed $deletedBlobs unreferenced object${if (deletedBlobs == 1) "" else "s"}."
        )
    }

    private fun garbageCollectObjects(
        context: Context,
        rootDoc: DocumentFile,
        snapshotsDir: DocumentFile,
        activeSnapshots: List<TimelineSnapshotSummary>
    ): Int {
        val objectsDir = rootDoc.findFile(OBJECTS_DIR) ?: return 0
        val objectFiles = objectsDir.listFiles()
        val objectsByName = objectFiles.associateBy { it.name ?: "" }
        val activeBlobIds = mutableSetOf<String>()
        val checkedRecipes = mutableSetOf<String>()

        val snapshotFiles = snapshotsDir.listFiles().associateBy { it.name ?: "" }
        for (snap in activeSnapshots) {
            val fileDoc = snapshotFiles["${snap.id}.json"] ?: return 0
            val manifestText = readSafText(context, fileDoc) ?: return 0
            val manifest = deserializeSnapshot(manifestText) ?: return 0

            for (note in manifest.notes) {
                if (note.recipeBlobId.isNotBlank()) {
                    activeBlobIds.add(note.recipeBlobId)
                    if (checkedRecipes.add(note.recipeBlobId)) {
                        val recipeDoc = objectsByName[note.recipeBlobId] ?: return 0
                        val recipeText = readSafText(context, recipeDoc) ?: return 0
                        val recipe = SnapshotChunkCodec.deserializeRecipe(recipeText) ?: return 0
                        for (chunkId in recipe.strokeChunks) {
                            activeBlobIds.add(chunkId)
                        }
                    }
                } else {
                    if (note.blobId.isNotBlank()) {
                        activeBlobIds.add(note.blobId)
                    }
                    activeBlobIds.add("${note.id}.bignote")
                }
            }
            for (media in manifest.media) {
                if (media.blobId.isNotBlank()) {
                    activeBlobIds.add(media.blobId)
                }
            }
        }

        val orphans = findOrphanedBlobNames(objectFiles.mapNotNull { it.name }, activeBlobIds).toSet()
        var deletedBlobs = 0
        for (blobDoc in objectFiles) {
            val name = blobDoc.name ?: continue
            if (orphans.contains(name)) {
                if (blobDoc.delete()) {
                    deletedBlobs++
                }
            }
        }
        return deletedBlobs
    }
}
