package com.minimalist.expenses.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minimalist.expenses.R
import com.minimalist.expenses.ai.ModelManager
import com.minimalist.expenses.data.Categories
import com.minimalist.expenses.data.ClassificationValidator
import com.minimalist.expenses.data.ConfidenceTier
import com.minimalist.expenses.data.Transaction
import com.minimalist.expenses.data.ValidationFlag
import com.minimalist.expenses.data.formatRs
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
/** v4/v6 AI review queue: confidence-prioritised validation + real accuracy logging. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ReviewScreen(viewModel: ExpenseViewModel, onClose: () -> Unit) {
    val queue by viewModel.reviewQueue.collectAsState()
    val report by viewModel.validationReport.collectAsState()
    var confirmed by remember { mutableStateOf(0) }
    var index by remember { mutableStateOf(0) }
    var showDiagnostics by remember { mutableStateOf(false) }
    val safeIndex = index.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
    val reducedMotion = LocalReducedMotion.current
    val queueFeedback = LocalFeedbackConfig.current
    val queueContext = androidx.compose.ui.platform.LocalContext.current
    val queueScope = androidx.compose.runtime.rememberCoroutineScope()
    val queueHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val hasTunedModel = remember(queueContext) {
        ModelManager.hasThxModel(queueContext) || ModelManager.hasTunedModel(queueContext)
    }
    // Feel & Finish: the all-clear is the review ritual's payoff — a rising
    // two-note + confirm weight, fired once when the queue empties from >0
    // (not on first paint, not per recomposition).
    // Creative decision (not M3): M3 has no sound language.
    var hadQueue by androidx.compose.runtime.remember { mutableStateOf(queue.isNotEmpty()) }
    LaunchedEffect(queue.isEmpty()) {
        if (queue.isEmpty() && hadQueue) {
            performHaptic(queueHaptics, HapticKind.CONFIRM, queueFeedback.hapticsEnabled)
            queueScope.launch {
                performSound(queueContext, SoundCue.ALL_CLEAR, queueFeedback.soundEnabled)
            }
        }
        hadQueue = queue.isNotEmpty()
    }

    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        // Full-bleed band: the same identity Home, Budgets and Activity carry,
        // so Review reads as a screen of the same product. Review drops the
        // nav bar while open, so the band is also the whole header.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "REVIEW & VALIDATE",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = eyebrowStyle(),
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { showDiagnostics = true },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Analytics,
                            contentDescription = "AI diagnostics",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            if (report.totalFeedback > 0) "${report.accuracyPct}% ACC" else "STATS",
                            color = MaterialTheme.colorScheme.tertiary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Done", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                }
                if (queue.isNotEmpty()) {
                    // The size of the job is the screen's one number, so it
                    // speaks in the display voice — fluid-sized to the band
                    // (my design decision, not M3; the scale is fixed).
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val numeralSp = fittedNumeralSp(
                            availableWidthDp = maxWidth.value,
                            glyphCount = "${queue.size}".length,
                            minSp = 34f,
                            maxSp = 46f
                        )
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                "${queue.size}",
                                color = MaterialTheme.colorScheme.primary,
                                style = heroNumeralScaled(numeralSp),
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "to review",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp,
                                style = TextStyle(fontFamily = AppFontFamily),
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        }
                    }
                    if (confirmed > 0) {
                        Text(
                            "CONFIRMED $confirmed THIS SESSION",
                            color = MaterialTheme.colorScheme.secondary,
                            style = risoLabelStyle(MaterialTheme.colorScheme.secondary)
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    val progressVal = if (confirmed + queue.size > 0) confirmed.toFloat() / (confirmed + queue.size).toFloat() else 0f
                    RisoHalftoneMeter(
                        progress = progressVal,
                        fillColor = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                    if (report.highConfidencePendingCount > 0) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                performHaptic(queueHaptics, HapticKind.CONFIRM, queueFeedback.hapticsEnabled)
                                viewModel.confirmAllHighConfidence { n ->
                                    confirmed += n
                                    if (n > 0) viewModel.toast("Confirmed $n high-confidence tags")
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            shape = CornerRisoChip,
                            border = BorderStroke(1.5.dp, RisoInk),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                "CONFIRM ${report.highConfidencePendingCount} HIGH-CONFIDENCE",
                                style = risoLabelStyle(MaterialTheme.colorScheme.onSecondaryContainer)
                            )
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
        Spacer(modifier = Modifier.height(12.dp))
        if (queue.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CornerFull)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("✓", color = MaterialTheme.colorScheme.primary, fontSize = 26.sp)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        "All clear",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = displayTitle()
                    )
                    Text(
                        "Every auto-tag is confirmed.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = onClose,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                        shape = CornerFull,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Back", style = buttonLabelStyle())
                    }
                }
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(queue.drop(safeIndex), key = { it.id }) { tx ->
                    // Entrance choreography: each card slides up 28dp and
                    // fades in on the product's enter springs, staggered by
                    // list position so the queue cascades instead of popping.
                    // Creative decision (not M3): M3 publishes no stagger
                    // values; the 40ms-per-card cap (max 320ms) here is a
                    // product call. Item placement still rides the shared
                    // offset spring, snapping instantly under reduced motion.
                    // From M3: motion.md spatial (size/position) vs effects
                    // (fade, damping 1.0) split; reduced-motion snap is a
                    // product decision (not in M3), owned by LocalReducedMotion.
                    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
                    val feedback = LocalFeedbackConfig.current
                    val context = androidx.compose.ui.platform.LocalContext.current
                    val scope = androidx.compose.runtime.rememberCoroutineScope()
                    Column(
                        modifier = Modifier.animateItem(
                            placementSpec = if (reducedMotion) M3SnapOffset
                            else M3DefaultSpatialSpringOffset
                        )
                    ) {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = true,
                            enter = if (reducedMotion)
                                androidx.compose.animation.fadeIn(
                                    animationSpec = M3SnapFloat
                                ) + androidx.compose.animation.expandVertically(
                                    animationSpec = M3SnapSize
                                )
                            else
                                androidx.compose.animation.fadeIn(
                                    animationSpec = androidx.compose.animation.core.tween(
                                        durationMillis = 240,
                                        delayMillis = (queue.indexOf(tx).coerceIn(0, 8) * 40)
                                    )
                                ) + androidx.compose.animation.expandVertically(
                                    animationSpec = M3EnterSpringSize
                                ),
                            label = "reviewCascade"
                        ) {
                            ReviewCard(
                                tx = tx,
                                onConfirm = {
                                    performHaptic(haptics, HapticKind.CONFIRM, feedback.hapticsEnabled)
                                    scope.launch { performSound(context, SoundCue.CONFIRM, feedback.soundEnabled) }
                                    viewModel.confirmReview(tx) { confirmed++ }
                                },
                                onFix = { cat, saveRule ->
                                    performHaptic(haptics, HapticKind.CONFIRM, feedback.hapticsEnabled)
                                    scope.launch { performSound(context, SoundCue.CONFIRM, feedback.soundEnabled) }
                                    viewModel.fixAndConfirmReview(tx, cat, saveRule) { confirmed++ }
                                },
                                onDelete = { viewModel.deleteTransaction(tx.id) }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }
                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewCard(
    tx: Transaction,
    onConfirm: () -> Unit,
    onFix: (String, Boolean) -> Unit,
    onDelete: () -> Unit
) {
    var picked by remember(tx.id) { mutableStateOf(tx.category) }
    var saveRule by remember(tx.id) { mutableStateOf(false) }
    var showSms by remember(tx.id) { mutableStateOf(false) }
    val flags = remember(tx.validationFlags) { ValidationFlag.parseAll(tx.validationFlags) }
    val tier = remember(tx.classificationConfidence, flags) {
        ClassificationValidator.tierFor(tx.classificationConfidence, flags)
    }
    val confPct = (tx.classificationConfidence * 100f).roundToInt()
    val cardHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val cardFeedback = LocalFeedbackConfig.current
    val shadowAccent = when (tier) {
        ConfidenceTier.FLAGGED -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
        ConfidenceTier.CHECK -> RisoPink.copy(alpha = 0.45f)
        ConfidenceTier.HIGH -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
    }
    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(2.dp, RisoInk),
        modifier = Modifier
            .fillMaxWidth()
            .risoHardShadow(offset = 4.dp, shadowColor = shadowAccent, radius = 6.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MerchantTile(category = tx.category, sizeDp = 48)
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
                    Text(
                        SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault()).format(Date(tx.timestamp)),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                }
                Text(
                    formatRs(tx.amountMinor),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    style = TextStyle(fontFamily = DisplayFontFamily, letterSpacing = 0.sp, fontFeatureSettings = "tnum")
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AutoBadge(tx.category)
                // Confidence tier pill (icon + text, never color alone)
                val tierBg = when (tier) {
                    ConfidenceTier.FLAGGED -> MaterialTheme.colorScheme.errorContainer
                    ConfidenceTier.CHECK -> MaterialTheme.colorScheme.primaryContainer
                    ConfidenceTier.HIGH -> MaterialTheme.colorScheme.secondaryContainer
                }
                val tierFg = when (tier) {
                    ConfidenceTier.FLAGGED -> MaterialTheme.colorScheme.onErrorContainer
                    ConfidenceTier.CHECK -> MaterialTheme.colorScheme.onPrimaryContainer
                    ConfidenceTier.HIGH -> MaterialTheme.colorScheme.onSecondaryContainer
                }
                Surface(
                    color = tierBg,
                    shape = CornerRisoChip,
                    border = BorderStroke(1.2.dp, RisoInk)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Icon(
                            if (tier == ConfidenceTier.FLAGGED) Icons.Rounded.Warning else Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = tierFg,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            if (confPct > 0) "${tier.label} $confPct%" else tier.label,
                            color = tierFg,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                        )
                    }
                }
                if (tx.classificationSource.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = CornerRisoChip,
                        border = BorderStroke(1.2.dp, RisoInk)
                    ) {
                        Text(
                            ClassificationValidator.sourceDisplayLabel(tx.classificationSource),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TextStyle(fontFamily = AppFontFamily),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                flags.forEach { flag ->
                    Surface(
                        color = if (flag.severity >= 3) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = CornerRisoChip,
                        border = BorderStroke(1.dp, RisoInk)
                    ) {
                        Text(
                            flag.label,
                            color = if (flag.severity >= 3) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFamily = AppFontFamily),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            if (tx.smsBody.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = { showSms = !showSms },
                    modifier = Modifier.heightIn(min = 40.dp)
                ) {
                    Icon(
                        if (showSms) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        if (showSms) "Hide redacted SMS" else "View redacted SMS",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
                if (showSms) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = CornerSmall,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            ClassificationValidator.redactSmsForDisplay(tx.smsBody),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            style = TextStyle(fontFamily = AppFontFamily),
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Categories.EXPENSE.filter { it != Categories.TRANSFER }.forEach { cat ->
                    val selected = picked == cat
                    FilterChip(
                        selected = selected,
                        onClick = {
                            if (picked != cat) performHaptic(cardHaptics, HapticKind.TICK, cardFeedback.hapticsEnabled)
                            picked = cat
                        },
                        shape = CornerRisoChip,
                        label = {
                            Text(
                                cat,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                maxLines = 1,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                style = TextStyle(fontFamily = AppFontFamily, letterSpacing = 0.5.sp)
                            )
                        },
                        leadingIcon = {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    painter = painterResource(categoryIcon(cat)),
                                    contentDescription = cat,
                                    tint = categoryColor(cat),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.Transparent,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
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
            if (picked != tx.category && !ClassificationValidator.isGenericMerchant(tx.shortTitle())) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Checkbox(
                        checked = saveRule,
                        onCheckedChange = { saveRule = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = MaterialTheme.colorScheme.primary,
                            checkmarkColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                    Text(
                        "Always tag \"${tx.shortTitle().substringBefore(" ·").trim()}\" as $picked",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (picked == tx.category) onConfirm() else onFix(picked, saveRule)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                    shape = CornerRisoCard,
                    border = BorderStroke(2.dp, RisoInk),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .risoHardShadow(offset = 3.dp, shadowColor = RisoInk, radius = 6.dp)
                ) {
                    Text(
                        (if (picked == tx.category) "CONFIRM TAG" else "SAVE & CONFIRM"),
                        style = risoLabelStyle(MaterialTheme.colorScheme.onPrimary),
                        maxLines = 1
                    )
                }
                TextButton(
                    onClick = onDelete,
                    modifier = Modifier.heightIn(min = 52.dp)
                ) {
                    Text("DELETE", style = risoLabelStyle(MaterialTheme.colorScheme.error))
                }
            }
        }
    }
}
