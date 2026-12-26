package app.goodboy13.bignotes.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.AcType
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion

data class CommandPaletteItem(
    val id: String,
    val group: String,
    val title: String,
    val subtitle: String? = null,
    val icon: ImageVector,
    val shortcut: String? = null,
    val keywords: String = "",
    val onExecute: () -> Unit
)

/**
 * No-Dim ⌘K Command Palette (v1.0):
 * - Transparent backdrop (zero dimming, zero blur)
 * - Dismisses on Escape or outside click
 * - Crisp 1dp hairline + low-alpha micro-lift shadow
 * - Recessed tonal well search input + halo focus ring
 * - Full keyboard navigation (Up/Down/Enter/Esc) + touch targets
 */
@Composable
fun CommandPaletteOverlay(
    visible: Boolean,
    items: List<CommandPaletteItem>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    var query by remember { mutableStateOf("") }
    var activeIndex by remember { mutableIntStateOf(0) }
    val focusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()

    val filtered = remember(items, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) items
        else items.filter {
            it.title.lowercase().contains(q) ||
                it.group.lowercase().contains(q) ||
                (it.subtitle?.lowercase()?.contains(q) == true) ||
                it.keywords.lowercase().contains(q)
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            query = ""
            activeIndex = 0
            focusRequester.requestFocus()
        }
    }

    LaunchedEffect(filtered.size) {
        activeIndex = if (filtered.isEmpty()) 0 else activeIndex.coerceIn(0, filtered.lastIndex)
    }

    if (!visible) return

    // Transparent, NO-DIM clickable backdrop
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> {
                        onDismiss()
                        true
                    }
                    Key.DirectionDown -> {
                        if (filtered.isNotEmpty()) {
                            activeIndex = (activeIndex + 1).coerceAtMost(filtered.lastIndex)
                        }
                        true
                    }
                    Key.DirectionUp -> {
                        if (filtered.isNotEmpty()) {
                            activeIndex = (activeIndex - 1).coerceAtLeast(0)
                        }
                        true
                    }
                    Key.Enter -> {
                        filtered.getOrNull(activeIndex)?.let {
                            onDismiss()
                            it.onExecute()
                        }
                        true
                    }
                    else -> false
                }
            },
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(BigNotesMotion.enterTween(reducedMotion = reducedMotion)) +
                scaleIn(initialScale = 0.97f, animationSpec = BigNotesMotion.enterTween(reducedMotion = reducedMotion)),
            exit = fadeOut(BigNotesMotion.exitTween(reducedMotion = reducedMotion)) +
                scaleOut(targetScale = 0.98f, animationSpec = BigNotesMotion.exitTween(reducedMotion = reducedMotion)),
            modifier = Modifier
                .padding(top = 72.dp, start = 16.dp, end = 16.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {} // swallow clicks inside palette
                )
        ) {
            AcOverlaySurface(
                shape = AcTokens.ShapeOuter,
                color = palette.surface1,
                elevation = 8.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Search well header (4dp pad concentric with 6dp outer)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(AcTokens.PadContainer),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AcWellInput(
                            value = query,
                            onValueChange = {
                                query = it
                                activeIndex = 0
                            },
                            placeholder = "Type a command or note…",
                            leadingIcon = Icons.Default.Search,
                            focusRequester = focusRequester,
                            imeAction = ImeAction.Go,
                            onImeAction = {
                                filtered.getOrNull(activeIndex)?.let {
                                    onDismiss()
                                    it.onExecute()
                                }
                            },
                            height = 40.dp,
                            trailingContent = {
                                if (query.isNotEmpty()) {
                                    AcIconButton(
                                        icon = Icons.Default.Close,
                                        contentDescription = "Clear",
                                        onClick = { query = "" },
                                        size = 28.dp,
                                        iconSize = 14.dp
                                    )
                                } else {
                                    AcKeycap(keys = "ESC", visible = true)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    AcHairlineHorizontal()

                    if (filtered.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(112.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AcTelemetryEmptyState(statusLine = "NO MATCHES // 0 COMMANDS")
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(AcTokens.PadContainer),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 340.dp)
                                .acThinScrollbar(listState, palette.surface4)
                        ) {
                            itemsIndexed(filtered, key = { _, item -> item.id }) { index, item ->
                                val showGroupHeader = index == 0 || filtered[index - 1].group != item.group
                                val isSelected = index == activeIndex
                                Column {
                                    if (showGroupHeader) {
                                        AcSectionLabel(
                                            text = item.group,
                                            color = palette.inkSubtle,
                                            modifier = Modifier.padding(
                                                start = 8.dp,
                                                end = 8.dp,
                                                top = if (index == 0) 4.dp else 10.dp,
                                                bottom = 4.dp
                                            )
                                        )
                                    }
                                    CommandPaletteRow(
                                        item = item,
                                        isSelected = isSelected,
                                        onClick = {
                                            onDismiss()
                                            item.onExecute()
                                        }
                                    )
                                }
                            }
                        }
                    }

                    AcHairlineHorizontal()

                    // Compact telemetry footer
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.surface2)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${filtered.size} COMMAND${if (filtered.size == 1) "" else "S"}",
                            style = AcType.monoTelemetry.copy(fontSize = 11.sp),
                            color = palette.inkSubtle
                        )
                        Text(
                            text = "↑↓ NAVIGATE  ·  ↵ RUN  ·  ESC CLOSE",
                            style = AcType.monoTelemetry.copy(fontSize = 10.5.sp),
                            color = palette.inkSubtle
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CommandPaletteRow(
    item: CommandPaletteItem,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val palette = AcTheme.palette
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val highlighted = isSelected || isHovered

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(AcTokens.ShapeInner)
            .background(if (highlighted) palette.surface3 else Color.Transparent)
            .hoverable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = null,
            tint = if (isSelected) palette.accent else palette.inkMuted,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                fontFamily = androidx.compose.material3.MaterialTheme.typography.bodyMedium.fontFamily,
                fontSize = 13.5.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                color = palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!item.subtitle.isNullOrBlank()) {
                Text(
                    text = item.subtitle,
                    style = AcType.monoTelemetry.copy(fontSize = 11.sp),
                    color = palette.inkSubtle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (item.shortcut != null) {
            Spacer(modifier = Modifier.width(8.dp))
            AcKeycap(keys = item.shortcut, visible = true)
        }
    }
}
