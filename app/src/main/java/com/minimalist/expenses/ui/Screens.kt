package com.minimalist.expenses.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.minimalist.expenses.R
import com.minimalist.expenses.ai.ModelManager
import com.minimalist.expenses.data.Categories
import com.minimalist.expenses.data.MerchantRule
import com.minimalist.expenses.data.SplitBill
import com.minimalist.expenses.data.SplitShare
import com.minimalist.expenses.data.formatRs
import com.minimalist.expenses.data.formatRsExact
import com.minimalist.expenses.data.parseRupees
import com.minimalist.expenses.data.startOfDay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Full-screen overlays that sit above the tab shell. Saveable state, so the
 * open overlay survives a configuration change.
 */
private enum class Overlay { NONE, ADD_EXPENSE, ADD_INCOME }

// ---------------------------------------------------------------------------
// Shared theme-aware Riso helpers (local to Screens.kt)
// ---------------------------------------------------------------------------

/** Picks dark carbon ink or crisp white for readable contrast on any spot-ink fill. */
private fun onSpotInk(fill: Color): Color = if (fill.luminance() > 0.18f) RisoInk else Color.White

/**
 * Draws crisp structural border strokes only on the requested edges, so
 * full-bleed bands, bottom bars, and side rails don't double-border screen edges.
 */
private fun Modifier.risoEdgeBorder(
    top: Boolean = false,
    bottom: Boolean = false,
    end: Boolean = false,
    color: Color,
    width: Dp = 2.dp
): Modifier = this.drawBehind {
    val px = width.toPx()
    val half = px / 2f
    if (top) {
        drawLine(color, start = Offset(0f, half), end = Offset(size.width, half), strokeWidth = px)
    }
    if (bottom) {
        drawLine(color, start = Offset(0f, size.height - half), end = Offset(size.width, size.height - half), strokeWidth = px)
    }
    if (end) {
        drawLine(color, start = Offset(size.width - half, 0f), end = Offset(size.width - half, size.height), strokeWidth = px)
    }
}

@Composable
private fun risoSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = RisoInk,
    checkedTrackColor = MaterialTheme.colorScheme.primary,
    checkedBorderColor = RisoInk,
    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    uncheckedBorderColor = risoStrokeColor()
)

@Composable
private fun SectionEyebrow(label: String, accentColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .border(1.dp, risoStrokeColor(), CornerRisoChip)
                .clip(CornerRisoChip)
                .background(accentColor)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            color = risoSoftInkColor(),
            style = risoLabelStyle(risoSoftInkColor())
        )
    }
}

@Composable
private fun SettingsIconBadge(
    icon: ImageVector,
    tint: Color,
    containerColor: Color,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .border(1.5.dp, borderColor, CornerRisoChip)
            .clip(CornerRisoChip)
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}

// ---------------------------------------------------------------------------
// Root shell & Navigation
// ---------------------------------------------------------------------------

@Composable
fun ExpenseRoot(viewModel: ExpenseViewModel) {
    val tab by viewModel.tab.collectAsState()
    // Saveable: the Add sheet and the review route survive rotation (and any
    // later process restore) instead of dropping the user back on Home.
    var overlay by rememberSaveable { mutableStateOf(Overlay.NONE) }
    var showReview by rememberSaveable { mutableStateOf(false) }
    var showInsights by rememberSaveable { mutableStateOf(false) }
    var tourVisible by rememberSaveable { mutableStateOf(false) }
    val queue by viewModel.reviewQueue.collectAsState()

    // First-run decision, resolved ONCE from persisted + database state rather
    // than from live flows: the flows are seeded empty (and `monthlyTargetMinor`
    // seeded 0) before Room/DataStore emit, so a flow-derived gate both misfires
    // at startup and — worse — flips back mid-tour.
    LaunchedEffect(Unit) {
        if (viewModel.onboardingDone.first()) return@LaunchedEffect
        val target = viewModel.monthlyTargetMinor.first()
        val hasData = viewModel.hasAnyTransaction()
        tourVisible = target == 0L && !hasData
        if (!tourVisible) viewModel.setOnboardingDone()
    }
    BackHandler(enabled = overlay != Overlay.NONE) { overlay = Overlay.NONE }
    BackHandler(enabled = showReview) { showReview = false }
    BackHandler(enabled = showInsights) { showInsights = false }

    val reducedMotion = rememberReducedMotion()
    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            // From M3 (layout.md): navigation adapts to breakpoints; region
            // roles stay constant across phone and tablet.
            // My design decision (not in M3): 840dp switch point, 80dp rail,
            // rail FAB opens Add expense.
            val wide = maxWidth >= 840.dp
            if (tourVisible) {
                OnboardingScreen(viewModel, onFinished = { tourVisible = false })
            } else if (showReview) {
                ReviewScreen(viewModel, onClose = { showReview = false })
            } else if (showInsights) {
                InsightsScreen(
                    viewModel = viewModel,
                    onOpenCategoryHistory = { cat ->
                        showInsights = false
                        viewModel.setHistoryFilter(cat)
                        viewModel.openTab(Tab.HISTORY)
                    },
                    onOpenMerchantHistory = { merch ->
                        showInsights = false
                        viewModel.setHistoryQuery(merch)
                        viewModel.setHistoryFilter("All")
                        viewModel.openTab(Tab.HISTORY)
                    },
                    onOpenReview = {
                        showInsights = false
                        showReview = true
                    },
                    onClose = { showInsights = false }
                )
            } else if (overlay == Overlay.NONE) {
                if (wide) {
                    Row(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                        RailNav(
                            tab = tab,
                            reviewCount = queue.size,
                            onTab = viewModel::openTab,
                            onAdd = { overlay = Overlay.ADD_EXPENSE }
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            when (tab) {
                                Tab.HOME -> HomeV3Screen(
                                    viewModel,
                                    onAddExpense = { overlay = Overlay.ADD_EXPENSE },
                                    onAddIncome = { overlay = Overlay.ADD_INCOME },
                                    onOpenReview = { showReview = true },
                                    onOpenInsights = { showInsights = true }
                                )
                                Tab.HISTORY -> HistoryScreen(viewModel, onOpenReview = { showReview = true }, onOpenMore = { viewModel.openTab(Tab.MORE) })
                                Tab.BUDGET -> BudgetScreen(
                                    viewModel,
                                    onOpenCategoryHistory = { cat ->
                                        viewModel.setHistoryFilter(cat)
                                        viewModel.openTab(Tab.HISTORY)
                                    },
                                    onOpenInsights = { showInsights = true }
                                )
                                Tab.SPLIT -> SplitScreen(viewModel)
                                Tab.MORE -> MoreScreen(viewModel)
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            when (tab) {
                                Tab.HOME -> HomeV3Screen(
                                    viewModel,
                                    onAddExpense = { overlay = Overlay.ADD_EXPENSE },
                                    onAddIncome = { overlay = Overlay.ADD_INCOME },
                                    onOpenReview = { showReview = true },
                                    onOpenInsights = { showInsights = true }
                                )
                                Tab.HISTORY -> HistoryScreen(viewModel, onOpenReview = { showReview = true }, onOpenMore = { viewModel.openTab(Tab.MORE) })
                                Tab.BUDGET -> BudgetScreen(
                                    viewModel,
                                    onOpenCategoryHistory = { cat ->
                                        viewModel.setHistoryFilter(cat)
                                        viewModel.openTab(Tab.HISTORY)
                                    },
                                    onOpenInsights = { showInsights = true }
                                )
                                Tab.SPLIT -> SplitScreen(viewModel)
                                Tab.MORE -> MoreScreen(viewModel)
                            }
                        }
                        BottomTabs(
                            tab = tab,
                            reviewCount = queue.size,
                            onTab = viewModel::openTab
                        )
                    }
                }
            } else {
                AddScreen(
                    viewModel = viewModel,
                    isIncome = overlay == Overlay.ADD_INCOME,
                    onClose = { overlay = Overlay.NONE }
                )
            }
        }

        val notice by viewModel.overBudgetNotice.collectAsState()
        LaunchedEffect(notice) {
            if (notice != null) {
                viewModel.toast(notice!!)
                viewModel.consumeNotice()
            }
        }
    }
}

