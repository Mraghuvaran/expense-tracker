package com.minimalist.expenses.ui

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minimalist.expenses.data.Categories
import com.minimalist.expenses.data.formatRs
import com.minimalist.expenses.data.parseRupees
import java.math.BigDecimal
import java.util.Calendar
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val MAX_FLEX_CAPS = 2

/**
 * High-contrast accent ink for acid-yellow highlights: acid yellow glows on
 * darkroom charcoal, while deep ochre keeps >= 5.5:1 contrast on newsprint.
 */
@Composable
private fun risoAccentInk(): Color =
    if (MaterialTheme.colorScheme.background == RisoDarkPaper) MaterialTheme.colorScheme.primary
    else Color(0xFF6B4E00)

@Composable
fun BudgetScreen(
    viewModel: ExpenseViewModel,
    onOpenCategoryHistory: ((String) -> Unit)? = null,
    onOpenInsights: (() -> Unit)? = null
) {
    val target by viewModel.monthlyTargetMinor.collectAsState()
    val budgets by viewModel.budgets.collectAsState()
    val byCat by viewModel.byCategory.collectAsState()
    val ov by viewModel.monthOverview.collectAsState()
    val recurringBills by viewModel.recurringBills.collectAsState()
    val totalRecurring by viewModel.totalRecurringCommitmentMinor.collectAsState()
    var targetDialog by remember { mutableStateOf(false) }
    var capCat by remember { mutableStateOf<String?>(null) }
    var picker by remember { mutableStateOf(false) }
    var addSubDialog by remember { mutableStateOf(false) }

    val reducedMotion = LocalReducedMotion.current
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()

    val strokeColor = risoStrokeColor()
    val shadowColor = risoShadowColor()
    val softInk = risoSoftInkColor()
    val accentInk = risoAccentInk()
    val spentMap = remember(byCat) { byCat.associate { it.category to it.total } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        // Top section header + clean >= 48dp INSIGHTS -> CTA
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RisoRegistrationMark(color = softInk, sizeDp = 14.dp)
                Text(
                    "BUDGETS & TARGETS",
                    color = softInk,
                    style = risoLabelStyle(softInk)
                )
            }
            if (onOpenInsights != null) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(CornerRisoChip)
                        .clickable {
                            performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                            onOpenInsights()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = CornerRisoChip,
                        border = BorderStroke(1.5.dp, strokeColor),
                        modifier = Modifier.risoHardShadow(
                            offset = 2.dp,
                            shadowColor = shadowColor,
                            radius = 4.dp
                        )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.TrendingUp,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                "INSIGHTS",
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                style = risoLabelStyle(MaterialTheme.colorScheme.onTertiaryContainer)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Open Insights",
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Total Monthly Target Hero Card
        Card(
            shape = CornerRisoCard,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            border = BorderStroke(2.dp, strokeColor),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .risoHardShadow(
                    offset = 4.dp,
                    shadowColor = if (target > 0 && ov.spentMinor > target) MaterialTheme.colorScheme.error.copy(alpha = 0.7f) else shadowColor,
                    radius = 6.dp
                )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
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
                                "MONTHLY TARGET",
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                style = risoLabelStyle(MaterialTheme.colorScheme.onPrimaryContainer),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        RisoRegistrationMark(color = softInk, sizeDp = 13.dp)
                    }

                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(CornerRisoChip)
                            .clickable {
                                performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                                targetDialog = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = CornerRisoChip,
                            border = BorderStroke(1.5.dp, strokeColor)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Edit,
                                    contentDescription = "Edit target",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    if (target > 0) "EDIT" else "SET",
                                    style = risoLabelStyle(MaterialTheme.colorScheme.onSurface)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                if (target > 0) {
                    val ratio = (ov.spentMinor.toFloat() / target.toFloat()).coerceIn(0f, 1f)
                    val pctUsed = ((ov.spentMinor.toDouble() / target.toDouble()) * 100.0).roundToInt()
                    val isOverTarget = ov.spentMinor > target
                    val statusTint = when {
                        isOverTarget -> MaterialTheme.colorScheme.error
                        ov.overPace -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.secondary
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BoxWithConstraints(modifier = Modifier.weight(1f)) {
                            val numeralSp = fittedNumeralSp(
                                availableWidthDp = maxWidth.value,
                                glyphCount = formatRs(target).length,
                                minSp = 30f,
                                maxSp = 48f
                            )
                            Text(
                                formatRs(target),
                                color = MaterialTheme.colorScheme.onSurface,
                                style = heroNumeralScaled(numeralSp),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            color = if (isOverTarget || ov.overPace)
                                MaterialTheme.colorScheme.errorContainer
                            else
                                MaterialTheme.colorScheme.secondaryContainer,
                            shape = CornerRisoChip,
                            border = BorderStroke(1.2.dp, strokeColor),
                            modifier = Modifier.padding(bottom = 6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Icon(
                                    if (isOverTarget || ov.overPace) Icons.Rounded.Warning else Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = if (isOverTarget || ov.overPace)
                                        MaterialTheme.colorScheme.onErrorContainer
                                    else
                                        MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    "$pctUsed%",
                                    color = if (isOverTarget || ov.overPace)
                                        MaterialTheme.colorScheme.onErrorContainer
                                    else
                                        MaterialTheme.colorScheme.onSecondaryContainer,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    RisoHalftoneMeter(
                        progress = ratio,
                        fillColor = if (ov.overPace || isOverTarget) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.risoBorder(width = 2.dp, color = strokeColor, radius = 4.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    // Crisp dual-column spent / left plate
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CornerRisoChip)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .border(1.2.dp, strokeColor.copy(alpha = 0.55f), CornerRisoChip)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                "SPENT",
                                color = softInk,
                                style = risoLabelStyle(softInk)
                            )
                            Text(
                                formatRs(ov.spentMinor),
                                color = MaterialTheme.colorScheme.onSurface,
                                style = moneyStyle(),
                                maxLines = 1
                            )
                        }
                        val remaining = (target - ov.spentMinor).coerceAtLeast(0L)
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                if (isOverTarget) "OVER BY" else "LEFT",
                                color = statusTint,
                                style = risoLabelStyle(statusTint)
                            )
                            Text(
                                if (isOverTarget) formatRs(ov.spentMinor - target) else formatRs(remaining),
                                color = if (isOverTarget) MaterialTheme.colorScheme.error else accentInk,
                                style = moneyStyle(),
                                maxLines = 1
                            )
                        }
                    }

                    val daysLeft = (ov.daysInMonth - ov.dayOfMonth).coerceAtLeast(0)
                    if (!isOverTarget && daysLeft > 0) {
                        val safePerDay = (target - ov.spentMinor) / daysLeft
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Safe pace: ${formatRs(safePerDay)}/day · $daysLeft day${if (daysLeft == 1) "" else "s"} left",
                            color = softInk,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                        )
                    }
                } else {
                    Text(
                        "No Target Set",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = displayTitle(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    RisoHalftoneMeter(
                        progress = 0f,
                        fillColor = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.risoBorder(width = 2.dp, color = strokeColor, radius = 4.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        "One monthly number powers your pace curve and safe daily spend.",
                        color = softInk,
                        fontSize = 13.sp,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = {
                            performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                            targetDialog = true
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = RisoInk
                        ),
                        border = BorderStroke(2.dp, RisoInk),
                        shape = CornerRisoCard,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .risoHardShadow(offset = 3.dp, shadowColor = shadowColor, radius = 6.dp)
                    ) {
                        Text("SET MONTHLY TARGET", style = risoLabelStyle(RisoInk))
                    }
                }
            }
        }

        // Body content below the target band
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Spacer(modifier = Modifier.height(24.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "CATEGORY FLEX CAPS",
                    color = softInk,
                    style = risoLabelStyle(softInk)
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = CornerRisoChip,
                    border = BorderStroke(1.5.dp, strokeColor)
                ) {
                    Text(
                        "${budgets.size} / $MAX_FLEX_CAPS SET",
                        color = accentInk,
                        style = risoLabelStyle(accentInk),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "Cap up to 2 key categories to keep flexible expenses under tight control.",
                color = softInk,
                fontSize = 13.sp,
                style = TextStyle(fontFamily = AppFontFamily)
            )
            Spacer(modifier = Modifier.height(14.dp))

            budgets.forEach { b ->
                val spent = spentMap[b.category] ?: 0L
                CapCard(
                    category = b.category,
                    spent = spent,
                    cap = b.monthlyCapMinor,
                    dayOfMonth = ov.dayOfMonth,
                    daysInMonth = ov.daysInMonth,
                    onEdit = {
                        performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                        capCat = b.category
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            if (budgets.size < MAX_FLEX_CAPS) {
                Button(
                    onClick = {
                        performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                        picker = true
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    border = BorderStroke(2.dp, strokeColor),
                    shape = CornerRisoCard,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .risoHardShadow(offset = 3.dp, shadowColor = shadowColor, radius = 6.dp)
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = "Add Cap",
                        tint = accentInk,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "ADD CATEGORY CAP",
                        style = risoLabelStyle(MaterialTheme.colorScheme.onSurface)
                    )
                }
            }

            // Category Spend Breakdown
            val totalCatSpent = remember(byCat) { byCat.sumOf { it.total } }
            val maxCatSpent = remember(byCat) {
                (byCat.maxOfOrNull { it.total } ?: 0L).coerceAtLeast(1L)
            }
            if (byCat.isNotEmpty() && totalCatSpent > 0) {
                Spacer(modifier = Modifier.height(26.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "SPEND BREAKDOWN",
                        color = softInk,
                        style = risoLabelStyle(softInk)
                    )
                    Text(
                        "${byCat.size} CATEGORIES · ${formatRs(totalCatSpent)}",
                        color = softInk,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))

                Card(
                    shape = CornerRisoCard,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(2.dp, strokeColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .risoHardShadow(offset = 4.dp, shadowColor = shadowColor, radius = 6.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        // Crisp Risograph stacked proportion bar with ink plate dividers
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(14.dp)
                                .clip(CornerRisoChip)
                                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                .border(1.5.dp, strokeColor, CornerRisoChip)
                        ) {
                            byCat.forEachIndexed { idx, item ->
                                val weight = (item.total.toFloat() / totalCatSpent.toFloat()).coerceAtLeast(0.02f)
                                Box(
                                    modifier = Modifier
                                        .weight(weight)
                                        .fillMaxHeight()
                                        .background(categoryColor(item.category))
                                )
                                if (idx < byCat.lastIndex) {
                                    Box(
                                        modifier = Modifier
                                            .width(1.5.dp)
                                            .fillMaxHeight()
                                            .background(strokeColor)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        byCat.forEachIndexed { index, item ->
                            val pct = ((item.total.toDouble() / totalCatSpent.toDouble()) * 100).roundToInt()
                            val cap = budgets.firstOrNull { it.category == item.category }?.monthlyCapMinor
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clip(CornerRisoChip)
                                    .clickable(enabled = onOpenCategoryHistory != null) {
                                        performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                                        onOpenCategoryHistory?.invoke(item.category)
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MerchantTile(category = item.category, sizeDp = 38)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            item.category,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = TextStyle(fontFamily = AppFontFamily),
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (cap != null && cap > 0) {
                                            val over = item.total > cap
                                            Surface(
                                                color = if (over) MaterialTheme.colorScheme.errorContainer
                                                else MaterialTheme.colorScheme.surfaceContainerHighest,
                                                shape = CornerRisoChip,
                                                border = BorderStroke(1.dp, if (over) MaterialTheme.colorScheme.error else strokeColor.copy(alpha = 0.5f))
                                            ) {
                                                Text(
                                                    if (over) "OVER CAP" else "CAP ${formatRs(cap)}",
                                                    color = if (over) MaterialTheme.colorScheme.onErrorContainer else softInk,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum"),
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    // Per-row magnitude bar with print border
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(CornerRisoChip)
                                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                            .border(1.dp, strokeColor.copy(alpha = 0.35f), CornerRisoChip)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(
                                                    (item.total.toFloat() / maxCatSpent.toFloat())
                                                        .coerceIn(0.03f, 1f)
                                                )
                                                .fillMaxHeight()
                                                .clip(CornerRisoChip)
                                                .background(categoryColor(item.category))
                                                .border(1.dp, strokeColor.copy(alpha = 0.6f), CornerRisoChip)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        formatRs(item.total),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = moneyStyle(),
                                        maxLines = 1
                                    )
                                    Text(
                                        "$pct%",
                                        color = softInk,
                                        fontSize = 11.sp,
                                        lineHeight = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        style = TextStyle(
                                            fontFamily = AppFontFamily,
                                            letterSpacing = 0.4.sp,
                                            fontFeatureSettings = "tnum"
                                        )
                                    )
                                }
                                if (onOpenCategoryHistory != null) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = "View activity",
                                        tint = softInk,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            if (index < byCat.lastIndex) {
                                HorizontalDivider(
                                    color = strokeColor.copy(alpha = 0.22f),
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Fixed Commitments & Recurring Bills
            Spacer(modifier = Modifier.height(26.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "RECURRING BILLS & SUBS",
                    color = softInk,
                    style = risoLabelStyle(softInk)
                )
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(CornerRisoChip)
                        .clickable {
                            performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                            addSubDialog = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = CornerRisoChip,
                        border = BorderStroke(1.5.dp, strokeColor)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Add,
                                contentDescription = "Add bill",
                                tint = accentInk,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                "ADD BILL",
                                color = accentInk,
                                style = risoLabelStyle(accentInk)
                            )
                        }
                    }
                }
            }

            if (totalRecurring > 0) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    "Total commitments: ${formatRs(totalRecurring)} / mo · ${recurringBills.size} active",
                    color = softInk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                )
            }
            Spacer(modifier = Modifier.height(10.dp))

            if (recurringBills.isEmpty()) {
                Card(
                    shape = CornerRisoCard,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(2.dp, strokeColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .risoHardShadow(offset = 3.dp, shadowColor = shadowColor, radius = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CornerRisoChip)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .border(1.5.dp, strokeColor, CornerRisoChip),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Repeat,
                                contentDescription = null,
                                tint = softInk,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "NO RECURRING BILLS YET",
                                color = MaterialTheme.colorScheme.onSurface,
                                style = risoLabelStyle(MaterialTheme.colorScheme.onSurface)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                "Add monthly subscriptions or rent to project fixed commitments.",
                                color = softInk,
                                fontSize = 12.sp,
                                style = TextStyle(fontFamily = AppFontFamily)
                            )
                        }
                    }
                }
            } else {
                Card(
                    shape = CornerRisoCard,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(2.dp, strokeColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .risoHardShadow(offset = 4.dp, shadowColor = shadowColor, radius = 6.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        DueRhythmRail(bills = recurringBills, reducedMotion = reducedMotion)
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = strokeColor.copy(alpha = 0.25f))
                        recurringBills.forEachIndexed { index, bill ->
                            val daysUntil = ((bill.nextDueDateMillis - System.currentTimeMillis()) / (24L * 3600 * 1000)).toInt()
                            val dueText = when {
                                daysUntil < 0 -> "Overdue"
                                daysUntil == 0 -> "Due today"
                                daysUntil == 1 -> "Due tomorrow"
                                else -> "Due in $daysUntil days"
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MerchantTile(category = bill.category, sizeDp = 40)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            bill.name,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            style = TextStyle(fontFamily = AppFontFamily),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (!bill.isAutoDetected) {
                                            Surface(
                                                shape = CornerRisoChip,
                                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                                border = BorderStroke(1.dp, strokeColor.copy(alpha = 0.6f))
                                            ) {
                                                Text(
                                                    "CUSTOM",
                                                    color = softInk,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                                    style = TextStyle(fontFamily = AppFontFamily, letterSpacing = 0.5.sp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        "$dueText · ${bill.category}",
                                        color = if (daysUntil in 0..3) MaterialTheme.colorScheme.error else softInk,
                                        fontSize = 12.sp,
                                        fontWeight = if (daysUntil in 0..3) FontWeight.SemiBold else FontWeight.Normal,
                                        style = TextStyle(fontFamily = AppFontFamily)
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        formatRs(bill.amountMinor) + "/mo",
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = moneyStyle(),
                                        maxLines = 1
                                    )
                                    if (!bill.isAutoDetected) {
                                        Box(
                                            modifier = Modifier
                                                .heightIn(min = 36.dp)
                                                .clip(CornerRisoChip)
                                                .clickable {
                                                    performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                                                    viewModel.deleteCustomSubscription(bill.id)
                                                }
                                                .padding(horizontal = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                "REMOVE",
                                                color = MaterialTheme.colorScheme.error,
                                                style = risoLabelStyle(MaterialTheme.colorScheme.error)
                                            )
                                        }
                                    }
                                }
                            }
                            if (index < recurringBills.lastIndex) {
                                HorizontalDivider(color = strokeColor.copy(alpha = 0.22f))
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(28.dp))
        }
    }

    if (targetDialog) {
        TargetDialog(
            initial = target,
            onDismiss = { targetDialog = false },
            onSave = {
                performHaptic(haptics, HapticKind.CONFIRM, feedback.hapticsEnabled)
                scope.launch { performSound(context, SoundCue.CONFIRM, feedback.soundEnabled) }
                viewModel.setMonthlyTarget(it)
                targetDialog = false
            }
        )
    }

    capCat?.let { cat ->
        CapDialog(
            category = cat,
            initial = budgets.firstOrNull { it.category == cat }?.monthlyCapMinor ?: 0L,
            onDismiss = { capCat = null },
            onSave = { amt ->
                performHaptic(haptics, HapticKind.CONFIRM, feedback.hapticsEnabled)
                scope.launch { performSound(context, SoundCue.CONFIRM, feedback.soundEnabled) }
                viewModel.setBudget(cat, amt)
                capCat = null
            }
        )
    }

    if (addSubDialog) {
        AddSubscriptionDialog(
            onDismiss = { addSubDialog = false },
            onSave = { name, amt, cat ->
                performHaptic(haptics, HapticKind.CONFIRM, feedback.hapticsEnabled)
                scope.launch { performSound(context, SoundCue.CONFIRM, feedback.soundEnabled) }
                viewModel.addCustomSubscription(name, amt, cat)
                addSubDialog = false
            }
        )
    }

    if (picker) {
        val used = budgets.map { it.category }.toSet()
        val options = Categories.EXPENSE.filter { it != Categories.TRANSFER && it !in used }
        AlertDialog(
            onDismissRequest = { picker = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = CornerRisoCard,
            modifier = Modifier
                .border(2.dp, strokeColor, CornerRisoCard)
                .risoHardShadow(offset = 4.dp, shadowColor = shadowColor, radius = 6.dp),
            title = {
                Text(
                    "CAP WHICH CATEGORY?",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = risoTitleStyle(color = MaterialTheme.colorScheme.onSurface)
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (options.isEmpty()) {
                        Text(
                            "Every expense category already has a cap.",
                            color = softInk,
                            fontSize = 14.sp,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                    }
                    options.forEach { cat ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = CornerRisoChip,
                            border = BorderStroke(1.5.dp, strokeColor),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                                    picker = false
                                    capCat = cat
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MerchantTile(category = cat, sizeDp = 34)
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    cat.uppercase(Locale.getDefault()),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    style = risoLabelStyle(MaterialTheme.colorScheme.onSurface),
                                    modifier = Modifier.weight(1f)
                                )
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
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { picker = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("CANCEL", style = risoLabelStyle(softInk))
                }
            }
        )
    }
}

@Composable
private fun DueRhythmRail(bills: List<RecurringBill>, reducedMotion: Boolean) {
    val strokeColor = risoStrokeColor()
    val softInk = risoSoftInkColor()
    val now = System.currentTimeMillis()
    val slots = remember(bills, now) {
        val arr = arrayOfNulls<Pair<Int, Long>>(30)
        val cal = Calendar.getInstance()
        bills.forEach { b ->
            cal.timeInMillis = b.nextDueDateMillis
            val slot = (cal.get(Calendar.DAY_OF_MONTH) - 1).coerceIn(0, 29)
            val daysUntil = ((b.nextDueDateMillis - now) / 86_400_000L).toInt()
            val cur = arr[slot]
            arr[slot] = when {
                cur == null -> daysUntil to b.amountMinor
                daysUntil < cur.first ->
                    daysUntil to maxOf(cur.second, b.amountMinor)
                else -> cur.first to maxOf(cur.second, b.amountMinor)
            }
        }
        arr.toList()
    }
    val sortedAmounts = remember(bills) { bills.map { it.amountMinor }.sorted() }
    fun dotSize(amount: Long): androidx.compose.ui.unit.Dp {
        if (sortedAmounts.isEmpty()) return 8.dp
        val lo = sortedAmounts[(sortedAmounts.size / 3).coerceAtMost(sortedAmounts.lastIndex)]
        val hi = sortedAmounts[(2 * sortedAmounts.size / 3).coerceAtMost(sortedAmounts.lastIndex)]
        return when {
            amount <= lo -> 7.dp
            amount <= hi -> 9.dp
            else -> 12.dp
        }
    }
    val urgentCount = slots.count { it != null && it.first in 0..3 }
    var mounted by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { mounted = true }
    val pulse by animateFloatAsState(
        targetValue = if (mounted) 1f else 0.7f,
        animationSpec = if (reducedMotion) M3SnapFloat else M3SpatialSpringFloat,
        label = "railPulse"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer(scaleX = pulse, scaleY = pulse)
            .semantics {
                contentDescription = "Bills due rhythm: " +
                    "${bills.size} bills this month" +
                    if (urgentCount > 0) ", $urgentCount due within 3 days" else ""
                role = Role.Image
            }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "DUE RHYTHM",
                color = softInk,
                style = risoLabelStyle(softInk)
            )
            if (urgentCount > 0) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = CornerRisoChip,
                    border = BorderStroke(1.dp, strokeColor)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            "$urgentCount DUE SOON",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(strokeColor.copy(alpha = 0.25f))
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                slots.forEach { dot ->
                    if (dot == null) {
                        Box(
                            modifier = Modifier
                                .size(3.5.dp)
                                .clip(CornerFull)
                                .background(strokeColor.copy(alpha = 0.35f))
                        )
                    } else {
                        val (daysUntil, amount) = dot
                        val tint = when {
                            daysUntil < 0 -> softInk
                            daysUntil <= 3 -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.tertiary
                        }
                        Box(
                            modifier = Modifier
                                .size(dotSize(amount))
                                .clip(CornerFull)
                                .background(tint)
                                .border(1.dp, strokeColor, CornerFull)
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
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
                "15",
                color = softInk,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
            )
            Text(
                "30",
                color = softInk,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
            )
        }
    }
}

@Composable
private fun CapCard(
    category: String,
    spent: Long,
    cap: Long,
    dayOfMonth: Int = 1,
    daysInMonth: Int = 30,
    onEdit: () -> Unit
) {
    val strokeColor = risoStrokeColor()
    val shadowColor = risoShadowColor()
    val softInk = risoSoftInkColor()
    val accentInk = risoAccentInk()

    val ratio = if (cap > 0) (spent.toFloat() / cap.toFloat()).coerceIn(0f, 1f) else 0f
    val pct = if (cap > 0) ((spent.toDouble() / cap.toDouble()) * 100.0).roundToInt() else 0
    val isOver = spent > cap
    val isNear = !isOver && ratio > 0.8f
    val progressColor = when {
        isOver -> MaterialTheme.colorScheme.error
        isNear -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }

    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(2.dp, strokeColor),
        modifier = Modifier
            .fillMaxWidth()
            .risoHardShadow(
                offset = 4.dp,
                shadowColor = if (isOver) MaterialTheme.colorScheme.error.copy(alpha = 0.72f) else shadowColor,
                radius = 6.dp
            )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    MerchantTile(category = category, sizeDp = 42)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            category,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFamily = AppFontFamily),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                "CAP ${formatRs(cap)}",
                                color = softInk,
                                style = risoLabelStyle(softInk)
                            )
                            Surface(
                                color = when {
                                    isOver -> MaterialTheme.colorScheme.errorContainer
                                    isNear -> MaterialTheme.colorScheme.tertiaryContainer
                                    else -> MaterialTheme.colorScheme.secondaryContainer
                                },
                                shape = CornerRisoChip,
                                border = BorderStroke(1.dp, strokeColor)
                            ) {
                                Text(
                                    when {
                                        isOver -> "OVER · $pct%"
                                        isNear -> "NEAR · $pct%"
                                        else -> "OK · $pct%"
                                    },
                                    color = when {
                                        isOver -> MaterialTheme.colorScheme.onErrorContainer
                                        isNear -> MaterialTheme.colorScheme.onTertiaryContainer
                                        else -> MaterialTheme.colorScheme.onSecondaryContainer
                                    },
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum"),
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(CornerRisoChip)
                        .clickable { onEdit() },
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = CornerRisoChip,
                        border = BorderStroke(1.2.dp, strokeColor)
                    ) {
                        Text(
                            "EDIT",
                            style = risoLabelStyle(MaterialTheme.colorScheme.onSurface),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            RisoHalftoneMeter(
                progress = ratio,
                fillColor = progressColor,
                trackColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.risoBorder(width = 2.dp, color = strokeColor, radius = 4.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${formatRs(spent)} spent",
                    color = if (isOver) MaterialTheme.colorScheme.error else softInk,
                    fontSize = 13.sp,
                    fontWeight = if (isOver) FontWeight.SemiBold else FontWeight.Medium,
                    style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                )
                if (isOver) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            "${formatRs(spent - cap)} over",
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                        )
                    }
                } else {
                    Text(
                        "${formatRs(cap - spent)} remaining",
                        color = accentInk,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                    )
                }
            }

            if (!isOver && spent > 0L && dayOfMonth in 2 until daysInMonth && cap > 0L) {
                val dailyRate = spent.toDouble() / dayOfMonth.toDouble()
                val projectedTotal = (dailyRate * daysInMonth).toLong()
                val daysToCap = ((cap - spent).toDouble() / dailyRate)
                val breachDay = dayOfMonth + ceil(daysToCap).toInt()
                val willBreach = breachDay in (dayOfMonth + 1)..daysInMonth
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CornerRisoChip)
                        .background(
                            if (willBreach) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                            else MaterialTheme.colorScheme.surfaceContainer
                        )
                        .border(
                            1.dp,
                            if (willBreach) MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                            else strokeColor.copy(alpha = 0.45f),
                            CornerRisoChip
                        )
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (willBreach) Icons.Rounded.Warning else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = if (willBreach) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (willBreach)
                            "At current pace, hits cap ~day $breachDay (est. ${formatRs(projectedTotal)})"
                        else
                            "On track to finish around ${formatRs(projectedTotal)}",
                        color = if (willBreach) MaterialTheme.colorScheme.onErrorContainer else softInk,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                    )
                }
            }
        }
    }
}

@Composable
internal fun CapDialog(category: String, initial: Long, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    val strokeColor = risoStrokeColor()
    val shadowColor = risoShadowColor()
    val softInk = risoSoftInkColor()
    var text by remember {
        mutableStateOf(
            if (initial > 0) BigDecimal.valueOf(initial, 2).toPlainString() else ""
        )
    }
    val inputError = text.isBlank() || parseRupees(text) == null
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = CornerRisoCard,
        modifier = Modifier
            .border(2.dp, strokeColor, CornerRisoCard)
            .risoHardShadow(offset = 4.dp, shadowColor = shadowColor, radius = 6.dp),
        title = {
            Text(
                "CAP · ${category.uppercase(Locale.getDefault())}",
                color = MaterialTheme.colorScheme.onSurface,
                style = risoTitleStyle(color = MaterialTheme.colorScheme.onSurface)
            )
        },
        text = {
            Column {
                Text(
                    "Set monthly spending limit for this category. Enter 0 to remove.",
                    color = softInk,
                    fontSize = 13.sp,
                    style = TextStyle(fontFamily = AppFontFamily)
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { raw ->
                        var s = raw.filter { c -> c.isDigit() || c == '.' }
                        if (s.count { c -> c == '.' } > 1) {
                            val firstDot = s.indexOf('.')
                            s = s.take(firstDot + 1) +
                                s.drop(firstDot + 1).filter { c -> c != '.' }
                        }
                        val dot = s.indexOf('.')
                        if (dot >= 0) s = s.take(dot + 1) + s.drop(dot + 1).take(2)
                        text = s.take(13)
                    },
                    placeholder = {
                        Text(
                            "₹ e.g. 5000",
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = 16.sp,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                    },
                    textStyle = TextStyle(
                        fontFamily = DisplayFontFamily,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    singleLine = true,
                    shape = CornerRisoChip,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (initial > 0) {
                    Spacer(modifier = Modifier.height(10.dp))
                    TextButton(
                        onClick = { onSave(0L) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text("REMOVE THIS CAP", style = risoLabelStyle(MaterialTheme.colorScheme.error))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val minor = parseRupees(text)
                    if (minor != null) onSave(minor)
                },
                enabled = !inputError,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = RisoInk,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    disabledContentColor = softInk
                ),
                border = BorderStroke(2.dp, if (!inputError) RisoInk else strokeColor.copy(alpha = 0.5f)),
                shape = CornerRisoCard,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .risoHardShadow(
                        offset = if (!inputError) 2.dp else 0.dp,
                        shadowColor = shadowColor,
                        radius = 6.dp
                    )
            ) {
                Text(
                    "SAVE CAP",
                    style = risoLabelStyle(if (!inputError) RisoInk else softInk)
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("CANCEL", style = risoLabelStyle(softInk))
            }
        }
    )
}

@Composable
private fun AddSubscriptionDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, amountMinor: Long, category: String) -> Unit
) {
    val strokeColor = risoStrokeColor()
    val shadowColor = risoShadowColor()
    val softInk = risoSoftInkColor()
    var name by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Bills & Utilities") }
    val subCategories = remember {
        Categories.EXPENSE.filter { it != Categories.TRANSFER }
    }
    val inputError = name.isBlank() || amountText.isBlank() || parseRupees(amountText) == null

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = CornerRisoCard,
        modifier = Modifier
            .border(2.dp, strokeColor, CornerRisoCard)
            .risoHardShadow(offset = 4.dp, shadowColor = shadowColor, radius = 6.dp),
        title = {
            Text(
                "ADD RECURRING BILL",
                color = MaterialTheme.colorScheme.onSurface,
                style = risoTitleStyle(color = MaterialTheme.colorScheme.onSurface)
            )
        },
        text = {
            Column {
                Text(
                    "SERVICE OR BILL NAME",
                    color = softInk,
                    style = risoLabelStyle(softInk)
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text("e.g. Netflix, Wifi, Rent", color = MaterialTheme.colorScheme.outline, fontSize = 14.sp) },
                    textStyle = TextStyle(fontFamily = AppFontFamily, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp),
                    singleLine = true,
                    shape = CornerRisoChip,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "MONTHLY AMOUNT (₹)",
                    color = softInk,
                    style = risoLabelStyle(softInk)
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { c -> c.isDigit() || c == '.' } },
                    placeholder = { Text("e.g. 649", color = MaterialTheme.colorScheme.outline, fontSize = 16.sp) },
                    textStyle = TextStyle(
                        fontFamily = DisplayFontFamily,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    singleLine = true,
                    shape = CornerRisoChip,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "CATEGORY",
                    color = softInk,
                    style = risoLabelStyle(softInk)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    subCategories.forEach { cat ->
                        val selected = cat == category
                        FilterChip(
                            selected = selected,
                            onClick = { category = cat },
                            shape = CornerRisoChip,
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            } else null,
                            label = {
                                Text(
                                    cat,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = RisoInk,
                                selectedLeadingIconColor = RisoInk
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = strokeColor,
                                selectedBorderColor = RisoInk,
                                borderWidth = 1.2.dp
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val minor = parseRupees(amountText)
                    if (minor != null && name.isNotBlank()) {
                        onSave(name, minor, category)
                    }
                },
                enabled = !inputError,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = RisoInk,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    disabledContentColor = softInk
                ),
                border = BorderStroke(2.dp, if (!inputError) RisoInk else strokeColor.copy(alpha = 0.5f)),
                shape = CornerRisoCard,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .risoHardShadow(
                        offset = if (!inputError) 2.dp else 0.dp,
                        shadowColor = shadowColor,
                        radius = 6.dp
                    )
            ) {
                Text(
                    "ADD BILL",
                    style = risoLabelStyle(if (!inputError) RisoInk else softInk)
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("CANCEL", style = risoLabelStyle(softInk))
            }
        }
    )
}
