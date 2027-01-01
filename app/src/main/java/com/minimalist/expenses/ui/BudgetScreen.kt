package com.minimalist.expenses.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import java.util.Locale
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
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.graphicsLayer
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
import kotlinx.coroutines.launch

private const val MAX_FLEX_CAPS = 2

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
    // Reduced-motion read for this tree (ITEM 4): springs below swap to snap.
    val reducedMotion = LocalReducedMotion.current
    // Feel & Finish: one feedback vocabulary for the money tab (Budgets had
    // zero haptics before this pass). Creative decision (not M3).
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    val spentMap = remember(byCat) { byCat.associate { it.category to it.total } }

    Column(
        // Expressive pass (Sep 2026): the page gutter moved off the scroll
        // container so the target band can run edge-to-edge like Home's hero;
        // every section below re-applies the same 20dp rhythm.
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "BUDGETS & TARGETS",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = eyebrowStyle(),
                fontWeight = FontWeight.Medium
            )
            if (onOpenInsights != null) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = CornerRisoChip,
                    border = BorderStroke(1.5.dp, RisoInk),
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .clickable { onOpenInsights() }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            "INSIGHTS",
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            style = risoLabelStyle(MaterialTheme.colorScheme.onTertiaryContainer)
                        )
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
        Spacer(modifier = Modifier.height(12.dp))

        // Total Monthly Target Card
        Card(
            shape = CornerRisoCard,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            border = BorderStroke(2.dp, RisoInk),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "TOTAL MONTHLY TARGET",
                        color = MaterialTheme.colorScheme.primary,
                        style = risoLabelStyle(MaterialTheme.colorScheme.primary)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RisoRegistrationMark(color = RisoInkSoft, sizeDp = 14.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        TextButton(
                            onClick = { targetDialog = true },
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (target > 0) "EDIT" else "SET", style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                if (target > 0) {
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val numeralSp = fittedNumeralSp(
                            availableWidthDp = maxWidth.value,
                            glyphCount = formatRs(target).length
                        )
                        Text(
                            formatRs(target),
                            color = MaterialTheme.colorScheme.primary,
                            style = heroNumeralScaled(numeralSp),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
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
                }

                if (target > 0) {
                    Spacer(modifier = Modifier.height(12.dp))
                    val ratio = (ov.spentMinor.toFloat() / target.toFloat()).coerceIn(0f, 1f)
                    RisoHalftoneMeter(
                        progress = ratio,
                        fillColor = if (ov.overPace) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "${formatRs(ov.spentMinor)} spent",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                        )
                        val remaining = (target - ov.spentMinor).coerceAtLeast(0L)
                        Text(
                            if (ov.spentMinor > target) "Over by ${formatRs(ov.spentMinor - target)}" else "${formatRs(remaining)} left",
                            color = if (ov.spentMinor > target) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.height(8.dp))
                    RisoHalftoneMeter(
                        progress = 0f,
                        fillColor = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "One number powers pace.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                }
            }
        }

        // Everything below the band is body content: one padded column so the
        // 20dp gutter is declared once instead of on every section.
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
        Spacer(modifier = Modifier.height(24.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "CATEGORY FLEX CAPS",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant)
            )
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = CornerRisoChip,
                border = BorderStroke(1.5.dp, RisoInk)
            ) {
                Text(
                    "${budgets.size} / $MAX_FLEX_CAPS SET",
                    color = MaterialTheme.colorScheme.primary,
                    style = risoLabelStyle(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            "Cap up to 2 key categories to keep flexible expenses under tight control.",
            color = MaterialTheme.colorScheme.outline,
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
                onEdit = { capCat = b.category }
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (budgets.size < MAX_FLEX_CAPS) {
            Button(
                onClick = { picker = true },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface),
                border = BorderStroke(2.dp, RisoInk),
                shape = CornerRisoCard,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .risoHardShadow(offset = 3.dp, shadowColor = RisoInk, radius = 6.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add Cap", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("ADD CATEGORY CAP", style = risoLabelStyle(MaterialTheme.colorScheme.onSurface))
            }
        }

        // Category Spend Breakdown
        val totalCatSpent = remember(byCat) { byCat.sumOf { it.total } }
        val maxCatSpent = remember(byCat) {
            (byCat.maxOfOrNull { it.total } ?: 0L).coerceAtLeast(1L)
        }
        if (byCat.isNotEmpty() && totalCatSpent > 0) {
            Spacer(modifier = Modifier.height(24.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "SPEND BREAKDOWN",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant)
                )
                Text(
                    "${byCat.size} categories",
                    color = MaterialTheme.colorScheme.outline,
                    fontSize = 11.sp,
                    style = TextStyle(fontFamily = AppFontFamily)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))

            Card(
                shape = CornerRisoCard,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(2.dp, RisoInk),
                modifier = Modifier
                    .fillMaxWidth()
                    .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    // Segmented multi-color proportion bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CornerFull)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        byCat.forEach { item ->
                            val weight = (item.total.toFloat() / totalCatSpent.toFloat()).coerceAtLeast(0.01f)
                            Box(
                                modifier = Modifier
                                    .weight(weight)
                                    .fillMaxHeight()
                                    .background(categoryColor(item.category))
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    byCat.forEachIndexed { index, item ->
                        val pct = ((item.total.toDouble() / totalCatSpent.toDouble()) * 100).toInt()
                        val cap = budgets.firstOrNull { it.category == item.category }?.monthlyCapMinor
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(CornerSmall)
                                .clickable(enabled = onOpenCategoryHistory != null) {
                                    onOpenCategoryHistory?.invoke(item.category)
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MerchantTile(category = item.category, sizeDp = 36)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    item.category,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(fontFamily = AppFontFamily)
                                )
                                if (cap != null && cap > 0) {
                                    val over = item.total > cap
                                    Text(
                                        if (over) "Over cap ${formatRs(cap)}" else "Cap ${formatRs(cap)}",
                                        color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
                                        fontSize = 11.sp,
                                        style = TextStyle(fontFamily = AppFontFamily)
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                // Per-row share track: a magnitude cue that makes
                                // the breakdown comparable at a glance, which the
                                // single top strip could not do. Shape + the % text
                                // both carry the value, never the hue alone.
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(CornerFull)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(
                                                (item.total.toFloat() / maxCatSpent.toFloat())
                                                    .coerceIn(0f, 1f)
                                            )
                                            .height(4.dp)
                                            .clip(CornerFull)
                                            .background(categoryColor(item.category))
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
                                    color = MaterialTheme.colorScheme.outline,
                                    // From M3: label small (11sp / 16sp / 0.5sp, Medium).
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    style = TextStyle(fontFamily = AppFontFamily, letterSpacing = 0.5.sp, fontFeatureSettings = "tnum")
                                )
                            }
                            if (onOpenCategoryHistory != null) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "View activity",
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        if (index < byCat.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f), modifier = Modifier.padding(vertical = 2.dp))
                        }
                    }
                }
            }
        }

        // Fixed Commitments & Recurring Bills
        Spacer(modifier = Modifier.height(24.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "RECURRING BILLS & SUBS",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = eyebrowStyle(),
                fontWeight = FontWeight.Medium
            )
            TextButton(
                onClick = { addSubDialog = true },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add bill", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (totalRecurring > 0) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "Total commitments: ${formatRs(totalRecurring)} / mo · ${recurringBills.size} active",
                color = MaterialTheme.colorScheme.outline,
                fontSize = 13.sp,
                style = TextStyle(fontFamily = AppFontFamily)
            )
        }
        Spacer(modifier = Modifier.height(10.dp))

        if (recurringBills.isEmpty()) {
            Card(
                shape = CornerLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Repeat, contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        "No recurring bills yet. Add monthly subscriptions or bills to project your fixed commitments.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                }
            }
        } else {
            // §36.2 due-rhythm rail (ITEM 3): one month rail above the list
            // so the rail owns containment; rows below go de-carded.
            DueRhythmRail(bills = recurringBills, reducedMotion = reducedMotion)
            Spacer(modifier = Modifier.height(6.dp))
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
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MerchantTile(category = bill.category, sizeDp = 40)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                bill.name,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFamily = AppFontFamily),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!bill.isAutoDetected) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    shape = CornerFull,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Text(
                                        "Custom",
                                        color = MaterialTheme.colorScheme.outline,
                                        // From M3: label small (11sp / 16sp / 0.5sp, Medium).
                                        fontSize = 11.sp,
                                        lineHeight = 16.sp,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                        style = TextStyle(fontFamily = AppFontFamily, letterSpacing = 0.5.sp)
                                    )
                                }
                            }
                        }
                        Text(
                            "$dueText · ${bill.category}",
                            color = if (daysUntil in 0..3) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            formatRs(bill.amountMinor) + "/mo",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                        )
                        if (!bill.isAutoDetected) {
                            TextButton(
                                onClick = { viewModel.deleteCustomSubscription(bill.id) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Remove", color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                            }
                        }
                    }
                }
                if (index < recurringBills.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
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
                .border(2.dp, RisoInk, CornerRisoCard)
                .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp),
            title = {
                Text(
                    "CAP WHICH CATEGORY?",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = risoTitleStyle()
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (options.isEmpty()) {
                        Text(
                            "Every expense category already has a cap.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                    }
                    options.forEach { cat ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = CornerRisoChip,
                            border = BorderStroke(1.5.dp, RisoInk),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    picker = false
                                    capCat = cat
                                }
                                .padding(vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MerchantTile(category = cat, sizeDp = 34)
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    cat.uppercase(Locale.getDefault()),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    style = risoLabelStyle(MaterialTheme.colorScheme.onSurface)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { picker = false }) {
                    Text("CANCEL", style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant))
                }
            }
        )
    }
}

