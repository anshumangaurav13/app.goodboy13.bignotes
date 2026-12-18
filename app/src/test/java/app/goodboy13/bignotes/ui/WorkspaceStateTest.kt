package app.goodboy13.bignotes.ui

import app.goodboy13.bignotes.ui.model.CanvasSessionState
import app.goodboy13.bignotes.ui.model.FolderItem
import app.goodboy13.bignotes.ui.model.NoteItem
import app.goodboy13.bignotes.ui.model.WorkspaceSessionResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceStateTest {

    private val folderA = FolderItem(id = "fA", name = "Folder A", noteCount = 1)
    private val folderB = FolderItem(id = "fB", name = "Folder B", noteCount = 0)
    private val noteA1 = NoteItem(id = "nA1", folderId = "fA", title = "Note A1")
    private val orphanNote = NoteItem(id = "nOrphan", folderId = "deleted_folder", title = "Orphan")

    @Test
    fun noFoldersAlwaysDisablesCanvasEvenIfNoteRequested() {
        val state = WorkspaceSessionResolver.resolve(
            folders = emptyList(),
            notes = listOf(noteA1, orphanNote),
            requestedFolderId = "fA",
            requestedNoteId = "nA1"
        )
        assertTrue(state is CanvasSessionState.NoFolders)
        assertFalse(state.isCanvasEnabled)
        assertNull(state.activeFolder)
        assertNull(state.activeNote)
    }

    @Test
    fun emptyFolderSelectionDisablesCanvasAndDoesNotLeakPreviousNote() {
        val state = WorkspaceSessionResolver.resolve(
            folders = listOf(folderA, folderB),
            notes = listOf(noteA1),
            requestedFolderId = folderB.id,
            requestedNoteId = null
        )
        assertEquals(CanvasSessionState.FolderWithoutActiveNote(folderB), state)
        assertFalse(state.isCanvasEnabled)
        assertEquals(folderB, state.activeFolder)
        assertNull(state.activeNote)
    }

    @Test
    fun crossFolderNoteMismatchDisablesCanvas() {
        val state = WorkspaceSessionResolver.resolve(
            folders = listOf(folderA, folderB),
            notes = listOf(noteA1),
            requestedFolderId = folderB.id,
            requestedNoteId = noteA1.id
        )
        assertEquals(CanvasSessionState.FolderWithoutActiveNote(folderB), state)
        assertFalse(state.isCanvasEnabled)
        assertNull(state.activeNote)
    }

    @Test
    fun orphanNoteWithMissingFolderCannotActivateCanvas() {
        val state = WorkspaceSessionResolver.resolve(
            folders = listOf(folderA),
            notes = listOf(orphanNote),
            requestedFolderId = null,
            requestedNoteId = orphanNote.id
        )
        assertEquals(CanvasSessionState.FolderWithoutActiveNote(folderA), state)
        assertFalse(state.isCanvasEnabled)
        assertNull(state.activeNote)
        assertNull(CanvasSessionState.ActiveNote.createIfValid(listOf(folderA), listOf(orphanNote), folderA, orphanNote))
    }

    @Test
    fun realNoteInsideMatchingRealFolderActivatesCanvas() {
        val state = WorkspaceSessionResolver.resolve(
            folders = listOf(folderA, folderB),
            notes = listOf(noteA1),
            requestedFolderId = folderA.id,
            requestedNoteId = noteA1.id
        )
        assertTrue(state is CanvasSessionState.ActiveNote)
        assertTrue(state.isCanvasEnabled)
        assertEquals(folderA, state.activeFolder)
        assertEquals(noteA1, state.activeNote)
    }

    @Test
    fun activeNoteCannotBeCreatedForUnregisteredFolderOrNote() {
        val unregisteredFolder = FolderItem(id = "ghost", name = "Ghost")
        assertNull(
            CanvasSessionState.ActiveNote.createIfValid(
                folders = listOf(folderA),
                notes = listOf(noteA1),
                folder = unregisteredFolder,
                note = noteA1
            )
        )
    }
}
