package com.minimalist.expenses.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minimalist.expenses.data.ClassificationValidator
import com.minimalist.expenses.data.ValidationReport
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * On-device AI Validation & Accuracy Diagnostics modal sheet (Risograph print report).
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
    val haptics = LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    val strokeColor = risoStrokeColor()
    val shadowColor = risoShadowColor()
    val softInk = risoSoftInkColor()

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
            // Editorial print-report masthead
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RisoRegistrationMark(color = softInk, sizeDp = 12.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            "AI VALIDATION REPORT",
                            color = softInk,
                            style = risoLabelStyle(softInk),
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = if (hasTunedModel) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = CornerRisoChip,
                            border = BorderStroke(1.dp, strokeColor)
                        ) {
                            Text(
                                if (hasTunedModel) "ONNX" else "RULES",
                                style = risoLabelStyle(
                                    if (hasTunedModel) MaterialTheme.colorScheme.onSecondaryContainer
                                    else MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        if (hasTunedModel) "THX-01 v2 Decision AI" else "Hybrid Rules + Fallback",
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

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(thickness = 2.dp, color = strokeColor)
            Spacer(modifier = Modifier.height(14.dp))

            // Headline metrics row (Accuracy / Macro-F1 / Overrides)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricTile(
                    label = "ACCURACY",
                    value = if (report.totalFeedback > 0) "${report.accuracyPct}%" else "—",
                    sub = "${report.confirmedCount}/${report.totalFeedback} ok",
                    accent = MaterialTheme.colorScheme.secondary,
                    strokeColor = strokeColor,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "MACRO F1",
                    value = if (report.totalFeedback > 0) "${report.macroF1Pct}%" else "—",
                    sub = "${report.perCategory.count { it.support > 0 }} cats",
                    accent = MaterialTheme.colorScheme.tertiary,
                    labelColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    strokeColor = strokeColor,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "OVERRIDES",
                    value = if (report.totalFeedback > 0) "${report.overridePct}%" else "—",
                    sub = "${report.correctedCount} fixed",
                    accent = if (report.overridePct > 25) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    labelColor = if (report.overridePct > 25) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                    strokeColor = strokeColor,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Queue status banner
            Card(
                shape = CornerRisoCard,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                border = BorderStroke(2.dp, strokeColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .risoHardShadow(offset = 2.dp, shadowColor = shadowColor, radius = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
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
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = CornerRisoChip,
                        border = BorderStroke(1.dp, strokeColor)
                    ) {
                        Text(
                            "${report.highConfidencePendingCount} HIGH",
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            style = risoLabelStyle(MaterialTheme.colorScheme.onSecondaryContainer),
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            // Accuracy by classification source
            if (report.bySource.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                SectionMasthead(
                    title = "ACCURACY BY SOURCE",
                    meta = "${report.bySource.size} SOURCES",
                    softInk = softInk
                )
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    shape = CornerRisoCard,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(2.dp, strokeColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .risoHardShadow(offset = 3.dp, shadowColor = shadowColor, radius = 6.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        ClassificationValidator.sourceDisplayLabel(src.source),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                        style = TextStyle(fontFamily = AppFontFamily)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        "$pct% (${src.confirmed}/${src.total})",
                                        color = softInk,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                                    )
                                }
                                Spacer(modifier = Modifier.height(5.dp))
                                RisoHalftoneMeter(
                                    progress = src.accuracy,
                                    fillColor = fillColor,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerLowest
                                )
                            }
                        }
                    }
                }
            }

            // Per-category P / R / F1 — fixed-width aligned tabular columns (zero wrapping on 384dp)
            if (report.perCategory.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                SectionMasthead(
                    title = "PER-CATEGORY SCORES",
                    meta = "P / R / F1",
                    softInk = softInk
                )
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    shape = CornerRisoCard,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(2.dp, strokeColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .risoHardShadow(offset = 3.dp, shadowColor = shadowColor, radius = 6.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
                        // Table column header
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "CATEGORY",
                                style = risoLabelStyle(softInk),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "P",
                                style = risoLabelStyle(softInk),
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(40.dp)
                            )
                            Text(
                                "R",
                                style = risoLabelStyle(softInk),
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(40.dp)
                            )
                            Text(
                                "F1",
                                style = risoLabelStyle(softInk),
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(44.dp)
                            )
                        }
                        HorizontalDivider(thickness = 1.5.dp, color = strokeColor.copy(alpha = 0.55f))
                        val rows = report.perCategory.take(9)
                        rows.forEachIndexed { idx, m ->
                            val pVal = (m.precision * 100f).roundToInt()
                            val rVal = (m.recall * 100f).roundToInt()
                            val f1Val = (m.f1 * 100f).roundToInt()
                            val f1Color = when {
                                m.support == 0 -> softInk
                                f1Val >= 80 -> MaterialTheme.colorScheme.secondary
                                f1Val >= 60 -> MaterialTheme.colorScheme.onSurface
                                else -> MaterialTheme.colorScheme.error
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CornerRisoChip)
                                        .background(categoryColor(m.category))
                                        .border(1.dp, strokeColor.copy(alpha = 0.6f), CornerRisoChip)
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
                                    "$pVal",
                                    color = softInk,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    textAlign = TextAlign.End,
                                    style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum"),
                                    modifier = Modifier.width(40.dp)
                                )
                                Text(
                                    "$rVal",
                                    color = softInk,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    textAlign = TextAlign.End,
                                    style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum"),
                                    modifier = Modifier.width(40.dp)
                                )
                                Text(
                                    "$f1Val%",
                                    color = f1Color,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    textAlign = TextAlign.End,
                                    style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum"),
                                    modifier = Modifier.width(44.dp)
                                )
                            }
                            if (idx < rows.lastIndex) {
                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                )
                            }
                        }
                    }
                }
            }

            // Common misclassifications as crisp arrow cards
            if (report.confusionPairs.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                SectionMasthead(
                    title = "COMMON MISCLASSIFICATIONS",
                    meta = "TOP ${report.confusionPairs.size}",
                    softInk = softInk
                )
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    report.confusionPairs.forEach { pair ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = CornerRisoCard,
                            border = BorderStroke(1.5.dp, strokeColor),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        shape = CornerRisoChip,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                                        modifier = Modifier.weight(1f, fill = false)
                                    ) {
                                        Text(
                                            pair.predicted,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = TextStyle(fontFamily = AppFontFamily),
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = "corrected to",
                                        tint = softInk,
                                        modifier = Modifier
                                            .padding(horizontal = 6.dp)
                                            .size(16.dp)
                                    )
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = CornerRisoChip,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)),
                                        modifier = Modifier.weight(1f, fill = false)
                                    ) {
                                        Text(
                                            pair.actual,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = TextStyle(fontFamily = AppFontFamily),
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    "×${pair.count}",
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                                )
                            }
                        }
                    }
                }
            }

            // Active validation flag pill cloud
            if (report.flagCounts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                SectionMasthead(
                    title = "VALIDATION FLAGS DETECTED",
                    meta = "${report.flagCounts.values.sum()} TOTAL",
                    softInk = softInk
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    report.flagCounts.entries.sortedByDescending { it.value }.forEach { (flag, count) ->
                        val severe = flag.severity >= 3
                        Surface(
                            color = if (severe) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = CornerRisoChip,
                            border = BorderStroke(1.5.dp, if (severe) MaterialTheme.colorScheme.error else strokeColor)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                if (severe) {
                                    Icon(
                                        Icons.Rounded.Warning,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                }
                                Text(
                                    flag.label,
                                    color = if (severe) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = TextStyle(fontFamily = AppFontFamily)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    "$count",
                                    color = if (severe) MaterialTheme.colorScheme.onErrorContainer else softInk,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                                )
                            }
                        }
                    }
                }
            }

            if (report.totalFeedback == 0) {
                Spacer(modifier = Modifier.height(16.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = CornerRisoCard,
                    border = BorderStroke(1.5.dp, strokeColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            "Confirm or fix auto-tagged transactions in Review to build your real accuracy, Macro-F1, and confusion matrix — 100% on this phone.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))
            Button(
                onClick = {
                    scope.launch {
                        val jsonl = onExportJsonl()
                        val lines = jsonl.lineSequence().count { it.isNotBlank() }
                        if (lines == 0) {
                            onToast("Review at least one SMS-backed entry first")
                        } else {
                            performHaptic(haptics, HapticKind.CONFIRM, feedback.hapticsEnabled)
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
                border = BorderStroke(2.dp, strokeColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .risoHardShadow(offset = 3.dp, shadowColor = shadowColor, radius = 6.dp)
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "COPY SCRUBBED FINE-TUNE JSONL",
                    style = risoLabelStyle(MaterialTheme.colorScheme.onPrimary),
                    maxLines = 1
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "100% local · phone & account digits scrubbed before copy",
                color = softInk,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                style = TextStyle(fontFamily = AppFontFamily),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun SectionMasthead(
    title: String,
    meta: String,
    softInk: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = risoLabelStyle(softInk), maxLines = 1)
        Text(meta, style = risoLabelStyle(softInk), maxLines = 1)
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    strokeColor: Color,
    modifier: Modifier = Modifier,
    labelColor: Color = accent
) {
    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(2.dp, strokeColor),
        modifier = modifier.risoHardShadow(
            offset = 2.dp,
            shadowColor = accent.copy(alpha = 0.45f),
            radius = 6.dp
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(accent)
            )
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
                Text(
                    label,
                    color = labelColor,
                    style = risoLabelStyle(labelColor),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    value,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 22.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum"),
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    sub,
                    color = risoSoftInkColor(),
                    fontSize = 11.sp,
                    style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
