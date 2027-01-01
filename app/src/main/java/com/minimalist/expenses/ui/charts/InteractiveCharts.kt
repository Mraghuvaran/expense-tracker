package com.minimalist.expenses.ui.charts

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minimalist.expenses.data.formatRs
import com.minimalist.expenses.ui.AnalyticsEngine
import com.minimalist.expenses.ui.AppFontFamily
import com.minimalist.expenses.ui.CategoryInsight
import com.minimalist.expenses.ui.CornerFull
import com.minimalist.expenses.ui.CornerRisoCard
import com.minimalist.expenses.ui.CornerRisoChip
import com.minimalist.expenses.ui.CornerSmall
import com.minimalist.expenses.ui.DaySpendCell
import com.minimalist.expenses.ui.DisplayFontFamily
import com.minimalist.expenses.ui.HapticKind
import com.minimalist.expenses.ui.LocalFeedbackConfig
import com.minimalist.expenses.ui.LocalReducedMotion
import com.minimalist.expenses.ui.M3SnapFloat
import com.minimalist.expenses.ui.M3SpatialSpringFloat
import com.minimalist.expenses.ui.MerchantStat
import com.minimalist.expenses.ui.MonthlyCashflow
import com.minimalist.expenses.ui.RisoDarkPaper
import com.minimalist.expenses.ui.RisoInk
import com.minimalist.expenses.ui.categoryColor
import com.minimalist.expenses.ui.performHaptic
import com.minimalist.expenses.ui.risoHardShadow
import com.minimalist.expenses.ui.risoLabelStyle
import com.minimalist.expenses.ui.risoShadowColor
import com.minimalist.expenses.ui.risoSoftInkColor
import com.minimalist.expenses.ui.risoStrokeColor
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// =========================================================================
// Risograph-Native Interactive Compose Charts
// Direct manipulation (drag/tap), HapticKind.TICK on index crossing,
// Fraunces tabular numerals, reduced-motion safe, theme-aware print inks.
// =========================================================================

@Composable
private fun chartAccentInk(): Color =
    if (MaterialTheme.colorScheme.background == RisoDarkPaper) MaterialTheme.colorScheme.primary
    else Color(0xFF6B4E00)

private fun formatCompactRs(minor: Long): String {
    val rupees = minor / 100.0
    return when {
        kotlin.math.abs(rupees) >= 100_000.0 -> String.format(Locale.US, "₹%.1fL", rupees / 100_000.0)
        kotlin.math.abs(rupees) >= 1_000.0 -> String.format(Locale.US, "₹%.1fk", rupees / 1_000.0)
        else -> formatRs(minor)
    }
}

/**
 * Interactive scrubbable pace trajectory with shaded variance area, dashed
 * expected line, optional 7-day weighted month-end projection, and floating
 * readout pill showing exact day / spent / expected / delta.
 */
