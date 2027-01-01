package com.minimalist.expenses.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import com.minimalist.expenses.data.MerchantRule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.minimalist.expenses.R
import com.minimalist.expenses.ai.ModelManager
import com.minimalist.expenses.data.Categories
import com.minimalist.expenses.data.SplitBill
import com.minimalist.expenses.data.SplitShare
import com.minimalist.expenses.data.formatRs
import com.minimalist.expenses.data.formatRsExact
import com.minimalist.expenses.data.parseRupees
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import com.minimalist.expenses.data.startOfDay

/**
 * Full-screen overlays that sit above the tab shell. Saveable state, so the
 * open overlay survives a configuration change.
 */
private enum class Overlay { NONE, ADD_EXPENSE, ADD_INCOME }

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
    // at startup and — worse — flips back mid-tour. The tour's own SMS page
    // imports transactions, so the old `history.isEmpty()` clause closed the
    // tour the moment the user scanned SMS, skipping the target step entirely.
    //
    // Data-bearing installs without the flag (upgraded or restored) latch
    // `onboarding_done` here, so the tour can never resurface after a wipe.
    LaunchedEffect(Unit) {
        if (viewModel.onboardingDone.first()) return@LaunchedEffect
        val target = viewModel.monthlyTargetMinor.first()
        val hasData = viewModel.hasAnyTransaction()
        tourVisible = target == 0L && !hasData
        if (!tourVisible) viewModel.setOnboardingDone()
    }
    // There is no navigation library, so the overlays own their own back
    // handling: system back closes the top-most overlay (or the review queue)
    // instead of leaving the app.
    BackHandler(enabled = overlay != Overlay.NONE) { overlay = Overlay.NONE }
    BackHandler(enabled = showReview) { showReview = false }
    BackHandler(enabled = showInsights) { showInsights = false }

    // Reduced-motion tree read (ITEM 4): read once here, provided to the
    // whole tree — Home/History/Budget/Add consume LocalReducedMotion and
    // swap every spring to a snap when animations are off.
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
        // rail FAB opens Add expense (the fastest core task, §13).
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
private fun NavIcon(item: NavItem, tint: Color) {
    if (item.iconRes != null) {
        Icon(
            painter = painterResource(item.iconRes),
            contentDescription = item.label,
            tint = tint,
            modifier = Modifier.size(24.dp)
        )
    } else if (item.iconVector != null) {
        Icon(
            imageVector = item.iconVector,
            contentDescription = item.label,
            tint = tint,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun BottomTabs(tab: Tab, reviewCount: Int = 0, onTab: (Tab) -> Unit) {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = CornerNone,
        border = BorderStroke(2.dp, RisoInk),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(80.dp)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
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
    val indicator by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        animationSpec = if (reducedMotion) M3SnapColor else M3EffectsSpringColor,
        label = "navIndicator"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .weight(1f)
            .clip(CornerRisoCard)
            .clickable { onTab() }
            .padding(vertical = 4.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(56.dp)
                .height(32.dp)
                .then(
                    if (active) {
                        Modifier
                            .risoHardShadow(offset = 2.dp, shadowColor = RisoInk, radius = 4.dp)
                            .border(2.dp, RisoInk, CornerRisoChip)
                    } else Modifier
                )
                .clip(CornerRisoChip)
                .background(indicator)
        ) {
            NavIcon(
                item = item,
                tint = if (active) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (item.badge > 0 && !active) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .border(1.5.dp, RisoInk, CornerRisoChip)
                        .clip(CornerRisoChip)
                        .background(RisoPink)
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = if (item.badge > 99) "99+" else "${item.badge}",
                        color = RisoInk,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            item.label.uppercase(Locale.getDefault()),
            style = risoLabelStyle(
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun RailNav(tab: Tab, reviewCount: Int = 0, onTab: (Tab) -> Unit, onAdd: () -> Unit) {
    // Rail keeps its own item layout (narrow 80dp column: full-width touch
    // rows with a centered 32×56 pill) but shares the haptic tick.
    // From M3 (navigation.md): collapsed rail is 80dp narrow / 96dp default;
    // active indicators reuse the bar's 32×56 vertical-item step.
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = CornerNone,
        modifier = Modifier.fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .width(80.dp)
                .navigationBarsPadding()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Level 3 expressive action: the product's FAB moment (§13).
            // Round primary container breaks the rail's quiet geometry.
            // Press fires a Confirm haptic — this is the single highest-
            // value tap in the app. Creative decision (not M3): M3 FABs
            // carry no haptic word.
            Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = CornerFull,
                modifier = Modifier
                    .size(56.dp)
                    .clickable(onClick = {
                        performHaptic(haptics, HapticKind.CONFIRM, feedback.hapticsEnabled)
                        onAdd()
                    })
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Add expense",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            val railTabs = listOf(
                NavItem(Tab.HOME, "Home", iconRes = R.drawable.ic_sig_home),
                NavItem(Tab.HISTORY, "Activity", iconRes = R.drawable.ic_sig_expenses, badge = reviewCount),
                NavItem(Tab.BUDGET, "Budgets", iconRes = R.drawable.ic_sig_budget),
                NavItem(Tab.SPLIT, "Split", iconVector = Icons.AutoMirrored.Rounded.CallSplit),
                NavItem(Tab.MORE, "More", iconVector = Icons.Rounded.Tune)
            )
            for (item in railTabs) {
                val active = item.tab == tab
                // Active indicator color rides the effects spring (color never
                // bounces). Two selection cues beyond color: filled indicator
                // pill + bold label (accessibility: never color alone).
                // Reduced motion: snap (ITEM 4).
                val reducedMotion = LocalReducedMotion.current
                val indicator by animateColorAsState(
                    targetValue = if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    animationSpec = if (reducedMotion) M3SnapColor else M3EffectsSpringColor,
                    label = "railIndicator"
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(CornerFull)
                        .clickable {
                            performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                            onTab(item.tab)
                        }
                        .padding(horizontal = 4.dp, vertical = 6.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .width(56.dp)
                            .height(32.dp)
                            .clip(CornerFull)
                            .background(indicator)
                    ) {
                        NavIcon(
                            item = item,
                            tint = if (active) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        item.label,
                        color = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        style = TextStyle(fontFamily = AppFontFamily, letterSpacing = 0.5.sp),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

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
    val cats = if (income) Categories.INCOME
    else Categories.EXPENSE.filter { it != Categories.TRANSFER }

    fun addQuickAmount(delta: Long) {
        val current = parseRupees(amount) ?: 0L
        val next = (current + delta * 100).coerceAtLeast(0L)
        val rupees = next / 100
        val paise = next % 100
        amount = if (paise == 0L) "$rupees" else "$rupees.${paise.toString().padStart(2, '0')}"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RisoRegistrationMark(color = if (income) RisoIncome else RisoExpense, size = 16.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (income) "NEW INCOME" else "NEW EXPENSE",
                    color = if (income) RisoIncome else RisoExpense,
                    style = risoTitleStyle(if (income) RisoIncome else RisoExpense)
                )
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(40.dp)
                    .border(2.dp, RisoInk, CornerRisoChip)
                    .clip(CornerRisoChip)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = MaterialTheme.colorScheme.onSurface)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        // Riso Segmented type selector: 2px ink border, sharp radius, hard shadow
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .risoHardShadow(offset = 3.dp, shadowColor = RisoInk, radius = 6.dp)
                .border(2.dp, RisoInk, CornerRisoCard)
                .clip(CornerRisoCard)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CornerRisoChip)
                    .then(
                        if (!income) {
                            Modifier
                                .border(1.5.dp, RisoInk, CornerRisoChip)
                                .background(RisoExpense)
                        } else Modifier
                    )
                    .clickable { income = false; category = null; error = null }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "EXPENSE",
                    color = if (!income) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = risoLabelStyle(if (!income) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CornerRisoChip)
                    .then(
                        if (income) {
                            Modifier
                                .border(1.5.dp, RisoInk, CornerRisoChip)
                                .background(RisoIncome)
                        } else Modifier
                    )
                    .clickable { income = true; category = null; error = null }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "INCOME",
                    color = if (income) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = risoLabelStyle(if (income) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
        // Riso Amount card: 2px ink border + solid ink shadow
        Card(
            shape = CornerRisoCard,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            border = BorderStroke(2.dp, RisoInk),
            modifier = Modifier
                .fillMaxWidth()
                .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "AMOUNT (INR)",
                    color = MaterialTheme.colorScheme.primary,
                    style = risoLabelStyle(MaterialTheme.colorScheme.primary)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "₹",
                        color = if (income) RisoIncome else MaterialTheme.colorScheme.primary,
                        fontSize = 42.sp,
                        lineHeight = 48.sp,
                        fontWeight = FontWeight.Black,
                        style = TextStyle(fontFamily = DisplayFontFamily, letterSpacing = 0.sp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    OutlinedTextField(
                        value = amount,
                        onValueChange = {
                            if (it.length <= 12) amount = it.filter { c -> c.isDigit() || c == '.' }
                        },
                        placeholder = {
                            Text(
                                "0",
                                color = MaterialTheme.colorScheme.outline,
                                fontSize = 42.sp,
                                lineHeight = 48.sp,
                                fontWeight = FontWeight.Black,
                                style = TextStyle(fontFamily = DisplayFontFamily, letterSpacing = 0.sp)
                            )
                        },
                        textStyle = TextStyle(
                            fontFamily = DisplayFontFamily,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 42.sp,
                            lineHeight = 48.sp,
                            fontWeight = FontWeight.Black,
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

                Spacer(modifier = Modifier.height(14.dp))
                if (category != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .border(1.5.dp, RisoInk, CornerRisoChip)
                            .background(categoryColor(category!!).copy(alpha = 0.15f))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            painter = painterResource(categoryIcon(category!!)),
                            contentDescription = null,
                            tint = categoryColor(category!!),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            "TAGGED: ${category!!.uppercase(Locale.getDefault())}",
                            color = categoryColor(category!!),
                            style = risoLabelStyle(categoryColor(category!!))
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }
                // Quick Increment Pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(100L, 500L, 1000L, 2000L).forEach { delta ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = CornerRisoChip,
                            border = BorderStroke(1.5.dp, RisoInk),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { addQuickAmount(delta) }
                        ) {
                            Text(
                                "+₹$delta",
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center,
                                style = risoLabelStyle(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
        Text(
            "DATE",
            color = MaterialTheme.colorScheme.outline,
            style = risoLabelStyle(MaterialTheme.colorScheme.outline)
        )
        Spacer(modifier = Modifier.height(8.dp))

        val now = System.currentTimeMillis()
        val todayStart = startOfDay(now)
        val selectedDayStart = startOfDay(selectedDateMillis)
        val isToday = selectedDayStart == todayStart
        val isYesterday = selectedDayStart == todayStart - 86_400_000L
        val customDateLabel = remember(selectedDateMillis) {
            SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(selectedDateMillis)).uppercase(Locale.getDefault())
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Today chip
            Surface(
                shape = CornerRisoChip,
                color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(2.dp, RisoInk),
                modifier = Modifier
                    .weight(1f)
                    .then(if (isToday) Modifier.risoHardShadow(offset = 2.dp, shadowColor = RisoInk, radius = 4.dp) else Modifier)
                    .clickable { selectedDateMillis = System.currentTimeMillis() }
            ) {
                Text(
                    "TODAY",
                    color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    style = risoLabelStyle(if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface),
                    modifier = Modifier.padding(vertical = 10.dp)
                )
            }

            // Yesterday chip
            Surface(
                shape = CornerRisoChip,
                color = if (isYesterday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(2.dp, RisoInk),
                modifier = Modifier
                    .weight(1f)
                    .then(if (isYesterday) Modifier.risoHardShadow(offset = 2.dp, shadowColor = RisoInk, radius = 4.dp) else Modifier)
                    .clickable { selectedDateMillis = System.currentTimeMillis() - 86_400_000L }
            ) {
                Text(
                    "YESTERDAY",
                    color = if (isYesterday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    style = risoLabelStyle(if (isYesterday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface),
                    modifier = Modifier.padding(vertical = 10.dp)
                )
            }

            // Custom date chip
            val isCustom = !isToday && !isYesterday
            Surface(
                shape = CornerRisoChip,
                color = if (isCustom) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(2.dp, RisoInk),
                modifier = Modifier
                    .weight(1.3f)
                    .then(if (isCustom) Modifier.risoHardShadow(offset = 2.dp, shadowColor = RisoInk, radius = 4.dp) else Modifier)
                    .clickable {
                        val cal = Calendar.getInstance().apply { timeInMillis = selectedDateMillis }
                        android.app.DatePickerDialog(
                            context,
                            { _, year, month, day ->
                                val pickedCal = Calendar.getInstance().apply {
                                    set(year, month, day)
                                }
                                selectedDateMillis = pickedCal.timeInMillis
                            },
                            cal.get(Calendar.YEAR),
                            cal.get(Calendar.MONTH),
                            cal.get(Calendar.DAY_OF_MONTH)
                        ).show()
                    }
            ) {
                Text(
                    if (isCustom) customDateLabel else "PICK DATE…",
                    color = if (isCustom) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    style = risoLabelStyle(if (isCustom) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface),
                    modifier = Modifier.padding(vertical = 10.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
        Text(
            "CATEGORY",
            color = MaterialTheme.colorScheme.outline,
            style = risoLabelStyle(MaterialTheme.colorScheme.outline)
        )
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            for (c in cats) {
                val selected = category == c
                val cColor = categoryColor(c)
                val cIcon = categoryIcon(c)
                Row(
                    modifier = Modifier
                        .then(
                            if (selected) {
                                Modifier.risoHardShadow(offset = 2.dp, shadowColor = RisoInk, radius = 4.dp)
                            } else Modifier
                        )
                        .border(2.dp, RisoInk, CornerRisoChip)
                        .clip(CornerRisoChip)
                        .background(if (selected) cColor else MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { category = c; error = null }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .heightIn(min = 40.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(cIcon),
                        contentDescription = c,
                        tint = if (selected) OnCategoryHue else cColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        c.uppercase(Locale.getDefault()),
                        color = if (selected) OnCategoryHue else MaterialTheme.colorScheme.onSurface,
                        style = risoLabelStyle(if (selected) OnCategoryHue else MaterialTheme.colorScheme.onSurface)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
        OutlinedTextField(
            value = note,
            onValueChange = { if (it.length <= 60) note = it },
            placeholder = { Text("Note or merchant (optional)", color = MaterialTheme.colorScheme.outline, fontSize = 14.sp) },
            textStyle = TextStyle(fontFamily = AppFontFamily, color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp),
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

        error?.let {
            Spacer(modifier = Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(24.dp))
        val parsedPreview = parseRupees(amount)
        val saveLabel = if (parsedPreview != null && parsedPreview > 0)
            "SAVE ${formatRs(parsedPreview)} ${if (income) "INCOME" else "EXPENSE"}"
        else
            if (income) "SAVE INCOME" else "SAVE EXPENSE"
        Button(
            onClick = {
                val minor = parseRupees(amount)
                when {
                    minor == null || minor <= 0 -> error = "Enter a valid amount."
                    category == null -> error = "Pick a category."
                    else -> {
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
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (income) RisoIncome else MaterialTheme.colorScheme.primary,
                contentColor = if (income) Color.White else MaterialTheme.colorScheme.onPrimary
            ),
            border = BorderStroke(2.dp, RisoInk),
            shape = CornerRisoCard,
            modifier = Modifier
                .fillMaxWidth()
                .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp)
                .heightIn(min = 52.dp)
        ) {
            Text(
                saveLabel,
                style = risoTitleStyle(if (income) Color.White else MaterialTheme.colorScheme.onPrimary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun TypeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .then(
                if (selected) Modifier.risoHardShadow(offset = 2.dp, shadowColor = RisoInk, radius = 4.dp)
                else Modifier
            )
            .border(2.dp, RisoInk, CornerRisoChip)
            .clip(CornerRisoChip)
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label.uppercase(Locale.getDefault()),
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            style = risoLabelStyle(if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
        )
    }
}

@Composable
private fun SplitScreen(viewModel: ExpenseViewModel) {
    val bills by viewModel.bills.collectAsState()
    var balance by remember { mutableStateOf(SplitBalance(0L, 0L)) }
    var newSplit by remember { mutableStateOf(false) }
    LaunchedEffect(bills) { balance = viewModel.splitBalance() }
    val dateFmt = remember { SimpleDateFormat("d MMM", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        // Riso Print Full-bleed band with 2px ink bottom border
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(BorderStroke(2.dp, RisoInk))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "SPLIT & SETTLE",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    RisoRegistrationMark(color = MaterialTheme.colorScheme.primary, size = 14.dp)
                }
                Spacer(modifier = Modifier.height(12.dp))

                if (balance.owedToMeMinor <= 0 && balance.iOweMinor <= 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .border(2.dp, RisoInk, CornerRisoChip)
                                .clip(CornerRisoChip)
                                .background(RisoIncome.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = "Settled",
                                tint = RisoIncome,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(
                                "ALL SETTLED UP",
                                color = MaterialTheme.colorScheme.onSurface,
                                style = risoTitleStyle()
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                "No pending shares to collect or pay.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "OWED TO YOU",
                                    color = RisoIncome,
                                    style = risoLabelStyle(RisoIncome)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    formatRsExact(balance.owedToMeMinor),
                                    color = RisoIncome,
                                    style = risoNumStyle(22.sp, RisoIncome),
                                    maxLines = 1
                                )
                            }
                        }
                        if (balance.iOweMinor > 0) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "YOU OWE",
                                    color = RisoExpense,
                                    style = risoLabelStyle(RisoExpense)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    formatRsExact(balance.iOweMinor),
                                    color = RisoExpense,
                                    style = risoNumStyle(22.sp, RisoExpense),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp)
        ) {
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = { newSplit = true },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
            border = BorderStroke(2.dp, RisoInk),
            shape = CornerRisoCard,
            modifier = Modifier
                .fillMaxWidth()
                .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp)
                .heightIn(min = 52.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Add, contentDescription = "Add Split", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("NEW SPLIT BILL", style = risoTitleStyle(MaterialTheme.colorScheme.onPrimary))
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
        if (bills.isEmpty()) {
            Text(
                "Split meals, group trips, utilities — settle without awkward math.",
                color = MaterialTheme.colorScheme.outline,
                fontSize = 14.sp,
                style = TextStyle(fontFamily = AppFontFamily),
                modifier = Modifier.padding(vertical = 12.dp)
            )
        } else {
            for (bill in bills) {
                SplitBillCard(
                    bill = bill,
                    dateLabel = dateFmt.format(Date(bill.timestamp)),
                    viewModel = viewModel
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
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
private fun SplitBillCard(bill: SplitBill, dateLabel: String, viewModel: ExpenseViewModel) {
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var shares by remember { mutableStateOf<List<SplitShare>?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(expanded, bill.id) {
        shares = if (expanded) viewModel.sharesForBill(bill.id) else null
    }

    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(2.dp, RisoInk),
        modifier = Modifier
            .fillMaxWidth()
            .risoHardShadow(offset = 3.dp, shadowColor = RisoInk, radius = 6.dp)
            .clip(CornerRisoCard)
            .clickable { expanded = !expanded }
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        bill.title,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFamily = AppFontFamily),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        "Paid by ${bill.payer} · $dateLabel",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                }
                Text(
                    formatRsExact(bill.totalMinor),
                    color = MaterialTheme.colorScheme.primary,
                    style = risoNumStyle(18.sp, MaterialTheme.colorScheme.primary)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    if (expanded) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            if (expanded) {
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = RisoInk, thickness = 1.5.dp)
                Spacer(modifier = Modifier.height(10.dp))

                shares?.forEach { s ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable {
                                scope.launch {
                                    viewModel.toggleShareSettled(s) {
                                        scope.launch {
                                            shares = viewModel.sharesForBill(bill.id)
                                        }
                                    }
                                }
                            }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .border(1.5.dp, RisoInk, CornerRisoChip)
                                    .clip(CornerRisoChip)
                                    .background(if (s.settled) RisoIncome.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    s.person.firstOrNull()?.uppercaseChar()?.toString() ?: "•",
                                    color = if (s.settled) RisoIncome else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Black,
                                    style = TextStyle(fontFamily = AppFontFamily)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                s.person,
                                color = if (s.settled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
                                fontSize = 14.sp,
                                style = TextStyle(fontFamily = AppFontFamily)
                            )
                        }
                        Surface(
                            shape = CornerRisoChip,
                            color = if (s.settled) RisoIncome.copy(alpha = 0.15f) else RisoExpense.copy(alpha = 0.15f),
                            border = BorderStroke(1.5.dp, RisoInk)
                        ) {
                            Text(
                                "${formatRsExact(s.shareMinor)} · ${if (s.settled) "SETTLED" else "DUE"}",
                                color = if (s.settled) RisoIncome else RisoExpense,
                                style = risoLabelStyle(if (s.settled) RisoIncome else RisoExpense),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                TextButton(
                    onClick = { confirmDelete = true },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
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
                .border(2.dp, RisoInk, CornerRisoCard)
                .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp),
            title = {
                Text(
                    "DELETE THIS SPLIT?",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = risoTitleStyle()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteBill(bill)
                    confirmDelete = false
                }) {
                    Text("DELETE", style = risoLabelStyle(MaterialTheme.colorScheme.error))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("KEEP", style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant))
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
            .border(2.dp, RisoInk, CornerRisoCard)
            .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp),
        title = {
            Text(
                "SPLIT A BILL EVENLY",
                color = MaterialTheme.colorScheme.onSurface,
                style = risoTitleStyle()
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(40) },
                    placeholder = { Text("Dinner, trip, rent…", color = MaterialTheme.colorScheme.onSurfaceVariant) },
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
                    },
                    placeholder = { Text("Total amount (₹)", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    singleLine = true,
                    shape = CornerRisoChip,
                    colors = fieldColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = peopleText,
                    onValueChange = { peopleText = it.take(120) },
                    placeholder = { Text("Split with: Ana, Ben…", color = MaterialTheme.colorScheme.onSurfaceVariant) },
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
                Row(modifier = Modifier.fillMaxWidth()) {
                    TypeChip("I paid", paidByMe) { paidByMe = true }
                    Spacer(modifier = Modifier.width(8.dp))
                    TypeChip("They paid", !paidByMe) { paidByMe = false }
                }
                if (!paidByMe) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = payer,
                        onValueChange = { payer = it.take(30) },
                        placeholder = { Text("Who paid?", color = MaterialTheme.colorScheme.outline) },
                        singleLine = true,
                        shape = CornerRisoChip,
                        colors = fieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                error?.let {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = ::submit,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                border = BorderStroke(2.dp, RisoInk),
                shape = CornerRisoCard,
                modifier = Modifier.risoHardShadow(offset = 2.dp, shadowColor = RisoInk, radius = 6.dp)
            ) {
                Text("SPLIT BILL", style = risoLabelStyle(MaterialTheme.colorScheme.onPrimary))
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
private fun MoreScreen(viewModel: ExpenseViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Feel & Finish locals for the import-replace commit (aliased because
    // the row helper below shadows nothing but clarity wins here).
    val moreHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val moreFeedback = LocalFeedbackConfig.current
    val moreContext = context
    val moreScope = scope
    val spent by viewModel.spent.collectAsState()
    val earned by viewModel.earned.collectAsState()
    val smsEnabled by viewModel.smsEnabled.collectAsState()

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
            .padding(horizontal = 20.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            "SETTINGS & SYSTEM",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = eyebrowStyle(),
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(12.dp))

        // Card 1: AUTOMATION & AI
        Card(
            shape = CornerRisoCard,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(2.dp, RisoInk),
            modifier = Modifier
                .fillMaxWidth()
                .risoHardShadow(offset = 3.dp, shadowColor = RisoInk, radius = 6.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "AUTOMATION & AI",
                    color = MaterialTheme.colorScheme.primary,
                    style = risoLabelStyle(MaterialTheme.colorScheme.primary)
                )
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Sms, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "SMS auto-capture",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                        Text(
                            "Only bank debit alerts · never OTPs",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                    }
                    Switch(
                        checked = smsEnabled,
                        onCheckedChange = { on ->
                            if (on) enableSms() else viewModel.setSmsEnabled(false)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary,
                            uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(CornerRisoChip)
                        .clickable { if (!scanning) startScan() }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (scanning) "Scanning bank SMS…" else "Scan old bank SMS",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                        Text(
                            "Import past 3, 6, 12 months of SMS",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
                }

                Spacer(modifier = Modifier.height(8.dp))

                AiParsingSection(viewModel)

                Spacer(modifier = Modifier.height(8.dp))

                FeedbackSettingsRows(viewModel)

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(CornerRisoChip)
                        .clickable { showRulesDialog = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Merchant rules & aliases",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                        Text(
                            if (merchantRules.isEmpty()) "No custom rules set" else "${merchantRules.size} merchant rule${if (merchantRules.size == 1) "" else "s"} active",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Card 2: DATA & BACKUPS
        Card(
            shape = CornerRisoCard,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(2.dp, RisoInk),
            modifier = Modifier
                .fillMaxWidth()
                .risoHardShadow(offset = 3.dp, shadowColor = RisoInk, radius = 6.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "DATA & BACKUPS",
                    color = MaterialTheme.colorScheme.primary,
                    style = risoLabelStyle(MaterialTheme.colorScheme.primary)
                )
                Spacer(modifier = Modifier.height(12.dp))

                SettingsActionRow(
                    icon = Icons.Rounded.Share,
                    title = "Share month summary",
                    subtitle = "Spent ${formatRs(spent)} · Earned ${formatRs(earned)}"
                ) {
                    val msg = "This month — spent ${formatRs(spent)}, earned ${formatRs(earned)}, " +
                        "balance ${formatRs(earned - spent)}."
                    shareText(msg)
                }

                Spacer(modifier = Modifier.height(8.dp))

                SettingsActionRow(
                    icon = Icons.Rounded.Description,
                    title = "Export to CSV (Spreadsheet)",
                    subtitle = "Open in Google Sheets, Excel, or Numbers"
                ) {
                    exportCsvLauncher.launch("expenses_${System.currentTimeMillis()}.csv")
                }

                Spacer(modifier = Modifier.height(8.dp))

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

                Spacer(modifier = Modifier.height(8.dp))

                SettingsActionRow(
                    icon = Icons.Rounded.CloudUpload,
                    title = "Export backup",
                    subtitle = "Save all transactions, budgets & splits to JSON"
                ) {
                    exportLauncher.launch("expenses-backup.json")
                }

                Spacer(modifier = Modifier.height(8.dp))

                SettingsActionRow(
                    icon = Icons.Rounded.CloudDownload,
                    title = "Import backup",
                    subtitle = "Restore database from JSON backup file"
                ) {
                    importLauncher.launch(arrayOf("application/json"))
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Card 3: PRIVACY & SYSTEM
        Card(
            shape = CornerRisoCard,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(2.dp, RisoInk),
            modifier = Modifier
                .fillMaxWidth()
                .risoHardShadow(offset = 3.dp, shadowColor = RisoInk, radius = 6.dp)
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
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
                    .border(2.dp, RisoInk, CornerRisoCard)
                    .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp),
                title = {
                    Text(
                        "REPLACE EVERYTHING?",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = risoTitleStyle()
                    )
                },
                text = {
                    Text(
                        "Importing wipes all current entries, budgets and splits, then restores the backup.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            pendingImportJson = null
                            performHaptic(moreHaptics, HapticKind.DESTRUCTIVE, moreFeedback.hapticsEnabled)
                            moreScope.launch {
                                performSound(moreContext, SoundCue.DESTRUCTIVE, moreFeedback.soundEnabled)
                            }
                            moreScope.launch {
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
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                        border = BorderStroke(2.dp, RisoInk),
                        shape = CornerRisoCard
                    ) {
                        Text("REPLACE", style = risoLabelStyle(MaterialTheme.colorScheme.onError))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingImportJson = null }) {
                        Text("CANCEL", style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant))
                    }
                }
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
        Text(
            "MINIMALIST EXPENSES · NEO-RISO EDITION",
            color = MaterialTheme.colorScheme.outline,
            style = risoLabelStyle(MaterialTheme.colorScheme.outline),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(24.dp))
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
private fun MerchantRulesDialog(
    rules: List<MerchantRule>,
    onDismiss: () -> Unit,
    onAdd: (pattern: String, alias: String, category: String) -> Unit,
    onDelete: (pattern: String) -> Unit
) {
    var adding by remember { mutableStateOf(false) }
    var pattern by remember { mutableStateOf("") }
    var alias by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Food & Drink") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = CornerRisoCard,
        modifier = Modifier
            .border(2.dp, RisoInk, CornerRisoCard)
            .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp),
        title = {
            Text(
                "MERCHANT RULES & ALIASES",
                color = MaterialTheme.colorScheme.onSurface,
                style = risoTitleStyle()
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    style = TextStyle(fontFamily = AppFontFamily)
                )
                Spacer(modifier = Modifier.height(14.dp))

                if (adding) {
                    Card(
                        shape = CornerRisoCard,
                        colors = CardDefaults.cardColors(containerColor = M3SurfaceContainer),
                        border = BorderStroke(2.dp, RisoInk),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text(
                                "NEW RULE",
                                color = MaterialTheme.colorScheme.primary,
                                style = risoLabelStyle(MaterialTheme.colorScheme.primary)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = pattern,
                                onValueChange = { pattern = it },
                                placeholder = { Text("SMS pattern (e.g. swiggy)", color = MaterialTheme.colorScheme.outline, fontSize = 13.sp) },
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
                                placeholder = { Text("Display alias (e.g. Swiggy)", color = MaterialTheme.colorScheme.outline, fontSize = 13.sp) },
                                textStyle = TextStyle(fontFamily = AppFontFamily, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp),
                                singleLine = true,
                                shape = CornerRisoChip,
                                colors = fieldColors(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = { adding = false }) {
                                    Text("CANCEL", style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant))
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
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    border = BorderStroke(1.5.dp, RisoInk),
                                    shape = CornerRisoCard
                                ) {
                                    Text("SAVE RULE", style = risoLabelStyle(MaterialTheme.colorScheme.onPrimary))
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                } else {
                    Button(
                        onClick = { adding = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface),
                        border = BorderStroke(2.dp, RisoInk),
                        shape = CornerRisoCard,
                        modifier = Modifier
                            .fillMaxWidth()
                            .risoHardShadow(offset = 2.dp, shadowColor = RisoInk, radius = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("ADD NEW RULE", style = risoLabelStyle(MaterialTheme.colorScheme.onSurface))
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (rules.isEmpty() && !adding) {
                    Text(
                        "No merchant rules configured yet. Edit any transaction in History and tap 'Remember rule' to automatically create one.",
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = 13.sp,
                        style = TextStyle(fontFamily = AppFontFamily),
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    rules.forEach { r ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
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
                                    style = TextStyle(fontFamily = AppFontFamily)
                                )
                                Text(
                                    "\"${r.pattern}\" → ${r.category}",
                                    color = MaterialTheme.colorScheme.outline,
                                    fontSize = 11.sp,
                                    style = TextStyle(fontFamily = AppFontFamily)
                                )
                            }
                            IconButton(
                                onClick = { onDelete(r.pattern) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("DONE", style = risoLabelStyle(MaterialTheme.colorScheme.primary))
            }
        }
    )
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(CornerRisoChip)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                style = TextStyle(fontFamily = AppFontFamily)
            )
            Text(
                subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                style = TextStyle(fontFamily = AppFontFamily)
            )
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun FeedbackSettingsRows(viewModel: ExpenseViewModel) {
    val hapticsOn by viewModel.hapticsEnabled.collectAsState()
    val soundsOn by viewModel.feedbackSoundEnabled.collectAsState()
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Rounded.Vibration,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "Haptics",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                style = TextStyle(fontFamily = AppFontFamily)
            )
            Text(
                "Feel every tap",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                style = TextStyle(fontFamily = AppFontFamily)
            )
        }
        Switch(
            checked = hapticsOn,
            onCheckedChange = { on ->
                viewModel.setHapticsEnabled(on)
                if (on) performHaptic(haptics, HapticKind.CONFIRM, true)
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        )
    }

    Spacer(modifier = Modifier.height(8.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.VolumeUp,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "Sounds",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                style = TextStyle(fontFamily = AppFontFamily)
            )
            Text(
                "Cues, silent-mode aware",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                style = TextStyle(fontFamily = AppFontFamily)
            )
        }
        Switch(
            checked = soundsOn,
            onCheckedChange = { on ->
                viewModel.setFeedbackSoundEnabled(on)
                if (on) {
                    performHaptic(haptics, HapticKind.CONFIRM, feedback.hapticsEnabled)
                    scope.launch {
                        performSound(context, SoundCue.CONFIRM, true)
                    }
                }
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        )
    }
}

@Composable
private fun AiParsingSection(viewModel: ExpenseViewModel) {
    val context = LocalContext.current
    val aiOn by viewModel.aiParsingEnabled.collectAsState()
    val aiDl by viewModel.aiDownload.collectAsState()
    var aiReady by remember { mutableStateOf(false) }
    var thxReady by remember { mutableStateOf(false) }
    LaunchedEffect(aiDl) {
        thxReady = withContext(Dispatchers.IO) { ModelManager.hasThxModel(context) }
        aiReady = thxReady || withContext(Dispatchers.IO) { ModelManager.isDownloaded(context) }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.SmartToy, contentDescription = null, tint = if (aiReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "AI parsing (on-device)",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                style = TextStyle(fontFamily = AppFontFamily)
            )
            Text(
                when {
                    thxReady -> "THX-01 v2 ONNX active · 3-task decision AI"
                    aiReady -> "GGUF model ready · regex validates every amount"
                    else -> "Downloads 310MB THX-01 v2 once · stays on your phone"
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                style = TextStyle(fontFamily = AppFontFamily)
            )
        }
        Switch(
            checked = aiOn,
            onCheckedChange = { on ->
                if (on) viewModel.enableAiParsing(context)
                else viewModel.setAiParsingEnabled(false)
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        )
    }
    if (aiDl != null) {
        val (done, total) = aiDl!!
        val doneMb = done / 1048576
        val status = if (total > 0) "$doneMb MB of ${total / 1048576} MB" else "$doneMb MB"
        Spacer(modifier = Modifier.height(8.dp))
        if (total > 0) {
            RisoHalftoneMeter(
                progress = (done.toFloat() / total).coerceIn(0f, 1f),
                fillColor = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Downloading model… $status",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                style = TextStyle(fontFamily = AppFontFamily)
            )
            TextButton(onClick = { viewModel.cancelAiDownload() }) {
                Text(
                    "CANCEL",
                    style = risoLabelStyle(MaterialTheme.colorScheme.error)
                )
            }
        }
    }
}

@Composable
private fun ScanRangeDialog(onDismiss: () -> Unit, onPick: (Int?) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = CornerRisoCard,
        modifier = Modifier
            .border(2.dp, RisoInk, CornerRisoCard)
            .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp),
        title = {
            Text(
                "SCAN HOW FAR BACK?",
                color = MaterialTheme.colorScheme.onSurface,
                style = risoTitleStyle()
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                for ((label, months) in listOf(
                    "Last 3 months" to 3,
                    "Last 6 months" to 6,
                    "Last 12 months" to 12,
                    "All messages" to null
                )) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = CornerRisoChip,
                        border = BorderStroke(1.5.dp, RisoInk),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(months) }
                            .padding(vertical = 4.dp)
                    ) {
                        Text(
                            label.uppercase(Locale.getDefault()),
                            color = MaterialTheme.colorScheme.onSurface,
                            style = risoLabelStyle(MaterialTheme.colorScheme.onSurface),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    "CANCEL",
                    style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }
        }
    )
}
