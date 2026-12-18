package app.goodboy13.bignotes.ui.sidebar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewSidebar
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.bignotes.core.export.PageFormat
import app.goodboy13.bignotes.core.export.PdfMargin
import app.goodboy13.bignotes.core.export.PdfPagePaginator
import app.goodboy13.bignotes.core.search.model.SearchHit
import app.goodboy13.bignotes.ui.components.AppleGlassSurface
import app.goodboy13.bignotes.ui.components.InPlaceRenameField
import app.goodboy13.bignotes.ui.components.SwipeToRevealItem
import app.goodboy13.bignotes.ui.model.NoteItem
import app.goodboy13.bignotes.ui.model.NoteSortOrder
import app.goodboy13.bignotes.ui.model.sortedWithOrder
import app.goodboy13.bignotes.ui.theme.AppleColors
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.LocalIsDarkTheme
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import app.goodboy13.bignotes.ui.theme.tactileScale
import kotlin.math.ceil
import kotlin.math.max

@OptIn(ExperimentalFoundationApi::class)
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
    statusBarHeight: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    var editingNoteId by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val isDark = LocalIsDarkTheme.current
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current
    val accent = AppleColors.systemBlue(isDark)
    val columnBg = MaterialTheme.colorScheme.surface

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
            .background(columnBg)
    ) {
        if (statusBarHeight > 0.dp) {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(statusBarHeight)
            )
        }

        // Pure Apple Notes Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (onToggleFoldersVisible != null) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleFoldersVisible()
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = if (!isFoldersVisible) Icons.Default.FolderOpen else Icons.AutoMirrored.Filled.ViewSidebar,
                            contentDescription = if (!isFoldersVisible) "Show Folders" else "Collapse Folders",
                            tint = accent,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                Text(
                    text = "Notes",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        letterSpacing = (-0.3).sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Sort Menu Trigger
                Box {
                    IconButton(
                        onClick = { sortMenuExpanded = true },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = "Sort Notes (${sortOrder.displayName})",
                            tint = accent,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false }
                    ) {
                        Text(
                            text = "SORT BY",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )

                        SortDropdownRow("Date Modified (Newest)", Icons.Default.Schedule, sortOrder == NoteSortOrder.MODIFIED_DESC, accent) {
                            onSortOrderChange(NoteSortOrder.MODIFIED_DESC)
                            sortMenuExpanded = false
                        }
                        SortDropdownRow("Date Modified (Oldest)", Icons.Default.Schedule, sortOrder == NoteSortOrder.MODIFIED_ASC, accent) {
                            onSortOrderChange(NoteSortOrder.MODIFIED_ASC)
                            sortMenuExpanded = false
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = AppleColors.separator(isDark))
                        SortDropdownRow("Date Created (Newest)", Icons.Default.CalendarToday, sortOrder == NoteSortOrder.CREATED_DESC, accent) {
                            onSortOrderChange(NoteSortOrder.CREATED_DESC)
                            sortMenuExpanded = false
                        }
                        SortDropdownRow("Date Created (Oldest)", Icons.Default.CalendarToday, sortOrder == NoteSortOrder.CREATED_ASC, accent) {
                            onSortOrderChange(NoteSortOrder.CREATED_ASC)
                            sortMenuExpanded = false
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = AppleColors.separator(isDark))
                        SortDropdownRow("Title (A to Z)", Icons.Default.SortByAlpha, sortOrder == NoteSortOrder.TITLE_ASC, accent) {
                            onSortOrderChange(NoteSortOrder.TITLE_ASC)
                            sortMenuExpanded = false
                        }
                        SortDropdownRow("Title (Z to A)", Icons.Default.SortByAlpha, sortOrder == NoteSortOrder.TITLE_DESC, accent) {
                            onSortOrderChange(NoteSortOrder.TITLE_DESC)
                            sortMenuExpanded = false
                        }
                    }
                }

                val addInteraction = remember { MutableInteractionSource() }
                val isAddPressed by addInteraction.collectIsPressedAsState()
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .tactileScale(
                            isPressed = isAddPressed && canAddNote,
                            pressedScale = 0.88f,
                            reducedMotion = reducedMotion
                        )
                        .clip(CircleShape)
                        .background(
                            if (canAddNote) accent.copy(alpha = if (isDark) 0.22f else 0.12f)
                            else AppleColors.fillTertiary(isDark)
                        )
                        .then(
                            if (canAddNote) {
                                Modifier.clickable(interactionSource = addInteraction, indication = null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onAddNote()
                                }
                            } else Modifier
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.NoteAdd,
                        contentDescription = if (canAddNote) "New Note" else "Create a folder first",
                        tint = if (canAddNote) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f),
                        modifier = Modifier.size(17.dp)
                    )
                }

                if (onCloseSidebar != null) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCloseSidebar()
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Sidebar",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.75.dp)
                .background(AppleColors.separator(isDark))
        )

        // Pure iOS UISearchBar Capsule
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .height(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(AppleColors.fillTertiary(isDark))
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search Notes",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                androidx.compose.foundation.text.BasicTextField(
                    value = searchQuery,
                    onValueChange = {
                        searchQuery = it
                        onSearchQueryChanged?.invoke(it)
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.5.sp
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(accent),
                    modifier = Modifier.weight(1f),
                    decorationBox = { innerTextField ->
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Search notes & handwriting...",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 13.sp
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        innerTextField()
                    }
                )
                if (searchQuery.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
                            .clickable {
                                searchQuery = ""
                                onSearchQueryChanged?.invoke("")
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear",
                            tint = columnBg,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }

        // Sort status indicator & count
        if (notes.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (filteredNotes.size == 1) "1 Note" else "${filteredNotes.size} Notes",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { sortMenuExpanded = true }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = sortOrder.shortLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = accent
                    )
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = "Change sort",
                        tint = accent,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        // Notes List with iOS Swipe-to-Reveal Delete & Export
        if (notes.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (canAddNote) Icons.Default.Description else Icons.Default.FolderOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = if (canAddNote) "No Notes" else "Create a Folder First",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                    )
                    if (!canAddNote) {
                        Text(
                            text = "Notes belong inside a folder",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = onAddNote,
                        enabled = canAddNote,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("New Note", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                    }
                }
            }
        } else if (filteredNotes.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No matching notes",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                itemsIndexed(filteredNotes, key = { _, note -> note.id }) { index, note ->
                    val isSelected = note.id == selectedNoteId
                    val isEditing = note.id == editingNoteId
                    Column(modifier = Modifier.animateItem()) {
                        SwipeToRevealItem(
                            onDelete = { onNoteDelete(note.id) },
                            onActionRight = if (onNoteExportPdf != null) { { onNoteExportPdf(note) } } else null,
                            actionRightColor = accent,
                            revealWidthDp = 48,
                            shape = RoundedCornerShape(11.dp),
                            foregroundColor = columnBg
                        ) {
                            NoteRowItem(
                                note = note,
                                isSelected = isSelected,
                                isEditing = isEditing,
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
                        if (!isSelected && index < filteredNotes.lastIndex && filteredNotes[index + 1].id != selectedNoteId) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 38.dp, end = 8.dp)
                                    .height(0.5.dp)
                                    .background(AppleColors.separator(isDark))
                            )
                        }
                    }
                }
            }
        }

        // Bottom Frosted Dock when Folders are collapsed (Theme Toggle & Settings)
        if (!isFoldersVisible && onOpenSettings != null) {
            AppleGlassSurface(
                shape = RoundedCornerShape(16.dp),
                elevation = 4.dp,
                alpha = 0.92f,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleDarkMode()
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        AnimatedContent(
                            targetState = isDarkMode,
                            transitionSpec = {
                                (fadeIn(BigNotesMotion.enterTween(190, reducedMotion)) +
                                    scaleIn(initialScale = 0.78f, animationSpec = BigNotesMotion.iosBouncySpring(reducedMotion = reducedMotion)))
                                    .togetherWith(
                                        fadeOut(BigNotesMotion.exitTween(130, reducedMotion)) +
                                            scaleOut(targetScale = 0.78f, animationSpec = BigNotesMotion.exitTween(130, reducedMotion))
                                    )
                            },
                            label = "NotesThemeToggleAnimation"
                        ) { dark ->
                            Icon(
                                imageVector = if (dark) Icons.Default.DarkMode else Icons.Default.LightMode,
                                contentDescription = if (dark) "Switch to Light Mode" else "Switch to Dark Mode",
                                tint = if (dark) AppleColors.SystemYellowDark else AppleColors.SystemOrangeLight,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(0.75.dp)
                            .height(18.dp)
                            .background(AppleColors.separator(isDark))
                    )

                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenSettings()
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SortDropdownRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (selected) accent else MaterialTheme.colorScheme.onSurface
            )
        },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp)
            )
        },
        trailingIcon = if (selected) {
            { Icon(Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp)) }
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
    matchingHits: List<SearchHit>? = null,
    pageFormat: PageFormat = PageFormat.A4,
    margin: PdfMargin = PdfMargin.NONE,
    getPageCount: ((NoteItem) -> Int)? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCommitRename: (String) -> Unit,
    onCancelRename: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val reducedMotion = rememberReducedMotion()
    val accent = AppleColors.systemBlue(isDark)
    val shape = RoundedCornerShape(11.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val backgroundColor by animateColorAsState(
        targetValue = if (isSelected) {
            accent.copy(alpha = if (isDark) 0.22f else 0.11f)
        } else {
            Color.Transparent
        },
        animationSpec = BigNotesMotion.snappyTween(150, reducedMotion),
        label = "noteRowBg"
    )

    val clickModifier = if (!isEditing) {
        Modifier.combinedClickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick,
            onLongClick = onLongClick
        )
    } else {
        Modifier
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .tactileScale(
                isPressed = isPressed && !isEditing,
                pressedScale = 0.97f,
                reducedMotion = reducedMotion
            )
            .clip(shape)
            .then(
                if (isSelected) {
                    Modifier.border(0.75.dp, accent.copy(alpha = 0.30f), shape)
                } else Modifier
            )
            .background(backgroundColor)
            .then(clickModifier)
            .padding(horizontal = 10.dp, vertical = if (isEditing) 6.dp else 9.dp)
    ) {
        val pageCount = remember(note, pageFormat, margin) {
            getPageCount?.invoke(note) ?: run {
                val worldH = PdfPagePaginator.getWorldPageHeight(pageFormat, margin.marginPt)
                if (note.maxY <= 0f || note.strokeCount == 0) 1 else max(1, ceil(note.maxY / worldH).toInt())
            }
        }
        val pageStr = "$pageCount ${if (pageCount == 1) "pg" else "pgs"}"

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isSelected) accent.copy(alpha = 0.15f) else AppleColors.fillTertiary(isDark)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Description,
                    contentDescription = null,
                    tint = if (isSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))

            if (isEditing) {
                InPlaceRenameField(
                    initialText = note.title,
                    onCommit = onCommitRename,
                    onCancel = onCancelRename,
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                )
            } else {
                Text(
                    text = note.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 14.sp
                    ),
                    color = if (isSelected) accent else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(6.dp))

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (isSelected) accent.copy(alpha = 0.16f)
                            else AppleColors.fillTertiary(isDark)
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = pageStr,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = if (isSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        if (!isEditing) {
            val createdStr = remember(note.createdAt) { formatCreationDateTime(note.createdAt) }
            val editedStr = remember(note.updatedAt) { formatRelativeTimeAgo(note.updatedAt) }

            if (createdStr.isNotBlank() || editedStr.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 32.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (createdStr.isNotBlank()) {
                        Text(
                            text = createdStr,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    if (editedStr.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .padding(start = 4.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (editedStr == "just now") accent.copy(alpha = 0.14f) else Color.Transparent)
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = editedStr,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = if (editedStr == "just now") FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (editedStr == "just now") accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            val topHit = matchingHits?.firstOrNull()
            if (topHit != null) {
                Spacer(modifier = Modifier.height(5.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 32.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(accent.copy(alpha = 0.10f))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = topHit.snippet,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

private fun formatCreationDateTime(millis: Long): String {
    if (millis <= 0L) return ""
    return try {
        val date = java.util.Date(millis)
        val sdf = java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.getDefault())
        sdf.format(date)
    } catch (e: Exception) {
        ""
    }
}

private fun formatRelativeTimeAgo(millis: Long): String {
    if (millis <= 0L) return ""
    val diff = System.currentTimeMillis() - millis
    if (diff < 0L) return "just now"
    val seconds = diff / 1000L
    val minutes = seconds / 60L
    val hours = minutes / 60L
    val days = hours / 24L
    return when {
        seconds < 45L -> "just now"
        minutes < 60L -> "${minutes}m ago"
        hours < 24L -> "${hours}h ago"
        days < 7L -> "${days}d ago"
        else -> {
            try {
                val date = java.util.Date(millis)
                val sdf = java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault())
                sdf.format(date)
            } catch (e: Exception) {
                ""
            }
        }
    }
}
