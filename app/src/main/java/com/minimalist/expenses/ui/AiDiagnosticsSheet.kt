package com.minimalist.expenses.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minimalist.expenses.data.ClassificationValidator
import com.minimalist.expenses.data.ValidationReport
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * On-device AI Validation & Accuracy Diagnostics modal sheet (Risograph style).
 * Surfaces real P/R/F1, Macro-F1, override rate, source reliability, top
 * confusion pairs, and privacy-scrubbed local JSONL export.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiDiagnosticsSheet(
    report: ValidationReport,
    hasTunedModel: Boolean,
    onExportJsonl: suspend () -> String,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = CornerExtraLarge
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "AI VALIDATION & QUALITY",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    Text(
                        if (hasTunedModel) "THX-01 v2 / Custom Decision AI" else "Hybrid Rules + Fallback",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = displayTitle(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Headline metrics row (Accuracy / Macro-F1 / Override Rate)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile(
                    label = "ACCURACY",
                    value = if (report.totalFeedback > 0) "${report.accuracyPct}%" else "—",
                    sub = "${report.confirmedCount}/${report.totalFeedback} ok",
                    accent = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "MACRO F1",
                    value = if (report.totalFeedback > 0) "${report.macroF1Pct}%" else "—",
                    sub = "${report.perCategory.count { it.support > 0 }} cats",
                    accent = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "OVERRIDES",
                    value = if (report.totalFeedback > 0) "${report.overridePct}%" else "—",
                    sub = "${report.correctedCount} fixed",
                    accent = if (report.overridePct > 25) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Queue status strip
            Card(
                shape = CornerRisoCard,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                border = BorderStroke(2.dp, RisoInk),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (report.flaggedCount > 0) Icons.Rounded.Warning else Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = if (report.flaggedCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "${report.pendingReviewCount} pending · ${report.flaggedCount} flagged",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                        )
                    }
                    Text(
                        "${report.highConfidencePendingCount} HIGH",
                        color = MaterialTheme.colorScheme.secondary,
                        style = risoLabelStyle(MaterialTheme.colorScheme.secondary)
                    )
                }
            }

            // Accuracy by classification source
            if (report.bySource.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    "ACCURACY BY SOURCE",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    shape = CornerRisoCard,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(2.dp, RisoInk),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        report.bySource.forEach { src ->
                            val pct = (src.accuracy * 100f).roundToInt()
                            val fillColor = when {
                                src.accuracy >= 0.85f -> MaterialTheme.colorScheme.secondary
                                src.accuracy >= 0.65f -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.error
                            }
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        ClassificationValidator.sourceDisplayLabel(src.source),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        style = TextStyle(fontFamily = AppFontFamily)
                                    )
                                    Text(
                                        "$pct%  (${src.confirmed}/${src.total})",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 12.sp,
                                        style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                RisoHalftoneMeter(
                                    progress = src.accuracy,
                                    fillColor = fillColor,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                )
                            }
                        }
                    }
                }
            }

            // Per-category P / R / F1
            if (report.perCategory.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    "PER-CATEGORY PRECISION / RECALL / F1",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    shape = CornerRisoCard,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(2.dp, RisoInk),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        report.perCategory.take(9).forEach { m ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CornerFull)
                                        .background(categoryColor(m.category))
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    m.category,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                    style = TextStyle(fontFamily = AppFontFamily)
                                )
                                Text(
                                    "P${(m.precision * 100).roundToInt()} · R${(m.recall * 100).roundToInt()} · F1 ${(m.f1 * 100).roundToInt()}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                                )
                            }
                        }
                    }
                }
            }

            // Top confusion hotspots
            if (report.confusionPairs.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    "COMMON MISCLASSIFICATIONS",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    shape = CornerRisoCard,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(2.dp, RisoInk),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        report.confusionPairs.forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    pair.predicted,
                                    color = MaterialTheme.colorScheme.error,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = TextStyle(fontFamily = AppFontFamily)
                                )
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = "corrected to",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(horizontal = 6.dp)
                                        .size(14.dp)
                                )
                                Text(
                                    pair.actual,
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f),
                                    style = TextStyle(fontFamily = AppFontFamily)
                                )
                                Text(
                                    "×${pair.count}",
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                                )
                            }
                        }
                    }
                }
            }

            // Active validation flag counts
            if (report.flagCounts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    "VALIDATION FLAGS DETECTED",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant)
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    report.flagCounts.entries.sortedByDescending { it.value }.forEach { (flag, count) ->
                        Surface(
                            color = if (flag.severity >= 3) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = CornerRisoChip,
                            border = BorderStroke(1.5.dp, RisoInk)
                        ) {
                            Text(
                                "${flag.label} · $count",
                                color = if (flag.severity >= 3) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum"),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            if (report.totalFeedback == 0) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    "Confirm or fix auto-tagged transactions in Review to build your real accuracy, Macro-F1, and confusion matrix — 100% on this phone.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    style = TextStyle(fontFamily = AppFontFamily)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = {
                    scope.launch {
                        val jsonl = onExportJsonl()
                        val lines = jsonl.lineSequence().count { it.isNotBlank() }
                        if (lines == 0) {
                            onToast("Review at least one SMS-backed entry first")
                        } else {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("sms_feedback_jsonl", jsonl))
                            onToast("Copied $lines scrubbed JSONL rows locally")
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = CornerRisoCard,
                border = BorderStroke(2.dp, RisoInk),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .risoHardShadow(offset = 3.dp, shadowColor = RisoInk, radius = 6.dp)
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("COPY SCRUBBED FINE-TUNE JSONL", style = risoLabelStyle(MaterialTheme.colorScheme.onPrimary))
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    sub: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(2.dp, RisoInk),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, color = accent, style = risoLabelStyle(accent), maxLines = 1)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                value,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 24.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Bold,
                style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum"),
                maxLines = 1
            )
            Text(
                sub,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum"),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
