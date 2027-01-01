package com.minimalist.expenses.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minimalist.expenses.ai.ModelManager
import com.minimalist.expenses.data.Categories
import com.minimalist.expenses.data.formatRs
import com.minimalist.expenses.data.monthLabel
import com.minimalist.expenses.ui.charts.CashflowBarChart
import com.minimalist.expenses.ui.charts.CategoryCompareChart
import com.minimalist.expenses.ui.charts.InteractiveCategoryRing
import com.minimalist.expenses.ui.charts.MerchantParetoChart
import com.minimalist.expenses.ui.charts.SpendHeatmapCalendar

/**
 * Full-bleed Risograph Insights & Interactive Analytics screen.
 * Houses multi-month cashflow, interactive category ring, monthly spend
 * heatmap with inline day-drilldown, top merchants Pareto, dual-series
 * category comparison, and live AI validation health card.
 */
@Composable
fun InsightsScreen(
    viewModel: ExpenseViewModel,
    onOpenCategoryHistory: (String) -> Unit,
    onOpenMerchantHistory: (String) -> Unit,
    onOpenReview: () -> Unit,
    onClose: () -> Unit
) {
    val all by viewModel.history.collectAsState()
    val monthOffset by viewModel.monthOffset.collectAsState()
    val report by viewModel.validationReport.collectAsState()
    val context = LocalContext.current
    val hasTunedModel = remember(context) {
        ModelManager.hasThxModel(context) || ModelManager.hasTunedModel(context)
    }

    var periodMonths by remember { mutableIntStateOf(6) }
    var selectedDayCell by remember(monthOffset) { mutableStateOf<DaySpendCell?>(null) }
    var showDiagnostics by remember { mutableStateOf(false) }

    val cashflow = remember(all, periodMonths, monthOffset) {
        AnalyticsEngine.computeMonthlyCashflow(all, periodMonths, monthOffset)
    }
    val categoryInsights = remember(all, monthOffset) {
        AnalyticsEngine.computeCategoryBreakdown(all, monthOffset)
    }
    val heatmapCells = remember(all, monthOffset) {
        AnalyticsEngine.computeDailyHeatmap(all, monthOffset)
    }
    val leadingBlanks = remember(monthOffset) {
        AnalyticsEngine.firstDayMondayOffset(monthOffset)
    }
    val topMerchants = remember(all, monthOffset) {
        AnalyticsEngine.computeTopMerchants(all, monthOffset, limit = 7)
    }

    val periodNet = remember(cashflow) { cashflow.sumOf { it.netMinor } }
    val periodIncome = remember(cashflow) { cashflow.sumOf { it.incomeMinor } }
    val periodSpend = remember(cashflow) { cashflow.sumOf { it.spendMinor } }

    val compareCats = remember { Categories.EXPENSE.filter { it != Categories.TRANSFER } }
    var catA by remember(categoryInsights) {
        mutableStateOf(categoryInsights.getOrNull(0)?.category ?: "Food & Drink")
    }
    var catB by remember(categoryInsights) {
        mutableStateOf(categoryInsights.getOrNull(1)?.category ?: "Groceries")
    }
    val seriesA = remember(all, catA, monthOffset) {
        AnalyticsEngine.computeCategorySeries(all, catA, monthsCount = 6, endMonthOffset = monthOffset)
    }
    val seriesB = remember(all, catB, monthOffset) {
        AnalyticsEngine.computeCategorySeries(all, catB, monthsCount = 6, endMonthOffset = monthOffset)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        // Full-bleed Risograph header band
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "INSIGHTS & ANALYTICS",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    Text(
                        monthLabel(monthOffset),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                }
                RisoRegistrationMark(color = RisoInkSoft, sizeDp = 16.dp)
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "${periodMonths}M NET SAVINGS",
                color = if (periodNet >= 0L) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                style = risoLabelStyle(
                    if (periodNet >= 0L) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                )
            )
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val numeralSp = fittedNumeralSp(
                    availableWidthDp = maxWidth.value,
                    glyphCount = formatRs(periodNet).length,
                    minSp = 32f,
                    maxSp = 50f
                )
                Text(
                    formatRs(periodNet),
                    color = if (periodNet >= 0L) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                    style = heroNumeralScaled(numeralSp),
                    maxLines = 1
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "In ${formatRs(periodIncome)}  ·  Out ${formatRs(periodSpend)}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
            )

            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(3, 6, 12).forEach { p ->
                    val selected = periodMonths == p
                    FilterChip(
                        selected = selected,
                        onClick = { periodMonths = p },
                        shape = CornerRisoChip,
                        label = {
                            Text(
                                "${p}M",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = TextStyle(fontFamily = AppFontFamily)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.Transparent,
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = RisoInk,
                            selectedBorderColor = RisoInk,
                            borderWidth = 1.5.dp
                        )
                    )
                }
            }
        }

        // Body content
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // AI Validation Health Banner
            Card(
                shape = CornerRisoCard,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                border = BorderStroke(2.dp, RisoInk),
                modifier = Modifier
                    .fillMaxWidth()
                    .risoHardShadow(offset = 3.dp, shadowColor = RisoInk, radius = 6.dp)
                    .clickable { showDiagnostics = true }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (report.flaggedCount > 0) Icons.Rounded.Warning else Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = if (report.flaggedCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (hasTunedModel) "AI CLASSIFIER · FINE-TUNED" else "AI VALIDATION HEALTH",
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            style = risoLabelStyle(MaterialTheme.colorScheme.onTertiaryContainer)
                        )
                        Text(
                            if (report.totalFeedback > 0)
                                "${report.accuracyPct}% accuracy · Macro-F1 ${report.macroF1Pct}% · ${report.flaggedCount} flagged"
                            else
                                "${report.pendingReviewCount} pending review · tap for diagnostics",
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Open diagnostics",
                        tint = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }

            if (cashflow.isNotEmpty()) {
                CashflowBarChart(data = cashflow)
            }

            if (categoryInsights.isNotEmpty()) {
                InteractiveCategoryRing(
                    insights = categoryInsights,
                    onDrillDownCategory = onOpenCategoryHistory
                )
            }

            SpendHeatmapCalendar(
                cells = heatmapCells,
                leadingBlankDays = leadingBlanks,
                selectedDay = selectedDayCell?.day,
                onSelectDay = { selectedDayCell = it }
            )

            selectedDayCell?.let { cell ->
                Card(
                    shape = CornerRisoCard,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    border = BorderStroke(2.dp, RisoInk),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "DAY ${cell.day} · ${cell.count} TXNS",
                                color = MaterialTheme.colorScheme.primary,
                                style = risoLabelStyle(MaterialTheme.colorScheme.primary)
                            )
                            Text(
                                formatRs(cell.amountMinor),
                                color = MaterialTheme.colorScheme.onSurface,
                                style = moneyStyle()
                            )
                        }
                        if (cell.transactions.isEmpty()) {
                            Text(
                                "No spending recorded on this day.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        } else {
                            cell.transactions.take(6).forEach { tx ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    MerchantTile(category = tx.category, sizeDp = 32)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            tx.shortTitle(),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            tx.category,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Text(
                                        formatRs(tx.amountMinor),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = moneyStyle()
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (topMerchants.isNotEmpty()) {
                MerchantParetoChart(
                    merchants = topMerchants,
                    onMerchantTap = { stat -> onOpenMerchantHistory(stat.merchant) }
                )
            }

            // Dual-series category comparison with picker chips
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    compareCats.forEach { cat ->
                        val isA = cat == catA
                        val isB = cat == catB
                        FilterChip(
                            selected = isA || isB,
                            onClick = {
                                if (!isA && !isB) {
                                    catB = catA
                                    catA = cat
                                }
                            },
                            shape = CornerRisoChip,
                            label = {
                                Text(
                                    when {
                                        isA -> "A: $cat"
                                        isB -> "B: $cat"
                                        else -> cat
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = Color.Transparent,
                                selectedContainerColor = if (isA) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
                                selectedLabelColor = if (isA) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onTertiaryContainer
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isA || isB,
                                borderColor = RisoInk,
                                selectedBorderColor = RisoInk,
                                borderWidth = 1.2.dp
                            )
                        )
                    }
                }
                CategoryCompareChart(
                    seriesA = seriesA,
                    labelA = catA,
                    colorA = categoryColor(catA),
                    seriesB = seriesB,
                    labelB = catB,
                    colorB = categoryColor(catB)
                )
            }

            if (report.pendingReviewCount > 0) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = CornerRisoCard,
                    border = BorderStroke(2.dp, RisoInk),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable { onOpenReview() }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "Review ${report.pendingReviewCount} pending tags to sharpen AI",
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
        }
    }

    if (showDiagnostics) {
        AiDiagnosticsSheet(
            report = report,
            hasTunedModel = hasTunedModel,
            onExportJsonl = { viewModel.exportScrubbedTrainingJsonl() },
            onToast = viewModel::toast,
            onDismiss = { showDiagnostics = false }
        )
    }
}