@Composable
fun InteractivePaceChart(
    cumulative: List<Long>,
    target: Long,
    daysInMonth: Int,
    overPace: Boolean,
    trailTint: Color,
    paceStateText: String,
    compact: Boolean = false,
    heightDp: Int = 108,
    modifier: Modifier = Modifier
) {
    val days = cumulative.size.coerceAtLeast(1)
    val totalDays = daysInMonth.coerceAtLeast(days)
    val projection = remember(cumulative, target, totalDays) {
        AnalyticsEngine.computeProjectedMonthEnd(cumulative, target, totalDays)
    }
    var scrubIdx by remember { mutableStateOf<Int?>(null) }
    val haptics = LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current

    val expectedToday = target * days / totalDays
    val maxVal = maxOf(
        cumulative.lastOrNull() ?: 0L,
        expectedToday,
        target.takeIf { !compact && days < totalDays } ?: 0L,
        1L
    ).toFloat()

    val strokeColor = risoStrokeColor()
    val softInk = risoSoftInkColor()
    val accentInk = chartAccentInk()
    val chartBaseline = strokeColor.copy(alpha = 0.65f)
    val gridLine = strokeColor.copy(alpha = 0.18f)
    val expectedTint = softInk
    val projectionTint = MaterialTheme.colorScheme.tertiary
    val inkColor = MaterialTheme.colorScheme.onSurface
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainer
    val overTint = MaterialTheme.colorScheme.error
    val underTint = MaterialTheme.colorScheme.secondary

    Column(modifier = modifier) {
        val activeIdx = scrubIdx
        if (activeIdx != null) {
            val spentAt = cumulative.getOrElse(activeIdx) { 0L }
            val expAt = target * (activeIdx + 1) / totalDays
            val diff = spentAt - expAt
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = CornerRisoChip,
                border = BorderStroke(1.5.dp, strokeColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "DAY ${activeIdx + 1}",
                        color = accentInk,
                        style = risoLabelStyle(accentInk)
                    )
                    Text(
                        "${formatRs(spentAt)} / ${formatRs(expAt)}",
                        color = inkColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                    )
                    Text(
                        if (diff > 0) "+${formatRs(diff)}" else formatRs(diff),
                        color = if (diff > 0) overTint else underTint,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        } else if (!compact) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "SPEND PACE · DRAG TO SCRUB",
                    color = softInk,
                    style = risoLabelStyle(softInk),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (days < totalDays && projection.weighted7DayEndMinor > 0L) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "Est. ${formatRs(projection.weighted7DayEndMinor)}",
                        color = if (projection.weighted7DayEndMinor > target && target > 0L) overTint else projectionTint,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp.dp)
                .pointerInput(days, totalDays) {
                    fun idxForX(x: Float): Int {
                        val insetH = 8.dp.toPx()
                        val plotW = (size.width - insetH * 2).coerceAtLeast(1f)
                        val maxPlotIdx = (days - 1).coerceAtLeast(0)
                        val frac = ((x - insetH) / plotW).coerceIn(0f, 1f)
                        val mappedDay = (frac * (if (compact) (days - 1).coerceAtLeast(1) else (totalDays - 1).coerceAtLeast(1))).roundToInt()
                        return mappedDay.coerceIn(0, maxPlotIdx)
                    }
                    detectTapGestures { off ->
                        val next = idxForX(off.x)
                        if (scrubIdx == next) {
                            scrubIdx = null
                        } else {
                            scrubIdx = next
                            performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                        }
                    }
                }
                .pointerInput(days, totalDays) {
                    fun idxForX(x: Float): Int {
                        val insetH = 8.dp.toPx()
                        val plotW = (size.width - insetH * 2).coerceAtLeast(1f)
                        val maxPlotIdx = (days - 1).coerceAtLeast(0)
                        val frac = ((x - insetH) / plotW).coerceIn(0f, 1f)
                        val mappedDay = (frac * (if (compact) (days - 1).coerceAtLeast(1) else (totalDays - 1).coerceAtLeast(1))).roundToInt()
                        return mappedDay.coerceIn(0, maxPlotIdx)
                    }
                    detectHorizontalDragGestures(
                        onDragEnd = { },
                        onDragCancel = { scrubIdx = null },
                        onHorizontalDrag = { change, _ ->
                            val next = idxForX(change.position.x)
                            if (next != scrubIdx) {
                                scrubIdx = next
                                performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                            }
                        }
                    )
                }
                .semantics {
                    contentDescription = paceStateText
                    role = Role.Image
                }
        ) {
            val insetV = 10.dp.toPx()
            val insetH = 8.dp.toPx()
            val plotW = (size.width - insetH * 2).coerceAtLeast(1f)
            val plotH = (size.height - insetV * 2).coerceAtLeast(1f)
            val xSpan = if (compact) (days - 1).coerceAtLeast(1) else (totalDays - 1).coerceAtLeast(1)
            fun x(dayIndex: Int): Float =
                if (days == 1 && compact) insetH + plotW
                else insetH + plotW * dayIndex.toFloat() / xSpan.toFloat()
            fun y(value: Long): Float =
                insetV + plotH * (1f - (value.toFloat() / maxVal).coerceIn(0f, 1f))

            // Subtle mid horizontal guide line
            drawLine(
                color = gridLine,
                start = Offset(insetH, insetV + plotH / 2f),
                end = Offset(insetH + plotW, insetV + plotH / 2f),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()))
            )

            // Target reference line when visible inside chart
            if (!compact && target > 0L) {
                val targetY = y(target)
                drawLine(
                    color = gridLine.copy(alpha = 0.35f),
                    start = Offset(insetH, targetY),
                    end = Offset(insetH + plotW, targetY),
                    strokeWidth = 1.dp.toPx()
                )
            }

            // Baseline
            drawLine(
                color = chartBaseline,
                start = Offset(insetH, insetV + plotH),
                end = Offset(insetH + plotW, insetV + plotH),
                strokeWidth = 1.5.dp.toPx()
            )

            // Shaded fill under actual spend curve
            val fillPath = Path().apply {
                moveTo(x(0), insetV + plotH)
                for (i in 0 until days) lineTo(x(i), y(cumulative[i]))
                lineTo(x(days - 1), insetV + plotH)
                close()
            }
            drawPath(path = fillPath, color = trailTint.copy(alpha = 0.14f))

            // Expected linear pace line
            val expectedPath = Path().apply {
                val endExpectedDay = if (compact) days else totalDays
                moveTo(x(0), y(0L))
                lineTo(x(endExpectedDay - 1), y(target * endExpectedDay / totalDays))
            }
            drawPath(
                path = expectedPath,
                color = expectedTint.copy(alpha = 0.7f),
                style = Stroke(
                    width = 1.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
                )
            )

            // Projected extension (non-compact current month only)
            if (!compact && days < totalDays) {
                val projEnd = projection.weighted7DayEndMinor
                drawLine(
                    color = projectionTint.copy(alpha = 0.85f),
                    start = Offset(x(days - 1), y(cumulative.lastOrNull() ?: 0L)),
                    end = Offset(x(totalDays - 1), y(projEnd)),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                )
                val projPt = Offset(x(totalDays - 1), y(projEnd))
                drawCircle(color = surfaceColor, radius = 4.5.dp.toPx(), center = projPt)
                drawCircle(color = projectionTint, radius = 3.5.dp.toPx(), center = projPt)
            }

            // Actual cumulative spend line
            val actualPath = Path().apply {
                for (i in 0 until days) {
                    if (i == 0) moveTo(x(0), y(cumulative[0])) else lineTo(x(i), y(cumulative[i]))
                }
            }
            drawPath(
                path = actualPath,
                color = trailTint,
                style = Stroke(
                    width = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            // Highlight scrubbed point OR today trailhead with theme-aware ring
            val dotIdx = scrubIdx ?: (days - 1)
            val dotPt = Offset(x(dotIdx), y(cumulative.getOrElse(dotIdx) { 0L }))
            if (scrubIdx != null) {
                drawLine(
                    color = inkColor.copy(alpha = 0.4f),
                    start = Offset(dotPt.x, insetV),
                    end = Offset(dotPt.x, insetV + plotH),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
                )
            }
            drawCircle(color = trailTint.copy(alpha = 0.25f), radius = 9.dp.toPx(), center = dotPt)
            drawCircle(color = trailTint, radius = 4.5.dp.toPx(), center = dotPt)
            drawCircle(color = inkColor, radius = 4.5.dp.toPx(), center = dotPt, style = Stroke(width = 1.5.dp.toPx()))
        }

        if (!compact) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "DAY 1",
                    color = softInk,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                )
                Text(
                    "DAY ${totalDays / 2}",
                    color = softInk,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                )
                Text(
                    "DAY $totalDays",
                    color = softInk,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                )
            }
        }
    }
}

