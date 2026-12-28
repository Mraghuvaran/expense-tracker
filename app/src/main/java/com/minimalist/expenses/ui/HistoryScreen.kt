package com.minimalist.expenses.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minimalist.expenses.data.Categories
import com.minimalist.expenses.data.Transaction
import com.minimalist.expenses.data.formatRs
import com.minimalist.expenses.data.parseRupees
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import com.minimalist.expenses.data.startOfDay
import kotlinx.coroutines.launch

/** v4 history: merchant tiles, auto badges, category filters, overflow menu, review pill. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HistoryScreen(
    viewModel: ExpenseViewModel,
    onOpenReview: (() -> Unit)? = null,
    onOpenMore: (() -> Unit)? = null
) {
    // ITEMS 13+14 hoisted entry: the only ViewModel reads for this screen.
    // Search text flows into a 300ms-debounced StateFlow in the ViewModel;
    // the list below renders the derived filtered flow — never filters here.
    val state by viewModel.historyUiState.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    HistoryContent(
        state = state,
        onOpenReview = onOpenReview,
        onOpenMore = onOpenMore,
        onQueryChange = viewModel::setHistoryQuery,
        onFilterChange = viewModel::setHistoryFilter,
        onResync = { useAi, onDone ->
            viewModel.resyncSmsTransactions(context, useAi, onDone)
        },
        onUpdateTransaction = { tx, onDone -> viewModel.updateTransaction(tx, onDone) },
        onSaveMerchantRule = { pattern, alias, category, onDone ->
            viewModel.saveMerchantRule(pattern, alias, category, true, onDone)
        },
        onDeleteTransaction = viewModel::deleteTransaction
    )
}

/**
 * ITEM 13: pure History renderer — data in, lambdas out, zero ViewModel
 * reads, so the list (keys + contentType) and dialogs stay previewable
 * against a fake [ExpenseViewModel.HistoryUiState].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HistoryContent(
    state: ExpenseViewModel.HistoryUiState,
    onOpenReview: (() -> Unit)? = null,
    onOpenMore: (() -> Unit)? = null,
    onQueryChange: (String) -> Unit = {},
    onFilterChange: (String) -> Unit = {},
    onResync: (Boolean, (ResyncUiResult) -> Unit) -> Unit = { _, _ -> },
    onUpdateTransaction: (Transaction, () -> Unit) -> Unit = { _, onDone -> onDone() },
    onSaveMerchantRule: (String, String, String, () -> Unit) -> Unit = { _, _, _, onDone -> onDone() },
    onDeleteTransaction: (Long) -> Unit = {}
) {
    val query = state.query
    val selectedCategoryFilter = state.filter
    val filtered = state.filtered
    val totalSpend = state.totalSpendMinor
    val reviewCount = state.reviewCount
    val isScanning = state.isScanning
    var editing by remember { mutableStateOf<Transaction?>(null) }
    var deleting by remember { mutableStateOf<Transaction?>(null) }

    val filterOptions = remember {
        listOf("All", "Needs Review", "Income") + Categories.EXPENSE
    }

    var showResyncDialog by remember { mutableStateOf(false) }
    var resyncResult by remember { mutableStateOf<ResyncUiResult?>(null) }
    var showAiDownloadPrompt by remember { mutableStateOf(false) }
    // Feel & Finish: Activity joins the shared sensory vocabulary (it had
    // zero haptics before). Creative decision (not M3).
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
    ) {
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "ACTIVITY & HISTORY",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = eyebrowStyle(),
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = { showResyncDialog = true },
                enabled = !isScanning,
                // From M3 (buttons.md §10): icon buttons keep a 48x48dp target
                // even when the icon itself is small.
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Sync,
                    contentDescription = "Re-sync SMS",
                    tint = if (isScanning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            if (reviewCount > 0 && onOpenReview != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                    shape = CornerFull,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                    // From M3: every touch target holds 48dp — the pill's text
                    // padding alone is ~24dp tall, so pin the minimum here
                    // (the header row is CenterVertically aligned).
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onOpenReview)
                ) {
                    Text(
                        "${reviewCount} TO REVIEW →",
                        color = MaterialTheme.colorScheme.primary,
                        style = eyebrowStyle(),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))

        if (showResyncDialog) {
            AlertDialog(
                onDismissRequest = { showResyncDialog = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = CornerRisoCard,
                modifier = Modifier
                    .border(2.dp, RisoInk, CornerRisoCard)
                    .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp),
                title = {
                    Text(
                        "RE-SYNC & NORMALIZE",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = risoTitleStyle()
                    )
                },
                text = {
                    Column {
                        Text(
                            "Re-analyze SMS inbox to extract clean merchant and bank source tags (e.g. Swiggy · HDFC, Wakefit · ICICI), replacing raw phone numbers.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                        Spacer(modifier = Modifier.height(16.dp))

                        // Smart Regex Option
                        Card(
                            shape = CornerRisoCard,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            border = BorderStroke(2.dp, RisoInk),
                            modifier = Modifier
                                .fillMaxWidth()
                                .risoHardShadow(offset = 2.dp, shadowColor = RisoInk, radius = 6.dp)
                                .clickable {
                                    showResyncDialog = false
                                    onResync(false) { res ->
                                        resyncResult = res
                                    }
                                }
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    // From M3 (foundations.md, icons): icons, not
                                    // emoji, carry meaning — the bolt reads at any
                                    // font scale where ⚡ would not.
                                    Icon(
                                        imageVector = Icons.Rounded.Bolt,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        "Smart Regex & Bank Matcher (Instant)",
                                        color = MaterialTheme.colorScheme.primary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        style = TextStyle(fontFamily = AppFontFamily)
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    "Detects bank accounts, filters out dispute numbers, and attaches bank source tags.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    style = TextStyle(fontFamily = AppFontFamily)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // On-Device AI Option
                        // ITEM AI-UI: when AI parsing is on, this is the
                        // default/emphasized path — primary border plus a
                        // DEFAULT eyebrow (icon + words, never color alone).
                        val aiDefault = state.aiParsingEnabled
                        Card(
                            shape = CornerRisoCard,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            border = BorderStroke(2.dp, RisoInk),
                            modifier = Modifier
                                .fillMaxWidth()
                                .risoHardShadow(offset = 2.dp, shadowColor = RisoInk, radius = 6.dp)
                                .clickable {
                                    showResyncDialog = false
                                    onResync(true) { res ->
                                        resyncResult = res
                                        showAiDownloadPrompt = res.aiUnavailable
                                    }
                                }
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                if (aiDefault) {
                                    Text(
                                        "DEFAULT · AI PARSING IS ON",
                                        color = MaterialTheme.colorScheme.primary,
                                        style = risoLabelStyle(MaterialTheme.colorScheme.primary)
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "On-Device AI Deep Analysis",
                                        color = RisoViolet,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        style = TextStyle(fontFamily = AppFontFamily),
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.SmartToy,
                                        contentDescription = null,
                                        tint = RisoViolet,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    "Evaluates ambiguous SMS using local FunctionGemma LLM with GBNF constrained decoding.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    style = TextStyle(fontFamily = AppFontFamily)
                                )
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { showResyncDialog = false }) {
                        Text("CANCEL", style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant))
                    }
                }
            )
        }

        // ITEM AI-UI: model missing → download prompt routing to the existing
        // More → AI parsing flow (no new download code; Never downloads here).
        if (showAiDownloadPrompt && resyncResult != null) {
            AlertDialog(
                onDismissRequest = { showAiDownloadPrompt = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = CornerRisoCard,
                modifier = Modifier
                    .border(2.dp, RisoInk, CornerRisoCard)
                    .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp),
                title = {
                    Text(
                        "AI MODEL NEEDED",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = risoTitleStyle()
                    )
                },
                text = {
                    Text(
                        "${resyncResult!!.message}\n\nThe AI pass needs the on-device model (one ~200MB download, stays on your phone). Get it in More → AI parsing, or use instant regex instead.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showAiDownloadPrompt = false
                            resyncResult = null
                            onOpenMore?.invoke()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        border = BorderStroke(2.dp, RisoInk),
                        shape = CornerRisoCard
                    ) {
                        Text("OPEN AI SETTINGS", style = risoLabelStyle(MaterialTheme.colorScheme.onPrimary))
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showAiDownloadPrompt = false
                        onResync(false) { res ->
                            resyncResult = res
                        }
                    }) {
                        Text("USE REGEX INSTEAD", style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant))
                    }
                }
            )
        }

        resyncResult?.let { res ->
            if (!showAiDownloadPrompt) {
                AlertDialog(
                    onDismissRequest = { resyncResult = null },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = CornerRisoCard,
                    modifier = Modifier
                        .border(2.dp, RisoInk, CornerRisoCard)
                        .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp),
                    title = { Text("RE-SYNC RESULT", color = MaterialTheme.colorScheme.onSurface, style = risoTitleStyle()) },
                    text = { Text(res.message, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp) },
                    confirmButton = {
                        Button(
                            onClick = { resyncResult = null },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                            border = BorderStroke(2.dp, RisoInk),
                            shape = CornerRisoCard
                        ) {
                            Text("OK", style = risoLabelStyle(MaterialTheme.colorScheme.onPrimary))
                        }
                    }
                )
            }
        }

        // From M3 (input.md, Search): the contained style is recommended — a
        // persistent filled container (surface container high, 56dp) with a
        // leading search icon and a trailing clear affordance. The container
        // keeps the same shape focused and unfocused; the caret carries the
        // primary accent. Field borders/fieldColors() stay on the dialogs.
        TextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = {
                Text(
                    "Search merchant, category",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = AppFontFamily)
                )
            },
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = "Search", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            },
            trailingIcon = {
                if (query.isNotBlank()) {
                    IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            },
            textStyle = TextStyle(fontFamily = AppFontFamily, color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp),
            singleLine = true,
            shape = CornerRisoCard,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                cursorColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .border(2.dp, RisoInk, CornerRisoCard)
                .risoHardShadow(offset = 3.dp, shadowColor = RisoInk, radius = 6.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            filterOptions.forEach { opt ->
                val isSelected = selectedCategoryFilter == opt
                val badgeCount = if (opt == "Needs Review") reviewCount else null
                val label = if (badgeCount != null && badgeCount > 0) "$opt ($badgeCount)" else opt
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        if (!isSelected) performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                        onFilterChange(opt)
                    },
                    shape = CornerRisoChip,
                    label = {
                        Text(
                            label,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            maxLines = 1,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            style = TextStyle(fontFamily = AppFontFamily, letterSpacing = 0.5.sp)
                        )
                    },
                    leadingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else null,
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color.Transparent,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = RisoInk,
                        selectedBorderColor = RisoInk,
                        borderWidth = 1.5.dp
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "${filtered.size} transaction${if (filtered.size == 1) "" else "s"}",
                color = MaterialTheme.colorScheme.outline,
                fontSize = 12.sp,
                style = TextStyle(fontFamily = AppFontFamily)
            )
            if (totalSpend > 0) {
                val prefix = if (selectedCategoryFilter == "Income") "Total +" else "Total "
                val color = if (selectedCategoryFilter == "Income") MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
                // Money speaks in the product's own voice (Fraunces tabular)
                // so the filtered total matches the feed rows and bands.
                Text(
                    "$prefix${formatRs(totalSpend)}",
                    color = color,
                    style = moneyStyle()
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))

        val dayGroups = remember(filtered) {
            filtered.groupBy { startOfDay(it.timestamp) }
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            if (filtered.isEmpty()) {
                item {
                    Card(
                        shape = CornerLargeIncreased,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CornerFull)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                if (query.isNotBlank() || selectedCategoryFilter != "All") "No matching entries"
                                else "No entries yet",
                                color = MaterialTheme.colorScheme.onSurface,
                                style = displayTitle(),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                if (query.isNotBlank() || selectedCategoryFilter != "All")
                                    "No transactions match your current query or category filter."
                                else "Manual expenses, income, and bank SMS will appear here.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp,
                                style = TextStyle(fontFamily = AppFontFamily),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                            if (query.isNotBlank() || selectedCategoryFilter != "All") {
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = {
                                        onQueryChange("")
                                        onFilterChange("All")
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    shape = CornerFull
                                ) {
                                    Text("Clear filters", style = buttonLabelStyle())
                                }
                            }
                        }
                    }
                }
            } else {
                dayGroups.forEach { (day, txsInDay) ->
                    stickyHeader(key = "history-day-$day") {
                        DaySeparator(
                            day = day,
                            total = txsInDay.filter { !it.isIncome && it.category != Categories.TRANSFER }
                                .sumOf { it.amountMinor }
                        )
                    }
                    items(txsInDay, key = { it.id }, contentType = { if (it.isIncome) "income" else "expense" }) { tx ->
                        Column(
                            modifier = Modifier.animateItem(
                                placementSpec = if (LocalReducedMotion.current) M3SnapOffset
                                else M3DefaultSpatialSpringOffset
                            )
                        ) {
                            HistoryRow(
                                tx = tx,
                                onEdit = { editing = tx },
                                onDelete = { deleting = tx },
                                onConfirm = if (tx.autoTagged && !tx.reviewed) {
                                    { onUpdateTransaction(tx.copy(reviewed = true)) {} }
                                } else null
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    }
                }
            }
        }
    }

    editing?.let { tx ->
        EditDialog(
            tx = tx,
            onDismiss = { editing = null },
            onSave = { amount, note, category, newTimestamp, rememberRule ->
                val oldPattern = tx.note.substringBefore(" ·").trim()
                if (rememberRule && oldPattern.isNotBlank()) {
                    val cleanAlias = note.substringBefore(" ·").trim()
                    onSaveMerchantRule(
                        oldPattern,
                        cleanAlias,
                        category
                    ) {
                        onUpdateTransaction(
                            tx.copy(amountMinor = amount, note = note, category = category, timestamp = newTimestamp, reviewed = true)
                        ) { editing = null }
                    }
                } else {
                    onUpdateTransaction(
                        tx.copy(amountMinor = amount, note = note, category = category, timestamp = newTimestamp, reviewed = true)
                    ) { editing = null }
                }
            }
        )
    }

    deleting?.let { tx ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = CornerRisoCard,
            modifier = Modifier
                .border(2.dp, RisoInk, CornerRisoCard)
                .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp),
            title = {
                Text(
                    "DELETE THIS ENTRY?",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = risoTitleStyle()
                )
            },
            text = {
                Text(
                    "${tx.note.ifBlank { tx.category }} · ${formatRs(tx.amountMinor)} — this cannot be undone.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    style = TextStyle(fontFamily = AppFontFamily)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteTransaction(tx.id)
                        deleting = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                    border = BorderStroke(2.dp, RisoInk),
                    shape = CornerRisoCard
                ) {
                    Text("DELETE", style = risoLabelStyle(MaterialTheme.colorScheme.onError))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) {
                    Text("KEEP", style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant))
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryRow(
    tx: Transaction,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onConfirm: (() -> Unit)? = null
) {
    var menu by remember { mutableStateOf(false) }
    val historyRowHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val historyRowFeedback = LocalFeedbackConfig.current
    val historyRowContext = androidx.compose.ui.platform.LocalContext.current
    val historyRowScope = androidx.compose.runtime.rememberCoroutineScope()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onEdit,
                onLongClick = { menu = true }
            )
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MerchantTile(category = tx.category, sizeDp = 32)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                tx.shortTitle(),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = AppFontFamily)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(tx.timestamp)) +
                        " · " + tx.category,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = AppFontFamily),
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (tx.autoTagged && !tx.reviewed) {
                    Spacer(modifier = Modifier.width(6.dp))
                    AutoBadge(tx.category)
                }
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            (if (tx.isIncome) "+" else "−") + formatRs(tx.amountMinor),
            color = if (tx.isIncome) RisoIncome else MaterialTheme.colorScheme.onSurface,
            style = risoNumStyle(18.sp, if (tx.isIncome) RisoIncome else MaterialTheme.colorScheme.onSurface),
            maxLines = 1
        )
        Box {
            IconButton(
                onClick = {
                    performHaptic(historyRowHaptics, HapticKind.OVERFLOW_OPEN, historyRowFeedback.hapticsEnabled)
                    menu = true
                },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Entry options", tint = MaterialTheme.colorScheme.outline)
            }
            DropdownMenu(
                expanded = menu,
                onDismissRequest = { menu = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.border(2.dp, RisoInk, CornerRisoCard)
            ) {
                if (onConfirm != null) {
                    DropdownMenuItem(
                        text = { Text("CONFIRM REVIEW", color = MaterialTheme.colorScheme.primary, style = risoLabelStyle(MaterialTheme.colorScheme.primary)) },
                        onClick = {
                            menu = false
                            performHaptic(historyRowHaptics, HapticKind.CONFIRM, historyRowFeedback.hapticsEnabled)
                            historyRowScope.launch {
                                performSound(historyRowContext, SoundCue.CONFIRM, historyRowFeedback.soundEnabled)
                            }
                            onConfirm()
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
                DropdownMenuItem(
                    text = { Text("EDIT", color = MaterialTheme.colorScheme.onSurface, style = risoLabelStyle(MaterialTheme.colorScheme.onSurface)) },
                    onClick = { menu = false; onEdit() },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
                DropdownMenuItem(
                    text = { Text("DELETE", color = MaterialTheme.colorScheme.error, style = risoLabelStyle(MaterialTheme.colorScheme.error)) },
                    onClick = { menu = false; onDelete() },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }
    }
}

@Composable
private fun EditDialog(tx: Transaction, onDismiss: () -> Unit, onSave: (Long, String, String, Long, Boolean) -> Unit) {
    var amount by remember {
        mutableStateOf(java.math.BigDecimal.valueOf(tx.amountMinor, 2).toPlainString())
    }
    var note by remember { mutableStateOf(tx.note) }
    var category by remember { mutableStateOf(tx.category) }
    var timestamp by remember { mutableStateOf(tx.timestamp) }
    var rememberRule by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val cats = remember(tx.isIncome) {
        if (tx.isIncome) Categories.INCOME
        else Categories.EXPENSE.filter { it != Categories.TRANSFER }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val editHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val editFeedback = LocalFeedbackConfig.current
    val editScope = androidx.compose.runtime.rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = CornerRisoCard,
        modifier = Modifier
            .border(2.dp, RisoInk, CornerRisoCard)
            .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp),
        title = {
            Text(
                if (tx.isIncome) "EDIT INCOME" else "EDIT EXPENSE",
                color = MaterialTheme.colorScheme.onSurface,
                style = risoTitleStyle()
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = amount,
                    onValueChange = { raw ->
                        var s = raw.filter { c -> c.isDigit() || c == '.' }
                        if (s.count { c -> c == '.' } > 1) {
                            val firstDot = s.indexOf('.')
                            s = s.take(firstDot + 1) +
                                s.drop(firstDot + 1).filter { c -> c != '.' }
                        }
                        val dot = s.indexOf('.')
                        if (dot >= 0) s = s.take(dot + 1) + s.drop(dot + 1).take(2)
                        amount = s.take(13)
                    },
                    placeholder = { Text("Amount", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    textStyle = TextStyle(fontFamily = DisplayFontFamily, color = MaterialTheme.colorScheme.onSurface, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                    singleLine = true,
                    shape = CornerRisoChip,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(60) },
                    placeholder = { Text("Note / merchant", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    singleLine = true,
                    shape = CornerRisoChip,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    "DATE",
                    color = MaterialTheme.colorScheme.outline,
                    style = risoLabelStyle(MaterialTheme.colorScheme.outline)
                )
                Spacer(modifier = Modifier.height(6.dp))
                val dateStr = remember(timestamp) {
                    SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault()).format(Date(timestamp)).uppercase(Locale.getDefault())
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = CornerRisoChip,
                    border = BorderStroke(1.5.dp, RisoInk),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
                            android.app.DatePickerDialog(
                                context,
                                { _, year, month, day ->
                                    val pickedCal = Calendar.getInstance().apply {
                                        timeInMillis = timestamp
                                        set(Calendar.YEAR, year)
                                        set(Calendar.MONTH, month)
                                        set(Calendar.DAY_OF_MONTH, day)
                                    }
                                    timestamp = pickedCal.timeInMillis
                                },
                                cal.get(Calendar.YEAR),
                                cal.get(Calendar.MONTH),
                                cal.get(Calendar.DAY_OF_MONTH)
                            ).show()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            dateStr,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = risoLabelStyle(MaterialTheme.colorScheme.onSurface),
                            modifier = Modifier.weight(1f)
                        )
                        Text("CHANGE", style = risoLabelStyle(MaterialTheme.colorScheme.primary))
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "CATEGORY",
                    color = MaterialTheme.colorScheme.outline,
                    style = risoLabelStyle(MaterialTheme.colorScheme.outline)
                )
                Spacer(modifier = Modifier.height(6.dp))
                var pickerOpen by remember { mutableStateOf(false) }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = CornerRisoChip,
                    border = BorderStroke(1.5.dp, RisoInk),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { pickerOpen = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MerchantTile(category = category, sizeDp = 30)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            category.uppercase(Locale.getDefault()),
                            color = MaterialTheme.colorScheme.onSurface,
                            style = risoLabelStyle(MaterialTheme.colorScheme.onSurface),
                            modifier = Modifier.weight(1f)
                        )
                        Text("CHANGE", style = risoLabelStyle(MaterialTheme.colorScheme.primary))
                    }
                }
                if (pickerOpen) {
                    AlertDialog(
                        onDismissRequest = { pickerOpen = false },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = CornerRisoCard,
                        modifier = Modifier
                            .border(2.dp, RisoInk, CornerRisoCard)
                            .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp),
                        title = { Text("PICK CATEGORY", color = MaterialTheme.colorScheme.onSurface, style = risoTitleStyle()) },
                        text = {
                            Column {
                                cats.forEach { c ->
                                    TextButton(
                                        onClick = {
                                            category = c
                                            pickerOpen = false
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        MerchantTile(category = c, sizeDp = 28)
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(c.uppercase(Locale.getDefault()), style = risoLabelStyle(MaterialTheme.colorScheme.onSurface), modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        },
                        confirmButton = {},
                        dismissButton = {
                            TextButton(onClick = { pickerOpen = false }) {
                                Text("CANCEL", style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant))
                            }
                        }
                    )
                }

                if (!tx.isIncome) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { rememberRule = !rememberRule },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = rememberRule,
                            onCheckedChange = { rememberRule = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = MaterialTheme.colorScheme.primary,
                                checkmarkColor = MaterialTheme.colorScheme.onPrimary,
                                uncheckedColor = MaterialTheme.colorScheme.outline
                            )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(
                                "Remember rule for this merchant",
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                style = TextStyle(fontFamily = AppFontFamily)
                            )
                            Text(
                                "Auto-categorizes future & past entries",
                                color = MaterialTheme.colorScheme.outline,
                                fontSize = 11.sp,
                                style = TextStyle(fontFamily = AppFontFamily)
                            )
                        }
                    }
                }

                error?.let {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val minor = parseRupees(amount)
                    when {
                        minor == null || minor <= 0 -> error = "Enter a valid amount"
                        else -> {
                            performHaptic(editHaptics, HapticKind.CONFIRM, editFeedback.hapticsEnabled)
                            editScope.launch {
                                performSound(context, SoundCue.CONFIRM, editFeedback.soundEnabled)
                            }
                            onSave(minor, note.trim(), category, timestamp, rememberRule)
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                border = BorderStroke(2.dp, RisoInk),
                shape = CornerRisoCard,
                modifier = Modifier.risoHardShadow(offset = 2.dp, shadowColor = RisoInk, radius = 6.dp)
            ) {
                Text("SAVE", style = risoLabelStyle(MaterialTheme.colorScheme.onPrimary))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCEL", style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant))
            }
        }
    )
}
