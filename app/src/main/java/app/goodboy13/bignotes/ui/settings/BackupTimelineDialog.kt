package app.goodboy13.bignotes.ui.settings

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.goodboy13.bignotes.core.storage.BackupManager
import app.goodboy13.bignotes.core.storage.SnapshotManifest
import app.goodboy13.bignotes.core.storage.SnapshotNoteEntry
import app.goodboy13.bignotes.core.storage.TimelineSnapshotSummary
import app.goodboy13.bignotes.ui.components.AcButton
import app.goodboy13.bignotes.ui.components.AcButtonVariant
import app.goodboy13.bignotes.ui.components.AcCloseButton
import app.goodboy13.bignotes.ui.components.AcHairlineHorizontal
import app.goodboy13.bignotes.ui.components.AcHoldToConfirmButton
import app.goodboy13.bignotes.ui.components.AcIconButton
import app.goodboy13.bignotes.ui.components.AcOverlaySurface
import app.goodboy13.bignotes.ui.components.AcSectionLabel
import app.goodboy13.bignotes.ui.components.AcTelemetryEmptyState
import app.goodboy13.bignotes.ui.components.acSavePulse
import app.goodboy13.bignotes.ui.components.acThinScrollbar
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.AcType
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Backup Timeline dialog (v1.0):
 * - ZERO confirmation AlertDialogs!
 * - All destructive / overwrite actions use inline 450ms hold-to-sweep controls.
 * - Tonal zebra bands + JetBrains Mono tabular metadata + thin auto-hide scrollbar.
 */
