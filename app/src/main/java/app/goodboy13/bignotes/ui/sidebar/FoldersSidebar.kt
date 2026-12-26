package app.goodboy13.bignotes.ui.sidebar

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.bignotes.ui.components.AcHairlineHorizontal
import app.goodboy13.bignotes.ui.components.AcIconButton
import app.goodboy13.bignotes.ui.components.AcSectionLabel
import app.goodboy13.bignotes.ui.components.AcTelemetryEmptyState
import app.goodboy13.bignotes.ui.components.InPlaceRenameField
import app.goodboy13.bignotes.ui.components.SwipeToRevealItem
import app.goodboy13.bignotes.ui.components.acThinScrollbar
import app.goodboy13.bignotes.ui.model.FolderItem
import app.goodboy13.bignotes.ui.theme.AcPalette
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.AcType
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import app.goodboy13.bignotes.ui.theme.tactilePress
import java.util.Locale

@Composable
fun FoldersSidebar(
    folders: List<FolderItem>,
    selectedFolderId: String?,
    onFolderSelect: (String) -> Unit,
    onFolderDelete: (String) -> Unit,
    onFolderRename: ((folderId: String, newName: String) -> Unit)? = null,
    onAddFolder: () -> Unit,
    onOpenSettings: () -> Unit,
    isDarkMode: Boolean = false,
    onToggleDarkMode: () -> Unit = {},
    onToggleCollapse: (() -> Unit)? = null,
    totalNotesCount: Int = 0,
    topOffset: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val palette = AcTheme.palette
    var editingFolderId by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(palette.surface1)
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
                if (onToggleCollapse != null) {
                    AcIconButton(
                        icon = Icons.AutoMirrored.Filled.MenuOpen,
                        contentDescription = "Collapse Folders",
                        onClick = onToggleCollapse,
                        size = 32.dp,
                        iconSize = 17.dp
                    )
                }
                AcSectionLabel(text = "Folders")
            }

            AcIconButton(
                icon = Icons.Default.CreateNewFolder,
                contentDescription = "New Folder",
                onClick = onAddFolder,
                size = 32.dp,
                iconSize = 17.dp,
                tint = palette.accent
            )
        }

        AcHairlineHorizontal()

        // Folders List (tonal zebra bands + 450ms hold-to-sweep delete on swipe)
        if (folders.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                AcTelemetryEmptyState(
                    statusLine = "NO FOLDERS // 0",
                    actionLabel = "New Folder",
                    onAction = onAddFolder
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .acThinScrollbar(listState, palette.surface4),
                contentPadding = PaddingValues(AcTokens.PadContainer),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                itemsIndexed(folders, key = { _, f -> f.id }) { index, folder ->
                    val isSelected = folder.id == selectedFolderId
                    val isEditing = folder.id == editingFolderId
                    val zebraBg = if (index % 2 == 1) palette.surface2 else palette.surface1
                    SwipeToRevealItem(
                        onDelete = { onFolderDelete(folder.id) },
                        revealWidthDp = 52,
                        shape = AcTokens.ShapeInner,
                        foregroundColor = zebraBg,
                        modifier = Modifier.animateItem()
                    ) {
                        FolderRowItem(
                            folder = folder,
                            isSelected = isSelected,
                            isEditing = isEditing,
                            baseBg = zebraBg,
                            onClick = { onFolderSelect(folder.id) },
                            onLongClick = { editingFolderId = folder.id },
                            onCommitRename = { newName ->
                                onFolderRename?.invoke(folder.id, newName)
                                editingFolderId = null
                            },
                            onCancelRename = { editingFolderId = null }
                        )
                    }
                }
            }
        }

        AcHairlineHorizontal()

        // Quiet mono telemetry footer (zero duplicated toolbar chrome)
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
                text = String.format(Locale.US, "%02d FLD", folders.size),
                style = AcType.monoTelemetry.copy(fontSize = 10.5.sp),
                color = palette.inkSubtle,
                maxLines = 1
            )
            Text(
                text = String.format(Locale.US, "%02d TOT", totalNotesCount),
                style = AcType.monoTelemetry.copy(fontSize = 10.5.sp),
                color = palette.inkSubtle,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderRowItem(
    folder: FolderItem,
    isSelected: Boolean,
    isEditing: Boolean,
    baseBg: Color,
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
        isHovered -> palette.surface3.copy(alpha = 0.7f)
        else -> baseBg
    }
    val backgroundColor by animateColorAsState(
        targetValue = targetBg,
        animationSpec = BigNotesMotion.fastTween(reducedMotion = reducedMotion),
        label = "folderRowBg"
    )

    val clickModifier = if (!isEditing) {
        Modifier.combinedClickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick,
            onLongClick = onLongClick
        )
    } else Modifier

    val folderPigment = remember(folder.id, palette) {
        FolderColorManager.getFolderColor(folder.id, palette)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .tactilePress(isPressed = isPressed && !isEditing, reducedMotion = reducedMotion)
            .clip(AcTokens.ShapeInner)
            .background(backgroundColor)
            .hoverable(interactionSource = interactionSource, enabled = !isEditing)
            .then(clickModifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left 2dp accent indicator bar for active selection
        Box(
            modifier = Modifier
                .width(2.dp)
                .height(if (isSelected) 22.dp else 0.dp)
                .background(if (isSelected) palette.accent else Color.Transparent)
        )

        Row(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp, vertical = if (isEditing) 4.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isSelected) Icons.Default.FolderOpen else Icons.Default.Folder,
                contentDescription = null,
                tint = if (isSelected) folderPigment else folderPigment.copy(alpha = 0.80f),
                modifier = Modifier.size(15.dp)
            )

            Spacer(modifier = Modifier.width(8.dp))

            if (isEditing) {
                InPlaceRenameField(
                    initialText = folder.name,
                    onCommit = onCommitRename,
                    onCancel = onCancelRename,
                    modifier = Modifier.weight(1f),
                    textStyle = androidx.compose.material3.MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp
                    )
                )
            } else {
                Text(
                    text = folder.name,
                    fontFamily = androidx.compose.material3.MaterialTheme.typography.bodyMedium.fontFamily,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 13.5.sp,
                    color = if (isSelected) palette.ink else palette.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Text(
                    text = String.format(Locale.US, "%02d", folder.noteCount),
                    style = AcType.monoReadout.copy(fontSize = 11.sp),
                    color = if (isSelected) palette.accent else palette.inkSubtle,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
        }
    }
}

/**
 * 4-Tone Studio Pigments for restrained, cohesive folder encoding.
 */
object FolderColorManager {
    fun getFolderColor(folderId: String, palette: AcPalette): Color {
        val pigments = palette.studioPigments
        val index = (folderId.hashCode().toLong() and 0x7FFFFFFF).toInt() % pigments.size
        return pigments[index]
    }
}
