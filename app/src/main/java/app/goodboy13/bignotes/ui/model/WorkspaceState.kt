package app.goodboy13.bignotes.ui.model

/**
 * Explicit state machine for the active workspace canvas session.
 *
 * Makes illegal canvas states unrepresentable: [ActiveNote] can ONLY be constructed when
 * [folder] is a real folder present in the workspace AND [note] is a real note belonging
 * to that exact folder (`note.folderId == folder.id`).
 */
sealed interface CanvasSessionState {
    val activeFolder: FolderItem? get() = null
    val activeNote: NoteItem? get() = null
    val isCanvasEnabled: Boolean get() = false

    /** Workspace contains zero folders; canvas must stay disabled. */
    object NoFolders : CanvasSessionState

    /** A real folder is selected, but no note inside it is active; canvas must stay disabled. */
    data class FolderWithoutActiveNote(val folder: FolderItem) : CanvasSessionState {
        override val activeFolder: FolderItem get() = folder
    }

    /** A real note inside a real matching folder is selected; the ONLY state where canvas is active. */
    @ConsistentCopyVisibility
    data class ActiveNote private constructor(
        val folder: FolderItem,
        val note: NoteItem
    ) : CanvasSessionState {
        override val activeFolder: FolderItem get() = folder
        override val activeNote: NoteItem get() = note
        override val isCanvasEnabled: Boolean get() = true

        companion object {
            fun createIfValid(
                folders: List<FolderItem>,
                notes: List<NoteItem>,
                folder: FolderItem,
                note: NoteItem
            ): ActiveNote? {
                val realFolder = folders.find { it.id == folder.id } ?: return null
                val realNote = notes.find { it.id == note.id && it.folderId == realFolder.id } ?: return null
                return ActiveNote(realFolder, realNote)
            }
        }
    }
}

object WorkspaceSessionResolver {
    fun resolve(
        folders: List<FolderItem>,
        notes: List<NoteItem>,
        requestedFolderId: String?,
        requestedNoteId: String?
    ): CanvasSessionState {
        if (folders.isEmpty()) {
            return CanvasSessionState.NoFolders
        }

        val resolvedFolder = requestedFolderId?.let { fId -> folders.find { it.id == fId } }
            ?: requestedNoteId?.let { nId ->
                val noteFolderId = notes.find { it.id == nId }?.folderId
                folders.find { it.id == noteFolderId }
            }
            ?: folders.first()

        val resolvedNote = requestedNoteId?.let { nId ->
            notes.find { it.id == nId && it.folderId == resolvedFolder.id }
        }

        return if (resolvedNote != null) {
            CanvasSessionState.ActiveNote.createIfValid(folders, notes, resolvedFolder, resolvedNote)
                ?: CanvasSessionState.FolderWithoutActiveNote(resolvedFolder)
        } else {
            CanvasSessionState.FolderWithoutActiveNote(resolvedFolder)
        }
    }
}
