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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.filled.*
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
import app.goodboy13.bignotes.ui.components.AppleGlassSurface
import app.goodboy13.bignotes.ui.components.InPlaceRenameField
import app.goodboy13.bignotes.ui.components.SwipeToRevealItem
import app.goodboy13.bignotes.ui.model.FolderItem
import app.goodboy13.bignotes.ui.theme.AppleColors
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.LocalIsDarkTheme
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import app.goodboy13.bignotes.ui.theme.tactileScale

@OptIn(ExperimentalFoundationApi::class)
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
    statusBarHeight: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    var editingFolderId by remember { mutableStateOf<String?>(null) }
    val isDark = LocalIsDarkTheme.current
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current
    val accent = AppleColors.systemBlue(isDark)
    val columnBg = if (isDark) Color(0xFF141416) else AppleColors.GroupedBgLight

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

        // Pure iPadOS Folders Header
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
                if (onToggleCollapse != null) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleCollapse()
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.MenuOpen,
                            contentDescription = "Collapse Folders",
                            tint = accent,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                Text(
                    text = "Folders",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        letterSpacing = (-0.3).sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            val addInteraction = remember { MutableInteractionSource() }
            val isAddPressed by addInteraction.collectIsPressedAsState()
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .tactileScale(isPressed = isAddPressed, pressedScale = 0.88f, reducedMotion = reducedMotion)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = if (isDark) 0.22f else 0.12f))
                    .clickable(interactionSource = addInteraction, indication = null) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAddFolder()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CreateNewFolder,
                    contentDescription = "New Folder",
                    tint = accent,
                    modifier = Modifier.size(17.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.75.dp)
                .background(AppleColors.separator(isDark))
        )

        // Folders List with pure iOS Swipe-to-Reveal Delete
        if (folders.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No folders",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                items(folders, key = { it.id }) { folder ->
                    val isSelected = folder.id == selectedFolderId
                    val isEditing = folder.id == editingFolderId
                    SwipeToRevealItem(
                        onDelete = { onFolderDelete(folder.id) },
                        revealWidthDp = 48,
                        shape = RoundedCornerShape(10.dp),
                        foregroundColor = columnBg,
                        modifier = Modifier.animateItem()
                    ) {
                        FolderRowItem(
                            folder = folder,
                            isSelected = isSelected,
                            isEditing = isEditing,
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

        // Bottom Frosted Dock (Theme Toggle & Settings)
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
                        label = "FoldersThemeToggleAnimation"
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderRowItem(
    folder: FolderItem,
    isSelected: Boolean,
    isEditing: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCommitRename: (String) -> Unit,
    onCancelRename: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val reducedMotion = rememberReducedMotion()
    val accent = AppleColors.systemBlue(isDark)
    val shape = RoundedCornerShape(10.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val backgroundColor by animateColorAsState(
        targetValue = if (isSelected) {
            accent.copy(alpha = if (isDark) 0.24f else 0.13f)
        } else {
            Color.Transparent
        },
        animationSpec = BigNotesMotion.snappyTween(150, reducedMotion),
        label = "folderRowBg"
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

    val folderColor = remember(folder.id, accent) {
        FolderColorManager.getFolderColor(folder.id, accent)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tactileScale(
                isPressed = isPressed && !isEditing,
                pressedScale = 0.97f,
                reducedMotion = reducedMotion
            )
            .clip(shape)
            .background(backgroundColor)
            .then(clickModifier)
            .padding(horizontal = 9.dp, vertical = if (isEditing) 5.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(folderColor.copy(alpha = if (isSelected) 0.22f else 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isSelected) Icons.Default.FolderOpen else Icons.Default.Folder,
                contentDescription = null,
                tint = folderColor,
                modifier = Modifier.size(16.dp)
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        if (isEditing) {
            InPlaceRenameField(
                initialText = folder.name,
                onCommit = onCommitRename,
                onCancel = onCancelRename,
                modifier = Modifier.weight(1f),
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp
                )
            )
        } else {
            Text(
                text = folder.name,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 13.5.sp
                ),
                color = if (isSelected) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (folder.noteCount > 0) {
                Text(
                    text = "${folder.noteCount}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        fontFeatureSettings = "tnum"
                    ),
                    color = if (isSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
        }
    }
}

object FolderColorManager {
    private val BASE_COLORS = listOf(
        Color(0xFFFF9500), // Apple Orange
        Color(0xFF007AFF), // Apple Blue
        Color(0xFF34C759), // Apple Green
        Color(0xFFFF2D55), // Apple Pink
        Color(0xFFAF52DE), // Apple Purple
        Color(0xFF5856D6), // Apple Indigo
        Color(0xFF30B0C7), // Apple Teal
        Color(0xFFFF3B30), // Apple Red
        Color(0xFF32ADE6), // Apple Cyan
        Color(0xFFE5A900)  // Apple Gold
    )

    fun getFolderColor(folderId: String, themePrimary: Color): Color {
        val index = (folderId.hashCode().toLong() and 0x7FFFFFFF).toInt() % BASE_COLORS.size
        val base = BASE_COLORS[index]
        val tintRatio = 0.14f
        val r = base.red * (1f - tintRatio) + themePrimary.red * tintRatio
        val g = base.green * (1f - tintRatio) + themePrimary.green * tintRatio
        val b = base.blue * (1f - tintRatio) + themePrimary.blue * tintRatio
        return Color(r, g, b, 1f)
    }
}
