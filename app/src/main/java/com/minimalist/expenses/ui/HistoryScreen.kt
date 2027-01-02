package com.minimalist.expenses.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.ui.draw.rotate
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
    val reducedMotion = LocalReducedMotion.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val strokeColor = risoStrokeColor()
    val shadowColor = risoShadowColor()
    val softInk = risoSoftInkColor()
    val searchInteraction = remember { MutableInteractionSource() }
    val searchFocused by searchInteraction.collectIsFocusedAsState()
    val syncAngle = if (isScanning && !reducedMotion) {
        val infinite = rememberInfiniteTransition(label = "resyncSpin")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "resyncAngle"
        ).value
    } else 0f

    // Full-bleed outer column so sticky DaySeparator headers align with Home.kt
    // (DaySeparator owns its own 20dp horizontal inset) and horizontal filter chips
    // scroll cleanly edge-to-edge without hard clipping inside a page gutter.
    Column(modifier = Modifier.fillMaxSize()) {
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RisoRegistrationMark(color = softInk, sizeDp = 12.dp)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                "ACTIVITY & HISTORY",
                color = softInk,
                style = risoLabelStyle(softInk),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Surface(
                color = if (isScanning) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                shape = CornerRisoChip,
                border = BorderStroke(1.5.dp, if (isScanning) MaterialTheme.colorScheme.primary else strokeColor),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(enabled = !isScanning) {
                        performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                        showResyncDialog = true
                    }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = "Re-sync SMS",
                        tint = if (isScanning) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .size(16.dp)
                            .rotate(syncAngle)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (isScanning) "SYNCING" else "RE-SYNC",
                        style = risoLabelStyle(
                            if (isScanning) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface
                        ),
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))

        if (showResyncDialog) {
            val aiDefault = state.aiParsingEnabled
            AlertDialog(
                onDismissRequest = { showResyncDialog = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = CornerRisoCard,
                modifier = Modifier
                    .border(2.dp, strokeColor, CornerRisoCard)
                    .risoHardShadow(offset = 4.dp, shadowColor = shadowColor, radius = 6.dp),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RisoRegistrationMark(color = softInk, sizeDp = 12.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "RE-SYNC & NORMALIZE",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = risoTitleStyle(MaterialTheme.colorScheme.onSurface)
                        )
                    }
                },
                text = {
                    Column {
                        Text(
                            "Re-analyze SMS inbox to extract clean merchant and bank source tags (e.g. Swiggy · HDFC, Wakefit · ICICI), replacing raw phone numbers.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                        Spacer(modifier = Modifier.height(16.dp))

                        // Fast Regex Option
                        Card(
                            shape = CornerRisoCard,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            border = BorderStroke(if (!aiDefault) 2.dp else 1.5.dp, if (!aiDefault) strokeColor else strokeColor.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .risoHardShadow(offset = 2.dp, shadowColor = shadowColor, radius = 6.dp)
                                .clickable {
                                    performHaptic(haptics, HapticKind.CONFIRM, feedback.hapticsEnabled)
                                    showResyncDialog = false
                                    onResync(false) { res ->
                                        resyncResult = res
                                    }
                                }
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CornerRisoChip)
                                            .background(MaterialTheme.colorScheme.primaryContainer)
                                            .border(1.5.dp, strokeColor, CornerRisoChip),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Bolt,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Fast Regex & Bank Matcher",
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            style = TextStyle(fontFamily = AppFontFamily)
                                        )
                                        Text(
                                            "INSTANT · DETERMINISTIC",
                                            color = softInk,
                                            style = risoLabelStyle(softInk)
                                        )
                                    }
                                    if (!aiDefault) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = CornerRisoChip,
                                            border = BorderStroke(1.dp, strokeColor)
                                        ) {
                                            Text(
                                                "FAST",
                                                style = risoLabelStyle(MaterialTheme.colorScheme.onPrimaryContainer),
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    "Detects bank accounts, filters out dispute numbers, and attaches bank source tags in milliseconds.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    style = TextStyle(fontFamily = AppFontFamily)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // THX-01 v2 / On-Device AI Option
                        Card(
                            shape = CornerRisoCard,
                            colors = CardDefaults.cardColors(
                                containerColor = if (aiDefault) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                                else MaterialTheme.colorScheme.surfaceContainer
                            ),
                            border = BorderStroke(
                                2.dp,
                                if (aiDefault) MaterialTheme.colorScheme.primary else strokeColor
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .risoHardShadow(
                                    offset = 3.dp,
                                    shadowColor = if (aiDefault) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else shadowColor,
                                    radius = 6.dp
                                )
                                .clickable {
                                    performHaptic(haptics, HapticKind.CONFIRM, feedback.hapticsEnabled)
                                    showResyncDialog = false
                                    onResync(true) { res ->
                                        resyncResult = res
                                        showAiDownloadPrompt = res.aiUnavailable
                                    }
                                }
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CornerRisoChip)
                                            .background(MaterialTheme.colorScheme.tertiaryContainer)
                                            .border(1.5.dp, strokeColor, CornerRisoChip),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.SmartToy,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "THX-01 v2 / On-Device AI",
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            style = TextStyle(fontFamily = AppFontFamily)
                                        )
                                        Text(
                                            if (aiDefault) "DEFAULT · AI PARSING ON" else "LOCAL LLM · GBNF CONSTRAINED",
                                            color = if (aiDefault) MaterialTheme.colorScheme.onTertiaryContainer else softInk,
                                            style = risoLabelStyle(
                                                if (aiDefault) MaterialTheme.colorScheme.onTertiaryContainer else softInk
                                            )
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    "Evaluates ambiguous SMS locally using THX-01 v2 ONNX (or FunctionGemma fallback with GBNF constrained decoding). Zero cloud calls.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    style = TextStyle(fontFamily = AppFontFamily)
                                )
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(
                        onClick = { showResyncDialog = false },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("CANCEL", style = risoLabelStyle(softInk))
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
                    .border(2.dp, strokeColor, CornerRisoCard)
                    .risoHardShadow(offset = 4.dp, shadowColor = shadowColor, radius = 6.dp),
                title = {
                    Text(
                        "AI MODEL NEEDED",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = risoTitleStyle(MaterialTheme.colorScheme.onSurface)
                    )
                },
                text = {
                    Text(
                        "${resyncResult!!.message}\n\nThe AI pass needs the on-device model (stays on your phone). Get it in More → AI parsing, or use instant regex instead.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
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
                        border = BorderStroke(2.dp, strokeColor),
                        shape = CornerRisoCard,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .risoHardShadow(offset = 2.dp, shadowColor = shadowColor, radius = 6.dp)
                    ) {
                        Text("OPEN AI SETTINGS", style = risoLabelStyle(MaterialTheme.colorScheme.onPrimary))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            showAiDownloadPrompt = false
                            onResync(false) { res ->
                                resyncResult = res
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("USE REGEX", style = risoLabelStyle(softInk))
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
                        .border(2.dp, strokeColor, CornerRisoCard)
                        .risoHardShadow(offset = 4.dp, shadowColor = shadowColor, radius = 6.dp),
                    title = {
                        Text(
                            "RE-SYNC RESULT",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = risoTitleStyle(MaterialTheme.colorScheme.onSurface)
                        )
                    },
                    text = {
                        Text(
                            res.message,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = { resyncResult = null },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            border = BorderStroke(2.dp, strokeColor),
                            shape = CornerRisoCard,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .risoHardShadow(offset = 2.dp, shadowColor = shadowColor, radius = 6.dp)
                        ) {
                            Text("OK", style = risoLabelStyle(MaterialTheme.colorScheme.onPrimary))
                        }
                    }
                )
            }
        }

        // From M3 (input.md, Search): contained style — persistent filled
        // container (surfaceContainerHigh, 56dp), crisp primary focus ring.
        TextField(
            value = query,
            onValueChange = onQueryChange,
            interactionSource = searchInteraction,
            placeholder = {
                Text(
                    "Search merchant, category",
                    color = softInk,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = AppFontFamily)
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = "Search",
                    tint = if (searchFocused) MaterialTheme.colorScheme.primary else softInk,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailingIcon = {
                if (query.isNotBlank()) {
                    IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Clear",
                            tint = softInk,
                            modifier = Modifier.size(18.dp)
                        )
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
                .padding(horizontal = 20.dp)
                .heightIn(min = 56.dp)
                .risoHardShadow(
                    offset = if (searchFocused) 3.dp else 2.dp,
                    shadowColor = if (searchFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else shadowColor,
                    radius = 6.dp
                )
                .border(
                    width = 2.dp,
                    color = if (searchFocused) MaterialTheme.colorScheme.primary else strokeColor,
                    shape = CornerRisoCard
                )
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            filterOptions.forEach { opt ->
                val isSelected = selectedCategoryFilter == opt
                val isReviewChip = opt == "Needs Review"
                val badgeCount = if (isReviewChip) reviewCount else null
                val label = if (badgeCount != null && badgeCount > 0) "$opt ($badgeCount)" else opt
                val selContainer = if (isReviewChip && reviewCount > 0) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                }
                val selContent = if (isReviewChip && reviewCount > 0) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                }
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
                            style = TextStyle(fontFamily = AppFontFamily, letterSpacing = 0.3.sp)
                        )
                    },
                    leadingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null,
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        selectedContainerColor = selContainer,
                        selectedLabelColor = selContent,
                        selectedLeadingIconColor = selContent
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = strokeColor.copy(alpha = 0.65f),
                        selectedBorderColor = strokeColor,
                        borderWidth = 1.5.dp,
                        selectedBorderWidth = 2.dp
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Summary total strip: tabular Fraunces total + clean count + review pill (>=48dp)
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = CornerRisoCard,
            border = BorderStroke(1.5.dp, strokeColor),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = if (reviewCount > 0 && onOpenReview != null) 8.dp else 14.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "${filtered.size} ${if (filtered.size == 1) "ENTRY" else "ENTRIES"}" +
                            if (selectedCategoryFilter != "All") " · ${selectedCategoryFilter.uppercase(Locale.getDefault())}" else "",
                        color = softInk,
                        style = risoLabelStyle(softInk),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    if (totalSpend > 0) {
                        val prefix = if (selectedCategoryFilter == "Income") "+" else ""
                        val totalColor = if (selectedCategoryFilter == "Income") {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                        Text(
                            "$prefix${formatRs(totalSpend)}",
                            color = totalColor,
                            style = risoNumStyle(20.sp, totalColor),
                            maxLines = 1
                        )
                    } else {
                        Text(
                            "₹0",
                            color = softInk,
                            style = risoNumStyle(20.sp, softInk),
                            maxLines = 1
                        )
                    }
                }
                if (reviewCount > 0 && onOpenReview != null) {
                    Spacer(modifier = Modifier.width(10.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = CornerRisoChip,
                        border = BorderStroke(1.5.dp, strokeColor),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .risoHardShadow(offset = 2.dp, shadowColor = shadowColor, radius = 4.dp)
                            .clickable {
                                performHaptic(haptics, HapticKind.TICK, feedback.hapticsEnabled)
                                onOpenReview()
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        ) {
                            Text(
                                "$reviewCount TO REVIEW",
                                style = risoLabelStyle(MaterialTheme.colorScheme.onPrimary),
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        val dayGroups = remember(filtered) {
            filtered.groupBy { startOfDay(it.timestamp) }
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            if (filtered.isEmpty()) {
                item {
                    Card(
                        shape = CornerRisoCard,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(2.dp, strokeColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 20.dp)
                            .risoHardShadow(offset = 3.dp, shadowColor = shadowColor, radius = 6.dp)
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
                                    .clip(CornerRisoChip)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                    .border(1.5.dp, strokeColor, CornerRisoChip),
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
                                lineHeight = 19.sp,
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
                                    border = BorderStroke(2.dp, strokeColor),
                                    shape = CornerRisoCard,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .risoHardShadow(offset = 2.dp, shadowColor = shadowColor, radius = 6.dp)
                                ) {
                                    Text("CLEAR FILTERS", style = risoLabelStyle(MaterialTheme.colorScheme.onPrimary))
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
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(horizontal = 20.dp)
                        )
                    }
                }
                item { Spacer(modifier = Modifier.height(24.dp)) }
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
                .border(2.dp, strokeColor, CornerRisoCard)
                .risoHardShadow(offset = 4.dp, shadowColor = shadowColor, radius = 6.dp),
            title = {
                Text(
                    "DELETE THIS ENTRY?",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = risoTitleStyle(MaterialTheme.colorScheme.onSurface)
                )
            },
            text = {
                Column {
                    Text(
                        "${tx.shortTitle()} · ${formatRs(tx.amountMinor)}",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "This entry will be permanently removed and cannot be undone.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        performHaptic(haptics, HapticKind.DESTRUCTIVE, feedback.hapticsEnabled)
                        scope.launch { performSound(context, SoundCue.DESTRUCTIVE, feedback.soundEnabled) }
                        onDeleteTransaction(tx.id)
                        deleting = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    border = BorderStroke(2.dp, strokeColor),
                    shape = CornerRisoCard,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .risoHardShadow(offset = 2.dp, shadowColor = shadowColor, radius = 6.dp)
                ) {
                    Text("DELETE", style = risoLabelStyle(MaterialTheme.colorScheme.onError))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleting = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("KEEP", style = risoLabelStyle(softInk))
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
    val strokeColor = risoStrokeColor()
    val softInk = risoSoftInkColor()
    val amountColor = when {
        tx.isIncome -> MaterialTheme.colorScheme.secondary
        tx.category == Categories.TRANSFER -> softInk
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onEdit,
                onLongClick = {
                    performHaptic(historyRowHaptics, HapticKind.OVERFLOW_OPEN, historyRowFeedback.hapticsEnabled)
                    menu = true
                }
            )
            .padding(start = 20.dp, end = 8.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MerchantTile(category = tx.category, sizeDp = 40, merchantName = tx.shortTitle())
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    tx.shortTitle(),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = AppFontFamily),
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    (if (tx.isIncome) "+" else "−") + formatRs(tx.amountMinor),
                    color = amountColor,
                    style = risoNumStyle(17.sp, amountColor),
                    maxLines = 1
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(tx.timestamp)) +
                        " · " + tx.category,
                    color = softInk,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum"),
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (tx.autoTagged && !tx.reviewed) {
                    Spacer(modifier = Modifier.width(6.dp))
                    AutoBadge(tx.category)
                }
            }
        }
        Box {
            IconButton(
                onClick = {
                    performHaptic(historyRowHaptics, HapticKind.OVERFLOW_OPEN, historyRowFeedback.hapticsEnabled)
                    menu = true
                },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = "Entry options",
                    tint = softInk,
                    modifier = Modifier.size(20.dp)
                )
            }
            DropdownMenu(
                expanded = menu,
                onDismissRequest = { menu = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.border(2.dp, strokeColor, CornerRisoCard)
            ) {
                if (onConfirm != null) {
                    DropdownMenuItem(
                        text = { Text("CONFIRM REVIEW", color = MaterialTheme.colorScheme.secondary, style = risoLabelStyle(MaterialTheme.colorScheme.secondary)) },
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
    val strokeColor = risoStrokeColor()
    val shadowColor = risoShadowColor()
    val softInk = risoSoftInkColor()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = CornerRisoCard,
        modifier = Modifier
            .border(2.dp, strokeColor, CornerRisoCard)
            .risoHardShadow(offset = 4.dp, shadowColor = shadowColor, radius = 6.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RisoRegistrationMark(color = softInk, sizeDp = 12.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (tx.isIncome) "EDIT INCOME" else "EDIT EXPENSE",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = risoTitleStyle(MaterialTheme.colorScheme.onSurface)
                )
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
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
                    placeholder = { Text("Amount", color = softInk) },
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
                    placeholder = { Text("Note / merchant", color = softInk) },
                    singleLine = true,
                    shape = CornerRisoChip,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "DATE",
                    color = softInk,
                    style = risoLabelStyle(softInk)
                )
                Spacer(modifier = Modifier.height(6.dp))
                val dateStr = remember(timestamp) {
                    SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault()).format(Date(timestamp)).uppercase(Locale.getDefault())
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = CornerRisoChip,
                    border = BorderStroke(1.5.dp, strokeColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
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
                        Icon(
                            imageVector = Icons.Rounded.CalendarToday,
                            contentDescription = null,
                            tint = softInk,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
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
                    color = softInk,
                    style = risoLabelStyle(softInk)
                )
                Spacer(modifier = Modifier.height(6.dp))
                var pickerOpen by remember { mutableStateOf(false) }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = CornerRisoChip,
                    border = BorderStroke(1.5.dp, strokeColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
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
                            .border(2.dp, strokeColor, CornerRisoCard)
                            .risoHardShadow(offset = 4.dp, shadowColor = shadowColor, radius = 6.dp),
                        title = {
                            Text(
                                "PICK CATEGORY",
                                color = MaterialTheme.colorScheme.onSurface,
                                style = risoTitleStyle(MaterialTheme.colorScheme.onSurface)
                            )
                        },
                        text = {
                            Column(
                                modifier = Modifier.verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                cats.forEach { c ->
                                    val picked = c == category
                                    Surface(
                                        color = if (picked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                                        shape = CornerRisoChip,
                                        border = if (picked) BorderStroke(1.5.dp, strokeColor) else null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clickable {
                                                performHaptic(editHaptics, HapticKind.TICK, editFeedback.hapticsEnabled)
                                                category = c
                                                pickerOpen = false
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            MerchantTile(category = c, sizeDp = 28)
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                c.uppercase(Locale.getDefault()),
                                                style = risoLabelStyle(
                                                    if (picked) MaterialTheme.colorScheme.onSecondaryContainer
                                                    else MaterialTheme.colorScheme.onSurface
                                                ),
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (picked) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = "Selected",
                                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        confirmButton = {},
                        dismissButton = {
                            TextButton(
                                onClick = { pickerOpen = false },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("CANCEL", style = risoLabelStyle(softInk))
                            }
                        }
                    )
                }

                if (!tx.isIncome) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = CornerRisoChip,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { rememberRule = !rememberRule }
                    ) {
                        Row(
                            modifier = Modifier.padding(end = 12.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = rememberRule,
                                onCheckedChange = { rememberRule = it },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = MaterialTheme.colorScheme.primary,
                                    checkmarkColor = MaterialTheme.colorScheme.onPrimary,
                                    uncheckedColor = strokeColor
                                )
                            )
                            Spacer(modifier = Modifier.width(4.dp))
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
                                    color = softInk,
                                    fontSize = 11.sp,
                                    style = TextStyle(fontFamily = AppFontFamily)
                                )
                            }
                        }
                    }
                }

                error?.let {
                    Spacer(modifier = Modifier.height(8.dp))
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
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                border = BorderStroke(2.dp, strokeColor),
                shape = CornerRisoCard,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .risoHardShadow(offset = 2.dp, shadowColor = shadowColor, radius = 6.dp)
            ) {
                Text("SAVE", style = risoLabelStyle(MaterialTheme.colorScheme.onPrimary))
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
