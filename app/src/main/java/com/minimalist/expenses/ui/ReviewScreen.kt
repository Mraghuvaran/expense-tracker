package com.minimalist.expenses.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
    val strokeColor = risoStrokeColor()
    val shadowColor = risoShadowColor()
    val softInk = risoSoftInkColor()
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
        // Full-bleed header plate with crisp 2dp bottom rule separating it from
        // the scrolling review cards in both light and dark modes.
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
                    RisoRegistrationMark(color = softInk, sizeDp = 12.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "REVIEW QUEUE",
                        color = softInk,
                        style = risoLabelStyle(softInk),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = CornerRisoChip,
                        border = BorderStroke(1.5.dp, strokeColor),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable {
                                performHaptic(queueHaptics, HapticKind.TICK, queueFeedback.hapticsEnabled)
                                showDiagnostics = true
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Analytics,
                                contentDescription = "AI diagnostics",
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                if (report.totalFeedback > 0) "${report.accuracyPct}% ACC" else "STATS",
                                style = risoLabelStyle(MaterialTheme.colorScheme.onTertiaryContainer),
                                maxLines = 1
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    TextButton(
                        onClick = onClose,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("DONE", style = risoLabelStyle(MaterialTheme.colorScheme.onSurface))
                    }
                }
                if (queue.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    // Fluid display count sized to the band (my design decision, not M3).
                    val totalSession = confirmed + queue.size
                    val progressVal = if (totalSession > 0) confirmed.toFloat() / totalSession.toFloat() else 0f
                    val progressPct = (progressVal * 100f).roundToInt()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        BoxWithConstraints(modifier = Modifier.weight(1f)) {
                            val numeralSp = fittedNumeralSp(
                                availableWidthDp = maxWidth.value,
                                glyphCount = "${queue.size}".length,
                                minSp = 36f,
                                maxSp = 48f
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
                                    color = softInk,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    style = TextStyle(fontFamily = AppFontFamily),
                                    modifier = Modifier.padding(bottom = 7.dp)
                                )
                            }
                        }
                        if (confirmed > 0) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = CornerRisoChip,
                                border = BorderStroke(1.dp, strokeColor),
                                modifier = Modifier.padding(bottom = 7.dp)
                            ) {
                                Text(
                                    "$confirmed DONE · $progressPct%",
                                    style = risoLabelStyle(MaterialTheme.colorScheme.onSecondaryContainer),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        } else {
                            Text(
                                "0% DONE",
                                style = risoLabelStyle(softInk),
                                modifier = Modifier.padding(bottom = 9.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    RisoHalftoneMeter(
                        progress = progressVal,
                        fillColor = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    )
                    if (report.highConfidencePendingCount > 0) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = {
                                performHaptic(queueHaptics, HapticKind.CONFIRM, queueFeedback.hapticsEnabled)
                                queueScope.launch {
                                    performSound(queueContext, SoundCue.CONFIRM, queueFeedback.soundEnabled)
                                }
                                viewModel.confirmAllHighConfidence { n ->
                                    confirmed += n
                                    if (n > 0) viewModel.toast("Confirmed $n high-confidence tags")
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            shape = CornerRisoCard,
                            border = BorderStroke(2.dp, strokeColor),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .risoHardShadow(offset = 3.dp, shadowColor = shadowColor, radius = 6.dp)
                        ) {
                            Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "CONFIRM ${report.highConfidencePendingCount} HIGH-CONFIDENCE",
                                style = risoLabelStyle(MaterialTheme.colorScheme.onSecondaryContainer),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 2.dp, color = strokeColor)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp)
        ) {
        Spacer(modifier = Modifier.height(14.dp))
        if (queue.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    shape = CornerRisoCard,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(2.dp, strokeColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .risoHardShadow(offset = 4.dp, shadowColor = shadowColor, radius = 6.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CornerRisoChip)
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .border(2.dp, strokeColor, CornerRisoChip),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            "All clear",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = displayTitle()
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Every auto-tag is confirmed.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = onClose,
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
                                Text("BACK", style = risoLabelStyle(MaterialTheme.colorScheme.onPrimary))
                            }
                            if (report.totalFeedback > 0) {
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    shape = CornerRisoCard,
                                    border = BorderStroke(2.dp, strokeColor),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clickable { showDiagnostics = true }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 14.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Analytics,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            "VIEW STATS",
                                            style = risoLabelStyle(MaterialTheme.colorScheme.onTertiaryContainer)
                                        )
                                    }
                                }
                            }
                        }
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
    val reducedMotion = LocalReducedMotion.current
    val strokeColor = risoStrokeColor()
    val shadowColor = risoShadowColor()
    val softInk = risoSoftInkColor()
    val shadowAccent = when (tier) {
        ConfidenceTier.FLAGGED -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
        ConfidenceTier.CHECK -> RisoPink.copy(alpha = 0.45f)
        ConfidenceTier.HIGH -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
    }
    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(2.dp, strokeColor),
        modifier = Modifier
            .fillMaxWidth()
            .risoHardShadow(offset = 4.dp, shadowColor = shadowAccent, radius = 6.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MerchantTile(category = tx.category, sizeDp = 48, merchantName = tx.shortTitle())
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tx.shortTitle(),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = AppFontFamily)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault()).format(Date(tx.timestamp)),
                        color = softInk,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    (if (tx.isIncome) "+" else "") + formatRs(tx.amountMinor),
                    color = if (tx.isIncome) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                    fontSize = 21.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    style = TextStyle(fontFamily = DisplayFontFamily, letterSpacing = (-0.2).sp, fontFeatureSettings = "tnum")
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            // Primary provenance strip: confidence tier + source badge + AUTO
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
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
                    border = BorderStroke(1.2.dp, strokeColor)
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
                            style = TextStyle(fontFamily = AppFontFamily, letterSpacing = 0.6.sp, fontFeatureSettings = "tnum")
                        )
                    }
                }
                if (tx.classificationSource.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = CornerRisoChip,
                        border = BorderStroke(1.2.dp, strokeColor)
                    ) {
                        Text(
                            ClassificationValidator.sourceDisplayLabel(tx.classificationSource),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TextStyle(fontFamily = AppFontFamily, letterSpacing = 0.6.sp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                AutoBadge(tx.category)
            }
            if (flags.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    flags.forEach { flag ->
                        val severe = flag.severity >= 3
                        Surface(
                            color = if (severe) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer,
                            shape = CornerRisoChip,
                            border = BorderStroke(1.dp, if (severe) MaterialTheme.colorScheme.error else strokeColor.copy(alpha = 0.7f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                if (severe) {
                                    Icon(
                                        Icons.Rounded.Warning,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                }
                                Text(
                                    flag.label,
                                    color = if (severe) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = TextStyle(fontFamily = AppFontFamily)
                                )
                            }
                        }
                    }
                }
            }
            if (tx.smsBody.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(CornerRisoChip)
                        .clickable {
                            performHaptic(cardHaptics, HapticKind.TICK, cardFeedback.hapticsEnabled)
                            showSms = !showSms
                        }
                        .padding(horizontal = 4.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ReceiptLong,
                        contentDescription = null,
                        tint = softInk,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (showSms) "HIDE REDACTED SMS" else "VIEW REDACTED SMS",
                        style = risoLabelStyle(softInk),
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        if (showSms) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = softInk,
                        modifier = Modifier.size(18.dp)
                    )
                }
                AnimatedVisibility(
                    visible = showSms,
                    enter = if (reducedMotion) fadeIn(M3SnapFloat) else fadeIn() + expandVertically(M3EnterSpringSize),
                    exit = if (reducedMotion) fadeOut(M3SnapFloat) else fadeOut() + shrinkVertically()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = CornerRisoChip,
                            border = BorderStroke(1.5.dp, strokeColor),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "SMS RECEIPT SLIP · MASKED",
                                        style = risoLabelStyle(softInk)
                                    )
                                    if (tx.smsSender.isNotBlank()) {
                                        Text(
                                            tx.smsSender.take(16),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            style = TextStyle(fontFamily = AppFontFamily)
                                        )
                                    }
                                }
                                HorizontalDivider(color = strokeColor.copy(alpha = 0.35f), thickness = 1.dp)
                                Text(
                                    ClassificationValidator.redactSmsForDisplay(tx.smsBody),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum"),
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                        PerforatedReceiptEdge(
                            fillColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            toothRadius = 4.dp
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                "ASSIGN CATEGORY",
                style = risoLabelStyle(softInk)
            )
            Spacer(modifier = Modifier.height(6.dp))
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
                                style = TextStyle(fontFamily = AppFontFamily, letterSpacing = 0.3.sp)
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
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = strokeColor.copy(alpha = 0.65f),
                            selectedBorderColor = strokeColor,
                            borderWidth = 1.5.dp,
                            selectedBorderWidth = 2.dp
                        )
                    )
                }
            }
            if (picked != tx.category && !ClassificationValidator.isGenericMerchant(tx.shortTitle())) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = CornerRisoChip,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { saveRule = !saveRule }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 12.dp, top = 2.dp, bottom = 2.dp)
                    ) {
                        Checkbox(
                            checked = saveRule,
                            onCheckedChange = { saveRule = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = MaterialTheme.colorScheme.primary,
                                checkmarkColor = MaterialTheme.colorScheme.onPrimary,
                                uncheckedColor = strokeColor
                            )
                        )
                        Text(
                            "Always tag \"${tx.shortTitle().substringBefore(" ·").trim()}\" as $picked",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        if (picked == tx.category) onConfirm() else onFix(picked, saveRule)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = CornerRisoCard,
                    border = BorderStroke(2.dp, strokeColor),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .risoHardShadow(offset = 3.dp, shadowColor = shadowColor, radius = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (picked == tx.category) "CONFIRM TAG" else "SAVE & CONFIRM",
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
