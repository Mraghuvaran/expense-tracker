package com.minimalist.expenses.ui

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.minimalist.expenses.data.Transaction
import com.minimalist.expenses.data.formatRs
import com.minimalist.expenses.data.monthLabel
import com.minimalist.expenses.data.parseRupees
import com.minimalist.expenses.data.startOfDay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

// ---- Reduced-motion gating (ITEM 4) ----
// Design decision (not in M3): M3 publishes no reduce-motion scheme-swap
// rule, so this file owns the app's swap. The system animator scale
// (Settings.Global.ANIMATOR_DURATION_SCALE) is read once per composition
// tree — provided at ExpenseRoot via LocalReducedMotion — and when the
// user disables animations every spring below swaps to a snap, turning
// WeekBar/expand/collapse/chip-morph/reveal into instant state changes.
val LocalReducedMotion = compositionLocalOf { false }

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    }
}

// Snap counterparts for every M3 spring token used in ui/: instant state
// changes when reduced motion is on (same types, zero motion).
val M3SnapFloat: FiniteAnimationSpec<Float> = snap()
val M3SnapDp: FiniteAnimationSpec<Dp> = snap()
val M3SnapColor: FiniteAnimationSpec<Color> = snap()
val M3SnapSize: FiniteAnimationSpec<IntSize> = snap()
val M3SnapOffset: FiniteAnimationSpec<IntOffset> = snap()

