package app.goodboy13.bignotes.ui.sidebar

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewSidebar
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.bignotes.core.export.PageFormat
import app.goodboy13.bignotes.core.export.PdfMargin
import app.goodboy13.bignotes.core.export.PdfPagePaginator
import app.goodboy13.bignotes.core.search.model.SearchHit
import app.goodboy13.bignotes.ui.components.AcHairlineHorizontal
import app.goodboy13.bignotes.ui.components.AcIconButton
import app.goodboy13.bignotes.ui.components.AcSectionLabel
import app.goodboy13.bignotes.ui.components.AcTelemetryEmptyState
import app.goodboy13.bignotes.ui.components.AcWellInput
import app.goodboy13.bignotes.ui.components.InPlaceRenameField
import app.goodboy13.bignotes.ui.components.SwipeToRevealItem
import app.goodboy13.bignotes.ui.components.acThinScrollbar
import app.goodboy13.bignotes.ui.model.NoteItem
import app.goodboy13.bignotes.ui.model.NoteSortOrder
import app.goodboy13.bignotes.ui.model.sortedWithOrder
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.AcType
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import app.goodboy13.bignotes.ui.theme.tactilePress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

@Composable
fun NotesSidebar(
    notes: List<NoteItem>,
    selectedNoteId: String?,
    sortOrder: NoteSortOrder = NoteSortOrder.MODIFIED_DESC,
    onSortOrderChange: (NoteSortOrder) -> Unit = {},
    onNoteSelect: (String) -> Unit,
    onNoteDelete: (String) -> Unit,
    onNoteRename: ((noteId: String, newTitle: String) -> Unit)? = null,
    onNoteExportPdf: ((NoteItem) -> Unit)? = null,
    onAddNote: () -> Unit,
    canAddNote: Boolean = true,
    isFoldersVisible: Boolean = true,
    onToggleFoldersVisible: (() -> Unit)? = null,
    onCloseSidebar: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    isDarkMode: Boolean = false,
    onToggleDarkMode: () -> Unit = {},
    searchHits: Map<String, List<SearchHit>> = emptyMap(),
    onSearchQueryChanged: ((String) -> Unit)? = null,
    onSearchHitSelected: ((SearchHit) -> Unit)? = null,
    pageFormat: PageFormat = PageFormat.A4,
    margin: PdfMargin = PdfMargin.NONE,
    getPageCount: ((NoteItem) -> Int)? = null,
    topOffset: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val palette = AcTheme.palette
    var editingNoteId by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val filteredNotes = remember(notes, searchQuery, searchHits, sortOrder) {
        val baseList = if (searchQuery.isBlank()) notes
        else {
            val q = searchQuery.trim().lowercase()
            notes.filter { note ->
                note.title.lowercase().contains(q) ||
                    formatCreationDateTime(note.createdAt).lowercase().contains(q) ||
                    searchHits.containsKey(note.id)
            }
        }
        baseList.sortedWithOrder(sortOrder)
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(palette.surface2)
    ) {
        if (topOffset > 0.dp) {
            Spacer(modifier = Modifier.fillMaxWidth().height(topOffset))
        }

        // Docked header strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(AcTokens.HeaderHeight)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (onToggleFoldersVisible != null) {
                    AcIconButton(
                        icon = if (!isFoldersVisible) Icons.Default.FolderOpen else Icons.AutoMirrored.Filled.ViewSidebar,
                        contentDescription = if (!isFoldersVisible) "Show Folders" else "Hide Folders",
                        onClick = onToggleFoldersVisible,
                        size = 28.dp,
                        iconSize = 16.dp
                    )
                }
                AcSectionLabel(text = "Notes")
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Box {
                    AcIconButton(
                        icon = Icons.AutoMirrored.Filled.Sort,
                        contentDescription = "Sort Notes",
                        onClick = { sortMenuExpanded = true },
                        size = 28.dp,
                        iconSize = 16.dp
                    )

                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false },
                        containerColor = palette.surface1,
                        shape = AcTokens.ShapeOuter,
                        shadowElevation = 6.dp,
                        modifier = Modifier.border(AcTokens.HairlineWidth, palette.hairline, AcTokens.ShapeOuter)
                    ) {
                        AcSectionLabel(
                            text = "Sort By",
                            color = palette.inkSubtle,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                        AcHairlineHorizontal()
                        SortDropdownRow("Modified (Newest)", Icons.Default.Schedule, sortOrder == NoteSortOrder.MODIFIED_DESC) {
                            onSortOrderChange(NoteSortOrder.MODIFIED_DESC); sortMenuExpanded = false
                        }
                        SortDropdownRow("Modified (Oldest)", Icons.Default.Schedule, sortOrder == NoteSortOrder.MODIFIED_ASC) {
                            onSortOrderChange(NoteSortOrder.MODIFIED_ASC); sortMenuExpanded = false
                        }
                        AcHairlineHorizontal()
                        SortDropdownRow("Created (Newest)", Icons.Default.CalendarToday, sortOrder == NoteSortOrder.CREATED_DESC) {
                            onSortOrderChange(NoteSortOrder.CREATED_DESC); sortMenuExpanded = false
                        }
                        SortDropdownRow("Created (Oldest)", Icons.Default.CalendarToday, sortOrder == NoteSortOrder.CREATED_ASC) {
                            onSortOrderChange(NoteSortOrder.CREATED_ASC); sortMenuExpanded = false
                        }
                        AcHairlineHorizontal()
                        SortDropdownRow("Title (A → Z)", Icons.Default.SortByAlpha, sortOrder == NoteSortOrder.TITLE_ASC) {
                            onSortOrderChange(NoteSortOrder.TITLE_ASC); sortMenuExpanded = false
                        }
                        SortDropdownRow("Title (Z → A)", Icons.Default.SortByAlpha, sortOrder == NoteSortOrder.TITLE_DESC) {
                            onSortOrderChange(NoteSortOrder.TITLE_DESC); sortMenuExpanded = false
                        }
                    }
                }

                AcIconButton(
                    icon = Icons.AutoMirrored.Filled.NoteAdd,
                    contentDescription = if (canAddNote) "New Note" else "Create a folder first",
                    onClick = onAddNote,
                    enabled = canAddNote,
                    size = 28.dp,
                    iconSize = 16.dp,
                    tint = palette.accent
                )

                if (onCloseSidebar != null) {
                    AcIconButton(
                        icon = Icons.Default.Close,
                        contentDescription = "Close Sidebar",
                        onClick = onCloseSidebar,
                        size = 28.dp,
                        iconSize = 15.dp
                    )
                }
            }
        }

        AcHairlineHorizontal()

        // Recessed Tonal Well Search Bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            AcWellInput(
                value = searchQuery,
                onValueChange = {
                    searchQuery = it
                    onSearchQueryChanged?.invoke(it)
                },
                placeholder = "Search notes…",
                leadingIcon = Icons.Default.Search,
                height = 36.dp,
                trailingContent = if (searchQuery.isNotEmpty()) {
                    {
                        AcIconButton(
                            icon = Icons.Default.Close,
                            contentDescription = "Clear search",
                            onClick = {
                                searchQuery = ""
                                onSearchQueryChanged?.invoke("")
                            },
                            size = 24.dp,
                            iconSize = 13.dp
                        )
                    }
                } else null,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Count & active sort row (JetBrains Mono tabular-nums)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = String.format(Locale.US, "%02d", filteredNotes.size),
                style = AcType.monoTelemetry.copy(fontSize = 10.sp),
                color = palette.inkSubtle,
                maxLines = 1
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(AcTokens.ShapeInner)
                    .clickable { sortMenuExpanded = true }
                    .padding(horizontal = 3.dp, vertical = 2.dp)
            ) {
                Text(
                    text = sortOrder.shortLabel.uppercase(),
                    style = AcType.monoTelemetry.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Medium),
                    color = palette.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = "Change sort order",
                    tint = palette.accent,
                    modifier = Modifier.size(13.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        AcHairlineHorizontal()

        // Tonal Zebra Band Notes List
        if (notes.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                AcTelemetryEmptyState(
                    statusLine = if (canAddNote) "NO NOTES // 0 RECORDS" else "NO FOLDER // SELECT FIRST",
                    actionLabel = if (canAddNote) "New Note" else null,
                    onAction = if (canAddNote) onAddNote else null,
                    actionEnabled = canAddNote
                )
            }
        } else if (filteredNotes.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                AcTelemetryEmptyState(
                    statusLine = "NO MATCHES // 0 RESULTS",
                    actionLabel = "Clear Filter",
                    onAction = {
                        searchQuery = ""
                        onSearchQueryChanged?.invoke("")
                    }
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .acThinScrollbar(listState, palette.surface4),
                contentPadding = PaddingValues(0.dp)
            ) {
                itemsIndexed(filteredNotes, key = { _, note -> note.id }) { index, note ->
                    val isSelected = note.id == selectedNoteId
                    val isEditing = note.id == editingNoteId
                    // Tonal zebra bands (surface1 / surface2 alternating, zero row borders)
                    val zebraBg = if (index % 2 == 1) palette.surface1 else palette.surface2
                    SwipeToRevealItem(
                        onDelete = { onNoteDelete(note.id) },
                        onActionRight = if (onNoteExportPdf != null) { { onNoteExportPdf(note) } } else null,
                        actionRightColor = palette.accent,
                        revealWidthDp = 52,
                        shape = androidx.compose.ui.graphics.RectangleShape,
                        foregroundColor = zebraBg,
                        modifier = Modifier.animateItem()
                    ) {
                        NoteRowItem(
                            note = note,
                            isSelected = isSelected,
                            isEditing = isEditing,
                            zebraBg = zebraBg,
                            matchingHits = searchHits[note.id],
                            pageFormat = pageFormat,
                            margin = margin,
                            getPageCount = getPageCount,
                            onClick = {
                                onNoteSelect(note.id)
                                searchHits[note.id]?.firstOrNull()?.let { hit ->
                                    onSearchHitSelected?.invoke(hit)
                                }
                            },
                            onLongClick = { editingNoteId = note.id },
                            onCommitRename = { newTitle ->
                                onNoteRename?.invoke(note.id, newTitle)
                                editingNoteId = null
                            },
                            onCancelRename = { editingNoteId = null }
                        )
                    }
                }
            }
        }

        AcHairlineHorizontal()

        // Bottom telemetry strip matching status bar height
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(AcTokens.StatusBarHeight)
                .background(palette.surface2)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "← DEL",
                style = AcType.monoTelemetry.copy(fontSize = 9.5.sp),
                color = palette.inkSubtle,
                maxLines = 1
            )
            Text(
                text = "→ EXP",
                style = AcType.monoTelemetry.copy(fontSize = 9.5.sp),
                color = palette.inkSubtle,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SortDropdownRow(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    val palette = AcTheme.palette
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                fontFamily = MaterialTheme.typography.bodySmall.fontFamily,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) palette.accent else palette.ink
            )
        },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) palette.accent else palette.inkMuted,
                modifier = Modifier.size(16.dp)
            )
        },
        trailingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(15.dp)
                )
            }
        } else null,
        onClick = onClick
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoteRowItem(
    note: NoteItem,
    isSelected: Boolean,
    isEditing: Boolean,
    zebraBg: Color,
    matchingHits: List<SearchHit>? = null,
    pageFormat: PageFormat = PageFormat.A4,
    margin: PdfMargin = PdfMargin.NONE,
    getPageCount: ((NoteItem) -> Int)? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCommitRename: (String) -> Unit,
    onCancelRename: () -> Unit
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()

    val targetBg = when {
        isSelected -> palette.surface3
        isHovered -> palette.surface3.copy(alpha = 0.72f)
        else -> zebraBg
    }
    val bgColor by animateColorAsState(
        targetValue = targetBg,
        animationSpec = BigNotesMotion.fastTween(reducedMotion = reducedMotion),
        label = "noteRowBg"
    )

    val clickModifier = if (!isEditing) {
        Modifier.combinedClickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick,
            onLongClick = onLongClick
        )
    } else Modifier

    val pageCount = remember(note, pageFormat, margin) {
        getPageCount?.invoke(note) ?: run {
            val worldH = PdfPagePaginator.getWorldPageHeight(pageFormat, margin.marginPt)
            if (note.maxY <= 0f || note.strokeCount == 0) 1 else max(1, ceil(note.maxY / worldH).toInt())
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tactilePress(isPressed = isPressed && !isEditing, reducedMotion = reducedMotion)
            .background(bgColor)
            .hoverable(interactionSource = interactionSource, enabled = !isEditing)
            .then(clickModifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left 2dp active accent bar (no outer borders!)
        Box(
            modifier = Modifier
                .width(2.dp)
                .height(if (isSelected) 40.dp else 0.dp)
                .background(if (isSelected) palette.accent else Color.Transparent)
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp, vertical = if (isEditing) 6.dp else 9.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isEditing) {
                    InPlaceRenameField(
                        initialText = note.title,
                        onCommit = onCommitRename,
                        onCancel = onCancelRename,
                        modifier = Modifier.weight(1f),
                        textStyle = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp
                        )
                    )
                } else {
                    Text(
                        text = note.title,
                        fontFamily = MaterialTheme.typography.titleSmall.fontFamily,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 14.sp,
                        color = if (isSelected) palette.ink else palette.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    // Right-aligned JetBrains Mono tabular page count
                    Text(
                        text = String.format(Locale.US, "%02dP", pageCount),
                        style = AcType.monoReadout.copy(fontSize = 11.sp),
                        color = if (isSelected) palette.accent else palette.inkSubtle,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            if (!isEditing) {
                val createdStr = remember(note.createdAt) { formatCreationDateTime(note.createdAt) }
                val editedStr = remember(note.updatedAt) { formatRelativeTimeAgo(note.updatedAt) }
                if (createdStr.isNotBlank() || editedStr.isNotBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = createdStr,
                            style = AcType.monoTelemetry.copy(fontSize = 10.sp),
                            color = palette.inkSubtle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = editedStr,
                            style = AcType.monoTelemetry.copy(
                                fontSize = 10.sp,
                                fontWeight = if (editedStr == "NOW") FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (editedStr == "NOW") palette.accent else palette.inkSubtle,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                val topHit = matchingHits?.firstOrNull()
                if (topHit != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AcTokens.ShapeInner)
                            .background(palette.accent.copy(alpha = 0.12f))
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = topHit.snippet,
                            style = AcType.monoTelemetry.copy(fontSize = 10.5.sp),
                            color = palette.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

private fun formatCreationDateTime(millis: Long): String {
    if (millis <= 0L) return ""
    return try {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.format(Date(millis))
    } catch (_: Exception) {
        ""
    }
}

private fun formatRelativeTimeAgo(millis: Long): String {
    if (millis <= 0L) return ""
    val diff = System.currentTimeMillis() - millis
    if (diff < 0L) return "NOW"
    val seconds = diff / 1000L
    val minutes = seconds / 60L
    val hours = minutes / 60L
    val days = hours / 24L
    return when {
        seconds < 45L -> "NOW"
        minutes < 60L -> "${minutes}M"
        hours < 24L -> "${hours}H"
        days < 7L -> "${days}D"
        else -> {
            try {
                val sdf = SimpleDateFormat("MM-dd", Locale.US)
                sdf.format(Date(millis))
            } catch (_: Exception) {
                ""
            }
        }
    }
}