@Composable
private fun DueRhythmRail(bills: List<RecurringBill>, reducedMotion: Boolean) {
    // §36.2 Financial Pulse as a due-rhythm rail (ITEM 3): a single
    // month-rail of 30 dots plotted by due day, read display-only from the
    // existing recurringBills flow (nextDueDateMillis). Dot size follows
    // amount tertiles (6/8/10dp); status rides hue + icon + label, never
    // color alone (§19): tertiary = upcoming, error = due within 3 days
    // (warning icon + count in the header — a 6dp dot can't carry a legible
    // glyph), onSurfaceVariant stone = past/overdue. Empty days are faint
    // 4dp outlineVariant track dots. Single pulse on mount only; static
    // when reduced motion (ITEM 4).
    // My design decision (not in M3): 30 slots, day 31 clamped into slot
    // 30; shared days keep the most urgent bill, sized by the largest.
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
            amount <= lo -> 6.dp
            amount <= hi -> 8.dp
            else -> 10.dp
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
                role = androidx.compose.ui.semantics.Role.Image
            }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "DUE RHYTHM",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = eyebrowStyle(),
                fontWeight = FontWeight.Medium
            )
            if (urgentCount > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        "$urgentCount due soon",
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            slots.forEach { dot ->
                if (dot == null) {
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .clip(CornerFull)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    )
                } else {
                    val (daysUntil, amount) = dot
                    val tint = when {
                        daysUntil < 0 -> MaterialTheme.colorScheme.outline
                        daysUntil <= 3 -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.tertiary
                    }
                    Box(
                        modifier = Modifier
                            .size(dotSize(amount))
                            .clip(CornerFull)
                            .background(tint)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "1",
                color = MaterialTheme.colorScheme.outline,
                fontSize = 11.sp,
                style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
            )
            Text(
                "30",
                color = MaterialTheme.colorScheme.outline,
                fontSize = 11.sp,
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
    val ratio = if (cap > 0) (spent.toFloat() / cap.toFloat()).coerceIn(0f, 1f) else 0f
    val isOver = spent > cap
    val progressColor = when {
        isOver -> MaterialTheme.colorScheme.error
        // My design decision (not in M3): M3 publishes no warning role, so
        // the near-cap tier rides tertiary — a role pair that keeps >= 3:1
        // in both themes, unlike a static yellow (illegible on light paper).
        ratio > 0.8f -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }

    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(2.dp, RisoInk),
        modifier = Modifier
            .fillMaxWidth()
            .risoHardShadow(offset = 4.dp, shadowColor = if (isOver) RisoExpense else RisoInk, radius = 6.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MerchantTile(category = category, sizeDp = 40)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            category,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 16.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFamily = AppFontFamily),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "CAP ${formatRs(cap)}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                    }
                }
                TextButton(
                    onClick = onEdit,
                    modifier = Modifier.heightIn(min = 40.dp)
                ) {
                    Text("EDIT", style = risoLabelStyle(MaterialTheme.colorScheme.primary))
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            RisoHalftoneMeter(
                progress = ratio,
                fillColor = progressColor,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${formatRs(spent)} spent",
                    color = if (isOver) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                )
                if (isOver) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            "${formatRs(spent - cap)} over",
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                        )
                    }
                } else {
                    Text(
                        "${formatRs(cap - spent)} remaining",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                    )
                }
            }
            if (!isOver && spent > 0L && dayOfMonth in 2 until daysInMonth && cap > 0L) {
                val dailyRate = spent.toDouble() / dayOfMonth.toDouble()
                val projectedTotal = (dailyRate * daysInMonth).toLong()
                val daysToCap = ((cap - spent).toDouble() / dailyRate)
                val breachDay = dayOfMonth + kotlin.math.ceil(daysToCap).toInt()
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    if (breachDay in (dayOfMonth + 1)..daysInMonth)
                        "At current pace, hits cap around day $breachDay (est. ${formatRs(projectedTotal)})"
                    else
                        "On track to finish around ${formatRs(projectedTotal)}",
                    color = if (breachDay in (dayOfMonth + 1)..daysInMonth) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                )
            }
        }
    }
}

