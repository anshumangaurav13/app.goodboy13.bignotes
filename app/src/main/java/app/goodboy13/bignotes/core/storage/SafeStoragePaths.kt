package app.goodboy13.bignotes.core.storage

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Shared path validation and atomic local file write helpers.
 * Prevents path traversal across notes, snapshots, and embedded media, and ensures
 * writes never leave truncated/corrupted files on crash or I/O failure.
 */
object SafeStoragePaths {
    private val SAFE_ID_REGEX = Regex("^[A-Za-z0-9_-]{1,128}$")
    private val SAFE_FILE_NAME_REGEX = Regex("^[A-Za-z0-9._-]{1,200}$")

    fun requireValidId(id: String, label: String = "id"): String {
        if (!SAFE_ID_REGEX.matches(id)) {
            throw IllegalArgumentException("Invalid $label: '$id'")
        }
        return id
    }

    fun isValidId(id: String): Boolean = SAFE_ID_REGEX.matches(id)

    fun isValidFileName(fileName: String): Boolean {
        if (!SAFE_FILE_NAME_REGEX.matches(fileName)) return false
        if (fileName == "." || fileName == ".." || fileName.contains("..")) return false
        return true
    }

    fun requireValidFileName(fileName: String, label: String = "fileName"): String {
        if (!isValidFileName(fileName)) {
            throw IllegalArgumentException("Invalid $label: '$fileName'")
        }
        return fileName
    }

    /**
     * Resolves [childName] strictly within [baseDir] after canonical containment verification.
     * Returns null if [childName] fails validation or escapes [baseDir].
     */
    fun resolveChildFile(baseDir: File, childName: String): File? {
        if (!isValidFileName(childName)) return null
        return try {
            val baseCanonical = baseDir.canonicalFile
            val candidate = File(baseCanonical, childName).canonicalFile
            val basePath = baseCanonical.toPath()
            val candidatePath = candidate.toPath()
            if (candidatePath.startsWith(basePath) && candidatePath != basePath) {
                candidate
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun requireChildFile(baseDir: File, childName: String, label: String = "fileName"): File {
        return resolveChildFile(baseDir, childName)
            ?: throw IllegalArgumentException("Path escapes directory for $label: '$childName'")
    }

    /**
     * Writes [bytes] to a sibling temporary file, calls `fd.sync()`, and atomically moves
     * it into place over [target]. Cleans up the temp file on any error.
     */
    fun atomicWriteBytes(target: File, bytes: ByteArray) {
        val parent = target.parentFile ?: throw IllegalArgumentException("Target has no parent directory: $target")
        if (!parent.exists() && !parent.mkdirs()) {
            throw java.io.IOException("Failed to create parent directory: $parent")
        }
        val tmpFile = File.createTempFile(".${target.name}.", ".tmp", parent)
        var moved = false
        try {
            FileOutputStream(tmpFile).use { fos ->
                fos.write(bytes)
                fos.flush()
                fos.fd.sync()
            }
            moveAtomically(tmpFile, target)
            moved = true
        } finally {
            if (!moved && tmpFile.exists()) {
                tmpFile.delete()
            }
        }
    }

    fun atomicWriteText(target: File, text: String) {
        atomicWriteBytes(target, text.toByteArray(Charsets.UTF_8))
    }

    /**
     * Streams content written by [writer] into a sibling temp file, fsyncs it, and moves it
     * atomically into [target]. If [writer] returns false or throws, [target] is untouched.
     */
    fun atomicWriteStream(target: File, writer: (FileOutputStream) -> Boolean): Boolean {
        val parent = target.parentFile ?: return false
        if (!parent.exists() && !parent.mkdirs()) return false
        val tmpFile = File.createTempFile(".${target.name}.", ".tmp", parent)
        var moved = false
        return try {
            val ok = FileOutputStream(tmpFile).use { fos ->
                val wrote = writer(fos)
                if (wrote) {
                    fos.flush()
                    fos.fd.sync()
                }
                wrote
            }
            if (!ok) {
                false
            } else {
                moveAtomically(tmpFile, target)
                moved = true
                true
            }
        } finally {
            if (!moved && tmpFile.exists()) {
                tmpFile.delete()
            }
        }
    }

    private fun moveAtomically(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }
}
