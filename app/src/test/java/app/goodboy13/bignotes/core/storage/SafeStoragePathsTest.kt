package app.goodboy13.bignotes.core.storage

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SafeStoragePathsTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun rejectsTraversalAndMalformedIds() {
        val invalidIds = listOf(
            "",
            ".",
            "..",
            "../notes_index",
            "foo/bar",
            "foo\\bar",
            "note.1",
            "note\u0000id",
            "a".repeat(129)
        )
        for (id in invalidIds) {
            assertFalse("Expected invalid id: '$id'", SafeStoragePaths.isValidId(id))
        }
        assertTrue(SafeStoragePaths.isValidId("note_1789456000000-abc"))
    }

    @Test
    fun resolveChildFileBlocksEscapeAttempts() {
        val base = tempFolder.newFolder("media")
        assertNotNull(SafeStoragePaths.resolveChildFile(base, "img_12345_abcd1234.jpg"))
        assertNull(SafeStoragePaths.resolveChildFile(base, "../secret.txt"))
        assertNull(SafeStoragePaths.resolveChildFile(base, "sub/img.jpg"))
        assertNull(SafeStoragePaths.resolveChildFile(base, "sub\\img.jpg"))
        assertNull(SafeStoragePaths.resolveChildFile(base, "a..b.jpg"))
        assertNull(SafeStoragePaths.resolveChildFile(base, "."))
        assertNull(SafeStoragePaths.resolveChildFile(base, ".."))
    }

    @Test
    fun atomicWriteBytesOverwritesCleanlyAndLeavesNoTempFiles() {
        val dir = tempFolder.newFolder("notes")
        val target = File(dir, "note_1.bignote")
        val first = "first-payload".toByteArray(Charsets.UTF_8)
        val second = "second-payload-longer".toByteArray(Charsets.UTF_8)

        SafeStoragePaths.atomicWriteBytes(target, first)
        assertArrayEquals(first, target.readBytes())

        SafeStoragePaths.atomicWriteBytes(target, second)
        assertArrayEquals(second, target.readBytes())
        assertEquals(listOf("note_1.bignote"), dir.list()?.toList())
    }
}