/**
 * Interactive grouped Income vs Spend bar chart across months.
 * Tap any month column to inspect Income, Spend, Net Savings & Savings Rate.
 */
@Composable
fun CashflowBarChart(
    data: List<MonthlyCashflow>,
    modifier: Modifier = Modifier
) {
    if (data.isEmpty()) return
    var selectedIdx by remember(data.size) { mutableIntStateOf(data.lastIndex) }
    val safeIdx = selectedIdx.coerceIn(0, data.lastIndex)
    val active = data[safeIdx]
    val haptics = LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current

    val strokeColor = risoStrokeColor()
    val shadowColor = risoShadowColor()
    val softInk = risoSoftInkColor()
    val accentInk = chartAccentInk()
    val incomeColor = MaterialTheme.colorScheme.secondary
    val spendColor = MaterialTheme.colorScheme.primary
    val netColor = if (active.netMinor >= 0L) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
    val maxBar = remember(data) {
        maxOf(
            data.maxOfOrNull { it.incomeMinor } ?: 0L,
            data.maxOfOrNull { it.spendMinor } ?: 0L,
            1L
        ).toFloat()
    }
    val compactCols = data.size > 9

    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(2.dp, strokeColor),
        modifier = modifier
            .fillMaxWidth()
            .risoHardShadow(offset = 4.dp, shadowColor = shadowColor, radius = 6.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "CASHFLOW · ${active.label.uppercase(Locale.getDefault())}",
                    color = softInk,
                    style = risoLabelStyle(softInk),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                active.savingsRatePct?.let { sr ->
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = if (sr >= 0) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
                        shape = CornerRisoChip,
                        border = BorderStroke(1.2.dp, strokeColor)
                    ) {
                        Text(
                            if (sr >= 0) "SAVED $sr%" else "DEFICIT ${-sr}%",
                            color = if (sr >= 0) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum"),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CornerSmall)
                                .background(incomeColor)
                                .border(0.8.dp, strokeColor, CornerSmall)
                        )
                        Text("IN", color = incomeColor, style = risoLabelStyle(incomeColor))
                    }
                    Text(
                        formatRs(active.incomeMinor),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CornerSmall)
                                .background(spendColor)
                                .border(0.8.dp, strokeColor, CornerSmall)
                        )
                        Text("SPENT", color = accentInk, style = risoLabelStyle(accentInk))
                    }
                    Text(
                        formatRs(active.spendMinor),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                    )
                }
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                    Text("NET", color = netColor, style = risoLabelStyle(netColor))
                    Text(
                        formatRs(active.netMinor),
                        color = netColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Interactive bar columns with subtle scale rule
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(136.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 22.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(strokeColor.copy(alpha = 0.14f))
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(strokeColor.copy(alpha = 0.14f))
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.5.dp)
                            .background(strokeColor.copy(alpha = 0.55f))
                    )
                }

                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(if (compactCols) 2.dp else 6.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    data.forEachIndexed { idx, m ->
                        val selected = idx == safeIdx
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(CornerRisoChip)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.surfaceContainerHighest
                                    else Color.Transparent
                                )
                                .border(
                                    width = if (selected) 1.5.dp else 0.dp,
                                    color = if (selected) strokeColor else Color.Transparent,
                                    shape = CornerRisoChip
                                )
                                .clickable {
                                    if (selectedIdx != idx) {
                                        selectedIdx = idx
                                        performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                                    }
                                }
                                .padding(horizontal = if (compactCols) 1.dp else 3.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                val inFrac = (m.incomeMinor.toFloat() / maxBar).coerceIn(0f, 1f)
                                val spFrac = (m.spendMinor.toFloat() / maxBar).coerceIn(0f, 1f)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height((inFrac * 98f).coerceAtLeast(if (m.incomeMinor > 0) 4f else 0f).dp)
                                        .clip(CornerSmall)
                                        .background(incomeColor.copy(alpha = if (selected) 1f else 0.62f))
                                        .border(
                                            if (selected) 1.2.dp else 0.8.dp,
                                            strokeColor.copy(alpha = if (selected) 1f else 0.45f),
                                            CornerSmall
                                        )
                                )
                                Spacer(modifier = Modifier.width(if (compactCols) 1.dp else 3.dp))
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height((spFrac * 98f).coerceAtLeast(if (m.spendMinor > 0) 4f else 0f).dp)
                                        .clip(CornerSmall)
                                        .background(spendColor.copy(alpha = if (selected) 1f else 0.62f))
                                        .border(
                                            if (selected) 1.2.dp else 0.8.dp,
                                            strokeColor.copy(alpha = if (selected) 1f else 0.45f),
                                            CornerSmall
                                        )
                                )
                            }
                            Spacer(modifier = Modifier.height(5.dp))
                            Text(
                                if (compactCols) m.label.take(1) else m.label.take(3),
                                color = if (selected) MaterialTheme.colorScheme.onSurface else softInk,
                                fontSize = if (compactCols) 9.sp else 10.sp,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = 1,
                                style = TextStyle(fontFamily = AppFontFamily)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Interactive Risograph category ring/donut chart with tap-to-select slice,
 * MoM delta badge, and 1-tap drill-down into Activity.
 */
@Composable
fun InteractiveCategoryRing(
    insights: List<CategoryInsight>,
    onDrillDownCategory: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (insights.isEmpty()) return
    var selectedIdx by remember(insights) { mutableIntStateOf(0) }
    val safeIdx = selectedIdx.coerceIn(0, insights.lastIndex)
    val active = insights[safeIdx]
    val haptics = LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    val reducedMotion = LocalReducedMotion.current
    val popScale by animateFloatAsState(
        targetValue = 1f,
        animationSpec = if (reducedMotion) M3SnapFloat else M3SpatialSpringFloat,
        label = "ringPop"
    )
    val total = remember(insights) { insights.sumOf { it.amountMinor } }

    val strokeColor = risoStrokeColor()
    val shadowColor = risoShadowColor()
    val softInk = risoSoftInkColor()
    val inkColor = MaterialTheme.colorScheme.onSurface
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainer

    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = surfaceColor),
        border = BorderStroke(2.dp, strokeColor),
        modifier = modifier
            .fillMaxWidth()
            .risoHardShadow(offset = 4.dp, shadowColor = shadowColor, radius = 6.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "CATEGORY MIX · TAP SLICE",
                    color = softInk,
                    style = risoLabelStyle(softInk)
                )
                Text(
                    formatRs(total),
                    color = softInk,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val ringSize = if (maxWidth < 320.dp) 144.dp else 160.dp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.size(ringSize),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(insights) {
                                    detectTapGestures { pos ->
                                        val cx = size.width / 2f
                                        val cy = size.height / 2f
                                        val dx = pos.x - cx
                                        val dy = pos.y - cy
                                        val dist = sqrt(dx * dx + dy * dy)
                                        val outerR = min(size.width, size.height) / 2f
                                        if (dist in (outerR * 0.34f)..outerR) {
                                            var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
                                            if (angle < 0f) angle += 360f
                                            var acc = 0f
                                            insights.forEachIndexed { idx, item ->
                                                val sweep = item.share * 360f
                                                if (angle >= acc && angle <= acc + sweep) {
                                                    selectedIdx = idx
                                                    performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                                                    return@detectTapGestures
                                                }
                                                acc += sweep
                                            }
                                        }
                                    }
                                }
                        ) {
                            val baseStroke = 24.dp.toPx()
                            val selectedStroke = 30.dp.toPx() * popScale
                            val diameter = min(size.width, size.height) - selectedStroke - 8.dp.toPx()
                            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                            var startAngle = -90f
                            insights.forEachIndexed { idx, item ->
                                val sweep = (item.share * 360f).coerceAtLeast(3f)
                                val isSel = idx == safeIdx
                                val strokeW = if (isSel) selectedStroke else baseStroke
                                val col = categoryColor(item.category)
                                drawArc(
                                    color = if (isSel) col else col.copy(alpha = 0.68f),
                                    startAngle = startAngle,
                                    sweepAngle = (sweep - 2.2f).coerceAtLeast(1f),
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = Size(diameter, diameter),
                                    style = Stroke(width = strokeW, cap = StrokeCap.Butt)
                                )
                                if (isSel) {
                                    val midRad = ((startAngle + sweep / 2f) * PI / 180.0)
                                    val r = diameter / 2f + strokeW / 2f + 2.dp.toPx()
                                    val dot = Offset(
                                        size.width / 2f + (cos(midRad) * r).toFloat(),
                                        size.height / 2f + (sin(midRad) * r).toFloat()
                                    )
                                    drawCircle(color = surfaceColor, radius = 5.5.dp.toPx(), center = dot)
                                    drawCircle(color = inkColor, radius = 4.dp.toPx(), center = dot)
                                }
                                startAngle += sweep
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                "${(active.share * 100f).roundToInt()}%",
                                color = inkColor,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                            )
                            Text(
                                formatCompactRs(active.amountMinor),
                                color = softInk,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CornerRisoChip)
                                    .background(categoryColor(active.category))
                                    .border(1.dp, strokeColor, CornerRisoChip)
                            )
                            Text(
                                active.category,
                                color = inkColor,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(fontFamily = AppFontFamily)
                            )
                        }
                        Text(
                            "${active.count} txns · avg ${formatRs(active.avgTicketMinor)}",
                            color = softInk,
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                        )
                        active.momDeltaPct?.let { delta ->
                            Surface(
                                color = if (delta > 10) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                                shape = CornerRisoChip,
                                border = BorderStroke(1.2.dp, strokeColor)
                            ) {
                                Text(
                                    if (delta >= 0) "↑ $delta% vs last" else "↓ ${-delta}% vs last",
                                    color = if (delta > 10) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum"),
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = CornerRisoChip,
                            border = BorderStroke(1.5.dp, strokeColor),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clickable {
                                    performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                                    onDrillDownCategory(active.category)
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    "VIEW ALL",
                                    color = inkColor,
                                    style = risoLabelStyle(inkColor)
                                )
                                Icon(
                                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = inkColor,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            // Quick selector legend rows for top categories
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                insights.take(6).forEachIndexed { idx, item ->
                    val sel = idx == safeIdx
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 42.dp)
                            .clip(CornerRisoChip)
                            .background(if (sel) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                            .border(
                                width = if (sel) 1.5.dp else 0.dp,
                                color = if (sel) strokeColor else Color.Transparent,
                                shape = CornerRisoChip
                            )
                            .clickable {
                                selectedIdx = idx
                                performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CornerFull)
                                .background(categoryColor(item.category))
                                .border(1.dp, strokeColor, CornerFull)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            item.category,
                            color = inkColor,
                            fontSize = 12.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            formatRs(item.amountMinor),
                            color = inkColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            "${((item.amountMinor * 100f) / total.coerceAtLeast(1L)).roundToInt()}%",
                            color = softInk,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                        )
                    }
                }
            }
        }
    }
}