/** v4 living home: hero card + review nudge + smart move + intelligence feed. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeV3Screen(
    viewModel: ExpenseViewModel,
    onAddExpense: () -> Unit,
    onAddIncome: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenInsights: (() -> Unit)? = null
) {
    // ITEM 13 hoisted entry: the single ViewModel read for this screen.
    // All rendering lives in HomeV3Content below (zero ViewModel reads).
    val state by viewModel.homeUiState.collectAsState()
    HomeV3Content(
        state = state,
        onAddExpense = onAddExpense,
        onAddIncome = onAddIncome,
        onOpenReview = onOpenReview,
        onOpenInsights = onOpenInsights,
        onShiftMonth = viewModel::shiftMonth,
        onOpenTab = viewModel::openTab,
        onConfirmReview = viewModel::confirmReview,
        onSetMonthlyTarget = viewModel::setMonthlyTarget,
        onSetBudget = viewModel::setBudget,
        onToast = viewModel::toast
    )
}

@Composable
private fun isDarkPaper(): Boolean = MaterialTheme.colorScheme.background == RisoDarkPaper

@Composable
private fun risoAccentTextColor(): Color =
    if (isDarkPaper()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface

@Composable
private fun androidx.compose.foundation.layout.RowScope.SquishCta(
    onClick: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    reducedMotion: Boolean,
    borderColor: Color = risoStrokeColor(),
    shadowColor: Color = risoShadowColor(),
    label: @Composable () -> Unit
) {
    val interaction = androidx.compose.runtime.remember {
        androidx.compose.foundation.interaction.MutableInteractionSource()
    }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (pressed) 4.dp else 6.dp,
        animationSpec = if (reducedMotion) M3SnapDp else M3SpatialSpringDp,
        label = "ctaSquish"
    )
    val pressOffset by animateDpAsState(
        targetValue = if (pressed) 2.dp else 0.dp,
        animationSpec = if (reducedMotion) M3SnapDp else M3SpatialSpringDp,
        label = "ctaPressOffset"
    )
    val shadowOffset by animateDpAsState(
        targetValue = if (pressed) 1.dp else 3.dp,
        animationSpec = if (reducedMotion) M3SnapDp else M3SpatialSpringDp,
        label = "ctaShadowOffset"
    )
    val bg by animateColorAsState(
        targetValue = containerColor,
        animationSpec = if (reducedMotion) M3SnapColor else M3EffectsSpringColor,
        label = "ctaBg"
    )
    Box(
        modifier = Modifier
            .weight(1f)
            .padding(top = pressOffset, start = pressOffset)
            .heightIn(min = 52.dp)
    ) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(corner),
            color = bg,
            contentColor = contentColor,
            border = BorderStroke(2.dp, borderColor),
            interactionSource = interaction,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .risoHardShadow(offset = shadowOffset, shadowColor = shadowColor, radius = corner)
                .semantics { role = Role.Button }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp)
            ) {
                label()
            }
        }
    }
}

@Composable
private fun EnterStep(step: Int, reducedMotion: Boolean, content: @Composable () -> Unit) {
    // One top-down assembly step: content rises 56dp + fades on the product
    // enter springs with a 60ms-per-step delay (capped at 5 steps ≈ 300ms),
    // so hero → nudge → CTAs cascade instead of popping all at once.
    // Creative decision (not M3): M3 publishes no screen-level stagger.
    // Runs once per composition entry; reduced motion snaps instantly.
    var entered by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { entered = true }
    androidx.compose.animation.AnimatedVisibility(
        visible = entered,
        enter = androidx.compose.animation.fadeIn(
            animationSpec = if (reducedMotion) {
                M3SnapFloat
            } else {
                androidx.compose.animation.core.tween(
                    durationMillis = 220,
                    delayMillis = (step.coerceIn(0, 5) * 60)
                )
            }
        ) + androidx.compose.animation.slideInVertically(
            animationSpec = if (reducedMotion) M3SnapOffset else M3EnterSpringOffset
        ) { 56 },
        label = "enterStep$step"
    ) {
        content()
    }
}

/**
 * ITEM 13: pure Home renderer — data in, lambdas out, zero ViewModel reads,
 * so every helper below stays previewable against a fake [ExpenseViewModel.HomeUiState].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeV3Content(
    state: ExpenseViewModel.HomeUiState,
    onAddExpense: () -> Unit,
    onAddIncome: () -> Unit,
    onOpenReview: () -> Unit,
    onShiftMonth: (Int) -> Unit,
    onOpenTab: (Tab) -> Unit,
    onConfirmReview: (Transaction) -> Unit,
    onSetMonthlyTarget: (Long) -> Unit,
    onSetBudget: (String, Long) -> Unit,
    onToast: (String) -> Unit,
    onOpenInsights: (() -> Unit)? = null
) {
    val offset = state.monthOffset
    val txs = state.transactions
    val ov = state.overview
    val target = state.monthlyTargetMinor
    val move = state.smartMove
    val reviewCount = state.reviewCount
    var targetDialog by remember { mutableStateOf(false) }
    var capMove by remember { mutableStateOf<ExpenseViewModel.SmartMove?>(null) }
    var dismissedMove by remember { mutableStateOf<String?>(null) }
    // Reduced-motion read for this tree (ITEM 4): springs below swap to snap.
    val reducedMotion = LocalReducedMotion.current
    // Feel & Finish: over-pace is the one state change that deserves a sound
    // — a low brief WARNING, fired once when the boolean flips (never per
    // recomposition). Haptics stay at the taps; sounds mark state arrivals.
    // Creative decision (not M3): M3 has no sound language.
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var wasOverPace by remember { mutableStateOf(ov.overPace) }
    androidx.compose.runtime.LaunchedEffect(ov.overPace) {
        if (ov.overPace && !wasOverPace) {
            performHaptic(haptics, HapticKind.NUDGE, feedback.hapticsEnabled)
            scope.launch { performSound(context, SoundCue.WARNING, feedback.soundEnabled) }
        }
        wasOverPace = ov.overPace
    }

    val feed = remember(txs) { txs.sortedByDescending { it.timestamp } }
    val dayGroups = remember(feed) {
        feed.groupBy { startOfDay(it.timestamp) }.toSortedMap(compareByDescending { it })
    }
    val last7 = remember(feed) {
        val now = startOfDay(System.currentTimeMillis())
        (0..6).map { back ->
            val ds = now - back * 86_400_000L
            feed.filter { !it.isIncome && it.category != Categories.TRANSFER && it.timestamp in ds until ds + 86_400_000L }
                .sumOf { it.amountMinor }
        }.reversed()
    }

    // §8 hierarchy inputs, all derived from the existing month-range
    // transactions flow — no new data sources, no invented balances.
    // Design decision (not in M3): this product has no bank-balance
    // source, so the hero focal point is "Left to spend" (target − spent),
    // the closest truthful balance-like number, never a faked balance.
    val incomeMinor = remember(txs) { txs.filter { it.isIncome }.sumOf { it.amountMinor } }
    val expenseMinor = remember(txs) {
        txs.filter { !it.isIncome && it.category != Categories.TRANSFER }.sumOf { it.amountMinor }
    }
    val topCats = remember(txs) {
        txs.filter { !it.isIncome && it.category != Categories.TRANSFER }
            .groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amountMinor } }
            .entries.sortedByDescending { it.value }.take(3)
            .map { it.key to it.value }
    }
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Good night"
        }
    }

    LazyColumn(
        // Expressive push (Sep 2026): the 20dp page gutter moved from the
        // scroll container onto each item, so the hero can run edge-to-edge
        // while every other block keeps the same rhythm.
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            // Greeting: the human focal point above the financial focal
            // point, paired with a crisp Risograph registration mark.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        greeting,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 24.sp,
                        lineHeight = 30.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFamily = DisplayFontFamily, letterSpacing = (-0.2).sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${monthLabel(offset).uppercase(Locale.getDefault())} · ${txs.size} ${if (txs.size == 1) "ENTRY" else "ENTRIES"}",
                        color = risoSoftInkColor(),
                        style = risoLabelStyle(risoSoftInkColor()).copy(fontFeatureSettings = "tnum"),
                        modifier = Modifier.padding(top = 2.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                RisoRegistrationMark(color = risoSoftInkColor().copy(alpha = 0.7f), sizeDp = 16.dp)
            }
        }
        item {
            HomeMonthRow(offset = offset, onShift = onShiftMonth)
        }

        if (offset == 0 && target > 0) {
            // Top-down assembly: hero rises 56dp + fades on the product
            // enter springs, then the notice and CTAs follow at 60ms steps
            // (capped ~400ms total). Creative decision (not M3): M3
            // publishes no screen-level stagger; reduced motion snaps.
            item {
                EnterStep(step = 0, reducedMotion = reducedMotion) {
                    HeroCard(
                        ov = ov,
                        target = target,
                        expenseMinor = expenseMinor,
                        onAddExpense = onAddExpense,
                        onAddIncome = onAddIncome
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
            if (reviewCount > 0) {
                item {
                    EnterStep(step = 1, reducedMotion = reducedMotion) {
                        ReviewNudgeRow(count = reviewCount, onReview = onOpenReview)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        } else if (offset == 0) {
            // No target yet: the same assembly step carries the setup card
            // so first-run and returning users get one entrance language.
            item {
                EnterStep(step = 0, reducedMotion = reducedMotion) {
                    NoTargetCard(onSet = { targetDialog = true })
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
            if (reviewCount > 0) {
                item {
                    EnterStep(step = 1, reducedMotion = reducedMotion) {
                        ReviewNudgeRow(count = reviewCount, onReview = onOpenReview)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        } else if (offset < 0) {
            item {
                EnterStep(step = 0, reducedMotion = reducedMotion) {
                    PastMonthSummaryCard(
                        monthLabel = monthLabel(offset),
                        target = target,
                        incomeMinor = incomeMinor,
                        expenseMinor = expenseMinor,
                        ov = ov
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
        // Smart move works with or without a target — capping is always meaningful.
        if (offset == 0) {
            val showMove = move != null && move!!.category + move!!.cta != dismissedMove
            // Dismissal runs on the effects spring (fade, no overshoot) + the
            // default spatial spring (height collapse) — never a bouncy fade.
            item {
                AnimatedVisibility(
                    visible = showMove,
                    exit = if (reducedMotion)
                        fadeOut(animationSpec = M3SnapFloat) +
                            shrinkVertically(animationSpec = M3SnapSize)
                    else
                        fadeOut(animationSpec = M3EffectsSpringFloat) +
                            shrinkVertically(animationSpec = M3DefaultSpatialSpringSize)
                ) {
                    if (move != null) {
                        Column {
                            SmartMoveCard(
                                move = move!!,
                                onAct = { capMove = move },
                                onDismiss = { dismissedMove = move!!.category + move!!.cta }
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                }
            }
        }

        // Actions live inside the hero when there is one (number + what to do
        // with it, one container). This standalone row covers the states with
        // no hero — no target set yet, or browsing a past month — so Spend and
        // Earn are always reachable on Home.
        if (!(offset == 0 && target > 0)) {
        item {
            EnterStep(step = 2, reducedMotion = reducedMotion) {
                // Twin stadium CTAs: Earn (tonal emerald) left, Spend (filled
                // gold) right — M3's filled + tonal pairing and order, with the
                // product's own press language layered on.
                // Creative decision (not M3): on press each pill squeezes 8dp
                // square (the M3 Small-button pressed-corner step) and plays a
                // LongPress-weight haptic; released it springs back round.
                // Color still rides the effects spring, never the spatial one.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
                    val feedback = LocalFeedbackConfig.current
                    SquishCta(
                        onClick = {
                            performHaptic(haptics, HapticKind.PRESS, feedback.hapticsEnabled)
                            onAddIncome()
                        },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        reducedMotion = reducedMotion,
                        borderColor = risoStrokeColor(),
                        shadowColor = risoShadowColor()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                "EARN",
                                style = risoLabelStyle(MaterialTheme.colorScheme.onSecondaryContainer).copy(fontSize = 11.sp),
                                maxLines = 1
                            )
                        }
                    }
                    SquishCta(
                        onClick = {
                            performHaptic(haptics, HapticKind.PRESS, feedback.hapticsEnabled)
                            onAddExpense()
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = RisoInk,
                        reducedMotion = reducedMotion,
                        borderColor = risoStrokeColor(),
                        shadowColor = risoShadowColor()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowUpward,
                                contentDescription = null,
                                tint = RisoInk,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                "SPEND",
                                style = risoLabelStyle(RisoInk).copy(fontSize = 11.sp),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
        }

    if (dayGroups.isEmpty()) {
        item {
            // week strip instead of a dead panel — ghost pulse bars,
            // one SMS-privacy line, dual actions on existing flows.
            GhostEmptyState(
                title = if (offset == 0) "Nothing logged yet" else "No entries this month",
                supporting = if (offset == 0) null
                else "Nothing was captured for this month.",
                showActions = offset == 0,
                // Existing flows only, no new data paths: manual entry
                // uses the screen's onAddExpense callback; Scan SMS
                // routes to the More tab where the SMS scan entry point
                // already lives (startScan + ScanRangeDialog).
                onScanSms = { onOpenTab(Tab.MORE) },
                onAddManually = onAddExpense
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
    dayGroups.forEach { (day, list) ->
        // Sticky day headers: the date ribbon pins while its rows scroll
        // underneath, so a long month never loses its place.
        // Creative decision (not M3): M3 lists pin only app bars, never
        // row headers — this borrows the stickyHeader slot for the feed's
        // own grouping signal. Header content is the existing
        // DaySeparator (same style, same total), just lifted into a
        // surface-backed strip so rows slide under it legibly.
        stickyHeader(key = "day-$day") {
            DaySeparator(
                day = day,
                total = list.filter { !it.isIncome && it.category != Categories.TRANSFER }
                    .sumOf { it.amountMinor }
            )
        }
        items(list, key = { it.id }) { tx ->
            // New rows settle into place on the default spatial spring
            // (§37: the saved expense "visually joins the history").
            // Reduced motion: instant placement (snap, ITEM 4).
            Column(
                modifier = Modifier.animateItem(
                    placementSpec = if (reducedMotion) M3SnapOffset
                    else M3DefaultSpatialSpringOffset
                )
            ) {
                FeedRow(
                    tx = tx,
                    onConfirm = { onConfirmReview(tx) }
                )
                if (tx != list.last()) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        thickness = 1.dp,
                        modifier = Modifier.padding(start = 72.dp, end = 20.dp)
                    )
                }
            }
        }
    }
        // Month detail, demoted and placed after the month's entries — a
        // "month in review" footer. This is what puts the feed itself on
        // first paint: the hero, the notice and the smart move already fill
        // the opening screen, so the month's split/pace/7-day shape closes
        // the month rather than opening it. Nothing is lost; it is one
        // scroll away in the same tab, and the stepper still moves months.
        if (offset == 0 && dayGroups.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                EnterStep(step = 3, reducedMotion = reducedMotion) {
                    MonthStrip(
                        ov = ov,
                        target = target,
                        incomeMinor = incomeMinor,
                        expenseMinor = expenseMinor,
                        last7 = last7,
                        txs = txs,
                        onOpenInsights = onOpenInsights
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
        // §36.4 Spending Landscape (lite): the proportional category field
        // closes the month next to the MonthStrip — it is analysis, so it
        // belongs with the month-in-review footer rather than between the
        // opening screen and the first transaction. Tap reveals details via
        // the existing Budgets tab.
        if (offset == 0 && dayGroups.isNotEmpty() && topCats.isNotEmpty()) {
            item {
                TopCategories(
                    cats = topCats,
                    total = expenseMinor.coerceAtLeast(1L),
                    onOpen = { onOpenTab(Tab.BUDGET) }
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
        item { Spacer(modifier = Modifier.height(24.dp)) }
    }

    if (targetDialog) {
        TargetDialog(
            initial = target,
            onDismiss = { targetDialog = false },
            onSave = {
                onSetMonthlyTarget(it)
                targetDialog = false
            }
        )
    }
    capMove?.let { m ->
        CapDialog(
            category = m.category,
            initial = m.suggestedCapMinor,
            onDismiss = { capMove = null },
            onSave = { amt ->
                onSetBudget(m.category, amt)
                onToast("Cap set · ${m.category}")
                dismissedMove = m.category + m.cta
                capMove = null
            }
        )
    }
}

@Composable
private fun GhostEmptyState(
    title: String,
    supporting: String?,
    showActions: Boolean,
    onScanSms: () -> Unit,
    onAddManually: () -> Unit
) {
    val stroke = risoStrokeColor()
    val shadow = risoShadowColor()
    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(2.dp, stroke),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .risoHardShadow(offset = 4.dp, shadowColor = shadow, radius = 6.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(
                    6.dp,
                    Alignment.CenterHorizontally
                ),
                verticalAlignment = Alignment.Bottom
            ) {
                val ghostHeights = listOf(12.dp, 20.dp, 15.dp, 28.dp, 22.dp, 26.dp)
                ghostHeights.forEach { gh ->
                    Box(
                        modifier = Modifier
                            .width(22.dp)
                            .height(gh)
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .border(
                                1.dp,
                                stroke.copy(alpha = 0.28f),
                                RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)
                            )
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                title,
                color = MaterialTheme.colorScheme.onSurface,
                style = displayTitle(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                if (showActions) "Your bank SMS becomes this — on-device, never uploaded."
                else (supporting ?: ""),
                color = risoSoftInkColor(),
                fontSize = 13.sp,
                lineHeight = 19.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = AppFontFamily),
                modifier = Modifier.padding(horizontal = 6.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            if (showActions) {
                Spacer(modifier = Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = onScanSms,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = RisoInk
                        ),
                        shape = CornerRisoCard,
                        border = BorderStroke(2.dp, stroke),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .risoHardShadow(offset = 3.dp, shadowColor = shadow, radius = 6.dp)
                    ) {
                        Text(
                            "SCAN SMS",
                            style = risoLabelStyle(RisoInk).copy(fontSize = 11.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = onAddManually,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        shape = CornerRisoCard,
                        border = BorderStroke(2.dp, stroke),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .risoHardShadow(offset = 3.dp, shadowColor = shadow, radius = 6.dp)
                    ) {
                        Text(
                            "ADD ENTRY",
                            style = risoLabelStyle(MaterialTheme.colorScheme.onSurface).copy(fontSize = 11.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeMonthRow(offset: Int, onShift: (Int) -> Unit) {
    val reducedMotion = LocalReducedMotion.current
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = {
                performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                onShift(-1)
            },
            modifier = Modifier.size(48.dp)
        ) {
            Text(
                "‹",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 24.sp,
                fontWeight = FontWeight.Medium
            )
        }
        androidx.compose.animation.AnimatedContent(
            targetState = offset,
            transitionSpec = {
                val slide = if (reducedMotion) M3SnapOffset else M3EnterSpringOffset
                val alpha = if (reducedMotion) M3SnapFloat else M3EffectsSpringFloat
                val dir = if (targetState > initialState) 1 else -1
                (androidx.compose.animation.slideInHorizontally(animationSpec = slide) { dir * 24 } +
                    androidx.compose.animation.fadeIn(animationSpec = alpha)).togetherWith(
                    androidx.compose.animation.slideOutHorizontally(animationSpec = slide) { dir * -24 } +
                        androidx.compose.animation.fadeOut(animationSpec = alpha)
                )
            },
            label = "monthTravel"
        ) { off ->
            Text(
                monthLabel(off).uppercase(Locale.getDefault()),
                color = risoSoftInkColor(),
                style = risoLabelStyle(risoSoftInkColor()).copy(fontSize = 11.sp)
            )
        }
        IconButton(
            onClick = {
                performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                onShift(1)
            },
            modifier = Modifier.size(48.dp)
        ) {
            Text(
                "›",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 24.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun HeroCard(
    ov: ExpenseViewModel.MonthOverview,
    target: Long,
    expenseMinor: Long,
    onAddExpense: () -> Unit,
    onAddIncome: () -> Unit
) {
    // The product's single hero moment (tactic 7): brightest surface
    // (surface container high), editorial display numeral, primary pacing.
    // My design decision (not in M3): hero keeps High while secondary cards
    // step down to Container/Surface so the hero owns the brightest tone.
    // Expressive push (Sep 2026): the dashboard-hero is superseded — the card
    // now carries the number and one state line only, because M3 Expressive
    // heroes are brief and rare and the 4x faster-spotting effect collapses
    // when the focal number competes with siblings inside its own container.
    val leftMinor = (target - expenseMinor).coerceAtLeast(0L)
    val darkPaper = isDarkPaper()
    val stroke = risoStrokeColor()
    val shadow = risoShadowColor()
    val softInk = risoSoftInkColor()
    val reducedMotion = LocalReducedMotion.current
    val overPace = ov.overPace
    val paceTint by animateColorAsState(
        targetValue = if (overPace) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
        animationSpec = if (reducedMotion) M3SnapColor else M3EffectsSpringColor,
        label = "paceTint"
    )
    val badgeBg by animateColorAsState(
        targetValue = if (overPace) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        animationSpec = if (reducedMotion) M3SnapColor else M3EffectsSpringColor,
        label = "heroBadgeBg"
    )
    val badgeFg by animateColorAsState(
        targetValue = if (overPace) MaterialTheme.colorScheme.onError else RisoInk,
        animationSpec = if (reducedMotion) M3SnapColor else M3EffectsSpringColor,
        label = "heroBadgeFg"
    )
    val spendProgress = if (target > 0L) (expenseMinor.toFloat() / target.toFloat()).coerceIn(0f, 1f) else 0f
    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(2.dp, stroke),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .risoHardShadow(offset = 4.dp, shadowColor = shadow, radius = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .risoHalftone(
                    progress = 0.14f,
                    dotColor = MaterialTheme.colorScheme.primary.copy(alpha = if (darkPaper) 0.12f else 0.24f)
                )
        ) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CornerRisoChip,
                        color = badgeBg,
                        border = BorderStroke(1.5.dp, stroke)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = if (overPace) Icons.Rounded.Warning else Icons.Rounded.CheckCircle,
                                contentDescription = if (overPace) "Over pace" else "On pace",
                                tint = badgeFg,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                if (overPace) "OVER PACE" else "LEFT TO SPEND",
                                color = badgeFg,
                                style = risoLabelStyle(badgeFg),
                                maxLines = 1
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${ov.daysLeft} ${if (ov.daysLeft == 1) "DAY" else "DAYS"} LEFT",
                            color = softInk,
                            style = risoLabelStyle(softInk).copy(fontFeatureSettings = "tnum"),
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        RisoRegistrationMark(color = softInk, sizeDp = 12.dp)
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val numeralSp = fittedNumeralSp(
                        availableWidthDp = maxWidth.value,
                        glyphCount = formatRs(leftMinor).length
                    )
                    MoneyMoment(
                        amountMinor = leftMinor,
                        formatAmount = ::formatRs,
                        amountColor = risoAccentTextColor(),
                        captionText = "",
                        captionColor = softInk,
                        amountStyle = heroNumeralScaled(numeralSp)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (overPace) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                            contentDescription = null,
                            tint = paceTint,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            if (overPace)
                                "${formatRs(expenseMinor - ov.paceExpectedMinor)} over pace"
                            else
                                "${formatRs(ov.safePerDayMinor)} safe / day",
                            color = paceTint,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "OF ${formatRs(target)}",
                        color = softInk,
                        style = risoLabelStyle(softInk).copy(fontFeatureSettings = "tnum"),
                        maxLines = 1
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CornerRisoChip)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .border(1.5.dp, stroke, CornerRisoChip)
                ) {
                    if (spendProgress > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(spendProgress)
                                .height(8.dp)
                                .background(if (overPace) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
                    val feedback = LocalFeedbackConfig.current
                    SquishCta(
                        onClick = {
                            performHaptic(haptics, HapticKind.PRESS, feedback.hapticsEnabled)
                            onAddIncome()
                        },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        reducedMotion = reducedMotion,
                        borderColor = risoStrokeColor(),
                        shadowColor = risoShadowColor()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                "EARN",
                                style = risoLabelStyle(MaterialTheme.colorScheme.onSecondaryContainer).copy(fontSize = 11.sp),
                                maxLines = 1
                            )
                        }
                    }
                    SquishCta(
                        onClick = {
                            performHaptic(haptics, HapticKind.PRESS, feedback.hapticsEnabled)
                            onAddExpense()
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = RisoInk,
                        reducedMotion = reducedMotion,
                        borderColor = risoStrokeColor(),
                        shadowColor = risoShadowColor()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowUpward,
                                contentDescription = null,
                                tint = RisoInk,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                "SPEND",
                                style = risoLabelStyle(RisoInk).copy(fontSize = 11.sp),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthStrip(
    ov: ExpenseViewModel.MonthOverview,
    target: Long,
    incomeMinor: Long,
    expenseMinor: Long,
    last7: List<Long>,
    txs: List<Transaction>,
    onOpenInsights: (() -> Unit)? = null
) {
    // Expressive push (Sep 2026): month-level detail demoted out of the hero.
    // One compact secondary card — income-vs-spent split, the pace trail at
    // support scale, and the 7-day bars. Same data the hero used to carry,
    // nothing new, nothing lost, just re-tiered so the hero stays a moment.
    // From M3 (containment.md): a card groups related elements on a single
    // topic; here that topic is "this month at a glance".
    val stroke = risoStrokeColor()
    val shadow = risoShadowColor()
    val softInk = risoSoftInkColor()
    val spentTint = if (ov.overPace) MaterialTheme.colorScheme.error else risoAccentTextColor()
    val spentBarTint = if (ov.overPace) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val hasData = incomeMinor > 0L || expenseMinor > 0L
    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(2.dp, stroke),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .risoHardShadow(offset = 4.dp, shadowColor = shadow, radius = 6.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "THIS MONTH",
                        color = softInk,
                        style = risoLabelStyle(softInk)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    RisoRegistrationMark(color = softInk.copy(alpha = 0.6f), sizeDp = 10.dp)
                }
                if (onOpenInsights != null) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(CornerRisoChip)
                            .clickable(role = Role.Button) { onOpenInsights() },
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = CornerRisoChip,
                            border = BorderStroke(1.5.dp, stroke),
                            modifier = Modifier.risoHardShadow(offset = 2.dp, shadowColor = shadow, radius = 4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    "INSIGHTS",
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    style = risoLabelStyle(MaterialTheme.colorScheme.onTertiaryContainer),
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDownward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("IN ", color = softInk, style = risoLabelStyle(softInk))
                    Text(
                        formatRs(incomeMinor),
                        color = MaterialTheme.colorScheme.secondary,
                        style = risoNumStyle(sizeSp = 14f, color = MaterialTheme.colorScheme.secondary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = null,
                        tint = spentTint,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("OUT ", color = softInk, style = risoLabelStyle(softInk))
                    Text(
                        formatRs(expenseMinor),
                        color = spentTint,
                        style = risoNumStyle(sizeSp = 14f, color = spentTint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(CornerRisoChip)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .border(1.5.dp, stroke, CornerRisoChip)
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (incomeMinor > 0L) {
                        Box(
                            modifier = Modifier
                                .weight(incomeMinor.toFloat())
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.secondary)
                        )
                    }
                    if (expenseMinor > 0L) {
                        Box(
                            modifier = Modifier
                                .weight(expenseMinor.toFloat())
                                .fillMaxSize()
                                .background(spentBarTint)
                        )
                    }
                }
            }
            if (hasData) {
                val cumulative = remember(txs, ov.dayOfMonth) {
                    val days = ov.dayOfMonth.coerceAtLeast(1)
                    val perDay = LongArray(days)
                    val cal = Calendar.getInstance()
                    txs.filter { !it.isIncome && it.category != Categories.TRANSFER }.forEach { tx ->
                        cal.timeInMillis = tx.timestamp
                        val d = cal.get(Calendar.DAY_OF_MONTH)
                        if (d in 1..days) perDay[d - 1] += tx.amountMinor
                    }
                    var acc = 0L
                    List(days) { acc += perDay[it]; acc }
                }
                Spacer(modifier = Modifier.height(14.dp))
                PaceTrajectory(
                    cumulative = cumulative,
                    target = target,
                    daysInMonth = ov.daysInMonth,
                    overPace = ov.overPace,
                    trailTint = spentBarTint,
                    paceStateText = if (ov.overPace)
                        "Spend pace chart: over pace by " +
                            "${formatRs(expenseMinor - ov.paceExpectedMinor)}, " +
                            "${formatRs(expenseMinor)} spent of ${formatRs(target)}"
                    else
                        "Spend pace chart: on pace, " +
                            "${formatRs(ov.safePerDayMinor)} per day to stay calm, " +
                            "${formatRs(expenseMinor)} spent of ${formatRs(target)}",
                    compact = true,
                    heightDp = 44
                )
                Spacer(modifier = Modifier.height(14.dp))
                WeekBars(last7 = last7)
            }
        }
    }
}

@Composable
private fun PaceTrajectory(
    cumulative: List<Long>,
    target: Long,
    daysInMonth: Int,
    overPace: Boolean,
    trailTint: Color,
    paceStateText: String,
    compact: Boolean = false,
    heightDp: Int = 96
) {
    com.minimalist.expenses.ui.charts.InteractivePaceChart(
        cumulative = cumulative,
        target = target,
        daysInMonth = daysInMonth,
        overPace = overPace,
        trailTint = trailTint,
        paceStateText = paceStateText,
        compact = compact,
        heightDp = if (compact) heightDp else maxOf(heightDp, 112)
    )
}

@Composable
private fun PaceLegendSwatch(label: String, dashed: Boolean, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(modifier = Modifier.size(width = 14.dp, height = 4.dp)) {
            if (dashed) {
                drawLine(
                    color = tint.copy(alpha = 0.6f),
                    start = androidx.compose.ui.geometry.Offset(0f, size.height / 2),
                    end = androidx.compose.ui.geometry.Offset(size.width, size.height / 2),
                    strokeWidth = size.height / 2,
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                )
            } else {
                drawLine(
                    color = tint,
                    start = androidx.compose.ui.geometry.Offset(0f, size.height / 2),
                    end = androidx.compose.ui.geometry.Offset(size.width, size.height / 2),
                    strokeWidth = size.height,
                    cap = StrokeCap.Round
                )
            }
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            style = TextStyle(fontFamily = AppFontFamily, letterSpacing = 0.4.sp)
        )
    }
}

@Composable
private fun FlowStat(
    label: String,
    amount: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CornerSmall)
                .background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                style = TextStyle(fontFamily = AppFontFamily, letterSpacing = 0.4.sp)
            )
            Text(
                amount,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
            )
        }
    }
}

@Composable
private fun TopCategories(
    cats: List<Pair<String, Long>>,
    total: Long,
    onOpen: () -> Unit
) {
    // §36.4 Spending Landscape (ITEM 2): the three rows compress into ONE
    // proportional field — segments in category colors at 90% alpha, 2dp
    // surface dividers, 28dp bar height, min 12% tap width. Tap a segment
    // to expand in place (default-spatial reveal of amount + Details, tap
    // elsewhere collapses); legend below is de-carded rows with spark-dot
    // + name + amount. Details keeps the existing Budgets navigation.
    // Expressive push (Sep 2026): de-carded onto the base surface — the
    // category field belongs to the feed's rhythm, so it stops adding one
    // more hairline seam under the hero. The 28dp bar centers in a 48dp tap
    // row so every segment keeps a full touch target — my design decision
    // (not in M3).
    var selected by remember { mutableStateOf<Int?>(null) }
    val reducedMotion = LocalReducedMotion.current
    val stroke = risoStrokeColor()
    val softInk = risoSoftInkColor()
    val weights = remember(cats, total) {
        val raw = cats.map { (_, sum) ->
            (sum.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }
        raw.map { maxOf(it, 0.12f) }
    }
    Column(modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "TOP CATEGORIES",
                    color = softInk,
                    style = risoLabelStyle(softInk),
                    modifier = Modifier.padding(start = 2.dp)
                )
                TextButton(onClick = onOpen, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(
                        "DETAILS",
                        color = risoAccentTextColor(),
                        style = risoLabelStyle(risoAccentTextColor())
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = risoAccentTextColor(),
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { selected = null },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .clip(CornerRisoChip)
                        .border(1.5.dp, stroke, CornerRisoChip)
                ) {
                    cats.forEachIndexed { i, (name, _) ->
                        if (i > 0) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(28.dp)
                                    .background(MaterialTheme.colorScheme.surface)
                            )
                        }
                        val isSel = selected == i
                        Box(
                            modifier = Modifier
                                .weight(weights[i])
                                .height(28.dp)
                                .background(categoryColor(name).copy(alpha = 0.92f))
                                .clickable { selected = if (isSel) null else i }
                                .semantics {
                                    contentDescription = "$name, ${formatRs(cats[i].second)}"
                                    role = Role.Button
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSel) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CornerFull)
                                        .background(OnCategoryHue)
                                )
                            }
                        }
                    }
                }
            }
            // In-place expansion (default spatial + effects fade; snap when
            // reduced motion): amount + Details on the existing callback.
            AnimatedVisibility(
                visible = selected != null,
                enter = if (reducedMotion)
                    fadeIn(animationSpec = M3SnapFloat) +
                        expandVertically(animationSpec = M3SnapSize)
                else
                    fadeIn(animationSpec = M3EffectsSpringFloat) +
                        expandVertically(animationSpec = M3DefaultSpatialSpringSize),
                exit = if (reducedMotion)
                    fadeOut(animationSpec = M3SnapFloat) +
                        shrinkVertically(animationSpec = M3SnapSize)
                else
                    fadeOut(animationSpec = M3EffectsSpringFloat) +
                        shrinkVertically(animationSpec = M3DefaultSpatialSpringSize)
            ) {
                selected?.let { i ->
                    val (name, sum) = cats[i]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "$name · ${formatRs(sum)}",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                fontFamily = AppFontFamily,
                                fontFeatureSettings = "tnum"
                            ),
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        TextButton(
                            onClick = onOpen,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                "DETAILS",
                                color = risoAccentTextColor(),
                                style = risoLabelStyle(risoAccentTextColor())
                            )
                        }
                    }
                }
            }
            cats.forEachIndexed { i, (name, sum) ->
                val isSel = selected == i
                val pct = ((sum.toFloat() / total.toFloat()) * 100f).toInt().coerceIn(0, 100)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(CornerRisoChip)
                        .background(if (isSel) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent)
                        .clickable { selected = if (isSel) null else i }
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CornerExtraSmall)
                            .background(categoryColor(name))
                            .border(1.dp, stroke, CornerExtraSmall)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        name,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = AppFontFamily),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "$pct%",
                        color = softInk,
                        style = risoLabelStyle(softInk).copy(fontFeatureSettings = "tnum"),
                        modifier = Modifier.padding(end = 10.dp)
                    )
                    Text(
                        formatRs(sum),
                        color = MaterialTheme.colorScheme.onSurface,
                        style = risoNumStyle(sizeSp = 14f, color = MaterialTheme.colorScheme.onSurface)
                    )
                }
            }
    }
}

@Composable
private fun WeekBars(last7: List<Long>) {
    var selectedIndex by remember { mutableStateOf<Int?>(null) }
    val reducedMotion = LocalReducedMotion.current
    val max = (last7.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val dayLabels = remember {
        val cal = Calendar.getInstance()
        val fmt = SimpleDateFormat("EEE", Locale.getDefault())
        (0..6).map { back ->
            cal.timeInMillis = System.currentTimeMillis() - (6 - back) * 86_400_000L
            if (back == 6) "Today" else fmt.format(cal.time).take(2)
        }
    }
    // Press-reveal state + peak-day derivation: the same numbers,
    // disaggregated — peak day and its share of the week's spend.
    var reveal by remember { mutableStateOf(false) }
    val weekTotal = last7.sum()
    val peakIndex = last7.indexOf(last7.maxOrNull() ?: 0L).coerceAtLeast(0)
    val peakPct = if (weekTotal > 0) (last7[peakIndex] * 100 / weekTotal).toInt() else 0

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "YOUR DAILY RHYTHM",
                color = risoSoftInkColor(),
                style = risoLabelStyle(risoSoftInkColor())
            )
            Surface(
                shape = CornerRisoChip,
                color = if (selectedIndex != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                border = BorderStroke(1.2.dp, if (selectedIndex != null) risoStrokeColor() else risoStrokeColor().copy(alpha = 0.6f))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    val activeIdx = selectedIndex ?: 6
                    Text(
                        "${dayLabels[activeIdx]} · ",
                        color = if (selectedIndex != null) RisoInk else risoSoftInkColor(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                    RollingRupeeText(
                        targetMinor = last7.getOrElse(activeIdx) { 0L },
                        color = if (selectedIndex != null) RisoInk else MaterialTheme.colorScheme.onSurface,
                        style = TextStyle(
                            fontFamily = AppFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            last7.forEachIndexed { i, v ->
                WeekBar(
                    value = v,
                    max = max,
                    label = dayLabels[i],
                    isToday = i == 6,
                    selected = selectedIndex == i,
                    onTap = { selectedIndex = if (selectedIndex == i) null else i },
                    onHold = { reveal = !reveal },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        // Press-reveal (§45 surprise): long-pressing any bar toggles a
        // one-line breakdown of the same numbers. Toggle rather than
        // hold-to-reveal keeps it accessible: long-press maps to an
        // accessibility custom action. My design decision (not in M3):
        // day-level detail only; per-merchant stays in History.
        AnimatedVisibility(
            visible = reveal && weekTotal > 0,
            enter = if (reducedMotion)
                fadeIn(animationSpec = M3SnapFloat) +
                    expandVertically(animationSpec = M3SnapSize)
            else
                fadeIn(animationSpec = M3EffectsSpringFloat) +
                    expandVertically(animationSpec = M3DefaultSpatialSpringSize),
            exit = if (reducedMotion)
                fadeOut(animationSpec = M3SnapFloat) +
                    shrinkVertically(animationSpec = M3SnapSize)
            else
                fadeOut(animationSpec = M3EffectsSpringFloat) +
                    shrinkVertically(animationSpec = M3DefaultSpatialSpringSize)
        ) {
            Text(
                "Peak ${dayLabels[peakIndex]} · ${formatRs(last7[peakIndex])} · $peakPct% of this week's spend",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum"),
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WeekBar(
    value: Long,
    max: Long,
    label: String,
    isToday: Boolean,
    selected: Boolean,
    onTap: () -> Unit,
    onHold: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Keyed child (engineer review): these two springs restart only when
    // this bar's own inputs change, not on every parent recompose.
    // Geometry rides the fast spatial spring (bounces);
    // color rides the effects spring (never overshoots).
    // Reduced motion: both snap (ITEM 4).
    val reducedMotion = LocalReducedMotion.current
    val h = (10 + 36 * value.toFloat() / max.toFloat()).dp
    val animatedH by animateDpAsState(
        targetValue = h,
        animationSpec = if (reducedMotion) M3SnapDp else M3SpatialSpringDp,
        label = "weekBarHeight"
    )
    val barTarget = when {
        selected -> MaterialTheme.colorScheme.onSurface
        isToday -> MaterialTheme.colorScheme.primary
        value > 0 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val animatedBar by animateColorAsState(
        targetValue = barTarget,
        animationSpec = if (reducedMotion) M3SnapColor else M3EffectsSpringColor,
        label = "weekBarColor"
    )
    val trackColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.surfaceContainerLowest else Color.Transparent,
        animationSpec = if (reducedMotion) M3SnapColor else M3EffectsSpringColor,
        label = "weekBarTrack"
    )
    val labelPillColor by animateColorAsState(
        targetValue = if (selected || isToday) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = if (reducedMotion) M3SnapColor else M3EffectsSpringColor,
        label = "weekBarLabelPill"
    )
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    Column(
        modifier = modifier
            .clip(PillCorner)
            .background(trackColor)
            .combinedClickable(
                onClick = {
                    performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                    onTap()
                },
                onLongClick = onHold,
                onClickLabel = "Show amount",
                onLongClickLabel = "Show week detail"
            )
            .padding(vertical = 6.dp, horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .width(18.dp)
                    .height(animatedH)
                    .clip(PillCorner)
                    .background(animatedBar)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(PillCorner)
                .background(labelPillColor)
                .padding(horizontal = if (selected || isToday) 7.dp else 2.dp, vertical = 2.dp)
        ) {
            Text(
                label,
                color = if (selected || isToday) RisoInk else risoSoftInkColor(),
                fontSize = 10.sp,
                fontWeight = if (selected || isToday) FontWeight.Bold else FontWeight.Medium,
                style = TextStyle(fontFamily = AppFontFamily),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun NoTargetCard(onSet: () -> Unit) {
    val stroke = risoStrokeColor()
    val shadow = risoShadowColor()
    val softInk = risoSoftInkColor()
    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(2.dp, stroke),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .risoHardShadow(offset = 4.dp, shadowColor = shadow, radius = 6.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CornerRisoChip,
                    color = MaterialTheme.colorScheme.primary,
                    border = BorderStroke(1.5.dp, stroke)
                ) {
                    Text(
                        "MONTHLY SPEND TARGET",
                        color = RisoInk,
                        style = risoLabelStyle(RisoInk),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                RisoRegistrationMark(color = softInk, sizeDp = 14.dp)
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                "What is your monthly limit?",
                color = MaterialTheme.colorScheme.onSurface,
                style = displayTitle()
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "One number powers safe-per-day pacing and alerts.",
                color = softInk,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                style = TextStyle(fontFamily = AppFontFamily)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .clip(CornerRisoChip)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .border(1.5.dp, stroke, CornerRisoChip)
                    .risoHalftone(
                        progress = 0.25f,
                        dotColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDarkPaper()) 0.7f else 0.9f),
                        dotSpacing = 5.dp,
                        maxDotRadius = 1.8.dp
                    )
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onSet,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = RisoInk
                ),
                shape = CornerRisoCard,
                border = BorderStroke(2.dp, stroke),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .risoHardShadow(offset = 3.dp, shadowColor = shadow, radius = 6.dp)
            ) {
                Text("SET MONTHLY TARGET", style = risoLabelStyle(RisoInk).copy(fontSize = 11.sp))
            }
        }
    }
}

@Composable
private fun ReviewNudgeRow(count: Int, onReview: () -> Unit) {
    val stroke = risoStrokeColor()
    val softInk = risoSoftInkColor()
    val darkPaper = isDarkPaper()
    Surface(
        shape = CornerRisoCard,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(2.dp, stroke),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .risoHardShadow(
                offset = 3.dp,
                shadowColor = RisoPink.copy(alpha = if (darkPaper) 0.7f else 0.55f),
                radius = 6.dp
            )
            .clickable(role = Role.Button, onClick = onReview)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RisoStampBadge(
                text = "$count TO REVIEW",
                color = RisoPink,
                angleDegrees = -2f
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "$count auto-tag${if (count == 1) "" else "s"} need${if (count == 1) "s" else ""} review",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = AppFontFamily)
                )
                Text(
                    "Confirm or re-tag in seconds",
                    color = softInk,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = AppFontFamily)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = "Open review queue",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun SmartMoveCard(
    move: ExpenseViewModel.SmartMove,
    onAct: () -> Unit,
    onDismiss: () -> Unit
) {
    val stroke = risoStrokeColor()
    val shadow = risoShadowColor()
    val darkPaper = isDarkPaper()
    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        border = BorderStroke(2.dp, stroke),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .risoHardShadow(
                offset = 4.dp,
                shadowColor = RisoBlue.copy(alpha = if (darkPaper) 0.78f else 0.9f),
                radius = 6.dp
            )
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f).padding(top = 4.dp)) {
                    Text(
                        "SMART MOVE · ${move.eyebrow}",
                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                        style = risoLabelStyle(MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        move.body,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss smart move",
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Box(modifier = Modifier.padding(end = 8.dp)) {
                Button(
                    onClick = onAct,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = RisoInk
                    ),
                    shape = CornerRisoCard,
                    border = BorderStroke(2.dp, stroke),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .risoHardShadow(offset = 3.dp, shadowColor = shadow, radius = 6.dp)
                ) {
                    Text(
                        move.cta.uppercase(Locale.getDefault()),
                        style = risoLabelStyle(RisoInk).copy(fontSize = 11.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PastMonthSummaryCard(
    monthLabel: String,
    target: Long,
    incomeMinor: Long,
    expenseMinor: Long,
    ov: ExpenseViewModel.MonthOverview
) {
    val stroke = risoStrokeColor()
    val shadow = risoShadowColor()
    val softInk = risoSoftInkColor()
    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(2.dp, stroke),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .risoHardShadow(offset = 4.dp, shadowColor = shadow, radius = 6.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "SUMMARY · ${monthLabel.uppercase(Locale.getDefault())}",
                    color = softInk,
                    style = risoLabelStyle(softInk),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (target > 0) {
                    val under = expenseMinor <= target
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = CornerRisoChip,
                        color = if (under) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(
                            1.5.dp,
                            if (under) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text(
                            if (under) "UNDER" else "OVER",
                            color = if (under) MaterialTheme.colorScheme.onSecondaryContainer
                            else MaterialTheme.colorScheme.onErrorContainer,
                            style = risoLabelStyle(
                                if (under) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onErrorContainer
                            ),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val numeralSp = fittedNumeralSp(
                    availableWidthDp = maxWidth.value,
                    glyphCount = formatRs(expenseMinor).length,
                    minSp = 28f,
                    maxSp = 42f
                )
                Text(
                    formatRs(expenseMinor),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = heroNumeralScaled(numeralSp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            val summaryCaption = if (target > 0) {
                if (expenseMinor <= target) {
                    "Saved ${formatRs(target - expenseMinor)} under ${formatRs(target)} target"
                } else {
                    "Exceeded ${formatRs(target)} target by ${formatRs(expenseMinor - target)}"
                }
            } else {
                "Total month expenditure"
            }
            Text(
                summaryCaption,
                color = if (target > 0 && expenseMinor > target) MaterialTheme.colorScheme.error else softInk,
                fontSize = 13.sp,
                style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
            )
            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = stroke.copy(alpha = 0.28f), thickness = 1.dp)
            Spacer(modifier = Modifier.height(14.dp))
            val netSavings = incomeMinor - expenseMinor
            // Stacked stat columns keep all 3 amounts unclipped at 384dp.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CompactSummaryStat(
                    label = "INCOME",
                    amount = formatRs(incomeMinor),
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f)
                )
                CompactSummaryStat(
                    label = "SPENT",
                    amount = formatRs(expenseMinor),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                CompactSummaryStat(
                    label = if (netSavings >= 0) "NET SAVED" else "DEFICIT",
                    amount = formatRs(kotlin.math.abs(netSavings)),
                    tint = if (netSavings >= 0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun CompactSummaryStat(
    label: String,
    amount: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            label,
            color = risoSoftInkColor(),
            style = risoLabelStyle(risoSoftInkColor()),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            amount,
            color = tint,
            style = risoNumStyle(sizeSp = 15f, color = tint),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun DaySeparator(day: Long, total: Long) {
    val now = System.currentTimeMillis()
    val isCurrentYear = Calendar.getInstance().get(Calendar.YEAR) == Calendar.getInstance().apply { timeInMillis = day }.get(Calendar.YEAR)
    val label = when (day) {
        startOfDay(now) -> "TODAY"
        startOfDay(now) - 86_400_000L -> "YESTERDAY"
        else -> {
            val pattern = if (isCurrentYear) "d MMM" else "d MMM yyyy"
            SimpleDateFormat(pattern, Locale.getDefault()).format(Date(day)).uppercase(Locale.getDefault())
        }
    }
    val softInk = risoSoftInkColor()
    val stroke = risoStrokeColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CornerExtraSmall)
                .background(if (day == startOfDay(now)) MaterialTheme.colorScheme.primary else stroke.copy(alpha = 0.6f))
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            label,
            color = softInk,
            style = risoLabelStyle(softInk),
            maxLines = 1
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.5.dp)
                .background(stroke.copy(alpha = 0.3f))
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            formatRs(total),
            color = MaterialTheme.colorScheme.onSurface,
            style = risoNumStyle(sizeSp = 14f, color = MaterialTheme.colorScheme.onSurface),
            maxLines = 1
        )
    }
}

@Composable
private fun FeedRow(tx: Transaction, onConfirm: () -> Unit) {
    val softInk = risoSoftInkColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(
                onClickLabel = if (!tx.reviewed && !tx.isIncome) "Mark reviewed" else null,
                onClick = {
                    if (!tx.reviewed && !tx.isIncome) onConfirm()
                }
            )
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MerchantTile(category = tx.category, sizeDp = 40, merchantName = tx.shortTitle())
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tx.shortTitle(),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = AppFontFamily),
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!tx.reviewed && !tx.isIncome) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CornerFull)
                            .background(MaterialTheme.colorScheme.error)
                            .semantics { contentDescription = "Unreviewed" }
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(tx.timestamp)) +
                        " · " + tx.category,
                    color = softInk,
                    style = risoLabelStyle(softInk),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (tx.autoTagged && !tx.reviewed) {
                    Spacer(modifier = Modifier.width(6.dp))
                    AutoBadge(tx.category)
                }
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            (if (tx.isIncome) "+" else "−") + formatRs(tx.amountMinor),
            color = if (tx.isIncome) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
            style = risoNumStyle(
                sizeSp = 15f,
                color = if (tx.isIncome) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
            ),
            maxLines = 1
        )
    }
}

@Composable
fun TargetDialog(initial: Long, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    var text by remember {
        mutableStateOf(
            if (initial > 0) java.math.BigDecimal.valueOf(initial, 2).toPlainString() else ""
        )
    }
    val inputError = text.isBlank() || parseRupees(text) == null
    val stroke = risoStrokeColor()
    val shadow = risoShadowColor()
    val softInk = risoSoftInkColor()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = CornerRisoCard,
        modifier = Modifier
            .border(2.dp, stroke, CornerRisoCard)
            .risoHardShadow(offset = 4.dp, shadowColor = shadow, radius = 6.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "MONTHLY TARGET",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = risoTitleStyle(MaterialTheme.colorScheme.onSurface)
                )
                RisoRegistrationMark(color = softInk, sizeDp = 14.dp)
            }
        },
        text = {
            Column {
                Text(
                    "Set your overall spending ceiling for the month.",
                    color = softInk,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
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
                    prefix = {
                        Text(
                            "₹ ",
                            color = softInk,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFamily = DisplayFontFamily)
                        )
                    },
                    placeholder = {
                        Text(
                            "e.g. 50000",
                            color = softInk.copy(alpha = 0.7f),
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
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    disabledContentColor = softInk
                ),
                border = BorderStroke(2.dp, if (inputError) stroke.copy(alpha = 0.4f) else stroke),
                shape = CornerRisoCard,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .then(
                        if (!inputError) Modifier.risoHardShadow(offset = 2.dp, shadowColor = shadow, radius = 6.dp)
                        else Modifier
                    )
            ) {
                Text(
                    "SAVE TARGET",
                    style = risoLabelStyle(if (inputError) softInk else RisoInk)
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
