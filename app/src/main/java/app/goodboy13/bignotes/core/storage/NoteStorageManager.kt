package app.goodboy13.bignotes.core.storage

import android.content.Context
import app.goodboy13.bignotes.core.model.Stroke
import app.goodboy13.bignotes.ui.model.NoteItem
import java.io.File

class NoteStorageManager(private val context: Context) {
    private val cachedTextBlocks = java.util.concurrent.ConcurrentHashMap<String, List<RecognizedTextBlock>>()
    private val noteLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()
    private val indexLock = Any()
    private val foldersLock = Any()
    @Volatile
    private var cachedNotesIndex: List<NoteItem>? = null

    private fun lockForNote(noteId: String): Any = noteLocks.computeIfAbsent(noteId) { Any() }

    private val notesDir: File
        get() = File(context.filesDir, "bignotes").apply { if (!exists()) mkdirs() }

    fun getFileForNote(noteId: String): File {
        val safeId = SafeStoragePaths.requireValidId(noteId, "noteId")
        return SafeStoragePaths.requireChildFile(notesDir, "$safeId.bignote", "noteId")
    }

    val mediaDir: File
        get() = File(context.filesDir, "bignotes_media").apply { if (!exists()) mkdirs() }

    fun getImageFile(fileName: String): File {
        return SafeStoragePaths.requireChildFile(mediaDir, fileName, "imageFileName")
    }

    fun resolveImageFileOrNull(fileName: String): File? {
        return SafeStoragePaths.resolveChildFile(mediaDir, fileName)
    }

    fun writeMediaBytes(fileName: String, bytes: ByteArray) {
        val destFile = getImageFile(fileName)
        SafeStoragePaths.atomicWriteBytes(destFile, bytes)
    }

    fun writeValidatedNoteBytes(noteId: String, bytes: ByteArray) {
        val safeId = SafeStoragePaths.requireValidId(noteId, "noteId")
        synchronized(lockForNote(safeId)) {
            val file = getFileForNote(safeId)
            SafeStoragePaths.atomicWriteBytes(file, bytes)
            cachedTextBlocks.remove(safeId)
        }
    }

    fun invalidateCachedTextBlocks(noteId: String) {
        cachedTextBlocks.remove(noteId)
    }

    fun clearCachedTextBlocks() {
        cachedTextBlocks.clear()
    }

