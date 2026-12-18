package app.goodboy13.bignotes.ui.dialogs

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.goodboy13.bignotes.core.export.PageFormat
import app.goodboy13.bignotes.core.export.PdfExportOptions
import app.goodboy13.bignotes.core.export.PdfMargin
import app.goodboy13.bignotes.core.export.PdfRenderMode
import app.goodboy13.bignotes.ui.components.AppleCloseButton
import app.goodboy13.bignotes.ui.components.AppleSegmentedControl
import app.goodboy13.bignotes.ui.components.AppleToggleSwitch
import app.goodboy13.bignotes.ui.theme.AppleColors
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.LocalIsDarkTheme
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
    var selectedExportFormat by remember { mutableStateOf(initialExportFormat) }
    var selectedFormat by remember { mutableStateOf(initialFormat) }
    var selectedMargin by remember { mutableStateOf(initialMargin) }
    var selectedMode by remember { mutableStateOf(initialMode) }
    var embedSearchableText by remember { mutableStateOf(true) }
    var includePageNumbers by remember { mutableStateOf(initialIncludePageNumbers) }

    val isDark = LocalIsDarkTheme.current
    val reducedMotion = rememberReducedMotion()
    val accent = AppleColors.systemBlue(isDark)
    val sheetBg = AppleColors.groupedBackground(isDark)
    val cardBg = AppleColors.secondaryGroupedBackground(isDark)

    Dialog(onDismissRequest = { if (!isExporting) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = sheetBg,
            shadowElevation = 16.dp,
            border = androidx.compose.foundation.BorderStroke(0.75.dp, AppleColors.separator(isDark)),
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                // Pure iOS Sheet Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Export Note",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        )
                        Text(
                            text = noteTitle,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    AppleCloseButton(
                        onClick = onDismiss,
                        enabled = !isExporting
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Format Selector (PDF vs Markdown)
                AppleSegmentedControl(
                    items = listOf(ExportFormat.PDF, ExportFormat.MARKDOWN),
                    selectedItem = selectedExportFormat,
                    onItemSelected = { selectedExportFormat = it },
                    labelProvider = { it.displayName },
                    height = 32.dp
                )

                Spacer(modifier = Modifier.height(14.dp))

                AnimatedContent(
                    targetState = selectedExportFormat,
                    transitionSpec = {
                        fadeIn(BigNotesMotion.enterTween(180, reducedMotion))
                            .togetherWith(fadeOut(BigNotesMotion.exitTween(130, reducedMotion)))
                    },
                    label = "ExportFormatContent"
                ) { targetFormat ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (targetFormat == ExportFormat.PDF) {
                            ExportSectionLabel("PAGE SIZE")
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(cardBg)
                            ) {
                                val formats = listOf(PageFormat.A4, PageFormat.LETTER, PageFormat.LEGAL_14)
                                formats.forEachIndexed { index, fmt ->
                                    val isSelected = selectedFormat == fmt
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedFormat = fmt
                                                onFormatChanged?.invoke(fmt)
                                            }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = fmt.displayName,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontSize = 14.sp,
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    if (index < formats.lastIndex) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 14.dp)
                                                .height(0.5.dp)
                                                .background(AppleColors.separator(isDark))
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            ExportSectionLabel("MARGINS")
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(cardBg)
                                    .padding(10.dp)
                            ) {
                                AppleSegmentedControl(
                                    items = PdfMargin.entries,
                                    selectedItem = selectedMargin,
                                    onItemSelected = {
                                        selectedMargin = it
                                        onMarginChanged?.invoke(it)
                                    },
                                    labelProvider = { it.shortName },
                                    height = 30.dp
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = selectedMargin.description,
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 2.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            ExportSectionLabel("RENDER QUALITY")
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(cardBg)
                            ) {
                                val modes = listOf(PdfRenderMode.RASTER_300DPI, PdfRenderMode.HYBRID, PdfRenderMode.VECTOR)
                                modes.forEachIndexed { index, mode ->
                                    val isSelected = selectedMode == mode
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedMode = mode
                                                onModeChanged?.invoke(mode)
                                            }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = mode.displayName,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontSize = 14.sp,
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    if (index < modes.lastIndex) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 14.dp)
                                                .height(0.5.dp)
                                                .background(AppleColors.separator(isDark))
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            ExportSectionLabel("OPTIONS")
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(cardBg)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                        Text(
                                            text = "Embed Searchable Text",
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        )
                                        Text(
                                            text = "Text selection & search in PDF readers",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    AppleToggleSwitch(
                                        checked = embedSearchableText,
                                        onCheckedChange = { embedSearchableText = it }
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp)
                                        .height(0.5.dp)
                                        .background(AppleColors.separator(isDark))
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                        Text(
                                            text = "Page Numbers",
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        )
                                        Text(
                                            text = "Subtle footer numbering",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    AppleToggleSwitch(
                                        checked = includePageNumbers,
                                        onCheckedChange = {
                                            includePageNumbers = it
                                            onIncludePageNumbersChanged?.invoke(it)
                                        }
                                    )
                                }
                            }
                        } else {
                            // Markdown (.md) Information Card
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(cardBg)
                                    .padding(14.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(accent.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Description,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Structured Markdown (.md)",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp
                                        )
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Exports recognized handwriting as clean, formatted Markdown paragraphs for Obsidian, Notion, or text editors. Images excluded.",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Primary iOS Pill Export Action
                Button(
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
                    enabled = !isExporting,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Exporting...", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    } else {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (selectedExportFormat == ExportFormat.MARKDOWN) "Export Markdown" else "Export PDF",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportSectionLabel(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            letterSpacing = 0.5.sp
        ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp, bottom = 5.dp)
    )
}
