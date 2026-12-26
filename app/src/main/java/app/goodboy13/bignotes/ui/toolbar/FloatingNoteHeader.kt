package app.goodboy13.bignotes.ui.toolbar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewSidebar
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.bignotes.ui.components.AcHairlineHorizontal
import app.goodboy13.bignotes.ui.components.AcHairlineVertical
import app.goodboy13.bignotes.ui.components.AcIconButton
import app.goodboy13.bignotes.ui.components.AcKeycap
import app.goodboy13.bignotes.ui.components.InPlaceRenameField
import app.goodboy13.bignotes.ui.components.acSavePulse
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.AcType
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import app.goodboy13.bignotes.ui.theme.tactilePress

/**
 * Strictly docked top chrome header HUD (v1.0):
 * Full-span strip (`surface1`, bottom 1dp hairline) hosting sidebar toggle,
 * folder/note breadcrumb (Space Grotesk + inline rename), async save pulse,
 * ⌘K command palette trigger, theme switch, export, and settings.
 */
@Composable
fun FloatingNoteHeader(
    isSidebarVisible: Boolean,
    onToggleSidebar: () -> Unit,
    folderTitle: String,
    noteTitle: String,
    onRenameCurrentNote: ((String) -> Unit)? = null,
    isDarkMode: Boolean = false,
    onToggleDarkMode: (() -> Unit)? = null,
    onOpenCommandPalette: (() -> Unit)? = null,
    onOpenExport: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    isSaving: Boolean = false,
    sidebarOffsetDp: Dp = 0.dp,
    statusBarHeightDp: Dp = 0.dp,
    onBoundsMeasured: ((rightPx: Float, bottomPx: Float) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    var isEditingTitle by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = sidebarOffsetDp.coerceAtLeast(0.dp))
            .background(palette.surface1)
            .onGloballyPositioned { coords ->
                val bounds = coords.boundsInRoot()
                onBoundsMeasured?.invoke(bounds.right, bounds.bottom)
            }
    ) {
        if (statusBarHeightDp > 0.dp) {
            Spacer(modifier = Modifier.fillMaxWidth().height(statusBarHeightDp.coerceAtLeast(0.dp)))
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(AcTokens.HeaderHeight)
                .padding(horizontal = 6.dp)
        ) {
            // Left: Sidebar Toggle with hover-only keycap
            HeaderKeycapIconButton(
                icon = if (isSidebarVisible) Icons.AutoMirrored.Filled.ViewSidebar else Icons.Default.Menu,
                contentDescription = if (isSidebarVisible) "Hide Sidebar" else "Show Sidebar",
                shortcut = "⌘B",
                isActive = isSidebarVisible,
                onClick = onToggleSidebar
            )

            Spacer(modifier = Modifier.width(6.dp))
            AcHairlineVertical(modifier = Modifier.height(20.dp))
            Spacer(modifier = Modifier.width(8.dp))

            // Folder / Note Breadcrumb (Space Grotesk title + Mono slash)
            if (isEditingTitle && onRenameCurrentNote != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = folderTitle.uppercase(),
                        style = AcType.sectionLabel.copy(fontSize = 11.sp),
                        color = palette.inkSubtle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 120.dp)
                    )
                    Text(
                        text = " / ",
                        style = AcType.monoReadout,
                        color = palette.inkSubtle
                    )
                    InPlaceRenameField(
                        initialText = noteTitle,
                        onCommit = { newTitle ->
                            onRenameCurrentNote(newTitle)
                            isEditingTitle = false
                        },
                        onCancel = { isEditingTitle = false },
                        modifier = Modifier.widthIn(min = 100.dp, max = 260.dp),
                        textStyle = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    )
                }
            } else {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(AcTokens.ShapeInner)
                            .then(
                                if (onRenameCurrentNote != null) {
                                    Modifier.clickable { isEditingTitle = true }
                                } else Modifier
                            )
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = folderTitle.uppercase(),
                            style = AcType.sectionLabel.copy(fontSize = 11.sp),
                            color = palette.inkSubtle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 120.dp)
                        )
                        Text(
                            text = " / ",
                            style = AcType.monoReadout,
                            color = palette.inkSubtle
                        )
                        Text(
                            text = noteTitle,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp
                            ),
                            color = palette.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Async Save indicator via button/chip pulse (zero blocking spinners)
            if (isSaving) {
                Box(
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .acSavePulse(true)
                        .clip(AcTokens.ShapeInner)
                        .background(palette.surface3)
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "SAVING…",
                        style = AcType.monoTelemetry.copy(fontSize = 10.sp),
                        color = palette.accent,
                        maxLines = 1
                    )
                }
            }

            // Right utility actions (recessed ⌘K trigger, Export, Theme, Settings)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (onOpenCommandPalette != null) {
                    val cmdInteraction = remember { MutableInteractionSource() }
                    val cmdHovered by cmdInteraction.collectIsHoveredAsState()
                    val cmdFocused by cmdInteraction.collectIsFocusedAsState()
                    val cmdPressed by cmdInteraction.collectIsPressedAsState()

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .height(32.dp)
                            .tactilePress(isPressed = cmdPressed, reducedMotion = reducedMotion)
                            .clip(AcTokens.ShapeInner)
                            .background(if (cmdHovered) palette.surface4 else palette.surface3)
                            .hoverable(cmdInteraction)
                            .clickable(
                                interactionSource = cmdInteraction,
                                indication = null,
                                onClick = onOpenCommandPalette
                            )
                            .padding(horizontal = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Command Palette",
                            tint = palette.inkMuted,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "CMD",
                            style = AcType.monoTelemetry.copy(fontSize = 11.sp),
                            color = palette.inkMuted,
                            maxLines = 1
                        )
                        if (cmdHovered || cmdFocused) {
                            Spacer(modifier = Modifier.width(6.dp))
                            AcKeycap(keys = "⌘K", visible = true)
                        }
                    }
                }

                if (onOpenExport != null) {
                    AcIconButton(
                        icon = Icons.Default.IosShare,
                        contentDescription = "Export Note",
                        onClick = onOpenExport,
                        size = 34.dp,
                        iconSize = 17.dp
                    )
                }

                if (onToggleDarkMode != null) {
                    AcIconButton(
                        icon = if (isDarkMode) Icons.Default.DarkMode else Icons.Default.LightMode,
                        contentDescription = if (isDarkMode) "Switch to Alabaster Stone" else "Switch to Warm Charcoal",
                        onClick = onToggleDarkMode,
                        size = 34.dp,
                        iconSize = 17.dp,
                        tint = if (isDarkMode) palette.pigment3 else palette.inkMuted
                    )
                }

                if (onOpenSettings != null) {
                    HeaderKeycapIconButton(
                        icon = Icons.Default.Settings,
                        contentDescription = "Settings",
                        shortcut = "⌘,",
                        isActive = false,
                        onClick = onOpenSettings
                    )
                }
            }
        }

        AcHairlineHorizontal()
    }
}

@Composable
private fun HeaderKeycapIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    shortcut: String,
    isActive: Boolean,
    onClick: () -> Unit
) {
    val palette = AcTheme.palette
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .hoverable(interactionSource)
            .clip(AcTokens.ShapeInner)
    ) {
        AcIconButton(
            icon = icon,
            contentDescription = contentDescription,
            onClick = onClick,
            isSelected = isActive,
            size = 34.dp,
            iconSize = 17.dp
        )
        if (isHovered || isFocused) {
            AcKeycap(
                keys = shortcut,
                visible = true,
                modifier = Modifier.padding(end = 4.dp)
            )
        }
    }
}