    fun saveImageMedia(uri: android.net.Uri): Pair<String, Pair<Int, Int>>? {
        return try {
            val fileName = "img_${System.currentTimeMillis()}_${java.util.UUID.randomUUID().toString().take(8)}.jpg"
            val destFile = getImageFile(fileName)

            var rotation = 0
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val exif = android.media.ExifInterface(stream)
                    val orientation = exif.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL)
                    rotation = when (orientation) {
                        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90
                        android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180
                        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270
                        else -> 0
                    }
                }
            } catch (e: Exception) {
                // Ignore EXIF errors
            }

            val options = android.graphics.BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                android.graphics.BitmapFactory.decodeStream(stream, null, options)
            }

            val maxDim = 2048
            var sampleSize = 1
            val origW = options.outWidth
            val origH = options.outHeight
            if (origW <= 0 || origH <= 0) return null

            while (origW / sampleSize > maxDim || origH / sampleSize > maxDim) {
                sampleSize *= 2
            }

            val decodeOptions = android.graphics.BitmapFactory.Options().apply {
                inSampleSize = sampleSize
            }
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                android.graphics.BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return null

            val finalBitmap = if (rotation != 0) {
                val matrix = android.graphics.Matrix().apply { postRotate(rotation.toFloat()) }
                val rotated = android.graphics.Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
                rawBitmap.recycle()
                rotated
            } else {
                rawBitmap
            }

            val wrote = SafeStoragePaths.atomicWriteStream(destFile) { out ->
                finalBitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, out)
            }
            val finalW = finalBitmap.width
            val finalH = finalBitmap.height
            finalBitmap.recycle()

            if (!wrote) return null
            Pair(fileName, Pair(finalW, finalH))
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun deleteImageMedia(fileName: String): Boolean {
        val file = SafeStoragePaths.resolveChildFile(mediaDir, fileName) ?: return false
        return if (file.exists()) file.delete() else false
    }

    fun saveNote(
        note: NoteItem,
        strokes: List<Stroke>,
        zoom: Float = 1f,
        scrollY: Float = 0f,
        images: List<app.goodboy13.bignotes.core.model.CanvasImage> = emptyList(),
        textBlocks: List<RecognizedTextBlock> = emptyList()
    ): File {
        val safeId = SafeStoragePaths.requireValidId(note.id, "noteId")
        val updatedAt = if (note.updatedAt > 0L) note.updatedAt else System.currentTimeMillis()
        val createdAt = if (note.createdAt > 0L) note.createdAt else System.currentTimeMillis()
        val file = getFileForNote(safeId)

        synchronized(lockForNote(safeId)) {
            val finalBlocks = if (textBlocks.isNotEmpty()) {
                textBlocks
            } else {
                cachedTextBlocks[safeId] ?: loadNoteUnlocked(safeId)?.textBlocks ?: emptyList()
            }
            val doc = BigNoteDocument(
                noteId = safeId,
                folderId = note.folderId,
                title = note.title,
                createdAt = createdAt,
                updatedAt = updatedAt,
                zoom = zoom,
                scrollY = scrollY,
                strokes = strokes,
                images = images,
                textBlocks = finalBlocks
            )
            val bytes = BigNoteBinaryFormat.serialize(doc)
            SafeStoragePaths.atomicWriteBytes(file, bytes)
            cachedTextBlocks[safeId] = finalBlocks
        }

        val count = strokes.size
        var maxY = 0f
        for (s in strokes) {
            val halfBase = s.baseWidth * 0.5f
            for (p in s.points) {
                val ptY = p.y + halfBase * p.pressure
                if (ptY > maxY) maxY = ptY
            }
        }
        val preview = if (count == 0) "Empty note" else "$count stroke${if (count == 1) "" else "s"}"
        val updatedItem = note.copy(
            previewText = preview,
            updatedAt = updatedAt,
            maxY = maxY,
            strokeCount = count
        )
        synchronized(indexLock) {
            val currentIndex = cachedNotesIndex ?: loadNotesIndexUnlocked() ?: emptyList()
            val nextIndex = if (currentIndex.any { it.id == safeId }) {
                currentIndex.map { if (it.id == safeId) updatedItem else it }
            } else {
                currentIndex + updatedItem
            }
            saveNotesIndexUnlocked(nextIndex)
        }

        return file
    }

    /**
     * Renames a note without clobbering strokes, embedded images, viewport, or cached text blocks.
     * Safe for notes that have never been opened into memory.
     */
    fun renameNoteMetadata(noteId: String, newTitle: String, updatedAt: Long = System.currentTimeMillis()): NoteItem? {
        val safeId = SafeStoragePaths.requireValidId(noteId, "noteId")
        synchronized(lockForNote(safeId)) {
            val file = getFileForNote(safeId)
            if (file.exists()) {
                val doc = loadNoteUnlocked(safeId) ?: return null
                val updatedDoc = doc.copy(title = newTitle, updatedAt = updatedAt)
                val bytes = BigNoteBinaryFormat.serialize(updatedDoc)
                SafeStoragePaths.atomicWriteBytes(file, bytes)
                cachedTextBlocks[safeId] = updatedDoc.textBlocks
            }
        }
        return synchronized(indexLock) {
            val currentIndex = cachedNotesIndex ?: loadNotesIndexUnlocked() ?: emptyList()
            val existing = currentIndex.find { it.id == safeId } ?: return@synchronized null
            val updatedItem = existing.copy(title = newTitle, updatedAt = updatedAt)
            val nextIndex = currentIndex.map { if (it.id == safeId) updatedItem else it }
            saveNotesIndexUnlocked(nextIndex)
            updatedItem
        }
    }

    private fun loadNoteUnlocked(noteId: String): BigNoteDocument? {
        val file = getFileForNote(noteId)
        if (!file.exists()) return null
        return try {
            val bytes = file.readBytes()
            BigNoteBinaryFormat.deserialize(bytes)?.also { doc ->
                cachedTextBlocks[noteId] = doc.textBlocks
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun loadNote(noteId: String): BigNoteDocument? {
        if (!SafeStoragePaths.isValidId(noteId)) return null
        return synchronized(lockForNote(noteId)) {
            loadNoteUnlocked(noteId)
        }
    }

    fun updateNoteTextBlocks(noteId: String, textBlocks: List<RecognizedTextBlock>): Boolean {
        if (!SafeStoragePaths.isValidId(noteId)) return false
        return synchronized(lockForNote(noteId)) {
            val cached = cachedTextBlocks[noteId]
            if (cached != null && cached == textBlocks) return@synchronized true
            val file = getFileForNote(noteId)
            if (!file.exists()) return@synchronized false
            try {
                val doc = loadNoteUnlocked(noteId) ?: return@synchronized false
                if (doc.textBlocks == textBlocks) {
                    cachedTextBlocks[noteId] = textBlocks
                    return@synchronized true
                }
                val updated = doc.copy(textBlocks = textBlocks)
                val bytes = BigNoteBinaryFormat.serialize(updated)
                SafeStoragePaths.atomicWriteBytes(file, bytes)
                cachedTextBlocks[noteId] = textBlocks
                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }
    }

    fun deleteNote(noteId: String): Boolean {
        if (!SafeStoragePaths.isValidId(noteId)) return false
        val deleted = synchronized(lockForNote(noteId)) {
            val file = getFileForNote(noteId)
            val result = if (file.exists()) file.delete() else true
            cachedTextBlocks.remove(noteId)
            result
        }
        synchronized(indexLock) {
            val currentIndex = cachedNotesIndex ?: loadNotesIndexUnlocked()
            if (currentIndex != null) {
                val updated = currentIndex.filter { it.id != noteId }
                saveNotesIndexUnlocked(updated)
            }
        }
        return deleted
    }

    fun listSavedNoteIds(): List<String> {
        return notesDir.listFiles { file -> file.extension == "bignote" }
            ?.map { it.nameWithoutExtension }
            ?: emptyList()
    }

    fun readNoteMetadata(noteId: String): BigNoteMetadata? {
        val file = getFileForNote(noteId)
        if (!file.exists()) return null
        return try {
            val bytes = file.readBytes()
            BigNoteBinaryFormat.deserializeMetadata(bytes)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun saveNotesIndexUnlocked(notes: List<NoteItem>): Boolean {
        return try {
            val jsonArray = org.json.JSONArray()
            for (n in notes) {
                val obj = org.json.JSONObject()
                obj.put("id", n.id)
                obj.put("folderId", n.folderId)
                obj.put("title", n.title)
                obj.put("previewText", n.previewText)
                obj.put("createdAt", n.createdAt)
                obj.put("updatedAt", n.updatedAt)
                obj.put("maxY", n.maxY.toDouble())
                obj.put("strokeCount", n.strokeCount)
                jsonArray.put(obj)
            }
            val indexFile = File(context.filesDir, "notes_index.json")
            SafeStoragePaths.atomicWriteText(indexFile, jsonArray.toString())
            cachedNotesIndex = notes
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun saveNotesIndex(notes: List<NoteItem>): Boolean {
        return synchronized(indexLock) {
            saveNotesIndexUnlocked(notes)
        }
    }

    private fun loadNotesIndexUnlocked(): List<NoteItem>? {
        val indexFile = File(context.filesDir, "notes_index.json")
        if (!indexFile.exists()) return null
        return try {
            val text = indexFile.readText()
            val jsonArray = org.json.JSONArray(text)
            val list = mutableListOf<NoteItem>()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                list.add(
                    NoteItem(
                        id = obj.getString("id"),
                        folderId = obj.getString("folderId"),
                        title = obj.getString("title"),
                        previewText = obj.optString("previewText", ""),
                        createdAt = obj.optLong("createdAt", 0L),
                        updatedAt = obj.optLong("updatedAt", 0L),
                        maxY = obj.optDouble("maxY", 0.0).toFloat(),
                        strokeCount = obj.optInt("strokeCount", 0)
                    )
                )
            }
            cachedNotesIndex = list
            list
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun loadNotesIndex(): List<NoteItem>? {
        return synchronized(indexLock) {
            loadNotesIndexUnlocked()
        }
    }

    fun loadAllNotesMetadataFast(): List<NoteItem> {
        val savedIds = listSavedNoteIds().toSet()
        if (savedIds.isEmpty()) {
            val empty = emptyList<NoteItem>()
            saveNotesIndex(empty)
            return empty
        }

        val cached = loadNotesIndex()
        val validCached = cached?.filter { savedIds.contains(it.id) } ?: emptyList()
        val cachedIds = validCached.map { it.id }.toSet()

        // If cache matches disk files exactly, return it directly without extra I/O
        if (cached != null && cachedIds.size == savedIds.size && cached.size == validCached.size) {
            return cached
        }

        // Discover missing notes from disk and reconcile
        val missingIds = savedIds - cachedIds
        val discoveredNotes = mutableListOf<NoteItem>()
        for (id in missingIds) {
            val file = getFileForNote(id)
            if (!file.exists()) continue
            try {
                val bytes = file.readBytes()
                val doc = BigNoteBinaryFormat.deserialize(bytes)
                val count = doc.strokes.size
                var maxY = 0f
                for (s in doc.strokes) {
                    val halfBase = s.baseWidth * 0.5f
                    for (p in s.points) {
                        val ptY = p.y + halfBase * p.pressure
                        if (ptY > maxY) maxY = ptY
                    }
                }
                val preview = if (count == 0) "Empty note" else "$count stroke${if (count == 1) "" else "s"}"
                discoveredNotes.add(
                    NoteItem(
                        id = doc.noteId,
                        folderId = doc.folderId,
                        title = doc.title,
                        previewText = preview,
                        createdAt = doc.createdAt,
                        updatedAt = doc.updatedAt,
                        maxY = maxY,
                        strokeCount = count
                    )
                )
            } catch (e: Exception) {
                val meta = readNoteMetadata(id)
                if (meta != null) {
                    discoveredNotes.add(
                        NoteItem(
                            id = meta.noteId,
                            folderId = meta.folderId,
                            title = meta.title,
                            previewText = "Note",
                            createdAt = meta.createdAt,
                            updatedAt = meta.updatedAt,
                            maxY = 0f,
                            strokeCount = 0
                        )
                    )
                }
            }
        }

        val reconciled = validCached + discoveredNotes

        // Ensure every folder referenced by a note exists in folders.json
        val existingFolders = loadFolders() ?: emptyList()
        val existingFolderIds = existingFolders.map { it.id }.toSet()
        val missingFolderIds = reconciled.map { it.folderId }.distinct().filter { !existingFolderIds.contains(it) }
        if (missingFolderIds.isNotEmpty()) {
            val addedFolders = missingFolderIds.map { fId ->
                app.goodboy13.bignotes.ui.model.FolderItem(
                    id = fId,
                    name = if (fId == "folder_main") "Main" else "Restored Folder",
                    noteCount = 0
                )
            }
            saveFolders(existingFolders + addedFolders)
        }

        saveNotesIndex(reconciled)
        return reconciled
    }

    fun saveFolders(folders: List<app.goodboy13.bignotes.ui.model.FolderItem>): Boolean {
        return synchronized(foldersLock) {
            try {
                val jsonArray = org.json.JSONArray()
                for (f in folders) {
                    val obj = org.json.JSONObject()
                    obj.put("id", f.id)
                    obj.put("name", f.name)
                    obj.put("createdAt", f.createdAt)
                    jsonArray.put(obj)
                }
                val foldersFile = File(context.filesDir, "folders.json")
                SafeStoragePaths.atomicWriteText(foldersFile, jsonArray.toString())
                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }
    }

    fun loadFolders(): List<app.goodboy13.bignotes.ui.model.FolderItem>? {
        return synchronized(foldersLock) {
            val foldersFile = File(context.filesDir, "folders.json")
            if (!foldersFile.exists()) return@synchronized null
            try {
                val text = foldersFile.readText()
                val jsonArray = org.json.JSONArray(text)
                val list = mutableListOf<app.goodboy13.bignotes.ui.model.FolderItem>()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    list.add(
                        app.goodboy13.bignotes.ui.model.FolderItem(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            noteCount = 0,
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
                list
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }
    }

    /**
     * Seeds initial "Main" folder and "Note 1" on a brand-new installation.
     * If folders.json already exists (even if empty because user deleted all folders),
     * it respects user choices and will not re-create deleted items.
     */
    fun initializeDefaultWorkspaceIfEmpty(): Pair<List<app.goodboy13.bignotes.ui.model.FolderItem>, List<NoteItem>> {
        val foldersFile = File(context.filesDir, "folders.json")
        val indexFile = File(context.filesDir, "notes_index.json")
        val savedNotes = listSavedNoteIds()

        if (!foldersFile.exists() && !indexFile.exists() && savedNotes.isEmpty()) {
            val defaultFolder = app.goodboy13.bignotes.ui.model.FolderItem(
                id = "folder_main",
                name = "Main",
                noteCount = 1,
                createdAt = System.currentTimeMillis()
            )
            val defaultNote = NoteItem(
                id = "note_1",
                folderId = "folder_main",
                title = "Note 1",
                previewText = "Empty note",
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                maxY = 0f,
                strokeCount = 0
            )
            saveFolders(listOf(defaultFolder))
            saveNote(defaultNote, emptyList())
            return Pair(listOf(defaultFolder), listOf(defaultNote))
        }

        val loadedFolders = loadFolders() ?: emptyList()
        val loadedNotes = loadAllNotesMetadataFast()
        return Pair(loadedFolders, loadedNotes)
    }
}
