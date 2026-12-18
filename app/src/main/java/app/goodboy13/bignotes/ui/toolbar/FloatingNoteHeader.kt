package app.goodboy13.bignotes.ui.toolbar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewSidebar
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.bignotes.ui.components.AppleGlassSurface
import app.goodboy13.bignotes.ui.components.InPlaceRenameField
import app.goodboy13.bignotes.ui.theme.AppleColors
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.LocalIsDarkTheme
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import app.goodboy13.bignotes.ui.theme.tactileScale

/**
 * Pure Apple frosted floating header pill.
 * Anchored at the top-left, hosting sidebar navigation toggle and
 * breadcrumb note title (with in-place rename).
 */
@Composable
fun FloatingNoteHeader(
    isSidebarVisible: Boolean,
    onToggleSidebar: () -> Unit,
    folderTitle: String,
    noteTitle: String,
    onRenameCurrentNote: ((String) -> Unit)? = null,
    sidebarOffsetDp: Dp = 0.dp,
    statusBarHeightDp: Dp = 0.dp,
    maxWidthDp: Dp = Dp.Unspecified,
    onBoundsMeasured: ((rightPx: Float, bottomPx: Float) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var isEditingTitle by remember { mutableStateOf(false) }
    val isDark = LocalIsDarkTheme.current
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current

    val sidebarInteraction = remember { MutableInteractionSource() }
    val isSidebarPressed by sidebarInteraction.collectIsPressedAsState()

    val widthConstraintModifier = if (maxWidthDp != Dp.Unspecified) {
        Modifier.widthIn(max = maxWidthDp)
    } else {
        Modifier
    }

    AppleGlassSurface(
        shape = CircleShape,
        elevation = 6.dp,
        alpha = 0.90f,
        modifier = modifier
            .padding(
                start = sidebarOffsetDp + 12.dp,
                top = statusBarHeightDp + 10.dp,
                end = 12.dp
            )
            .then(widthConstraintModifier)
            .onGloballyPositioned { coords ->
                val bounds = coords.boundsInRoot()
                onBoundsMeasured?.invoke(bounds.right, bounds.bottom)
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)
        ) {
            // 1. Sidebar Toggle Button
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .tactileScale(
                        isPressed = isSidebarPressed,
                        pressedScale = 0.88f,
                        reducedMotion = reducedMotion
                    )
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = sidebarInteraction,
                        indication = null
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleSidebar()
                    },
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = isSidebarVisible,
                    transitionSpec = {
                        (fadeIn(BigNotesMotion.enterTween(160, reducedMotion)) +
                            scaleIn(initialScale = 0.82f, animationSpec = BigNotesMotion.iosBouncySpring(reducedMotion = reducedMotion)))
                            .togetherWith(
                                fadeOut(BigNotesMotion.exitTween(110, reducedMotion)) +
                                    scaleOut(targetScale = 0.82f, animationSpec = BigNotesMotion.exitTween(110, reducedMotion))
                            )
                    },
                    label = "headerSidebarIcon"
                ) { visible ->
                    Icon(
                        imageVector = if (visible) Icons.AutoMirrored.Filled.ViewSidebar else Icons.Default.Menu,
                        contentDescription = if (visible) "Hide Sidebar" else "Show Sidebar",
                        tint = AppleColors.systemBlue(isDark),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .width(0.75.dp)
                    .height(16.dp)
                    .background(AppleColors.separator(isDark))
            )
            Spacer(modifier = Modifier.width(6.dp))

            // 2. Folder / Note Title Breadcrumb
            if (isEditingTitle && onRenameCurrentNote != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 2.dp)
                ) {
                    Text(
                        text = "$folderTitle / ",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Normal,
                            fontSize = 13.5.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 120.dp)
                    )
                    InPlaceRenameField(
                        initialText = noteTitle,
                        onCommit = { newTitle ->
                            onRenameCurrentNote(newTitle)
                            isEditingTitle = false
                        },
                        onCancel = { isEditingTitle = false },
                        modifier = Modifier.widthIn(min = 80.dp, max = 200.dp),
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp
                        )
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .then(
                            if (onRenameCurrentNote != null) {
                                Modifier.clickable { isEditingTitle = true }
                            } else Modifier
                        )
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$folderTitle / ",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Normal,
                            fontSize = 13.5.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 120.dp)
                    )
                    Text(
                        text = noteTitle,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