@Composable
internal fun CapDialog(category: String, initial: Long, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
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
            .border(2.dp, RisoInk, CornerRisoCard)
            .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp),
        title = {
            Text(
                "CAP · ${category.uppercase(Locale.getDefault())}",
                color = MaterialTheme.colorScheme.onSurface,
                style = risoTitleStyle()
            )
        },
        text = {
            Column {
                Text(
                    "Set monthly spending limit for this category. Enter 0 to remove.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        modifier = Modifier.fillMaxWidth()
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
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    disabledContentColor = MaterialTheme.colorScheme.outline
                ),
                border = BorderStroke(2.dp, RisoInk),
                shape = CornerRisoCard,
                modifier = Modifier.risoHardShadow(offset = 2.dp, shadowColor = RisoInk, radius = 6.dp)
            ) {
                Text("SAVE CAP", style = risoLabelStyle(MaterialTheme.colorScheme.onPrimary))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCEL", style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant))
            }
        }
    )
}

@Composable
private fun AddSubscriptionDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, amountMinor: Long, category: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Bills & Utilities") }
    val inputError = name.isBlank() || amountText.isBlank() || parseRupees(amountText) == null

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = CornerRisoCard,
        modifier = Modifier
            .border(2.dp, RisoInk, CornerRisoCard)
            .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp),
        title = {
            Text(
                "ADD RECURRING BILL",
                color = MaterialTheme.colorScheme.onSurface,
                style = risoTitleStyle()
            )
        },
        text = {
            Column {
                Text(
                    "Service or Bill Name",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    style = TextStyle(fontFamily = AppFontFamily)
                )
                Spacer(modifier = Modifier.height(4.dp))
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
                    "Monthly Amount (₹)",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    style = TextStyle(fontFamily = AppFontFamily)
                )
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { c -> c.isDigit() || c == '.' } },
                    placeholder = { Text("e.g. 649", color = MaterialTheme.colorScheme.outline, fontSize = 16.sp) },
                    textStyle = TextStyle(fontFamily = DisplayFontFamily, color = MaterialTheme.colorScheme.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                    singleLine = true,
                    shape = CornerRisoChip,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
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
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    disabledContentColor = MaterialTheme.colorScheme.outline
                ),
                border = BorderStroke(2.dp, RisoInk),
                shape = CornerRisoCard,
                modifier = Modifier.risoHardShadow(offset = 2.dp, shadowColor = RisoInk, radius = 6.dp)
            ) {
                Text("ADD BILL", style = risoLabelStyle(MaterialTheme.colorScheme.onPrimary))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCEL", style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant))
            }
        }
    )
}
