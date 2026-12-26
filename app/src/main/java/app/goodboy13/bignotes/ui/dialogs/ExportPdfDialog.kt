package app.goodboy13.bignotes.ui.dialogs

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.goodboy13.bignotes.core.export.PageFormat
import app.goodboy13.bignotes.core.export.PdfExportOptions
import app.goodboy13.bignotes.core.export.PdfMargin
import app.goodboy13.bignotes.core.export.PdfRenderMode
import app.goodboy13.bignotes.ui.components.AcButton
import app.goodboy13.bignotes.ui.components.AcButtonVariant
import app.goodboy13.bignotes.ui.components.AcCloseButton
import app.goodboy13.bignotes.ui.components.AcHairlineHorizontal
import app.goodboy13.bignotes.ui.components.AcOverlaySurface
import app.goodboy13.bignotes.ui.components.AcSectionLabel
import app.goodboy13.bignotes.ui.components.AcSegmentedControl
import app.goodboy13.bignotes.ui.components.AcToggleControl
import app.goodboy13.bignotes.ui.components.acThinScrollbar
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.AcType
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion

enum class ExportFormat(val displayName: String) {
    PDF("PDF Document"),
    MARKDOWN("Markdown (.md)")
}

@Composable
fun ExportPdfDialog(
    noteTitle: String,
    strokeCount: Int,
    isExporting: Boolean,
    initialFormat: PageFormat = PageFormat.A4,
    initialMargin: PdfMargin = PdfMargin.NONE,
    initialMode: PdfRenderMode = PdfRenderMode.RASTER_300DPI,
    initialIncludePageNumbers: Boolean = true,
    initialExportFormat: ExportFormat = ExportFormat.PDF,
    onFormatChanged: ((PageFormat) -> Unit)? = null,
    onMarginChanged: ((PdfMargin) -> Unit)? = null,
    onModeChanged: ((PdfRenderMode) -> Unit)? = null,
    onIncludePageNumbersChanged: ((Boolean) -> Unit)? = null,
    onExport: (PdfExportOptions) -> Unit,
    onExportMarkdown: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    var selectedExportFormat by remember { mutableStateOf(initialExportFormat) }
    var selectedFormat by remember { mutableStateOf(initialFormat) }
    var selectedMargin by remember { mutableStateOf(initialMargin) }
    var selectedMode by remember { mutableStateOf(initialMode) }
    var embedSearchableText by remember { mutableStateOf(true) }
    var includePageNumbers by remember { mutableStateOf(initialIncludePageNumbers) }
    val scrollState = rememberScrollState()

    Dialog(
        onDismissRequest = { if (!isExporting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AcOverlaySurface(
            shape = AcTokens.ShapeOuter,
            color = palette.surface1,
            elevation = 8.dp,
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 16.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Export Note",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.ink
                        )
                        Text(
                            text = "$noteTitle  //  $strokeCount STROKES",
                            style = AcType.monoTelemetry.copy(fontSize = 11.sp),
                            color = palette.inkSubtle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    AcCloseButton(onClick = onDismiss, enabled = !isExporting)
                }

                AcHairlineHorizontal()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .acThinScrollbar(scrollState, palette.surface4)
                        .verticalScroll(scrollState)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AcSegmentedControl(
                        items = listOf(ExportFormat.PDF, ExportFormat.MARKDOWN),
                        selectedItem = selectedExportFormat,
                        onItemSelected = { selectedExportFormat = it },
                        labelProvider = { it.displayName },
                        height = 38.dp
                    )

                    AnimatedContent(
                        targetState = selectedExportFormat,
                        transitionSpec = {
                            fadeIn(BigNotesMotion.enterTween(reducedMotion = reducedMotion))
                                .togetherWith(fadeOut(BigNotesMotion.exitTween(reducedMotion = reducedMotion)))
                        },
                        label = "ExportFormatContent"
                    ) { targetFormat ->
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (targetFormat == ExportFormat.PDF) {
                                // Page Size (Tonal Zebra Band list)
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    AcSectionLabel(text = "Page Size")
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(AcTokens.ShapeOuter)
                                            .background(palette.surface2)
                                    ) {
                                        val formats = listOf(PageFormat.A4, PageFormat.LETTER, PageFormat.LEGAL_14)
                                        formats.forEachIndexed { index, fmt ->
                                            val isSelected = selectedFormat == fmt
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 42.dp)
                                                    .background(
                                                        when {
                                                            isSelected -> palette.surface3
                                                            index % 2 == 1 -> palette.surface1
                                                            else -> palette.surface2
                                                        }
                                                    )
                                                    .clickable {
                                                        selectedFormat = fmt
                                                        onFormatChanged?.invoke(fmt)
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = fmt.displayName,
                                                    fontSize = 14.sp,
                                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = palette.ink
                                                )
                                                if (isSelected) {
                                                    Icon(
                                                        imageVector = Icons.Default.Check,
                                                        contentDescription = null,
                                                        tint = palette.accent,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // Margins
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    AcSectionLabel(text = "Margins")
                                    AcSegmentedControl(
                                        items = PdfMargin.entries,
                                        selectedItem = selectedMargin,
                                        onItemSelected = {
                                            selectedMargin = it
                                            onMarginChanged?.invoke(it)
                                        },
                                        labelProvider = { it.shortName },
                                        height = 36.dp
                                    )
                                    Text(
                                        text = selectedMargin.description,
                                        style = AcType.monoTelemetry.copy(fontSize = 10.5.sp),
                                        color = palette.inkSubtle,
                                        modifier = Modifier.padding(horizontal = 2.dp)
                                    )
                                }

                                // Render Quality (Tonal Zebra Band list)
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    AcSectionLabel(text = "Render Quality")
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(AcTokens.ShapeOuter)
                                            .background(palette.surface2)
                                    ) {
                                        val modes = listOf(PdfRenderMode.RASTER_300DPI, PdfRenderMode.HYBRID, PdfRenderMode.VECTOR)
                                        modes.forEachIndexed { index, mode ->
                                            val isSelected = selectedMode == mode
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 42.dp)
                                                    .background(
                                                        when {
                                                            isSelected -> palette.surface3
                                                            index % 2 == 1 -> palette.surface1
                                                            else -> palette.surface2
                                                        }
                                                    )
                                                    .clickable {
                                                        selectedMode = mode
                                                        onModeChanged?.invoke(mode)
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = mode.displayName,
                                                    fontSize = 14.sp,
                                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = palette.ink
                                                )
                                                if (isSelected) {
                                                    Icon(
                                                        imageVector = Icons.Default.Check,
                                                        contentDescription = null,
                                                        tint = palette.accent,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // Options
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    AcSectionLabel(text = "Options")
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(AcTokens.ShapeOuter)
                                            .background(palette.surface2)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                                Text("Embed Searchable Text", fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = palette.ink)
                                                Text("Text selection & search in PDF readers", fontSize = 11.5.sp, color = palette.inkSubtle)
                                            }
                                            AcToggleControl(
                                                checked = embedSearchableText,
                                                onCheckedChange = { embedSearchableText = it }
                                            )
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(palette.surface1)
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                                Text("Page Numbers", fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = palette.ink)
                                                Text("Footer page index", fontSize = 11.5.sp, color = palette.inkSubtle)
                                            }
                                            AcToggleControl(
                                                checked = includePageNumbers,
                                                onCheckedChange = {
                                                    includePageNumbers = it
                                                    onIncludePageNumbersChanged?.invoke(it)
                                                }
                                            )
                                        }
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(AcTokens.ShapeOuter)
                                        .background(palette.surface2)
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    AcSectionLabel(text = "Structured Markdown (.md)")
                                    Text(
                                        text = "Exports recognized handwriting as plain Markdown paragraphs for Obsidian, Notion, or text editors. Embedded images are omitted.",
                                        fontSize = 13.sp,
                                        color = palette.inkMuted
                                    )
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
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AcButton(
                        text = "Cancel",
                        variant = AcButtonVariant.SECONDARY,
                        enabled = !isExporting,
                        onClick = onDismiss,
                        modifier = Modifier.weight(0.4f)
                    )
                    AcButton(
                        text = when {
                            isExporting -> "Exporting…"
                            selectedExportFormat == ExportFormat.MARKDOWN -> "Export .md"
                            else -> "Export PDF"
                        },
                        icon = Icons.Default.Share,
                        variant = AcButtonVariant.PRIMARY,
                        isBusy = isExporting,
                        enabled = !isExporting,
                        onClick = {
                            if (selectedExportFormat == ExportFormat.MARKDOWN) {
                                onExportMarkdown?.invoke()
                            } else {
                                onExport(
                                    PdfExportOptions(
                                        pageFormat = selectedFormat,
                                        margin = selectedMargin,
                                        renderMode = selectedMode,
                                        embedSearchableText = embedSearchableText,
                                        includePageNumbers = includePageNumbers
                                    )
                                )
                            }
                        },
                        modifier = Modifier.weight(0.6f)
                    )
                }
            }
        }
    }
}
