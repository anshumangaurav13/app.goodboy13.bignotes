package app.goodboy13.bignotes.core.storage

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.goodboy13.bignotes.ui.model.FolderItem
import app.goodboy13.bignotes.ui.model.NoteItem
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.CRC32

data class SnapshotNoteEntry(
    val id: String,
    val folderId: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val previewText: String = "",
    val blobId: String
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
    val media: List<SnapshotMediaEntry> = emptyList()
)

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
    val version: Int = 1,
    val lastUpdated: Long,
    val snapshots: List<TimelineSnapshotSummary>
)

data class BackupResult(
    val success: Boolean,
    val snapshotId: String? = null,
    val notesBackedUp: Int = 0,
    val newBlobsWritten: Int = 0,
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

object BackupManager {
    const val TIMELINE_INDEX_FILE = "timeline.json"
    const val SNAPSHOTS_DIR = "snapshots"
    const val OBJECTS_DIR = "objects"

    private const val MIME_BINARY = "application/octet-stream"
    private const val MIME_JSON = "application/json"
    private val backupLock = Any()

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

    private fun writeTimelineSaf(context: Context, rootDoc: DocumentFile, jsonStr: String): Boolean {
        val bytes = jsonStr.toByteArray(Charsets.UTF_8)
        val existing = rootDoc.findFile(TIMELINE_INDEX_FILE)
        val tmpName = "$TIMELINE_INDEX_FILE.tmp"
        rootDoc.findFile(tmpName)?.delete()

        val tmpDoc = rootDoc.createFile(MIME_JSON, tmpName)
        if (tmpDoc != null && writeSafBytes(context, tmpDoc, bytes)) {
            if (existing != null) {
                val backupName = "$TIMELINE_INDEX_FILE.bak"
                rootDoc.findFile(backupName)?.delete()
                val renamedOld = existing.renameTo(backupName)
                if (tmpDoc.renameTo(TIMELINE_INDEX_FILE)) {
                    if (renamedOld) rootDoc.findFile(backupName)?.delete()
                    return true
                }
                if (renamedOld) {
                    existing.renameTo(TIMELINE_INDEX_FILE)
                }
            } else if (tmpDoc.renameTo(TIMELINE_INDEX_FILE)) {
                return true
            }
            tmpDoc.delete()
        } else {
            tmpDoc?.delete()
        }

        // Fallback for SAF providers that reject renameTo()
        val target = existing ?: rootDoc.createFile(MIME_JSON, TIMELINE_INDEX_FILE) ?: return false
        return writeSafBytes(context, target, bytes)
    }

    fun formatTimestamp(epochMillis: Long): String {
        return try {
            val sdf = SimpleDateFormat("MMM d, yyyy, h:mm a", Locale.getDefault())
            sdf.format(Date(epochMillis))
        } catch (e: Exception) {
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
        } catch (e: Exception) {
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
        return root.toString(2)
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
            obj.put("blobId", n.blobId)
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

        return root.toString(2)
    }

    fun deserializeSnapshot(jsonStr: String): SnapshotManifest? {
        return try {
            val root = JSONObject(jsonStr)
            val id = root.getString("id")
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
                    notesList.add(
                        SnapshotNoteEntry(
                            id = obj.getString("id"),
                            folderId = obj.optString("folderId", "folder_main"),
                            title = obj.optString("title", "Untitled Note"),
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                            previewText = obj.optString("previewText", ""),
                            blobId = obj.optString("blobId", "${obj.getString("id")}.bignote")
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
                media = mediaList
            )
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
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

            // Cache existing non-empty object blobs to eliminate redundant writes
            val existingBlobs = objectsDir.listFiles().associateBy { it.name ?: "" }

            var newBlobsWritten = 0
            val snapshotNotes = mutableListOf<SnapshotNoteEntry>()
            val snapshotMediaMap = LinkedHashMap<String, SnapshotMediaEntry>()

            for (note in notes) {
                if (!SafeStoragePaths.isValidId(note.id)) {
                    return BackupResult(false, message = "Invalid note ID in workspace", error = "Invalid noteId: ${note.id}")
                }
                val localFile = storageManager.getFileForNote(note.id)
                if (!localFile.exists()) continue

                val bytes = localFile.readBytes()
                val crc = computeCrc32(bytes)
                val blobId = "${note.id}_${crc}.bignote"

                val existingBlob = existingBlobs[blobId]
                if (existingBlob == null || existingBlob.length() <= 0L) {
                    existingBlob?.delete()
                    val newBlobDoc = objectsDir.createFile(MIME_BINARY, blobId)
                        ?: return BackupResult(false, message = "Failed to create backup blob for '${note.title}'", error = "createFile null: $blobId")
                    if (!writeSafBytes(context, newBlobDoc, bytes)) {
                        newBlobDoc.delete()
                        return BackupResult(false, message = "Failed to write backup blob for '${note.title}'", error = "Write failed: $blobId")
                    }
                    newBlobsWritten++
                }

                // Back up embedded canvas images referenced by this note
                val parsedDoc = try {
                    BigNoteBinaryFormat.deserialize(bytes)
                } catch (_: Exception) {
                    null
                }
                if (parsedDoc != null) {
                    for (img in parsedDoc.images) {
                        val safeName = img.localFileName
                        if (snapshotMediaMap.containsKey(safeName)) continue
                        val mediaFile = storageManager.resolveImageFileOrNull(safeName) ?: continue
                        if (!mediaFile.exists()) continue
                        val mediaBytes = mediaFile.readBytes()
                        val mediaCrc = computeCrc32(mediaBytes)
                        val mediaBlobId = "media_${mediaCrc}_$safeName"
                        val existingMediaBlob = existingBlobs[mediaBlobId]
                        if (existingMediaBlob == null || existingMediaBlob.length() <= 0L) {
                            existingMediaBlob?.delete()
                            val newMediaDoc = objectsDir.createFile(MIME_BINARY, mediaBlobId)
                                ?: return BackupResult(false, message = "Failed to create media backup blob", error = "createFile null: $mediaBlobId")
                            if (!writeSafBytes(context, newMediaDoc, mediaBytes)) {
                                newMediaDoc.delete()
                                return BackupResult(false, message = "Failed to write media backup blob", error = "Write failed: $mediaBlobId")
                            }
                            newBlobsWritten++
                        }
                        snapshotMediaMap[safeName] = SnapshotMediaEntry(fileName = safeName, blobId = mediaBlobId)
                    }
                }

                snapshotNotes.add(
                    SnapshotNoteEntry(
                        id = note.id,
                        folderId = note.folderId,
                        title = note.title,
                        createdAt = note.createdAt,
                        updatedAt = note.updatedAt,
                        previewText = note.previewText,
                        blobId = blobId
                    )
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
                media = snapshotMediaMap.values.toList()
            )

            // Write snapshot manifest file (fail fast if SAF write fails)
            val snapshotFileName = "$snapshotId.json"
            val snapshotDoc = snapshotsDir.createFile(MIME_JSON, snapshotFileName)
                ?: return BackupResult(false, message = "Failed to create snapshot descriptor", error = "createFile null: $snapshotFileName")
            val manifestJson = serializeSnapshot(manifest)
            if (!writeSafBytes(context, snapshotDoc, manifestJson.toByteArray(Charsets.UTF_8))) {
                snapshotDoc.delete()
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
                version = 1,
                lastUpdated = now,
                snapshots = updatedSnapshots
            )

            if (!writeTimelineSaf(context, rootDoc, serializeTimelineIndex(updatedTimeline))) {
                return BackupResult(
                    false,
                    message = "Failed to update backup timeline index",
                    error = "Timeline write failed"
                )
            }

            BackupResult(
                success = true,
                snapshotId = snapshotId,
                notesBackedUp = snapshotNotes.size,
                newBlobsWritten = newBlobsWritten,
                message = "Snapshot created: ${snapshotNotes.size} note${if (snapshotNotes.size == 1) "" else "s"} ($newBlobsWritten new blob${if (newBlobsWritten == 1) "" else "s"})."
            )
        } catch (e: Exception) {
            e.printStackTrace()
            BackupResult(false, message = "Snapshot failed: ${e.localizedMessage}", error = e.message)
        }
    }

    private fun getTimelineIndex(context: Context, rootDoc: DocumentFile): TimelineIndex? {
        val fileDoc = rootDoc.findFile(TIMELINE_INDEX_FILE) ?: return null
        return try {
            val text = context.contentResolver.openInputStream(fileDoc.uri)?.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).readText()
            } ?: return null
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
                    val text = context.contentResolver.openInputStream(f.uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText()
                    } ?: continue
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

            val text = context.contentResolver.openInputStream(snapDoc.uri)?.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).readText()
            } ?: return null

            deserializeSnapshot(text)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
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

            // 1. Pre-validate all note blobs (ID safety, CRC32 integrity, binary deserialization) BEFORE writing anything locally
            val validatedNotes = mutableListOf<Triple<SnapshotNoteEntry, ByteArray, BigNoteDocument>>()
            for (entry in manifest.notes) {
                if (!SafeStoragePaths.isValidId(entry.id) || !SafeStoragePaths.isValidFileName(entry.blobId)) {
                    return RestoreResult(false, message = "Backup contains invalid note or blob identifier", error = "Invalid ID: ${entry.id}")
                }
                val blobDoc = objectFiles[entry.blobId] ?: objectFiles["${entry.id}.bignote"]
                    ?: return RestoreResult(false, message = "Missing backup blob for '${entry.title}'", error = "Blob missing: ${entry.blobId}")
                val bytes = context.contentResolver.openInputStream(blobDoc.uri)?.use { it.readBytes() }
                    ?: return RestoreResult(false, message = "Failed to read backup blob for '${entry.title}'", error = "Read error: ${entry.blobId}")
                val expectedCrc = extractExpectedCrc(entry.blobId, "${entry.id}_", ".bignote")
                if (expectedCrc != null && blobDoc.name == entry.blobId && !computeCrc32(bytes).equals(expectedCrc, ignoreCase = true)) {
                    return RestoreResult(false, message = "Backup blob checksum mismatch for '${entry.title}'", error = "CRC mismatch: ${entry.blobId}")
                }
                val parsedDoc = try {
                    BigNoteBinaryFormat.deserialize(bytes)
                } catch (e: Exception) {
                    return RestoreResult(false, message = "Backup blob is corrupt for '${entry.title}'", error = "Deserialize failed: ${e.message}")
                }
                validatedNotes.add(Triple(entry, bytes, parsedDoc))
            }

            // 2. Pre-validate all media blobs referenced in manifest
            val validatedMedia = mutableListOf<Pair<SnapshotMediaEntry, ByteArray>>()
            for (mediaEntry in manifest.media) {
                if (!SafeStoragePaths.isValidFileName(mediaEntry.fileName) || !SafeStoragePaths.isValidFileName(mediaEntry.blobId)) {
                    return RestoreResult(false, message = "Backup contains invalid media entry", error = "Invalid media entry")
                }
                val mediaBlobDoc = objectFiles[mediaEntry.blobId]
                    ?: return RestoreResult(false, message = "Missing backup media '${mediaEntry.fileName}'", error = "Media blob missing: ${mediaEntry.blobId}")
                val mediaBytes = context.contentResolver.openInputStream(mediaBlobDoc.uri)?.use { it.readBytes() }
                    ?: return RestoreResult(false, message = "Failed to read backup media '${mediaEntry.fileName}'", error = "Media read error: ${mediaEntry.blobId}")
                val expectedCrc = extractExpectedCrc(mediaEntry.blobId, "media_", "_${mediaEntry.fileName}")
                if (expectedCrc != null && !computeCrc32(mediaBytes).equals(expectedCrc, ignoreCase = true)) {
                    return RestoreResult(false, message = "Media checksum mismatch for '${mediaEntry.fileName}'", error = "Media CRC mismatch: ${mediaEntry.blobId}")
                }
                validatedMedia.add(mediaEntry to mediaBytes)
            }

            // 3. Commit validated media and note files atomically
            for ((mediaEntry, mediaBytes) in validatedMedia) {
                storageManager.writeMediaBytes(mediaEntry.fileName, mediaBytes)
            }

            val restoredNotes = mutableListOf<NoteItem>()
            for ((entry, bytes, parsedDoc) in validatedNotes) {
                storageManager.writeValidatedNoteBytes(entry.id, bytes)

                val strokesCount = parsedDoc.strokes.size
                val preview = if (strokesCount == 0) "Empty note" else "$strokesCount stroke${if (strokesCount == 1) "" else "s"}"
                var maxY = 0f
                for (s in parsedDoc.strokes) {
                    val halfBase = s.baseWidth * 0.5f
                    for (p in s.points) {
                        val ptY = p.y + halfBase * p.pressure
                        if (ptY > maxY) maxY = ptY
                    }
                }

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

            storageManager.saveFolders(finalFolders)

            // If a blank default note (e.g. note_1) was created on clean install and is not part of this snapshot,
            // clean up its file so it doesn't linger as an unwanted orphan
            if (manifest.notes.none { it.id == "note_1" }) {
                val placeholder = storageManager.getFileForNote("note_1")
                if (placeholder.exists()) {
                    try {
                        val doc = BigNoteBinaryFormat.deserialize(placeholder.readBytes())
                        if (doc.strokes.isEmpty()) {
                            placeholder.delete()
                            storageManager.invalidateCachedTextBlocks("note_1")
                        }
                    } catch (_: Exception) {
                        // Do not delete unreadable local notes automatically
                    }
                }
            }

            // Persist all restored notes to notes_index.json atomically
            storageManager.saveNotesIndex(restoredNotes)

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

            if (!SafeStoragePaths.isValidFileName(noteEntry.blobId)) {
                return CherryPickResult(false, message = "Invalid backup blob identifier", error = "Invalid blobId")
            }

            val objectsDir = rootDoc.findFile(OBJECTS_DIR)
                ?: return CherryPickResult(false, message = "Objects directory not found", error = "Objects dir missing")

            val objectFiles = objectsDir.listFiles().associateBy { it.name ?: "" }
            val blobDoc = objectFiles[noteEntry.blobId] ?: objectFiles["${noteEntry.id}.bignote"]
                ?: return CherryPickResult(false, message = "Note data blob not found in objects pool", error = "Blob missing")

            val bytes = context.contentResolver.openInputStream(blobDoc.uri)?.use { it.readBytes() }
                ?: return CherryPickResult(false, message = "Failed to read note blob", error = "Read stream error")

            val expectedCrc = extractExpectedCrc(noteEntry.blobId, "${noteEntry.id}_", ".bignote")
            if (expectedCrc != null && blobDoc.name == noteEntry.blobId && !computeCrc32(bytes).equals(expectedCrc, ignoreCase = true)) {
                return CherryPickResult(false, message = "Note blob checksum mismatch", error = "CRC mismatch")
            }

            val parsedDoc = try {
                BigNoteBinaryFormat.deserialize(bytes)
            } catch (e: Exception) {
                return CherryPickResult(false, message = "Note blob is corrupt", error = "Deserialize failed: ${e.message}")
            } ?: return CherryPickResult(false, message = "Note blob is corrupt", error = "Deserialize returned null")

            // Restore any embedded media referenced by this note before saving the note
            val mediaByName = manifest.media.associateBy { it.fileName }
            for (img in parsedDoc.images) {
                val mediaEntry = mediaByName[img.localFileName] ?: continue
                if (!SafeStoragePaths.isValidFileName(mediaEntry.fileName) || !SafeStoragePaths.isValidFileName(mediaEntry.blobId)) continue
                val mediaBlobDoc = objectFiles[mediaEntry.blobId] ?: continue
                val mediaBytes = context.contentResolver.openInputStream(mediaBlobDoc.uri)?.use { it.readBytes() } ?: continue
                val mediaCrc = extractExpectedCrc(mediaEntry.blobId, "media_", "_${mediaEntry.fileName}")
                if (mediaCrc != null && !computeCrc32(mediaBytes).equals(mediaCrc, ignoreCase = true)) continue
                storageManager.writeMediaBytes(mediaEntry.fileName, mediaBytes)
            }

            // Write validated note atomically into app storage under per-note lock
            storageManager.writeValidatedNoteBytes(noteEntry.id, bytes)

            val strokesCount = parsedDoc.strokes.size
            val preview = if (strokesCount == 0) "Empty note" else "$strokesCount stroke${if (strokesCount == 1) "" else "s"}"
            var maxY = 0f
            for (s in parsedDoc.strokes) {
                val halfBase = s.baseWidth * 0.5f
                for (p in s.points) {
                    val ptY = p.y + halfBase * p.pressure
                    if (ptY > maxY) maxY = ptY
                }
            }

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

            val currentIndex = storageManager.loadNotesIndex() ?: emptyList()
            val nextIndex = if (currentIndex.any { it.id == restoredNote.id }) {
                currentIndex.map { if (it.id == restoredNote.id) restoredNote else it }
            } else {
                listOf(restoredNote) + currentIndex
            }
            storageManager.saveNotesIndex(nextIndex)

            val restoredFolder = manifest.folders.find { it.id == parsedDoc.folderId }
                ?: FolderItem(id = parsedDoc.folderId, name = "Restored Folder", noteCount = 1)

            val existingFolders = storageManager.loadFolders() ?: emptyList()
            if (existingFolders.none { it.id == restoredFolder.id }) {
                storageManager.saveFolders(existingFolders + restoredFolder)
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

    fun deleteSnapshot(
        context: Context,
        treeUri: Uri,
        snapshotId: String
    ): PruneResult {
        return pruneSnapshotsInternal(context, treeUri) { id, _, _ -> id == snapshotId }
    }

    fun pruneSnapshots(
        context: Context,
        treeUri: Uri,
        keepLatestCount: Int? = null,
        olderThanDays: Int? = null
    ): PruneResult {
        val now = System.currentTimeMillis()
        val cutoffMillis = olderThanDays?.let { now - it * 24L * 60L * 60L * 1000L }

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

            val toDelete = mutableListOf<TimelineSnapshotSummary>()
            val toKeep = mutableListOf<TimelineSnapshotSummary>()

            timelineIndex.snapshots.forEachIndexed { index, summary ->
                if (shouldDeletePredicate(summary.id, index, summary.timestamp)) {
                    toDelete.add(summary)
                } else {
                    toKeep.add(summary)
                }
            }

            if (toDelete.isEmpty()) {
                return PruneResult(true, deletedSnapshotsCount = 0, deletedBlobsCount = 0, message = "No snapshots matched prune criteria.")
            }

            // 1. Delete matching snapshot descriptor files; retain any whose delete fails in toKeep
            val snapshotFiles = snapshotsDir.listFiles().associateBy { it.name ?: "" }
            var deletedSnapsCount = 0
            for (snap in toDelete) {
                val fileName = "${snap.id}.json"
                val fileDoc = snapshotFiles[fileName]
                if (fileDoc == null) {
                    deletedSnapsCount++
                } else if (fileDoc.delete()) {
                    deletedSnapsCount++
                } else {
                    toKeep.add(snap)
                }
            }

            // 2. Update timeline.json safely
            val updatedTimeline = timelineIndex.copy(
                lastUpdated = System.currentTimeMillis(),
                snapshots = toKeep
            )
            if (!writeTimelineSaf(context, rootDoc, serializeTimelineIndex(updatedTimeline))) {
                return PruneResult(
                    false,
                    deletedSnapshotsCount = deletedSnapsCount,
                    message = "Failed to update timeline index; aborted blob garbage collection.",
                    error = "Timeline write failed"
                )
            }

            // 3. Garbage collect orphaned objects in objects/ pool (aborts cleanly if any active manifest is unreadable)
            val deletedBlobs = garbageCollectObjects(context, rootDoc, snapshotsDir, toKeep)

            PruneResult(
                success = true,
                deletedSnapshotsCount = deletedSnapsCount,
                deletedBlobsCount = deletedBlobs,
                message = "Pruned $deletedSnapsCount snapshot${if (deletedSnapsCount == 1) "" else "s"} and removed $deletedBlobs unreferenced object${if (deletedBlobs == 1) "" else "s"}."
            )
        } catch (e: Exception) {
            e.printStackTrace()
            PruneResult(false, message = "Prune failed: ${e.localizedMessage}", error = e.message)
        }
    }

    private fun garbageCollectObjects(
        context: Context,
        rootDoc: DocumentFile,
        snapshotsDir: DocumentFile,
        activeSnapshots: List<TimelineSnapshotSummary>
    ): Int {
        val objectsDir = rootDoc.findFile(OBJECTS_DIR) ?: return 0
        val activeBlobIds = mutableSetOf<String>()

        val snapshotFiles = snapshotsDir.listFiles().associateBy { it.name ?: "" }
        for (snap in activeSnapshots) {
            val fileDoc = snapshotFiles["${snap.id}.json"] ?: return 0
            val manifestText = try {
                context.contentResolver.openInputStream(fileDoc.uri)?.use { stream ->
                    stream.bufferedReader(Charsets.UTF_8).readText()
                }
            } catch (_: Exception) {
                null
            } ?: return 0
            val manifest = deserializeSnapshot(manifestText) ?: return 0
            for (note in manifest.notes) {
                if (note.blobId.isNotBlank()) {
                    activeBlobIds.add(note.blobId)
                }
                activeBlobIds.add("${note.id}.bignote")
            }
            for (media in manifest.media) {
                if (media.blobId.isNotBlank()) {
                    activeBlobIds.add(media.blobId)
                }
            }
        }

        var deletedBlobs = 0
        for (blobDoc in objectsDir.listFiles()) {
            val name = blobDoc.name ?: continue
            if (!activeBlobIds.contains(name)) {
                if (blobDoc.delete()) {
                    deletedBlobs++
                }
            }
        }
        return deletedBlobs
    }
}