@Composable
fun BackupTimelineDialog(
    treeUri: Uri,
    onRestoreSnapshot: (snapshotId: String) -> Unit,
    onCherryPickNote: (snapshotId: String, noteId: String) -> Unit,
    isRestoring: Boolean,
    onDismiss: () -> Unit
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var isLoadingTimeline by remember { mutableStateOf(true) }
    var timelineSnapshots by remember { mutableStateOf<List<TimelineSnapshotSummary>>(emptyList()) }
    var selectedSnapshotId by remember { mutableStateOf<String?>(null) }
    var isLoadingDetail by remember { mutableStateOf(false) }
    var selectedManifest by remember { mutableStateOf<SnapshotManifest?>(null) }

    var isPruning by remember { mutableStateOf(false) }
    var pruneFeedback by remember { mutableStateOf<String?>(null) }
    var hasLegacyBackups by remember { mutableStateOf(false) }
    var showPruneMenu by remember { mutableStateOf(false) }
    var pendingPruneLabel by remember { mutableStateOf<String?>(null) }
    var pendingPruneAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun executePrune(block: suspend () -> app.goodboy13.bignotes.core.storage.PruneResult) {
        isPruning = true
        coroutineScope.launch(Dispatchers.IO) {
            val result = block()
            val list = BackupManager.getTimeline(context, treeUri)
            val legacy = BackupManager.hasLegacySnapshots(context, treeUri)
            withContext(Dispatchers.Main) {
                isPruning = false
                timelineSnapshots = list
                hasLegacyBackups = legacy
                pruneFeedback = result.message
                if (selectedSnapshotId != null && list.none { it.id == selectedSnapshotId }) {
                    selectedSnapshotId = null
                    selectedManifest = null
                }
            }
        }
    }

    fun executeMigration() {
        isPruning = true
        coroutineScope.launch(Dispatchers.IO) {
            val result = BackupManager.migrateLegacySnapshots(context, treeUri)
            val list = BackupManager.getTimeline(context, treeUri)
            val legacy = BackupManager.hasLegacySnapshots(context, treeUri)
            withContext(Dispatchers.Main) {
                isPruning = false
                timelineSnapshots = list
                hasLegacyBackups = legacy
                pruneFeedback = result.message
            }
        }
    }

    LaunchedEffect(treeUri) {
        isLoadingTimeline = true
        withContext(Dispatchers.IO) {
            val list = BackupManager.getTimeline(context, treeUri)
            val legacy = BackupManager.hasLegacySnapshots(context, treeUri)
            withContext(Dispatchers.Main) {
                timelineSnapshots = list
                hasLegacyBackups = legacy
                isLoadingTimeline = false
            }
        }
    }

    fun loadSnapshotDetail(id: String) {
        selectedSnapshotId = id
        isLoadingDetail = true
        coroutineScope.launch(Dispatchers.IO) {
            val manifest = BackupManager.getSnapshotDetail(context, treeUri, id)
            withContext(Dispatchers.Main) {
                selectedManifest = manifest
                isLoadingDetail = false
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isRestoring && !isPruning) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AcOverlaySurface(
            shape = AcTokens.ShapeOuter,
            color = palette.surface1,
            elevation = 8.dp,
            modifier = Modifier
                .safeDrawingPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .widthIn(max = 540.dp)
                .fillMaxWidth()
                .fillMaxHeight(0.80f)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (selectedSnapshotId != null) {
                            AcIconButton(
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                onClick = {
                                    selectedSnapshotId = null
                                    selectedManifest = null
                                },
                                size = 34.dp,
                                iconSize = 18.dp,
                                tint = palette.accent
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Column {
                            Text(
                                text = if (selectedSnapshotId != null) "Snapshot Detail" else "Backup Timeline",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.ink
                            )
                            Text(
                                text = String.format(Locale.US, "%02d ARCHIVE%s", timelineSnapshots.size, if (timelineSnapshots.size == 1) "" else "S"),
                                style = AcType.monoTelemetry.copy(fontSize = 10.5.sp),
                                color = palette.inkSubtle
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (selectedSnapshotId == null && (timelineSnapshots.size > 1 || hasLegacyBackups)) {
                            Box {
                                AcButton(
                                    text = if (isPruning) "Pruning…" else "Prune",
                                    icon = Icons.Default.DeleteSweep,
                                    variant = AcButtonVariant.SECONDARY,
                                    isBusy = isPruning,
                                    enabled = !isPruning && !isRestoring,
                                    height = 34.dp,
                                    onClick = { showPruneMenu = true }
                                )

                                DropdownMenu(
                                    expanded = showPruneMenu,
                                    onDismissRequest = { showPruneMenu = false },
                                    containerColor = palette.surface1,
                                    shape = AcTokens.ShapeOuter,
                                    shadowElevation = 6.dp,
                                    modifier = Modifier.border(AcTokens.HairlineWidth, palette.hairline, AcTokens.ShapeOuter)
                                ) {
                                    if (hasLegacyBackups) {
                                        DropdownMenuItem(
                                            text = { Text("Upgrade legacy backups to incremental v2", fontSize = 13.sp, color = palette.ink) },
                                            onClick = {
                                                showPruneMenu = false
                                                pendingPruneLabel = "Convert legacy backups to v2 chunks"
                                                pendingPruneAction = { executeMigration() }
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Smart retention (manual + recent)", fontSize = 13.sp, color = palette.ink) },
                                        onClick = {
                                            showPruneMenu = false
                                            pendingPruneLabel = "Apply smart retention policy"
                                            pendingPruneAction = { executePrune { BackupManager.applySmartRetention(context, treeUri) } }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Keep latest 5 snapshots", fontSize = 13.sp, color = palette.ink) },
                                        onClick = {
                                            showPruneMenu = false
                                            pendingPruneLabel = "Prune all except latest 5"
                                            pendingPruneAction = { executePrune { BackupManager.pruneSnapshots(context, treeUri, keepLatestCount = 5) } }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Keep latest 10 snapshots", fontSize = 13.sp, color = palette.ink) },
                                        onClick = {
                                            showPruneMenu = false
                                            pendingPruneLabel = "Prune all except latest 10"
                                            pendingPruneAction = { executePrune { BackupManager.pruneSnapshots(context, treeUri, keepLatestCount = 10) } }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Delete older than 7 days", fontSize = 13.sp, color = palette.ink) },
                                        onClick = {
                                            showPruneMenu = false
                                            pendingPruneLabel = "Delete snapshots older than 7d"
                                            pendingPruneAction = { executePrune { BackupManager.pruneSnapshots(context, treeUri, olderThanDays = 7) } }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Delete older than 30 days", fontSize = 13.sp, color = palette.ink) },
                                        onClick = {
                                            showPruneMenu = false
                                            pendingPruneLabel = "Delete snapshots older than 30d"
                                            pendingPruneAction = { executePrune { BackupManager.pruneSnapshots(context, treeUri, olderThanDays = 30) } }
                                        }
                                    )
                                    AcHairlineHorizontal()
                                    DropdownMenuItem(
                                        text = { Text("Keep only latest snapshot", fontSize = 13.sp, color = palette.danger, fontWeight = FontWeight.SemiBold) },
                                        onClick = {
                                            showPruneMenu = false
                                            pendingPruneLabel = "Keep only latest snapshot"
                                            pendingPruneAction = { executePrune { BackupManager.pruneSnapshots(context, treeUri, keepLatestCount = 1) } }
                                        }
                                    )
                                }
                            }
                        }

                        AcCloseButton(
                            onClick = onDismiss,
                            enabled = !isRestoring && !isPruning,
                            size = 34.dp
                        )
                    }
                }

                AcHairlineHorizontal()

                // Inline 450ms Hold-to-Sweep Prune Bar (ZERO confirmation modal!)
                if (pendingPruneAction != null && pendingPruneLabel != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.surface2)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = pendingPruneLabel ?: "",
                            style = AcType.monoTelemetry.copy(fontSize = 11.sp),
                            color = palette.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        AcButton(
                            text = "Cancel",
                            variant = AcButtonVariant.GHOST,
                            height = 34.dp,
                            horizontalPadding = 8.dp,
                            onClick = {
                                pendingPruneAction = null
                                pendingPruneLabel = null
                            }
                        )
                        AcHoldToConfirmButton(
                            label = "Hold to prune",
                            holdingLabel = "Pruning…",
                            onConfirm = {
                                val action = pendingPruneAction
                                pendingPruneAction = null
                                pendingPruneLabel = null
                                action?.invoke()
                            },
                            height = 34.dp
                        )
                    }
                    AcHairlineHorizontal()
                }

                // Inline prune status feedback
                if (pruneFeedback != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.surface2)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = pruneFeedback ?: "",
                            style = AcType.monoTelemetry.copy(fontSize = 11.sp),
                            color = palette.accent,
                            modifier = Modifier.weight(1f)
                        )
                        AcIconButton(
                            icon = Icons.Default.Close,
                            contentDescription = "Dismiss",
                            onClick = { pruneFeedback = null },
                            size = 24.dp,
                            iconSize = 13.dp
                        )
                    }
                    AcHairlineHorizontal()
                }

                // Body
                AnimatedContent(
                    targetState = selectedSnapshotId,
                    transitionSpec = {
                        fadeIn(BigNotesMotion.enterTween(reducedMotion = reducedMotion))
                            .togetherWith(fadeOut(BigNotesMotion.exitTween(reducedMotion = reducedMotion)))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    label = "BackupTimelineNav"
                ) { targetSnapshotId ->
                    if (targetSnapshotId == null) {
                        when {
                            isLoadingTimeline -> {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "LOADING TIMELINE…",
                                        style = AcType.monoTelemetry,
                                        color = palette.inkSubtle,
                                        modifier = Modifier.acSavePulse(true)
                                    )
                                }
                            }
                            timelineSnapshots.isEmpty() -> {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    AcTelemetryEmptyState(statusLine = "NO SNAPSHOTS // 0 ARCHIVES")
                                }
                            }
                            else -> {
                                val listState = rememberLazyListState()
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .acThinScrollbar(listState, palette.surface4)
                                ) {
                                    itemsIndexed(timelineSnapshots, key = { _, it -> it.id }) { index, summary ->
                                        val zebraBg = if (index % 2 == 1) palette.surface2 else palette.surface1
                                        TimelineRow(
                                            summary = summary,
                                            zebraBg = zebraBg,
                                            enabled = !isPruning && !isRestoring,
                                            onClick = { loadSnapshotDetail(summary.id) },
                                            onDelete = {
                                                executePrune { BackupManager.deleteSnapshot(context, treeUri, summary.id) }
                                            },
                                            modifier = Modifier.animateItem()
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        when {
                            isLoadingDetail -> {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "LOADING MANIFEST…",
                                        style = AcType.monoTelemetry,
                                        color = palette.inkSubtle,
                                        modifier = Modifier.acSavePulse(true)
                                    )
                                }
                            }
                            selectedManifest != null -> {
                                val manifest = selectedManifest!!
                                Column(modifier = Modifier.fillMaxSize()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(palette.surface2)
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = manifest.formattedDate,
                                                style = AcType.monoReadout.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                                                color = palette.ink
                                            )
                                            TriggerBadge(trigger = manifest.trigger)
                                        }
                                        Text(
                                            text = String.format(
                                                Locale.US,
                                                "%02d NOTES  //  %02d FOLDERS",
                                                manifest.notes.size,
                                                manifest.folders.size
                                            ),
                                            style = AcType.monoTelemetry.copy(fontSize = 11.sp),
                                            color = palette.inkSubtle
                                        )
                                        AcHoldToConfirmButton(
                                            label = if (isRestoring) "Restoring…" else "Hold to restore entire snapshot",
                                            holdingLabel = "Keep holding to overwrite…",
                                            icon = Icons.Default.Restore,
                                            enabled = !isRestoring,
                                            sweepColor = palette.accent.copy(alpha = 0.25f),
                                            contentColor = palette.accent,
                                            backgroundColor = palette.surface3,
                                            onConfirm = {
                                                selectedSnapshotId?.let { onRestoreSnapshot(it) }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    AcHairlineHorizontal()
                                    AcSectionLabel(
                                        text = "Notes in Snapshot",
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )

                                    if (manifest.notes.isEmpty()) {
                                        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                            AcTelemetryEmptyState(statusLine = "EMPTY SNAPSHOT // 0 NOTES")
                                        }
                                    } else {
                                        val detailListState = rememberLazyListState()
                                        LazyColumn(
                                            state = detailListState,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(1f)
                                                .acThinScrollbar(detailListState, palette.surface4)
                                        ) {
                                            itemsIndexed(manifest.notes, key = { _, n -> n.id }) { index, noteEntry ->
                                                val folderName = manifest.folders.find { it.id == noteEntry.folderId }?.name ?: "Main"
                                                val zebraBg = if (index % 2 == 1) palette.surface2 else palette.surface1
                                                CherryPickNoteRow(
                                                    entry = noteEntry,
                                                    folderName = folderName,
                                                    zebraBg = zebraBg,
                                                    isRestoring = isRestoring,
                                                    onCherryPick = {
                                                        selectedSnapshotId?.let { sId ->
                                                            onCherryPickNote(sId, noteEntry.id)
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                AcHairlineHorizontal()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.surface2)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "HOLD 450MS TO DELETE / RESTORE",
                        style = AcType.monoTelemetry.copy(fontSize = 10.sp),
                        color = palette.inkSubtle
                    )
                    AcButton(
                        text = "Done",
                        variant = AcButtonVariant.PRIMARY,
                        enabled = !isRestoring && !isPruning,
                        onClick = onDismiss,
                        horizontalPadding = 16.dp
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineRow(
    summary: TimelineSnapshotSummary,
    zebraBg: androidx.compose.ui.graphics.Color,
    enabled: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = AcTheme.palette
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(zebraBg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = summary.formattedDate,
                    style = AcType.monoReadout.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                    color = palette.ink
                )
                TriggerBadge(trigger = summary.trigger)
            }
            Text(
                text = String.format(
                    Locale.US,
                    "%02d NOTES  ·  %02d FLD",
                    summary.totalNotes,
                    summary.totalFolders
                ),
                style = AcType.monoTelemetry.copy(fontSize = 10.5.sp),
                color = palette.inkMuted
            )
            if (summary.summary.isNotBlank()) {
                Text(
                    text = summary.summary,
                    fontSize = 12.sp,
                    color = palette.inkSubtle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Inline 450ms hold-to-sweep delete (NO confirmation dialog!)
        AcHoldToConfirmButton(
            label = "Hold",
            icon = Icons.Default.Delete,
            compact = true,
            enabled = enabled,
            height = 34.dp,
            onConfirm = onDelete,
            modifier = Modifier.width(38.dp)
        )

        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = "Inspect",
            tint = palette.inkSubtle,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun CherryPickNoteRow(
    entry: SnapshotNoteEntry,
    folderName: String,
    zebraBg: androidx.compose.ui.graphics.Color,
    isRestoring: Boolean,
    onCherryPick: () -> Unit
) {
    val palette = AcTheme.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(zebraBg)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${folderName.uppercase()} // ${entry.previewText}",
                style = AcType.monoTelemetry.copy(fontSize = 10.5.sp),
                color = palette.inkSubtle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        AcButton(
            text = "Restore",
            variant = AcButtonVariant.SECONDARY,
            enabled = !isRestoring,
            height = 34.dp,
            horizontalPadding = 10.dp,
            onClick = onCherryPick
        )
    }
}

@Composable
private fun TriggerBadge(trigger: String) {
    val palette = AcTheme.palette
    val isAuto = trigger.startsWith("Auto", ignoreCase = true)
    Box(
        modifier = Modifier
            .clip(AcTokens.ShapeInner)
            .background(if (isAuto) palette.surface3 else palette.accent.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = if (isAuto) "AUTO" else "MANUAL",
            style = AcType.monoTelemetry.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold),
            color = if (isAuto) palette.inkMuted else palette.accent
        )
    }
}