/**
 * GitHub-style monthly spend calendar heatmap using 4 quantized spot-ink
 * intensity levels + tactile dot-count indicators so intensity is never color-only.
 */
@Composable
fun SpendHeatmapCalendar(
    cells: List<DaySpendCell>,
    leadingBlankDays: Int,
    selectedDay: Int?,
    onSelectDay: (DaySpendCell?) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    val strokeColor = risoStrokeColor()
    val shadowColor = risoShadowColor()
    val softInk = risoSoftInkColor()
    val weekHeaders = listOf("M", "T", "W", "T", "F", "S", "S")
    val slots = remember(cells, leadingBlankDays) {
        List<DaySpendCell?>(leadingBlankDays) { null } + cells
    }
    val rows = remember(slots) { slots.chunked(7) }

    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(2.dp, strokeColor),
        modifier = modifier
            .fillMaxWidth()
            .risoHardShadow(offset = 4.dp, shadowColor = shadowColor, radius = 6.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "SPEND HEATMAP · TAP DAY",
                    color = softInk,
                    style = risoLabelStyle(softInk),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("LOW", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = softInk)
                    (0..4).forEach { lvl ->
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CornerSmall)
                                .background(heatmapColor(lvl))
                                .border(0.9.dp, strokeColor.copy(alpha = 0.65f), CornerSmall)
                        )
                    }
                    Text("HIGH", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = softInk)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                weekHeaders.forEach { d ->
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text(
                            d,
                            color = softInk,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            rows.forEach { week ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (i in 0 until 7) {
                        val cell = week.getOrNull(i)
                        if (cell == null) {
                            Spacer(modifier = Modifier.weight(1f))
                        } else {
                            val isSelected = selectedDay == cell.day
                            val fg = heatmapContentColor(cell.level)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(CornerSmall)
                                    .background(heatmapColor(cell.level))
                                    .border(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.onSurface
                                        else strokeColor.copy(alpha = if (cell.count > 0) 0.7f else 0.35f),
                                        shape = CornerSmall
                                    )
                                    .clickable {
                                        onSelectDay(if (isSelected) null else cell)
                                        performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        "${cell.day}",
                                        color = fg,
                                        fontSize = 11.sp,
                                        lineHeight = 12.sp,
                                        fontWeight = if (cell.count > 0) FontWeight.Bold else FontWeight.Normal,
                                        style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                                    )
                                    if (cell.level > 0) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        // Tactile dot-count indicator so intensity is never color-only
                                        Row(horizontalArrangement = Arrangement.spacedBy(1.5.dp)) {
                                            val dotCount = cell.level.coerceIn(1, 3)
                                            repeat(dotCount) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(if (cell.level >= 4) 3.5.dp else 2.5.dp)
                                                        .clip(CornerFull)
                                                        .background(fg.copy(alpha = if (cell.level >= 4) 0.95f else 0.8f))
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun heatmapColor(level: Int): Color {
    val isDark = MaterialTheme.colorScheme.background == RisoDarkPaper
    return when (level) {
        0 -> MaterialTheme.colorScheme.surfaceContainerLowest
        1 -> MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.25f else 0.22f)
        2 -> MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.58f else 0.48f)
        3 -> MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.88f else 0.82f)
        else -> MaterialTheme.colorScheme.error
    }
}

@Composable
private fun heatmapContentColor(level: Int): Color {
    val isDark = MaterialTheme.colorScheme.background == RisoDarkPaper
    return when {
        level >= 4 -> Color.White
        isDark && level >= 2 -> RisoInk
        !isDark && level >= 1 -> RisoInk
        else -> MaterialTheme.colorScheme.onSurface
    }
}

/** Interactive Top Merchants horizontal Pareto leaderboard. */
@Composable
fun MerchantParetoChart(
    merchants: List<MerchantStat>,
    onMerchantTap: (MerchantStat) -> Unit,
    modifier: Modifier = Modifier
) {
    if (merchants.isEmpty()) return
    val maxVal = (merchants.maxOfOrNull { it.totalMinor } ?: 1L).coerceAtLeast(1L)
    val totalVal = remember(merchants) { merchants.sumOf { it.totalMinor }.coerceAtLeast(1L) }
    val strokeColor = risoStrokeColor()
    val shadowColor = risoShadowColor()
    val softInk = risoSoftInkColor()
    val haptics = LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current

    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(2.dp, strokeColor),
        modifier = modifier
            .fillMaxWidth()
            .risoHardShadow(offset = 4.dp, shadowColor = shadowColor, radius = 6.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "TOP MERCHANTS",
                    color = softInk,
                    style = risoLabelStyle(softInk)
                )
                Text(
                    "TAP TO FILTER",
                    color = softInk,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFamily = AppFontFamily)
                )
            }
            merchants.forEachIndexed { idx, stat ->
                val sharePct = ((stat.totalMinor.toDouble() / totalVal.toDouble()) * 100.0).roundToInt()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(CornerRisoChip)
                        .clickable {
                            performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                            onMerchantTap(stat)
                        }
                        .padding(vertical = 4.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CornerRisoChip)
                            .background(
                                if (idx == 0) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                            .border(
                                1.2.dp,
                                if (idx == 0) RisoInk else strokeColor,
                                CornerRisoChip
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "${idx + 1}",
                            color = if (idx == 0) RisoInk else MaterialTheme.colorScheme.onSurface,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                stat.merchant,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                                style = TextStyle(fontFamily = AppFontFamily)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "${formatRs(stat.totalMinor)} · ×${stat.count}",
                                color = softInk,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                            )
                        }
                        Spacer(modifier = Modifier.height(5.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(9.dp)
                                    .clip(CornerRisoChip)
                                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                    .border(1.dp, strokeColor.copy(alpha = 0.35f), CornerRisoChip)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth((stat.totalMinor.toFloat() / maxVal.toFloat()).coerceIn(0.04f, 1f))
                                        .fillMaxHeight()
                                        .clip(CornerRisoChip)
                                        .background(categoryColor(stat.category))
                                        .border(1.dp, strokeColor.copy(alpha = 0.7f), CornerRisoChip)
                                )
                            }
                            Text(
                                "$sharePct%",
                                color = softInk,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum"),
                                modifier = Modifier.width(28.dp)
                            )
                        }
                    }
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = softInk,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/** Toggleable dual-series category trend line chart across months. */
@Composable
fun CategoryCompareChart(
    seriesA: List<Pair<String, Long>>,
    labelA: String,
    colorA: Color,
    seriesB: List<Pair<String, Long>>,
    labelB: String,
    colorB: Color,
    modifier: Modifier = Modifier
) {
    if (seriesA.isEmpty() && seriesB.isEmpty()) return
    val maxValMinor = maxOf(
        seriesA.maxOfOrNull { it.second } ?: 0L,
        seriesB.maxOfOrNull { it.second } ?: 0L,
        1L
    )
    val maxVal = maxValMinor.toFloat()
    val count = maxOf(seriesA.size, seriesB.size).coerceAtLeast(2)

    val strokeColor = risoStrokeColor()
    val shadowColor = risoShadowColor()
    val softInk = risoSoftInkColor()
    val baseLine = strokeColor.copy(alpha = 0.65f)
    val gridLine = strokeColor.copy(alpha = 0.18f)
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainer
    val inkColor = MaterialTheme.colorScheme.onSurface
    val latestA = seriesA.lastOrNull()?.second ?: 0L
    val latestB = seriesB.lastOrNull()?.second ?: 0L

    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = surfaceColor),
        border = BorderStroke(2.dp, strokeColor),
        modifier = modifier
            .fillMaxWidth()
            .risoHardShadow(offset = 4.dp, shadowColor = shadowColor, radius = 6.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "6-MONTH COMPARE",
                    color = softInk,
                    style = risoLabelStyle(softInk)
                )
                Text(
                    "PEAK ${formatCompactRs(maxValMinor)}",
                    color = softInk,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 16.dp, height = 4.dp)
                            .clip(CornerFull)
                            .background(colorA)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        "A · $labelA",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = inkColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        formatCompactRs(latestA),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = softInk,
                        style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                    )
                }
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Box(modifier = Modifier.size(width = 7.dp, height = 4.dp).clip(CornerFull).background(colorB))
                        Box(modifier = Modifier.size(width = 7.dp, height = 4.dp).clip(CornerFull).background(colorB))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        "B · $labelB",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = inkColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        formatCompactRs(latestB),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = softInk,
                        style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(114.dp)
            ) {
                val insetH = 10.dp.toPx()
                val insetV = 10.dp.toPx()
                val w = (size.width - insetH * 2).coerceAtLeast(1f)
                val h = (size.height - insetV * 2).coerceAtLeast(1f)
                val denom = (count - 1).coerceAtLeast(1).toFloat()
                fun x(i: Int) = insetH + w * i.toFloat() / denom
                fun y(v: Long) = insetV + h * (1f - (v.toFloat() / maxVal).coerceIn(0f, 1f))

                // Gridlines at 100% and 50%
                drawLine(gridLine, Offset(insetH, insetV), Offset(insetH + w, insetV), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())))
                drawLine(gridLine, Offset(insetH, insetV + h / 2f), Offset(insetH + w, insetV + h / 2f), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())))
                drawLine(baseLine, Offset(insetH, insetV + h), Offset(insetH + w, insetV + h), 1.5.dp.toPx())

                fun drawSeries(series: List<Pair<String, Long>>, col: Color, dashed: Boolean) {
                    if (series.isEmpty()) return
                    val path = Path().apply {
                        series.forEachIndexed { i, p ->
                            if (i == 0) moveTo(x(i), y(p.second)) else lineTo(x(i), y(p.second))
                        }
                    }
                    drawPath(
                        path = path,
                        color = col,
                        style = Stroke(
                            width = 2.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null
                        )
                    )
                    series.forEachIndexed { i, p ->
                        val pt = Offset(x(i), y(p.second))
                        if (dashed) {
                            drawCircle(color = col, radius = 3.5.dp.toPx(), center = pt)
                            drawCircle(color = inkColor, radius = 3.5.dp.toPx(), center = pt, style = Stroke(width = 1.dp.toPx()))
                        } else {
                            drawCircle(color = surfaceColor, radius = 4.dp.toPx(), center = pt)
                            drawCircle(color = col, radius = 4.dp.toPx(), center = pt, style = Stroke(width = 2.dp.toPx()))
                        }
                    }
                }
                drawSeries(seriesB, colorB, dashed = true)
                drawSeries(seriesA, colorA, dashed = false)
            }
            Spacer(modifier = Modifier.height(4.dp))
            val axisLabels = if (seriesA.isNotEmpty()) seriesA else seriesB
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                axisLabels.forEach { (lbl, _) ->
                    Text(
                        lbl.take(3),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = softInk,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                }
            }
        }
    }
}