private data class NavItem(
    val tab: Tab,
    val label: String,
    // Signature-set destination (docs/drawable-mapping.md) where one exists;
    // otherwise the conventional Material utility icon. Exactly one is set.
    val iconRes: Int? = null,
    val iconVector: ImageVector? = null,
    val badge: Int = 0
)

/** Renders a [NavItem] icon, preserving active/inactive runtime tinting. */
@Composable
private fun NavIcon(item: NavItem, tint: Color, size: Dp = 23.dp) {
    if (item.iconRes != null) {
        Icon(
            painter = painterResource(item.iconRes),
            contentDescription = item.label,
            tint = tint,
            modifier = Modifier.size(size)
        )
    } else if (item.iconVector != null) {
        Icon(
            imageVector = item.iconVector,
            contentDescription = item.label,
            tint = tint,
            modifier = Modifier.size(size)
        )
    }
}

@Composable
private fun ReviewCountBadge(count: Int, modifier: Modifier = Modifier) {
    val label = if (count > 99) "99+" else "$count"
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 16.dp)
            .border(1.5.dp, RisoInk, CornerRisoChip)
            .clip(CornerRisoChip)
            .background(RisoPink)
            .padding(horizontal = 4.dp, vertical = 1.dp)
    ) {
        Text(
            text = label,
            color = RisoInk,
            fontSize = 9.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.Black,
            style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum"),
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun BottomTabs(tab: Tab, reviewCount: Int = 0, onTab: (Tab) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    val stroke = risoStrokeColor()
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = CornerNone,
        modifier = Modifier
            .fillMaxWidth()
            .risoEdgeBorder(top = true, color = stroke, width = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .heightIn(min = 74.dp)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val tabs = listOf(
                NavItem(Tab.HOME, "Home", iconRes = R.drawable.ic_sig_home),
                NavItem(Tab.HISTORY, "Activity", iconRes = R.drawable.ic_sig_expenses, badge = reviewCount),
                NavItem(Tab.BUDGET, "Budgets", iconRes = R.drawable.ic_sig_budget),
                NavItem(Tab.SPLIT, "Split", iconVector = Icons.AutoMirrored.Rounded.CallSplit),
                NavItem(Tab.MORE, "More", iconVector = Icons.Rounded.Tune)
            )
            for (item in tabs) {
                NavTab(
                    item = item,
                    active = item.tab == tab,
                    onTab = {
                        performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                        onTab(item.tab)
                    }
                )
            }
        }
    }
}

@Composable
private fun RowScope.NavTab(item: NavItem, active: Boolean, onTab: () -> Unit) {
    val reducedMotion = LocalReducedMotion.current
    val stroke = risoStrokeColor()
    val shadow = risoShadowColor()
    val indicator by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        animationSpec = if (reducedMotion) M3SnapColor else M3EffectsSpringColor,
        label = "navIndicator"
    )
    // From M3 (navigation.md): active label uses `secondary` + bold weight.
    val labelColor by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = if (reducedMotion) M3SnapColor else M3EffectsSpringColor,
        label = "navLabel"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 56.dp)
            .clip(CornerRisoChip)
            .clickable { onTab() }
            .padding(vertical = 4.dp, horizontal = 2.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(56.dp)
                .height(32.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .width(52.dp)
                    .height(30.dp)
                    .then(
                        if (active) {
                            Modifier
                                .risoHardShadow(offset = 2.dp, shadowColor = shadow, radius = 4.dp)
                                .border(1.5.dp, stroke, CornerRisoChip)
                        } else Modifier
                    )
                    .clip(CornerRisoChip)
                    .background(indicator)
            ) {
                NavIcon(
                    item = item,
                    tint = if (active) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    size = if (active) 22.dp else 21.dp
                )
            }
            if (item.badge > 0) {
                ReviewCountBadge(
                    count = item.badge,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 2.dp, y = (-3).dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = item.label.uppercase(Locale.getDefault()),
            color = labelColor,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = if (active) FontWeight.Black else FontWeight.SemiBold,
            style = TextStyle(fontFamily = AppFontFamily, letterSpacing = 0.05.em),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RailNav(tab: Tab, reviewCount: Int = 0, onTab: (Tab) -> Unit, onAdd: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    val stroke = risoStrokeColor()
    val shadow = risoShadowColor()
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = CornerNone,
        modifier = Modifier
            .fillMaxHeight()
            .risoEdgeBorder(end = true, color = stroke, width = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .width(82.dp)
                .navigationBarsPadding()
                .padding(vertical = 14.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Primary spot-ink FAB (bright yellow fill keeps RisoInk border/icon).
            Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = CircleShape,
                border = BorderStroke(2.dp, RisoInk),
                modifier = Modifier
                    .size(56.dp)
                    .risoHardShadow(offset = 3.dp, shadowColor = shadow, radius = 28.dp)
                    .clip(CircleShape)
                    .clickable {
                        performHaptic(haptics, HapticKind.CONFIRM, feedback.hapticsEnabled)
                        onAdd()
                    }
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Add expense",
                        tint = RisoInk,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
            val railTabs = listOf(
                NavItem(Tab.HOME, "Home", iconRes = R.drawable.ic_sig_home),
                NavItem(Tab.HISTORY, "Activity", iconRes = R.drawable.ic_sig_expenses, badge = reviewCount),
                NavItem(Tab.BUDGET, "Budgets", iconRes = R.drawable.ic_sig_budget),
                NavItem(Tab.SPLIT, "Split", iconVector = Icons.AutoMirrored.Rounded.CallSplit),
                NavItem(Tab.MORE, "More", iconVector = Icons.Rounded.Tune)
            )
            for (item in railTabs) {
                val active = item.tab == tab
                val reducedMotion = LocalReducedMotion.current
                val indicator by animateColorAsState(
                    targetValue = if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    animationSpec = if (reducedMotion) M3SnapColor else M3EffectsSpringColor,
                    label = "railIndicator"
                )
                val labelColor by animateColorAsState(
                    targetValue = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = if (reducedMotion) M3SnapColor else M3EffectsSpringColor,
                    label = "railLabel"
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .clip(CornerRisoChip)
                        .clickable {
                            performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                            onTab(item.tab)
                        }
                        .padding(vertical = 6.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .width(56.dp)
                            .height(32.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .width(52.dp)
                                .height(30.dp)
                                .then(
                                    if (active) {
                                        Modifier
                                            .risoHardShadow(offset = 2.dp, shadowColor = shadow, radius = 4.dp)
                                            .border(1.5.dp, stroke, CornerRisoChip)
                                    } else Modifier
                                )
                                .clip(CornerRisoChip)
                                .background(indicator)
                        ) {
                            NavIcon(
                                item = item,
                                tint = if (active) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                size = if (active) 22.dp else 21.dp
                            )
                        }
                        if (item.badge > 0) {
                            ReviewCountBadge(
                                count = item.badge,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 2.dp, y = (-3).dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = item.label.uppercase(Locale.getDefault()),
                        color = labelColor,
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        fontWeight = if (active) FontWeight.Black else FontWeight.SemiBold,
                        style = TextStyle(fontFamily = AppFontFamily, letterSpacing = 0.05.em),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Add Transaction Sheet (Full-bleed header + Sticky Save Bar)
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddScreen(viewModel: ExpenseViewModel, isIncome: Boolean, onClose: () -> Unit) {
    var amount by remember { mutableStateOf("") }
    var income by remember { mutableStateOf(isIncome) }
    var category by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    var selectedDateMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var error by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    val stroke = risoStrokeColor()
    val shadow = risoShadowColor()
    val softInk = risoSoftInkColor()
    val cats = if (income) Categories.INCOME
    else Categories.EXPENSE.filter { it != Categories.TRANSFER }

    // Spend = primary gold (NOT error red!), Income = emerald spot ink.
    val modeFill = if (income) RisoIncome else MaterialTheme.colorScheme.primary
    val modeOnFill = if (income) Color.White else RisoInk

    fun addQuickAmount(delta: Long) {
        val current = parseRupees(amount) ?: 0L
        val next = (current + delta * 100).coerceAtLeast(0L)
        val rupees = next / 100
        val paise = next % 100
        amount = if (paise == 0L) "$rupees" else "$rupees.${paise.toString().padStart(2, '0')}"
        error = null
        performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
    }

    fun submit() {
        val minor = parseRupees(amount)
        when {
            minor == null || minor <= 0 -> {
                error = "Enter a valid amount."
                performHaptic(haptics, HapticKind.NUDGE, feedback.hapticsEnabled)
            }
            category == null -> {
                error = "Pick a category."
                performHaptic(haptics, HapticKind.NUDGE, feedback.hapticsEnabled)
            }
            else -> {
                performHaptic(haptics, HapticKind.CONFIRM, feedback.hapticsEnabled)
                scope.launch {
                    performSound(context, SoundCue.CONFIRM, feedback.soundEnabled)
                }
                viewModel.addTransaction(
                    amountMinor = minor,
                    isIncome = income,
                    category = category!!,
                    note = note,
                    timestamp = selectedDateMillis
                ) {
                    onClose()
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .imePadding()
    ) {
        // Full-bleed crisp header band
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .risoEdgeBorder(bottom = true, color = stroke, width = 2.dp)
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .border(1.5.dp, RisoInk, CornerRisoChip)
                            .clip(CornerRisoChip)
                            .background(modeFill),
                        contentAlignment = Alignment.Center
                    ) {
                        RisoRegistrationMark(color = modeOnFill, size = 16.dp)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (income) "LOG ENTRY · CREDIT" else "LOG ENTRY · DEBIT",
                            color = softInk,
                            style = risoLabelStyle(softInk)
                        )
                        Text(
                            text = if (income) "NEW INCOME" else "NEW EXPENSE",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = risoTitleStyle(MaterialTheme.colorScheme.onSurface),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .border(2.dp, stroke, CornerRisoChip)
                            .clip(CornerRisoChip)
                            .background(MaterialTheme.colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // Scrollable form body
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            // Expense / Income tactile segmented selector (primary gold vs emerald)
            val expenseBg by animateColorAsState(
                targetValue = if (!income) MaterialTheme.colorScheme.primary else Color.Transparent,
                animationSpec = if (reducedMotion) M3SnapColor else M3EffectsSpringColor,
                label = "expenseSeg"
            )
            val incomeBg by animateColorAsState(
                targetValue = if (income) RisoIncome else Color.Transparent,
                animationSpec = if (reducedMotion) M3SnapColor else M3EffectsSpringColor,
                label = "incomeSeg"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .risoHardShadow(offset = 3.dp, shadowColor = shadow, radius = 6.dp)
                    .border(2.dp, stroke, CornerRisoCard)
                    .clip(CornerRisoCard)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .then(if (!income) Modifier.border(1.5.dp, RisoInk, CornerRisoChip) else Modifier)
                        .clip(CornerRisoChip)
                        .background(expenseBg)
                        .clickable {
                            if (income) {
                                income = false
                                category = null
                                error = null
                                performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                            }
                        }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (!income) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            tint = RisoInk,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        "EXPENSE",
                        color = if (!income) RisoInk else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = risoLabelStyle(if (!income) RisoInk else MaterialTheme.colorScheme.onSurfaceVariant),
                        maxLines = 1
                    )
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .then(if (income) Modifier.border(1.5.dp, RisoInk, CornerRisoChip) else Modifier)
                        .clip(CornerRisoChip)
                        .background(incomeBg)
                        .clickable {
                            if (!income) {
                                income = true
                                category = null
                                error = null
                                performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                            }
                        }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (income) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        "INCOME",
                        color = if (income) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = risoLabelStyle(if (income) Color.White else MaterialTheme.colorScheme.onSurfaceVariant),
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Prominent Fraunces Amount Card
            Card(
                shape = CornerRisoCard,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(2.dp, stroke),
                modifier = Modifier
                    .fillMaxWidth()
                    .risoHardShadow(offset = 4.dp, shadowColor = shadow, radius = 6.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "AMOUNT (INR)",
                            color = softInk,
                            style = risoLabelStyle(softInk)
                        )
                        if (category != null) {
                            val cColor = categoryColor(category!!)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .border(1.5.dp, cColor, CornerRisoChip)
                                    .clip(CornerRisoChip)
                                    .background(cColor.copy(alpha = 0.16f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Icon(
                                    painter = painterResource(categoryIcon(category!!)),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    category!!.uppercase(Locale.getDefault()),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black,
                                    style = TextStyle(fontFamily = AppFontFamily, letterSpacing = 0.08.em),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val inputSp = if (maxWidth < 300.dp) 34f else 40f
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "₹",
                                color = if (income) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                                fontSize = inputSp.sp,
                                lineHeight = (inputSp + 6).sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            OutlinedTextField(
                                value = amount,
                                onValueChange = {
                                    if (it.length <= 12) {
                                        amount = it.filter { c -> c.isDigit() || c == '.' }
                                        error = null
                                    }
                                },
                                placeholder = {
                                    Text(
                                        "0.00",
                                        color = softInk.copy(alpha = 0.6f),
                                        fontSize = inputSp.sp,
                                        lineHeight = (inputSp + 6).sp,
                                        fontWeight = FontWeight.Medium,
                                        style = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum")
                                    )
                                },
                                textStyle = TextStyle(
                                    fontFamily = DisplayFontFamily,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = inputSp.sp,
                                    lineHeight = (inputSp + 6).sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                ),
                                singleLine = true,
                                shape = CornerRisoChip,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                                colors = fieldColors(),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    // Quick Increment Pills (balanced for 384dp widths)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(100L, 500L, 1000L, 2000L).forEach { delta ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = CornerRisoChip,
                                border = BorderStroke(1.5.dp, stroke),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .clip(CornerRisoChip)
                                    .clickable { addQuickAmount(delta) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        "+₹$delta",
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        style = TextStyle(
                                            fontFamily = AppFontFamily,
                                            fontFeatureSettings = "tnum",
                                            letterSpacing = 0.02.em
                                        ),
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            SectionEyebrow("DATE", accentColor = modeFill)
            Spacer(modifier = Modifier.height(8.dp))

            val now = System.currentTimeMillis()
            val todayStart = startOfDay(now)
            val selectedDayStart = startOfDay(selectedDateMillis)
            val isToday = selectedDayStart == todayStart
            val isYesterday = selectedDayStart == todayStart - 86_400_000L
            val isCustom = !isToday && !isYesterday
            val customDateLabel = remember(selectedDateMillis) {
                SimpleDateFormat("d MMM", Locale.getDefault())
                    .format(Date(selectedDateMillis))
                    .uppercase(Locale.getDefault())
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DatePill(
                    label = "TODAY",
                    selected = isToday,
                    stroke = stroke,
                    shadow = shadow,
                    modifier = Modifier.weight(1f)
                ) {
                    selectedDateMillis = System.currentTimeMillis()
                    performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                }
                DatePill(
                    label = "YESTERDAY",
                    selected = isYesterday,
                    stroke = stroke,
                    shadow = shadow,
                    modifier = Modifier.weight(1.15f)
                ) {
                    selectedDateMillis = System.currentTimeMillis() - 86_400_000L
                    performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                }
                DatePill(
                    label = if (isCustom) customDateLabel else "PICK DATE",
                    selected = isCustom,
                    stroke = stroke,
                    shadow = shadow,
                    modifier = Modifier.weight(1.1f)
                ) {
                    val cal = Calendar.getInstance().apply { timeInMillis = selectedDateMillis }
                    android.app.DatePickerDialog(
                        context,
                        { _, year, month, day ->
                            val pickedCal = Calendar.getInstance().apply {
                                set(year, month, day)
                            }
                            selectedDateMillis = pickedCal.timeInMillis
                            performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                        },
                        cal.get(Calendar.YEAR),
                        cal.get(Calendar.MONTH),
                        cal.get(Calendar.DAY_OF_MONTH)
                    ).show()
                }
            }

            Spacer(modifier = Modifier.height(22.dp))
            SectionEyebrow("CATEGORY", accentColor = modeFill)
            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                for (c in cats) {
                    val selected = category == c
                    val cColor = categoryColor(c)
                    val cIcon = categoryIcon(c)
                    val onFill = onSpotInk(cColor)
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .then(
                                if (selected) {
                                    Modifier.risoHardShadow(offset = 2.dp, shadowColor = shadow, radius = 4.dp)
                                } else Modifier
                            )
                            .border(
                                width = if (selected) 2.dp else 1.5.dp,
                                color = stroke,
                                shape = CornerRisoChip
                            )
                            .clip(CornerRisoChip)
                            .background(if (selected) cColor else MaterialTheme.colorScheme.surfaceContainer)
                            .clickable {
                                category = c
                                error = null
                                performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = onFill,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Icon(
                                painter = painterResource(cIcon),
                                contentDescription = null,
                                tint = cColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = c.uppercase(Locale.getDefault()),
                            color = if (selected) onFill else MaterialTheme.colorScheme.onSurface,
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.Black else FontWeight.ExtraBold,
                            style = TextStyle(fontFamily = AppFontFamily, letterSpacing = 0.08.em),
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionEyebrow("NOTE OR MERCHANT", accentColor = softInk)
                Text(
                    "${note.length}/60",
                    color = softInk,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { if (it.length <= 60) note = it },
                placeholder = {
                    Text(
                        "Merchant, cafe, or quick note (optional)",
                        color = softInk,
                        fontSize = 14.sp,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                },
                trailingIcon = if (note.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = { note = "" },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Clear note",
                                tint = softInk,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else null,
                textStyle = TextStyle(
                    fontFamily = AppFontFamily,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp
                ),
                singleLine = true,
                shape = CornerRisoCard,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                colors = fieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(24.dp))
        }

        // Sticky bottom Save action bar
        val parsedPreview = parseRupees(amount)
        val saveLabel = if (parsedPreview != null && parsedPreview > 0)
            "SAVE ${formatRs(parsedPreview)} ${if (income) "INCOME" else "EXPENSE"}"
        else
            if (income) "SAVE INCOME" else "SAVE EXPENSE"

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = CornerNone,
            modifier = Modifier
                .fillMaxWidth()
                .risoEdgeBorder(top = true, color = stroke, width = 2.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                error?.let { msg ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .border(1.5.dp, MaterialTheme.colorScheme.error, CornerRisoChip)
                            .clip(CornerRisoChip)
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            msg,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                    }
                }
                Button(
                    onClick = ::submit,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = modeFill,
                        contentColor = modeOnFill
                    ),
                    border = BorderStroke(2.dp, RisoInk),
                    shape = CornerRisoCard,
                    modifier = Modifier
                        .fillMaxWidth()
                        .risoHardShadow(offset = 3.dp, shadowColor = shadow, radius = 6.dp)
                        .heightIn(min = 54.dp)
                ) {
                    Text(
                        saveLabel,
                        color = modeOnFill,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                        style = TextStyle(
                            fontFamily = AppFontFamily,
                            letterSpacing = 0.08.em,
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun DatePill(
    label: String,
    selected: Boolean,
    stroke: Color,
    shadow: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = CornerRisoChip,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(if (selected) 2.dp else 1.5.dp, if (selected) RisoInk else stroke),
        modifier = modifier
            .heightIn(min = 48.dp)
            .then(if (selected) Modifier.risoHardShadow(offset = 2.dp, shadowColor = shadow, radius = 4.dp) else Modifier)
            .clip(CornerRisoChip)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
            Text(
                text = label,
                color = if (selected) RisoInk else MaterialTheme.colorScheme.onSurface,
                fontSize = 10.sp,
                fontWeight = if (selected) FontWeight.Black else FontWeight.ExtraBold,
                style = TextStyle(fontFamily = AppFontFamily, letterSpacing = 0.06.em),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun TypeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val stroke = risoStrokeColor()
    val shadow = risoShadowColor()
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .then(
                if (selected) Modifier.risoHardShadow(offset = 2.dp, shadowColor = shadow, radius = 4.dp)
                else Modifier
            )
            .border(
                width = if (selected) 2.dp else 1.5.dp,
                color = if (selected) RisoInk else stroke,
                shape = CornerRisoChip
            )
            .clip(CornerRisoChip)
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selected) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = RisoInk,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                label.uppercase(Locale.getDefault()),
                color = if (selected) RisoInk else MaterialTheme.colorScheme.onSurfaceVariant,
                style = risoLabelStyle(if (selected) RisoInk else MaterialTheme.colorScheme.onSurfaceVariant),
                maxLines = 1
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Split & Settle Screen
// ---------------------------------------------------------------------------

@Composable
private fun SplitScreen(viewModel: ExpenseViewModel) {
    val bills by viewModel.bills.collectAsState()
    var balance by remember { mutableStateOf(SplitBalance(0L, 0L)) }
    var newSplit by remember { mutableStateOf(false) }
    LaunchedEffect(bills) { balance = viewModel.splitBalance() }
    val dateFmt = remember { SimpleDateFormat("d MMM", Locale.getDefault()) }
    val stroke = risoStrokeColor()
    val shadow = risoShadowColor()
    val softInk = risoSoftInkColor()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        // Full-bleed settle balance band
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .risoEdgeBorder(bottom = true, color = stroke, width = 2.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "SPLIT & SETTLE",
                        color = softInk,
                        style = risoLabelStyle(softInk)
                    )
                    RisoRegistrationMark(color = stroke, size = 14.dp)
                }
                Spacer(modifier = Modifier.height(14.dp))

                if (balance.owedToMeMinor <= 0 && balance.iOweMinor <= 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .border(2.dp, stroke, CornerRisoChip)
                                .clip(CornerRisoChip)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = "Settled",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(
                                "All settled up",
                                color = MaterialTheme.colorScheme.onSurface,
                                style = displayTitle()
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                "No pending shares to collect or pay.",
                                color = softInk,
                                fontSize = 13.sp,
                                style = TextStyle(fontFamily = AppFontFamily)
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (balance.owedToMeMinor > 0) {
                            BalanceTile(
                                label = "OWED TO YOU",
                                amountMinor = balance.owedToMeMinor,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                stroke = stroke,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (balance.iOweMinor > 0) {
                            BalanceTile(
                                label = "YOU OWE",
                                amountMinor = balance.iOweMinor,
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                stroke = stroke,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = { newSplit = true },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = RisoInk
                ),
                border = BorderStroke(2.dp, RisoInk),
                shape = CornerRisoCard,
                modifier = Modifier
                    .fillMaxWidth()
                    .risoHardShadow(offset = 3.dp, shadowColor = shadow, radius = 6.dp)
                    .heightIn(min = 52.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = null,
                        tint = RisoInk,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "NEW SPLIT BILL",
                        color = RisoInk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Black,
                        style = TextStyle(fontFamily = AppFontFamily, letterSpacing = 0.08.em)
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))
            if (bills.isEmpty()) {
                Card(
                    shape = CornerRisoCard,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.5.dp, stroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        SettingsIconBadge(
                            icon = Icons.AutoMirrored.Rounded.CallSplit,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            borderColor = stroke
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            "No split bills yet",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Split meals, group trips, or rent evenly and track who has settled down to the paisa.",
                            color = softInk,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                    }
                }
            } else {
                SectionEyebrow("ACTIVE & PAST SPLITS (${bills.size})", accentColor = stroke)
                Spacer(modifier = Modifier.height(10.dp))
                for (bill in bills) {
                    SplitBillCard(
                        bill = bill,
                        dateLabel = dateFmt.format(Date(bill.timestamp)),
                        viewModel = viewModel
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
            Spacer(modifier = Modifier.height(28.dp))
        }
    }

    if (newSplit) {
        NewSplitDialog(
            onDismiss = { newSplit = false },
            onSave = { title, total, people, payer, paidByMe ->
                viewModel.createSplitBill(title, total, people, payer, paidByMe) {
                    newSplit = false
                }
            }
        )
    }
}

@Composable
private fun BalanceTile(
    label: String,
    amountMinor: Long,
    containerColor: Color,
    contentColor: Color,
    stroke: Color,
    modifier: Modifier = Modifier
) {
    val formatted = formatRsExact(amountMinor)
    BoxWithConstraints(
        modifier = modifier
            .border(1.5.dp, stroke, CornerRisoCard)
            .clip(CornerRisoCard)
            .background(containerColor)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        val sp = fittedNumeralSp(
            availableWidthDp = maxWidth.value,
            glyphCount = formatted.length,
            minSp = 18f,
            maxSp = 28f
        )
        Column {
            Text(
                label,
                color = contentColor,
                style = risoLabelStyle(contentColor),
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                formatted,
                color = contentColor,
                style = risoNumStyle(sp, contentColor),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SplitBillCard(bill: SplitBill, dateLabel: String, viewModel: ExpenseViewModel) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    var expanded by remember { mutableStateOf(false) }
    var shares by remember { mutableStateOf<List<SplitShare>?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val stroke = risoStrokeColor()
    val shadow = risoShadowColor()
    val softInk = risoSoftInkColor()

    LaunchedEffect(expanded, bill.id) {
        shares = if (expanded) viewModel.sharesForBill(bill.id) else null
    }

    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(2.dp, stroke),
        modifier = Modifier
            .fillMaxWidth()
            .risoHardShadow(offset = 3.dp, shadowColor = shadow, radius = 6.dp)
            .clip(CornerRisoCard)
            .clickable {
                expanded = !expanded
                performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
            }
            .animateContentSize(
                animationSpec = if (LocalReducedMotion.current) M3SnapSize
                else M3DefaultSpatialSpringSize
            )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        bill.title,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFamily = AppFontFamily),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        "Paid by ${bill.payer} · $dateLabel",
                        color = softInk,
                        fontSize = 12.sp,
                        style = TextStyle(fontFamily = AppFontFamily),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    formatRsExact(bill.totalMinor),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = risoNumStyle(18f, MaterialTheme.colorScheme.onSurface),
                    maxLines = 1
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    if (expanded) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = softInk,
                    modifier = Modifier.size(20.dp)
                )
            }

            if (expanded) {
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)
                Spacer(modifier = Modifier.height(8.dp))

                shares?.forEach { s ->
                    val settledBg = MaterialTheme.colorScheme.secondaryContainer
                    val settledFg = MaterialTheme.colorScheme.onSecondaryContainer
                    val dueBg = MaterialTheme.colorScheme.errorContainer
                    val dueFg = MaterialTheme.colorScheme.onErrorContainer

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(CornerRisoChip)
                            .clickable {
                                val becomingSettled = !s.settled
                                performHaptic(
                                    haptics,
                                    if (becomingSettled) HapticKind.CONFIRM else HapticKind.TICK,
                                    feedback.hapticsEnabled
                                )
                                scope.launch {
                                    viewModel.toggleShareSettled(s) {
                                        scope.launch {
                                            shares = viewModel.sharesForBill(bill.id)
                                        }
                                    }
                                }
                            }
                            .padding(vertical = 4.dp, horizontal = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .border(1.5.dp, stroke, CornerRisoChip)
                                    .clip(CornerRisoChip)
                                    .background(if (s.settled) settledBg else MaterialTheme.colorScheme.surfaceContainerHigh),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    s.person.firstOrNull()?.uppercaseChar()?.toString() ?: "•",
                                    color = if (s.settled) settledFg else MaterialTheme.colorScheme.onSurface,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Black,
                                    style = TextStyle(fontFamily = AppFontFamily)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                s.person,
                                color = if (s.settled) softInk else MaterialTheme.colorScheme.onSurface,
                                fontSize = 14.sp,
                                fontWeight = if (s.settled) FontWeight.Normal else FontWeight.Medium,
                                style = TextStyle(
                                    fontFamily = AppFontFamily,
                                    textDecoration = if (s.settled) TextDecoration.LineThrough else TextDecoration.None
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            shape = CornerRisoChip,
                            color = if (s.settled) settledBg else dueBg,
                            border = BorderStroke(1.5.dp, stroke)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            ) {
                                if (s.settled) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = settledFg,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                }
                                Text(
                                    "${formatRsExact(s.shareMinor)} · ${if (s.settled) "SETTLED" else "DUE"}",
                                    color = if (s.settled) settledFg else dueFg,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    style = TextStyle(
                                        fontFamily = AppFontFamily,
                                        letterSpacing = 0.06.em,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = { confirmDelete = true },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("DELETE BILL", style = risoLabelStyle(MaterialTheme.colorScheme.error))
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = CornerRisoCard,
            modifier = Modifier
                .border(2.dp, stroke, CornerRisoCard)
                .risoHardShadow(offset = 4.dp, shadowColor = shadow, radius = 6.dp),
            title = {
                Text(
                    "DELETE THIS SPLIT?",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = risoTitleStyle(MaterialTheme.colorScheme.onSurface)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteBill(bill)
                        confirmDelete = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("DELETE", style = risoLabelStyle(MaterialTheme.colorScheme.error))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmDelete = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("KEEP", style = risoLabelStyle(softInk))
                }
            }
        )
    }
}

@Composable
private fun NewSplitDialog(
    onDismiss: () -> Unit,
    onSave: (title: String, totalMinor: Long, people: List<String>, payer: String, paidByMe: Boolean) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var totalText by remember { mutableStateOf("") }
    var peopleText by remember { mutableStateOf("") }
    var payer by remember { mutableStateOf("Me") }
    var paidByMe by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val stroke = risoStrokeColor()
    val shadow = risoShadowColor()
    val softInk = risoSoftInkColor()

    fun submit() {
        val total = parseRupees(totalText) ?: 0L
        val people = peopleText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        when {
            title.isBlank() -> error = "Give it a title"
            total <= 0 -> error = "Enter the total amount"
            people.isEmpty() -> error = "Add people, comma-separated"
            else -> onSave(title.trim(), total, people, payer.trim().ifEmpty { "Me" }, paidByMe)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = CornerRisoCard,
        modifier = Modifier
            .border(2.dp, stroke, CornerRisoCard)
            .risoHardShadow(offset = 4.dp, shadowColor = shadow, radius = 6.dp),
        title = {
            Text(
                "SPLIT A BILL EVENLY",
                color = MaterialTheme.colorScheme.onSurface,
                style = risoTitleStyle(MaterialTheme.colorScheme.onSurface)
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(40); error = null },
                    placeholder = { Text("Dinner, trip, rent…", color = softInk) },
                    singleLine = true,
                    shape = CornerRisoChip,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = totalText,
                    onValueChange = {
                        totalText = it.filter { c -> c.isDigit() || c == '.' }.take(12)
                        error = null
                    },
                    placeholder = { Text("Total amount (₹)", color = softInk) },
                    singleLine = true,
                    shape = CornerRisoChip,
                    colors = fieldColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = peopleText,
                    onValueChange = { peopleText = it.take(120); error = null },
                    placeholder = { Text("Split with: Ana, Ben…", color = softInk) },
                    singleLine = true,
                    shape = CornerRisoChip,
                    colors = fieldColors(),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TypeChip("I paid", paidByMe) { paidByMe = true }
                    TypeChip("They paid", !paidByMe) { paidByMe = false }
                }
                if (!paidByMe) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = payer,
                        onValueChange = { payer = it.take(30) },
                        placeholder = { Text("Who paid?", color = softInk) },
                        singleLine = true,
                        shape = CornerRisoChip,
                        colors = fieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                error?.let {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = ::submit,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = RisoInk
                ),
                border = BorderStroke(2.dp, RisoInk),
                shape = CornerRisoCard,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .risoHardShadow(offset = 2.dp, shadowColor = shadow, radius = 6.dp)
            ) {
                Text("SPLIT BILL", style = risoLabelStyle(RisoInk))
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

// ---------------------------------------------------------------------------
// More / Settings Screen (preserving all AGENTS.md §9 invariants)
// ---------------------------------------------------------------------------

@Composable
private fun MoreScreen(viewModel: ExpenseViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val moreHaptics = LocalHapticFeedback.current
    val moreFeedback = LocalFeedbackConfig.current
    val spent by viewModel.spent.collectAsState()
    val earned by viewModel.earned.collectAsState()
    val smsEnabled by viewModel.smsEnabled.collectAsState()
    val stroke = risoStrokeColor()
    val shadow = risoShadowColor()
    val softInk = risoSoftInkColor()

    val smsPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) {
            viewModel.setSmsEnabled(true)
        } else {
            viewModel.toast("SMS permission denied — auto-capture stays off")
        }
    }

    fun enableSms() {
        val recv = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECEIVE_SMS
        ) == PackageManager.PERMISSION_GRANTED
        val read = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_SMS
        ) == PackageManager.PERMISSION_GRANTED
        if (recv && read) {
            viewModel.setSmsEnabled(true)
        } else {
            smsPermission.launch(
                arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)
            )
        }
    }

    val scanning by viewModel.scanningSms.collectAsState()
    var showScanRange by remember { mutableStateOf(false) }
    var pendingImportJson by remember { mutableStateOf<String?>(null) }
    val scanPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showScanRange = true
        } else {
            viewModel.toast("SMS permission denied — can't scan old messages")
        }
    }

    fun startScan() {
        val read = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_SMS
        ) == PackageManager.PERMISSION_GRANTED
        if (read) {
            showScanRange = true
        } else {
            scanPermission.launch(Manifest.permission.READ_SMS)
        }
    }

    val merchantRules by viewModel.merchantRules.collectAsState()
    var showRulesDialog by remember { mutableStateOf(false) }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val csv = viewModel.exportCsvAll()
                    context.contentResolver.openOutputStream(uri)?.use {
                        it.write(csv.toByteArray())
                    } ?: throw IllegalStateException("no stream")
                    viewModel.toast("CSV exported successfully")
                } catch (_: Exception) {
                    viewModel.toast("CSV export failed")
                }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val json = viewModel.exportBackup()
                    context.contentResolver.openOutputStream(uri)?.use {
                        it.write(json.toByteArray())
                    } ?: throw IllegalStateException("no stream")
                    viewModel.toast("Backup saved")
                } catch (_: Exception) {
                    viewModel.toast("Export failed")
                }
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val json = context.contentResolver.openInputStream(uri)?.use {
                        it.readBytes().toString(Charsets.UTF_8)
                    } ?: ""
                    if (json.isNotBlank()) pendingImportJson = json
                    else viewModel.toast("Empty backup file")
                } catch (_: Exception) {
                    viewModel.toast("Import failed")
                }
            }
        }
    }

    fun shareText(text: String) {
        try {
            context.startActivity(
                android.content.Intent.createChooser(
                    android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, text)
                    },
                    "Share summary"
                )
            )
        } catch (_: Exception) {
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(modifier = Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    "SETTINGS & SYSTEM",
                    color = softInk,
                    style = risoLabelStyle(softInk)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    "MORE",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = risoTitleStyle(MaterialTheme.colorScheme.onSurface)
                )
            }
            RisoRegistrationMark(color = stroke, size = 16.dp)
        }
        Spacer(modifier = Modifier.height(16.dp))

        // Card 1: AUTOMATION & AI
        Card(
            shape = CornerRisoCard,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(2.dp, stroke),
            modifier = Modifier
                .fillMaxWidth()
                .risoHardShadow(offset = 3.dp, shadowColor = shadow, radius = 6.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionEyebrow("AUTOMATION & AI", accentColor = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(2.dp))

                SettingsSwitchRow(
                    icon = Icons.Rounded.Sms,
                    title = "SMS auto-capture",
                    subtitle = "Only bank debit alerts · never OTPs",
                    checked = smsEnabled,
                    onCheckedChange = { on ->
                        if (on) enableSms() else viewModel.setSmsEnabled(false)
                    }
                )

                SettingsActionRow(
                    icon = Icons.Rounded.History,
                    title = if (scanning) "Scanning bank SMS…" else "Scan old bank SMS",
                    subtitle = "Import past 3, 6, 12 months of SMS"
                ) {
                    if (!scanning) startScan()
                }

                AiParsingSection(viewModel)

                FeedbackSettingsRows(viewModel)

                SettingsActionRow(
                    icon = Icons.Rounded.Tune,
                    title = "Merchant rules & aliases",
                    subtitle = if (merchantRules.isEmpty()) "No custom rules set"
                    else "${merchantRules.size} merchant rule${if (merchantRules.size == 1) "" else "s"} active"
                ) {
                    showRulesDialog = true
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Card 2: DATA & BACKUPS
        Card(
            shape = CornerRisoCard,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(2.dp, stroke),
            modifier = Modifier
                .fillMaxWidth()
                .risoHardShadow(offset = 3.dp, shadowColor = shadow, radius = 6.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionEyebrow("DATA & BACKUPS", accentColor = MaterialTheme.colorScheme.secondary)
                Spacer(modifier = Modifier.height(2.dp))

                SettingsActionRow(
                    icon = Icons.Rounded.Share,
                    title = "Share month summary",
                    subtitle = "Spent ${formatRs(spent)} · Earned ${formatRs(earned)}"
                ) {
                    val msg = "This month — spent ${formatRs(spent)}, earned ${formatRs(earned)}, " +
                        "balance ${formatRs(earned - spent)}."
                    shareText(msg)
                }

                SettingsActionRow(
                    icon = Icons.Rounded.Description,
                    title = "Export to CSV (Spreadsheet)",
                    subtitle = "Open in Google Sheets, Excel, or Numbers"
                ) {
                    exportCsvLauncher.launch("expenses_${System.currentTimeMillis()}.csv")
                }

                SettingsActionRow(
                    icon = Icons.Rounded.Share,
                    title = "Share CSV data",
                    subtitle = "Send full transactions CSV to any app"
                ) {
                    scope.launch {
                        try {
                            val csv = viewModel.exportCsvAll()
                            shareText(csv)
                        } catch (_: Exception) {
                            viewModel.toast("Failed to share CSV")
                        }
                    }
                }

                SettingsActionRow(
                    icon = Icons.Rounded.CloudUpload,
                    title = "Export backup",
                    subtitle = "Save all transactions, budgets & splits to JSON"
                ) {
                    exportLauncher.launch("expenses-backup.json")
                }

                SettingsActionRow(
                    icon = Icons.Rounded.CloudDownload,
                    title = "Import backup",
                    subtitle = "Restore database from JSON backup file"
                ) {
                    importLauncher.launch(arrayOf("application/json"))
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Card 3: PRIVACY & SYSTEM
        Card(
            shape = CornerRisoCard,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(2.dp, stroke),
            modifier = Modifier
                .fillMaxWidth()
                .risoHardShadow(offset = 3.dp, shadowColor = shadow, radius = 6.dp)
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsIconBadge(
                    icon = Icons.Rounded.Security,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    borderColor = stroke
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        "100% On-Device & Private",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        "No servers. No tracking. Bank SMS messages are processed purely on this phone.",
                        color = softInk,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                }
            }
        }

        pendingImportJson?.let { json ->
            AlertDialog(
                onDismissRequest = { pendingImportJson = null },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = CornerRisoCard,
                modifier = Modifier
                    .border(2.dp, stroke, CornerRisoCard)
                    .risoHardShadow(offset = 4.dp, shadowColor = shadow, radius = 6.dp),
                title = {
                    Text(
                        "REPLACE EVERYTHING?",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = risoTitleStyle(MaterialTheme.colorScheme.onSurface)
                    )
                },
                text = {
                    Text(
                        "Importing wipes all current entries, budgets and splits, then restores the backup.",
                        color = softInk,
                        fontSize = 14.sp,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            pendingImportJson = null
                            performHaptic(moreHaptics, HapticKind.DESTRUCTIVE, moreFeedback.hapticsEnabled)
                            scope.launch {
                                performSound(context, SoundCue.DESTRUCTIVE, moreFeedback.soundEnabled)
                            }
                            scope.launch {
                                try {
                                    val count = viewModel.importBackup(json)
                                    if (count >= 0) {
                                        viewModel.toast("Restored $count entries")
                                    } else {
                                        viewModel.toast("Invalid backup file")
                                    }
                                } catch (_: Exception) {
                                    viewModel.toast("Import failed")
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        border = BorderStroke(2.dp, stroke),
                        shape = CornerRisoCard,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("REPLACE", style = risoLabelStyle(MaterialTheme.colorScheme.onError))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { pendingImportJson = null },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("CANCEL", style = risoLabelStyle(softInk))
                    }
                }
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "MINIMALIST EXPENSES · NEO-RISO EDITION",
                color = softInk,
                style = risoLabelStyle(softInk),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                "All data stays strictly on this device",
                color = softInk.copy(alpha = 0.8f),
                fontSize = 11.sp,
                style = TextStyle(fontFamily = AppFontFamily),
                textAlign = TextAlign.Center
            )
        }
        Spacer(modifier = Modifier.height(28.dp))
    }

    if (showScanRange) {
        ScanRangeDialog(
            onDismiss = { showScanRange = false },
            onPick = { months ->
                showScanRange = false
                viewModel.importOldSms(context, months) { msg ->
                    viewModel.toast(msg)
                }
            }
        )
    }

    if (showRulesDialog) {
        MerchantRulesDialog(
            rules = merchantRules,
            onDismiss = { showRulesDialog = false },
            onAdd = { pattern, alias, category ->
                viewModel.saveMerchantRule(pattern, alias, category, updateExisting = true)
            },
            onDelete = { pattern ->
                viewModel.deleteMerchantRule(pattern)
            }
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    activeBadge: Boolean = checked
) {
    val stroke = risoStrokeColor()
    val softInk = risoSoftInkColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(CornerRisoChip)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIconBadge(
            icon = icon,
            tint = if (activeBadge) RisoInk else MaterialTheme.colorScheme.onSurfaceVariant,
            containerColor = if (activeBadge) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
            borderColor = if (activeBadge) RisoInk else stroke.copy(alpha = 0.5f)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                title,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                style = TextStyle(fontFamily = AppFontFamily)
            )
            Text(
                subtitle,
                color = softInk,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                style = TextStyle(fontFamily = AppFontFamily)
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = risoSwitchColors()
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val stroke = risoStrokeColor()
    val softInk = risoSoftInkColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(CornerRisoChip)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIconBadge(
            icon = icon,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            borderColor = stroke.copy(alpha = 0.5f)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                title,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                style = TextStyle(fontFamily = AppFontFamily)
            )
            Text(
                subtitle,
                color = softInk,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                style = TextStyle(fontFamily = AppFontFamily)
            )
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = softInk,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun FeedbackSettingsRows(viewModel: ExpenseViewModel) {
    val hapticsOn by viewModel.hapticsEnabled.collectAsState()
    val soundsOn by viewModel.feedbackSoundEnabled.collectAsState()
    val haptics = LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    SettingsSwitchRow(
        icon = Icons.Rounded.Vibration,
        title = "Haptics",
        subtitle = "Feel every tap",
        checked = hapticsOn,
        onCheckedChange = { on ->
            viewModel.setHapticsEnabled(on)
            if (on) performHaptic(haptics, HapticKind.CONFIRM, true)
        }
    )

    SettingsSwitchRow(
        icon = Icons.AutoMirrored.Rounded.VolumeUp,
        title = "Sounds",
        subtitle = "Cues, silent-mode aware",
        checked = soundsOn,
        onCheckedChange = { on ->
            viewModel.setFeedbackSoundEnabled(on)
            if (on) {
                performHaptic(haptics, HapticKind.CONFIRM, feedback.hapticsEnabled)
                scope.launch {
                    performSound(context, SoundCue.CONFIRM, true)
                }
            }
        }
    )
}

@Composable
private fun AiParsingSection(viewModel: ExpenseViewModel) {
    val context = LocalContext.current
    val aiOn by viewModel.aiParsingEnabled.collectAsState()
    val aiDl by viewModel.aiDownload.collectAsState()
    val stroke = risoStrokeColor()
    val softInk = risoSoftInkColor()
    var aiReady by remember { mutableStateOf(false) }
    var thxReady by remember { mutableStateOf(false) }
    var modelMb by remember { mutableStateOf(0L) }
    var deletedTick by remember { mutableStateOf(0) }
    LaunchedEffect(aiDl, deletedTick) {
        thxReady = withContext(Dispatchers.IO) { ModelManager.hasThxModel(context) }
        aiReady = thxReady || withContext(Dispatchers.IO) { ModelManager.isDownloaded(context) }
        modelMb = withContext(Dispatchers.IO) { ModelManager.totalModelBytes(context) / 1_048_576L }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsSwitchRow(
            icon = Icons.Rounded.SmartToy,
            title = "AI parsing (on-device)",
            subtitle = when {
                thxReady -> "THX-01 v2 ONNX active · 3-task decision AI"
                aiReady -> "GGUF model ready · regex validates every amount"
                else -> "Downloads 310MB THX-01 v2 once · stays on your phone"
            },
            checked = aiOn,
            activeBadge = aiReady || aiOn,
            onCheckedChange = { on ->
                if (on) viewModel.enableAiParsing(context)
                else viewModel.setAiParsingEnabled(false)
            }
        )
        if (aiDl != null) {
            val (done, total) = aiDl!!
            val doneMb = done / 1048576
            val status = if (total > 0) "$doneMb MB of ${total / 1048576} MB" else "$doneMb MB"
            Spacer(modifier = Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 50.dp)
            ) {
                if (total > 0) {
                    val progress = (done.toFloat() / total).coerceIn(0f, 1f)
                    // Theme-aware halftone download meter (avoids hardcoded RisoInk border)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .border(1.5.dp, stroke, CornerRisoChip)
                            .clip(CornerRisoChip)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .risoHalftone(
                                progress = progress,
                                dotColor = MaterialTheme.colorScheme.secondary,
                                dotSpacing = 4.dp,
                                maxDotRadius = 1.6.dp
                            )
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Downloading model… $status",
                        color = softInk,
                        fontSize = 12.sp,
                        style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum"),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { viewModel.cancelAiDownload() },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            "CANCEL",
                            style = risoLabelStyle(MaterialTheme.colorScheme.error)
                        )
                    }
                }
            }
        } else if (aiReady && modelMb > 0L) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = { viewModel.deleteAiModels { deletedTick++ } },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        "DELETE MODEL ($modelMb MB)",
                        style = risoLabelStyle(MaterialTheme.colorScheme.error)
                    )
                }
            }
        }
    }
}

@Composable
private fun MerchantRulesDialog(
    rules: List<MerchantRule>,
    onDismiss: () -> Unit,
    onAdd: (pattern: String, alias: String, category: String) -> Unit,
    onDelete: (pattern: String) -> Unit
) {
    var adding by remember { mutableStateOf(false) }
    var pattern by remember { mutableStateOf("") }
    var alias by remember { mutableStateOf("") }
    val category by remember { mutableStateOf("Food & Drink") }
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
            Text(
                "MERCHANT RULES & ALIASES",
                color = MaterialTheme.colorScheme.onSurface,
                style = risoTitleStyle(MaterialTheme.colorScheme.onSurface)
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    "Auto-clean merchant names and assign categories for SMS and imports.",
                    color = softInk,
                    fontSize = 13.sp,
                    style = TextStyle(fontFamily = AppFontFamily)
                )
                Spacer(modifier = Modifier.height(14.dp))

                if (adding) {
                    Card(
                        shape = CornerRisoCard,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.5.dp, stroke),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            SectionEyebrow("NEW RULE", accentColor = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = pattern,
                                onValueChange = { pattern = it },
                                placeholder = { Text("SMS pattern (e.g. swiggy)", color = softInk, fontSize = 13.sp) },
                                textStyle = TextStyle(fontFamily = AppFontFamily, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp),
                                singleLine = true,
                                shape = CornerRisoChip,
                                colors = fieldColors(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = alias,
                                onValueChange = { alias = it },
                                placeholder = { Text("Display alias (e.g. Swiggy)", color = softInk, fontSize = 13.sp) },
                                textStyle = TextStyle(fontFamily = AppFontFamily, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp),
                                singleLine = true,
                                shape = CornerRisoChip,
                                colors = fieldColors(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(
                                    onClick = { adding = false },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("CANCEL", style = risoLabelStyle(softInk))
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = {
                                        onAdd(pattern, alias.ifBlank { pattern }, category)
                                        pattern = ""
                                        alias = ""
                                        adding = false
                                    },
                                    enabled = pattern.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = RisoInk
                                    ),
                                    border = BorderStroke(1.5.dp, RisoInk),
                                    shape = CornerRisoCard,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("SAVE RULE", style = risoLabelStyle(RisoInk))
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                } else {
                    Button(
                        onClick = { adding = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        border = BorderStroke(2.dp, stroke),
                        shape = CornerRisoCard,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .risoHardShadow(offset = 2.dp, shadowColor = shadow, radius = 6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("ADD NEW RULE", style = risoLabelStyle(MaterialTheme.colorScheme.onSurface))
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (rules.isEmpty() && !adding) {
                    Text(
                        "No merchant rules configured yet. Edit any transaction in Activity and tap 'Remember rule' to automatically create one.",
                        color = softInk,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        style = TextStyle(fontFamily = AppFontFamily),
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    rules.forEachIndexed { idx, r ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MerchantTile(category = r.category, sizeDp = 34)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    r.alias.ifBlank { r.pattern },
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = TextStyle(fontFamily = AppFontFamily),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "\"${r.pattern}\" → ${r.category}",
                                    color = softInk,
                                    fontSize = 11.sp,
                                    style = TextStyle(fontFamily = AppFontFamily),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onDelete(r.pattern) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (idx < rules.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("DONE", style = risoLabelStyle(MaterialTheme.colorScheme.secondary))
            }
        }
    )
}

@Composable
private fun ScanRangeDialog(onDismiss: () -> Unit, onPick: (Int?) -> Unit) {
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
            Text(
                "SCAN HOW FAR BACK?",
                color = MaterialTheme.colorScheme.onSurface,
                style = risoTitleStyle(MaterialTheme.colorScheme.onSurface)
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for ((label, months) in listOf(
                    "Last 3 months" to 3,
                    "Last 6 months" to 6,
                    "Last 12 months" to 12,
                    "All messages" to null
                )) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = CornerRisoChip,
                        border = BorderStroke(1.5.dp, stroke),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(CornerRisoChip)
                            .clickable { onPick(months) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                label.uppercase(Locale.getDefault()),
                                color = MaterialTheme.colorScheme.onSurface,
                                style = risoLabelStyle(MaterialTheme.colorScheme.onSurface)
                            )
                            Icon(
                                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = softInk,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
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
