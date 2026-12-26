package app.goodboy13.bignotes.ui.sidebar

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.goodboy13.bignotes.core.export.PageFormat
import app.goodboy13.bignotes.core.export.PdfMargin
import app.goodboy13.bignotes.core.search.model.SearchHit
import app.goodboy13.bignotes.ui.components.AcHairlineVertical
import app.goodboy13.bignotes.ui.model.FolderItem
import app.goodboy13.bignotes.ui.model.NoteItem
import app.goodboy13.bignotes.ui.model.NoteSortOrder
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import kotlin.math.roundToInt

object SidebarLayoutDefaults {
    val dividerWidth: Dp = AcTokens.HairlineWidth

    fun folderWidth(screenWidthDp: Int, isPortrait: Boolean): Dp = when {
        screenWidthDp < 600 -> 120.dp
        isPortrait -> 136.dp
        else -> 152.dp
    }

    fun noteWidth(screenWidthDp: Int, isPortrait: Boolean): Dp = when {
        screenWidthDp < 600 -> 156.dp
        isPortrait -> 168.dp
        else -> 176.dp
    }

    fun totalWidth(screenWidthDp: Int, isPortrait: Boolean, isFoldersVisible: Boolean = true): Dp =
        (if (isFoldersVisible) folderWidth(screenWidthDp, isPortrait) + dividerWidth else 0.dp) +
            noteWidth(screenWidthDp, isPortrait) + dividerWidth

    /**
     * When the remaining canvas width beside an open sidebar is narrower than comfortable chrome width
     * (e.g. phones < 600dp), treat the sidebar as a modal drawer so header/tool rail remain usable.
     */
    fun shouldPushCanvasChrome(
        screenWidthDp: Int,
        isPortrait: Boolean,
        isFoldersVisible: Boolean = true,
        minChromeWidthDp: Int = 340
    ): Boolean {
        val remaining = screenWidthDp.dp - totalWidth(screenWidthDp, isPortrait, isFoldersVisible)
        return remaining >= minChromeWidthDp.dp
    }
}

/**
 * Strictly docked dual sidebar panel:
 * Flat edges, zero rounded corners, zero drop shadow; separated from canvas by a 1dp hairline.
 * Tonal surface step: Folders (`surface1`) | 1dp hairline | Notes (`surface2`) | 1dp hairline | Canvas (`surface0`).
 */
@Composable
fun DualSidebarContainer(
    isVisible: Boolean,
    folders: List<FolderItem>,
    selectedFolderId: String?,
    notes: List<NoteItem>,
    selectedNoteId: String?,
    sortOrder: NoteSortOrder = NoteSortOrder.MODIFIED_DESC,
    onSortOrderChange: (NoteSortOrder) -> Unit = {},
    onFolderSelect: (String) -> Unit,
    onFolderDelete: (String) -> Unit,
    onFolderRename: ((folderId: String, newName: String) -> Unit)? = null,
    onNoteSelect: (String) -> Unit,
    onNoteDelete: (String) -> Unit,
    onNoteRename: ((noteId: String, newTitle: String) -> Unit)? = null,
    onNoteExportPdf: ((NoteItem) -> Unit)? = null,
    onAddFolder: () -> Unit,
    onAddNote: () -> Unit,
    isFoldersVisible: Boolean = true,
    onToggleFoldersVisible: () -> Unit = {},
    onCloseSidebar: (() -> Unit)? = null,
    onOpenSettings: () -> Unit,
    isDarkMode: Boolean = false,
    onToggleDarkMode: () -> Unit = {},
    searchHits: Map<String, List<SearchHit>> = emptyMap(),
    onSearchQueryChanged: ((String) -> Unit)? = null,
    onSearchHitSelected: ((SearchHit) -> Unit)? = null,
    pageFormat: PageFormat = PageFormat.A4,
    margin: PdfMargin = PdfMargin.NONE,
    getPageCount: ((NoteItem) -> Int)? = null,
    totalNotesCount: Int = notes.size,
    topOffset: Dp = 0.dp,
    foldersProgress: Float = if (isFoldersVisible) 1f else 0f,
    modifier: Modifier = Modifier
) {
    val palette = AcTheme.palette
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val isPortrait = configuration.orientation == Configuration.ORIENTATION_PORTRAIT
    val screenWidth = configuration.screenWidthDp

    val folderWidth = SidebarLayoutDefaults.folderWidth(screenWidth, isPortrait)
    val noteWidth = SidebarLayoutDefaults.noteWidth(screenWidth, isPortrait)
    val clampedFoldersProgress = foldersProgress.coerceIn(0f, 1f)

    Row(
        modifier = modifier
            .fillMaxHeight()
            .background(palette.surface2)
    ) {
        if (clampedFoldersProgress > 0.001f) {
            val dividerWidth = AcTokens.HairlineWidth
            val fullFolderPaneWidth = folderWidth + dividerWidth
            val fullFolderPanePx = with(density) { fullFolderPaneWidth.toPx() }
            Box(
                modifier = Modifier
                    .width(fullFolderPaneWidth * clampedFoldersProgress)
                    .fillMaxHeight()
                    .clipToBounds()
            ) {
                Row(
                    modifier = Modifier
                        .requiredWidth(fullFolderPaneWidth)
                        .fillMaxHeight()
                        .offset {
                            IntOffset(
                                x = (-(1f - clampedFoldersProgress) * fullFolderPanePx).roundToInt(),
                                y = 0
                            )
                        }
                ) {
                    FoldersSidebar(
                        folders = folders,
                        selectedFolderId = selectedFolderId,
                        onFolderSelect = onFolderSelect,
                        onFolderDelete = onFolderDelete,
                        onFolderRename = onFolderRename,
                        onAddFolder = onAddFolder,
                        onOpenSettings = onOpenSettings,
                        isDarkMode = isDarkMode,
                        onToggleDarkMode = onToggleDarkMode,
                        onToggleCollapse = onToggleFoldersVisible,
                        totalNotesCount = totalNotesCount,
                        topOffset = topOffset,
                        modifier = Modifier
                            .width(folderWidth)
                            .fillMaxHeight()
                    )

                    AcHairlineVertical()
                }
            }
        }

        NotesSidebar(
            notes = notes,
            selectedNoteId = selectedNoteId,
            sortOrder = sortOrder,
            onSortOrderChange = onSortOrderChange,
            canAddNote = folders.isNotEmpty(),
            onNoteSelect = onNoteSelect,
            onNoteDelete = onNoteDelete,
            onNoteRename = onNoteRename,
            onNoteExportPdf = onNoteExportPdf,
            onAddNote = onAddNote,
            isFoldersVisible = isFoldersVisible,
            onToggleFoldersVisible = onToggleFoldersVisible,
            onCloseSidebar = onCloseSidebar,
            onOpenSettings = onOpenSettings,
            isDarkMode = isDarkMode,
            onToggleDarkMode = onToggleDarkMode,
            searchHits = searchHits,
            onSearchQueryChanged = onSearchQueryChanged,
            onSearchHitSelected = onSearchHitSelected,
            pageFormat = pageFormat,
            margin = margin,
            getPageCount = getPageCount,
            topOffset = topOffset,
            modifier = Modifier
                .width(noteWidth)
                .fillMaxHeight()
        )

        // Single 1dp hairline boundary separating docked sidebar from canvas
        AcHairlineVertical()
    }
}
