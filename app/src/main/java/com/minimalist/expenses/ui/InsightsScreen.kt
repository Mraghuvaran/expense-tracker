package com.minimalist.expenses.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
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
import kotlin.math.roundToInt

/**
 * High-contrast accent ink for acid-yellow highlights: acid yellow glows on
 * darkroom charcoal, while deep ochre keeps >= 5.5:1 contrast on newsprint.
 */
@Composable
private fun insightsAccentInk(): Color =
    if (MaterialTheme.colorScheme.background == RisoDarkPaper) MaterialTheme.colorScheme.primary
    else Color(0xFF6B4E00)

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
    val haptics = LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    val hasTunedModel = remember(context) {
        ModelManager.hasThxModel(context) || ModelManager.hasTunedModel(context)
    }

    val strokeColor = risoStrokeColor()
    val shadowColor = risoShadowColor()
    val softInk = risoSoftInkColor()
    val accentInk = insightsAccentInk()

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
    val savingsRatePct = remember(periodIncome, periodNet) {
        if (periodIncome > 0L) ((periodNet.toDouble() / periodIncome.toDouble()) * 100.0).roundToInt() else null
    }
    val monthHasActivity = remember(categoryInsights, topMerchants, heatmapCells) {
        categoryInsights.isNotEmpty() || topMerchants.isNotEmpty() || heatmapCells.any { it.count > 0 }
    }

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
        // Full-bleed Risograph broadsheet header band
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
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = CornerRisoChip,
                    border = BorderStroke(1.5.dp, strokeColor),
                    modifier = Modifier.size(48.dp)
                ) {
                    IconButton(
                        onClick = {
                            performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                            onClose()
                        },
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "INSIGHTS & ANALYTICS",
                        color = softInk,
                        style = risoLabelStyle(softInk)
                    )
                    Text(
                        monthLabel(monthOffset),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                }
                RisoRegistrationMark(color = softInk, sizeDp = 16.dp)
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Net Savings focal readout + period status chip
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "${periodMonths}M NET SAVINGS",
                    color = if (periodNet >= 0L) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                    style = risoLabelStyle(
                        if (periodNet >= 0L) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                    )
                )
                savingsRatePct?.let { sr ->
                    Surface(
                        color = if (sr >= 0) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.errorContainer,
                        shape = CornerRisoChip,
                        border = BorderStroke(1.dp, strokeColor)
                    ) {
                        Text(
                            if (sr >= 0) "RATE $sr%" else "DEFICIT ${-sr}%",
                            color = if (sr >= 0) MaterialTheme.colorScheme.onSecondaryContainer
                            else MaterialTheme.colorScheme.onErrorContainer,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum"),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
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
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Clean 3-column In / Out / Savings summary strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CornerRisoChip)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(1.5.dp, strokeColor, CornerRisoChip)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("IN", color = MaterialTheme.colorScheme.secondary, style = risoLabelStyle(MaterialTheme.colorScheme.secondary))
                    Text(
                        formatRs(periodIncome),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                    )
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(28.dp)
                        .background(strokeColor.copy(alpha = 0.3f))
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp)
                ) {
                    Text("OUT", color = accentInk, style = risoLabelStyle(accentInk))
                    Text(
                        formatRs(periodSpend),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                    )
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(28.dp)
                        .background(strokeColor.copy(alpha = 0.3f))
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 10.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    val savLabel = if (periodNet >= 0L) "SAVED" else "GAP"
                    val savColor = if (periodNet >= 0L) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                    Text(savLabel, color = savColor, style = risoLabelStyle(savColor))
                    Text(
                        savingsRatePct?.let { "${if (it >= 0) "" else "-"}${kotlin.math.abs(it)}%" } ?: "—",
                        color = savColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Refined period chips (>= 48dp touch target)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "RANGE",
                    color = softInk,
                    style = risoLabelStyle(softInk)
                )
                Spacer(modifier = Modifier.width(2.dp))
                listOf(3, 6, 12).forEach { p ->
                    val selected = periodMonths == p
                    FilterChip(
                        selected = selected,
                        onClick = {
                            if (periodMonths != p) {
                                periodMonths = p
                                performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                            }
                        },
                        shape = CornerRisoChip,
                        modifier = Modifier.heightIn(min = 48.dp),
                        label = {
                            Text(
                                "${p}M",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = RisoInk,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = strokeColor,
                            selectedBorderColor = RisoInk,
                            borderWidth = 1.5.dp
                        )
                    )
                }
            }
        }
        HorizontalDivider(thickness = 2.dp, color = strokeColor)

        // Body content
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Crisp AI Validation Health Banner
            Card(
                shape = CornerRisoCard,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                border = BorderStroke(2.dp, strokeColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .risoHardShadow(offset = 3.dp, shadowColor = shadowColor, radius = 6.dp)
                    .clickable {
                        performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                        showDiagnostics = true
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CornerRisoChip)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .border(1.5.dp, strokeColor, CornerRisoChip),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (report.flaggedCount > 0) Icons.Rounded.Warning else Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = if (report.flaggedCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (hasTunedModel) "AI CLASSIFIER · FINE-TUNED" else "AI VALIDATION HEALTH",
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            style = risoLabelStyle(MaterialTheme.colorScheme.onTertiaryContainer)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            if (report.totalFeedback > 0)
                                "${report.accuracyPct}% acc · Macro-F1 ${report.macroF1Pct}% · ${report.flaggedCount} flagged"
                            else
                                "${report.pendingReviewCount} pending review · tap for diagnostics",
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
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

            // Helpful empty-state guidance when the selected month has zero transactions
            if (!monthHasActivity) {
                Card(
                    shape = CornerRisoCard,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(2.dp, strokeColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .risoHardShadow(offset = 3.dp, shadowColor = shadowColor, radius = 6.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CornerRisoChip)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .border(1.5.dp, strokeColor, CornerRisoChip),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Insights,
                                contentDescription = null,
                                tint = softInk,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            "NO SPENDING IN ${monthLabel(monthOffset).uppercase()}",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = risoLabelStyle(MaterialTheme.colorScheme.onSurface)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Add an expense, sync bank SMS, or switch the range above to inspect multi-month trends.",
                            color = softInk,
                            fontSize = 12.sp,
                            style = TextStyle(fontFamily = AppFontFamily),
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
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

            // Polished inline selected-day drill-down card
            selectedDayCell?.let { cell ->
                Card(
                    shape = CornerRisoCard,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    border = BorderStroke(2.dp, strokeColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .risoHardShadow(offset = 3.dp, shadowColor = shadowColor, radius = 6.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = CornerRisoChip,
                                    border = BorderStroke(1.2.dp, strokeColor)
                                ) {
                                    Text(
                                        "DAY ${cell.day}",
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        style = risoLabelStyle(MaterialTheme.colorScheme.onPrimaryContainer),
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    "${cell.count} TXN${if (cell.count == 1) "" else "S"}",
                                    color = softInk,
                                    style = risoLabelStyle(softInk)
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    formatRs(cell.amountMinor),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    style = moneyStyle()
                                )
                                IconButton(
                                    onClick = {
                                        performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                                        selectedDayCell = null
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Clear day selection",
                                        tint = softInk,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = strokeColor.copy(alpha = 0.25f))
                        if (cell.transactions.isEmpty()) {
                            Text(
                                "No spending recorded on this day.",
                                color = softInk,
                                fontSize = 12.sp,
                                style = TextStyle(fontFamily = AppFontFamily)
                            )
                        } else {
                            cell.transactions.take(6).forEachIndexed { idx, tx ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    MerchantTile(category = tx.category, sizeDp = 34, merchantName = tx.shortTitle())
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            tx.shortTitle(),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = TextStyle(fontFamily = AppFontFamily)
                                        )
                                        Text(
                                            tx.category,
                                            color = softInk,
                                            fontSize = 11.sp,
                                            style = TextStyle(fontFamily = AppFontFamily)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        formatRs(tx.amountMinor),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = moneyStyle()
                                    )
                                }
                                if (idx < minOf(cell.transactions.lastIndex, 5)) {
                                    HorizontalDivider(color = strokeColor.copy(alpha = 0.16f))
                                }
                            }
                            if (cell.transactions.size > 6) {
                                Text(
                                    "+${cell.transactions.size - 6} more transaction${if (cell.transactions.size - 6 == 1) "" else "s"} on day ${cell.day}",
                                    color = softInk,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    style = TextStyle(fontFamily = AppFontFamily)
                                )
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

            // Dual-series category comparison with sleek A / B visual-key chip selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "COMPARE CATEGORIES",
                        color = softInk,
                        style = risoLabelStyle(softInk)
                    )
                    Text(
                        "TAP TO SWAP A / B",
                        color = softInk,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    compareCats.forEach { cat ->
                        val isA = cat == catA
                        val isB = cat == catB
                        val keyFill = when {
                            isA -> MaterialTheme.colorScheme.primary
                            isB -> MaterialTheme.colorScheme.tertiary
                            else -> categoryColor(cat)
                        }
                        val keyInk = when {
                            isA -> RisoInk
                            isB -> MaterialTheme.colorScheme.onTertiary
                            else -> RisoInk
                        }
                        FilterChip(
                            selected = isA || isB,
                            onClick = {
                                if (!isA && !isB) {
                                    catB = catA
                                    catA = cat
                                    performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                                }
                            },
                            shape = CornerRisoChip,
                            modifier = Modifier.heightIn(min = 48.dp),
                            leadingIcon = {
                                if (isA || isB) {
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CornerRisoChip)
                                            .background(keyFill)
                                            .border(1.dp, strokeColor, CornerRisoChip),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            if (isA) "A" else "B",
                                            color = keyInk,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Black,
                                            style = TextStyle(fontFamily = AppFontFamily)
                                        )
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CornerFull)
                                            .background(categoryColor(cat))
                                            .border(0.8.dp, strokeColor, CornerFull)
                                    )
                                }
                            },
                            label = {
                                Text(
                                    cat,
                                    fontSize = 11.sp,
                                    fontWeight = if (isA || isB) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    style = TextStyle(fontFamily = AppFontFamily)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                selectedContainerColor = if (isA)
                                    MaterialTheme.colorScheme.primaryContainer
                                else
                                    MaterialTheme.colorScheme.tertiaryContainer,
                                selectedLabelColor = if (isA)
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                else
                                    MaterialTheme.colorScheme.onTertiaryContainer
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isA || isB,
                                borderColor = strokeColor.copy(alpha = 0.7f),
                                selectedBorderColor = strokeColor,
                                borderWidth = if (isA || isB) 1.5.dp else 1.dp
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
                    border = BorderStroke(2.dp, strokeColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .risoHardShadow(offset = 3.dp, shadowColor = shadowColor, radius = 6.dp)
                        .clickable {
                            performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                            onOpenReview()
                        }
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
                                Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = accentInk,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                "Review ${report.pendingReviewCount} pending tag${if (report.pendingReviewCount == 1) "" else "s"} to sharpen AI",
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(fontFamily = AppFontFamily)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Open review queue",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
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
