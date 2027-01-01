package com.minimalist.expenses.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.minimalist.expenses.data.formatRs
import com.minimalist.expenses.data.parseRupees
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TOTAL_ONBOARDING_STEPS = 4

@Composable
private fun onboardingIsDark(): Boolean = MaterialTheme.colorScheme.background == RisoDarkPaper

/** v4 first-run: value before asking. Gated in ExpenseRoot. */
@Composable
fun OnboardingScreen(viewModel: ExpenseViewModel, onFinished: () -> Unit) {
    // Saveable: a rotation mid-tour returns to the same page.
    var page by rememberSaveable { mutableStateOf(0) }
    // System back walks the tour backwards rather than leaving the app.
    BackHandler(enabled = page > 0) { page -= 1 }
    val reducedMotion = LocalReducedMotion.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
    ) {
        OnboardingHeader(
            page = page,
            total = TOTAL_ONBOARDING_STEPS,
            reducedMotion = reducedMotion,
            onBack = { if (page > 0) page -= 1 }
        )
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // Direction-aware page travel mirrored with the feed motion language.
            AnimatedContent(
                targetState = page,
                transitionSpec = {
                    val forward = targetState > initialState
                    val offset = if (reducedMotion) M3SnapOffset else M3EnterSpringOffset
                    val alpha = if (reducedMotion) M3SnapFloat else M3EffectsSpringFloat
                    if (forward) {
                        (slideInHorizontally(animationSpec = offset) { it / 3 } +
                            fadeIn(animationSpec = alpha))
                            .togetherWith(
                                slideOutHorizontally(animationSpec = offset) { -it / 3 } +
                                    fadeOut(animationSpec = alpha)
                            )
                    } else {
                        (slideInHorizontally(animationSpec = offset) { -it / 3 } +
                            fadeIn(animationSpec = alpha))
                            .togetherWith(
                                slideOutHorizontally(animationSpec = offset) { it / 3 } +
                                    fadeOut(animationSpec = alpha)
                            )
                    }
                },
                label = "onboardingTravel"
            ) { targetPage ->
                OnboardingPage(
                    page = targetPage,
                    onNext = { page += 1 },
                    onBack = { page -= 1 },
                    viewModel = viewModel,
                    onFinished = onFinished
                )
            }
        }
    }
}

@Composable
private fun OnboardingHeader(
    page: Int,
    total: Int,
    reducedMotion: Boolean,
    onBack: () -> Unit
) {
    val stroke = risoStrokeColor()
    val softInk = risoSoftInkColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        if (page > 0) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        } else {
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                RisoRegistrationMark(color = softInk, sizeDp = 16.dp)
            }
        }

        // Tactile Riso step progress bars.
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(total) { idx ->
                val active = idx == page
                val done = idx < page
                val w by animateDpAsState(
                    targetValue = if (active) 28.dp else 10.dp,
                    animationSpec = if (reducedMotion) M3SnapDp else M3SpatialSpringDp,
                    label = "stepWidth$idx"
                )
                val fill by animateColorAsState(
                    targetValue = when {
                        active -> MaterialTheme.colorScheme.primary
                        done -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    animationSpec = if (reducedMotion) M3SnapColor else M3EffectsSpringColor,
                    label = "stepFill$idx"
                )
                Box(
                    modifier = Modifier
                        .width(w)
                        .height(8.dp)
                        .clip(CornerRisoChip)
                        .background(fill)
                        .border(1.5.dp, if (active) stroke else stroke.copy(alpha = 0.7f), CornerRisoChip)
                )
            }
        }

        Text(
            String.format(Locale.getDefault(), "%02d / %02d", page + 1, total),
            color = softInk,
            style = risoLabelStyle(softInk).copy(fontFeatureSettings = "tnum"),
            textAlign = TextAlign.End,
            modifier = Modifier.width(54.dp)
        )
    }
}

@Composable
private fun OnboardingEyebrow(text: String, accent: Color = MaterialTheme.colorScheme.primary) {
    val contentOnAccent = if (accent == RisoYellow || accent == MaterialTheme.colorScheme.primary) RisoInk else Color.White
    Surface(
        shape = CornerRisoChip,
        color = accent,
        border = BorderStroke(1.5.dp, risoStrokeColor())
    ) {
        Text(
            text,
            color = contentOnAccent,
            style = risoLabelStyle(contentOnAccent),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun OnboardingHeadline(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurface,
        style = TextStyle(
            fontFamily = DisplayFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 32.sp,
            lineHeight = 38.sp,
            letterSpacing = (-0.4).sp
        )
    )
}

@Composable
private fun OnboardingPage(
    page: Int,
    onNext: () -> Unit,
    onBack: () -> Unit,
    viewModel: ExpenseViewModel,
    onFinished: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        when (page) {
            0 -> OnboardingValueProp(onNext = onNext, onSkip = {
                viewModel.setOnboardingDone()
                onFinished()
            })
            // Play SMS policy: prominent disclosure BEFORE any system SMS permission request.
            1 -> OnboardingSmsDisclosure(
                onNext = onNext,
                onSkip = { onNext(); onNext() }
            )
            2 -> OnboardingSms(
                viewModel,
                onNext = onNext,
                onSkip = onNext
            )
            else -> OnboardingSuggest(
                viewModel,
                onFinished = {
                    viewModel.setOnboardingDone()
                    onFinished()
                }
            )
        }
    }
}

@Composable
private fun OnboardingValueProp(onNext: () -> Unit, onSkip: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 18.dp, bottom = 12.dp)
        ) {
            OnboardingEyebrow("WELCOME")
            Spacer(modifier = Modifier.height(14.dp))
            OnboardingHeadline("Money, tracked\nby itself.")
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                "Your bank SMS already lists every spend. This app reads them on your phone — never uploaded — and distills them into one monthly number.",
                color = risoSoftInkColor(),
                fontSize = 15.sp,
                lineHeight = 22.sp,
                style = TextStyle(fontFamily = AppFontFamily)
            )
            Spacer(modifier = Modifier.height(22.dp))
            OnboardingBullet(
                icon = Icons.Rounded.Sms,
                accent = RisoYellow,
                title = "Auto-capture",
                sub = "Every debit SMS becomes an entry. Zero typing."
            )
            OnboardingBullet(
                icon = Icons.Rounded.Sell,
                accent = RisoPink,
                title = "Auto-tagged",
                sub = "Food, travel, bills — sorted on-device, you confirm."
            )
            OnboardingBullet(
                icon = Icons.Rounded.DonutLarge,
                accent = RisoGreen,
                title = "One number",
                sub = "A monthly target plus pace. That's the whole system."
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        LimeButton("How it works — next", onClick = onNext)
        CenterSkip("Skip tour", onClick = onSkip)
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun OnboardingBullet(
    icon: ImageVector,
    title: String,
    sub: String,
    accent: Color = MaterialTheme.colorScheme.primary
) {
    val stroke = risoStrokeColor()
    val shadow = risoShadowColor()
    val iconTint = if (accent == RisoYellow) RisoInk else Color.White
    Card(
        shape = CornerRisoCard,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(2.dp, stroke),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .risoHardShadow(offset = 2.dp, shadowColor = shadow, radius = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CornerRisoChip)
                    .background(accent)
                    .border(1.5.dp, stroke, CornerRisoChip),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title.uppercase(Locale.getDefault()),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = risoLabelStyle(MaterialTheme.colorScheme.onSurface)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    sub,
                    color = risoSoftInkColor(),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    style = TextStyle(fontFamily = AppFontFamily)
                )
            }
        }
    }
}

/**
 * Prominent SMS-access disclosure (Play policy), shown BEFORE the system
 * permission request. Copy is short and honest: why, what is (and isn't) read,
 * on-device, and the decline path (manual entry).
 */
@Composable
private fun OnboardingSmsDisclosure(onNext: () -> Unit, onSkip: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 18.dp, bottom = 12.dp)
        ) {
            OnboardingEyebrow("PRIVACY FIRST", accent = RisoBlue)
            Spacer(modifier = Modifier.height(14.dp))
            OnboardingHeadline("What SMS access\nreally means.")
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                "Plain facts before you decide — nothing here asks for permission yet.",
                color = risoSoftInkColor(),
                fontSize = 15.sp,
                lineHeight = 22.sp,
                style = TextStyle(fontFamily = AppFontFamily)
            )
            Spacer(modifier = Modifier.height(20.dp))
            OnboardingBullet(
                icon = Icons.Rounded.Sms,
                accent = RisoYellow,
                title = "Why we ask",
                sub = "Bank debit alerts become entries automatically. Nothing else."
            )
            OnboardingBullet(
                icon = Icons.Rounded.Shield,
                accent = RisoBlue,
                title = "Only bank senders",
                sub = "Only bank sender IDs are read. Personal chats and OTPs are skipped."
            )
            OnboardingBullet(
                icon = Icons.Rounded.Smartphone,
                accent = RisoGreen,
                title = "Stays on your phone",
                sub = "Reading and parsing happen on-device. Nothing is uploaded, ever."
            )
            OnboardingBullet(
                icon = Icons.Rounded.TouchApp,
                accent = RisoPink,
                title = "Your choice",
                sub = "Say no and log by hand — the app works fully either way."
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        LimeButton("I understand — continue", onClick = onNext)
        CenterSkip("I'll add entries by hand", onClick = onSkip)
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun OnboardingSms(viewModel: ExpenseViewModel, onNext: () -> Unit, onSkip: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val smsEnabled by viewModel.smsEnabled.collectAsState()
    val scanning by viewModel.scanningSms.collectAsState()
    var status by remember { mutableStateOf<String?>(null) }
    var scanned by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
    val stroke = risoStrokeColor()
    val shadow = risoShadowColor()
    val softInk = risoSoftInkColor()

    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) {
            viewModel.setSmsEnabled(true)
            status = null
        } else {
            status = "Permission denied — you can add entries by hand instead."
        }
    }

    fun request() {
        val recv = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECEIVE_SMS
        ) == PackageManager.PERMISSION_GRANTED
        val read = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_SMS
        ) == PackageManager.PERMISSION_GRANTED
        if (recv && read) {
            viewModel.setSmsEnabled(true)
        } else {
            permission.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS))
        }
    }

    fun scan() {
        viewModel.importOldSms(context, 6) { msg ->
            status = msg
            scanned = true
            performHaptic(haptics, HapticKind.CONFIRM, feedback.hapticsEnabled)
            scope.launch { performSound(context, SoundCue.ALL_CLEAR, feedback.soundEnabled) }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 18.dp, bottom = 12.dp)
        ) {
            OnboardingEyebrow("6-MONTH IMPORT", accent = RisoGreen)
            Spacer(modifier = Modifier.height(14.dp))
            OnboardingHeadline("Let your bank SMS\ndo the work.")
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                "Enable SMS access and we'll pull your last 6 months of spends in seconds. Only bank senders are read — personal chats are never opened.",
                color = softInk,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                style = TextStyle(fontFamily = AppFontFamily)
            )
            Spacer(modifier = Modifier.height(24.dp))

            // Tactile status card reflecting the live permission/scan step.
            val cardBg = when {
                scanned -> MaterialTheme.colorScheme.secondaryContainer
                scanning -> MaterialTheme.colorScheme.tertiaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainer
            }
            val cardFg = when {
                scanned -> MaterialTheme.colorScheme.onSecondaryContainer
                scanning -> MaterialTheme.colorScheme.onTertiaryContainer
                else -> MaterialTheme.colorScheme.onSurface
            }
            Card(
                shape = CornerRisoCard,
                colors = CardDefaults.cardColors(containerColor = cardBg),
                border = BorderStroke(2.dp, stroke),
                modifier = Modifier
                    .fillMaxWidth()
                    .risoHardShadow(offset = 3.dp, shadowColor = shadow, radius = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when {
                        scanning -> {
                            CircularProgressIndicator(
                                color = cardFg,
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 3.dp
                            )
                        }
                        scanned -> {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Scan complete",
                                tint = cardFg,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        else -> {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CornerRisoChip)
                                    .background(if (smsEnabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary)
                                    .border(1.5.dp, stroke, CornerRisoChip),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (smsEnabled) Icons.Rounded.CheckCircle else Icons.Rounded.Sms,
                                    contentDescription = null,
                                    tint = if (smsEnabled) Color.White else RisoInk,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            when {
                                scanned -> "IMPORT COMPLETE"
                                scanning -> "READING BANK SMS"
                                smsEnabled -> "READY TO SCAN"
                                else -> "PERMISSION NEEDED"
                            },
                            color = cardFg,
                            style = risoLabelStyle(cardFg)
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            status ?: when {
                                scanning -> "Parsing debits & credits on your device…"
                                smsEnabled -> "Tap below to import the last 6 months."
                                else -> "Grant read-only bank alert access to start."
                            },
                            color = cardFg.copy(alpha = 0.85f),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        when {
            !smsEnabled -> LimeButton("Enable SMS access", onClick = ::request)
            !scanned && !scanning -> LimeButton("Scan last 6 months", onClick = ::scan)
            scanning -> {
                Button(
                    onClick = {},
                    enabled = false,
                    shape = CornerRisoCard,
                    colors = ButtonDefaults.buttonColors(
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        disabledContentColor = softInk
                    ),
                    border = BorderStroke(2.dp, stroke.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                ) {
                    Text("SCANNING…", style = risoLabelStyle(softInk).copy(fontSize = 12.sp))
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
            else -> LimeButton("See what we found", onClick = onNext)
        }
        if (!smsEnabled) {
            CenterSkip("I'll add entries by hand", onClick = onSkip)
        } else if (!scanning) {
            CenterSkip("Skip scan", onClick = onNext)
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun OnboardingSuggest(viewModel: ExpenseViewModel, onFinished: () -> Unit) {
    val scope = rememberCoroutineScope()
    val history by viewModel.history.collectAsState()
    var suggestion by remember { mutableStateOf<Long?>(null) }
    var manual by remember { mutableStateOf(false) }
    var manualText by remember { mutableStateOf("") }
    val stroke = risoStrokeColor()
    val shadow = risoShadowColor()
    val softInk = risoSoftInkColor()
    val dark = onboardingIsDark()

    LaunchedEffect(Unit) {
        val lastMonth = withContext(Dispatchers.IO) { viewModel.spendForMonthOffset(-1) }
        suggestion = if (lastMonth > 0) {
            val step = 500_000L
            ((lastMonth + step - 1) / step * step).coerceAtLeast(1_000_000L)
        } else {
            0L
        }
    }

    val found = history.size
    val numeralAccent = if (dark) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 18.dp, bottom = 12.dp)
        ) {
            OnboardingEyebrow(
                if (found > 0) "$found FOUND" else "FINAL STEP",
                accent = if (found > 0) RisoGreen else RisoYellow
            )
            Spacer(modifier = Modifier.height(14.dp))
            OnboardingHeadline(
                if (found > 0) "We found $found\n${if (found == 1) "entry" else "entries"}."
                else "A fresh start."
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                if (found > 0) "Auto-tagged and ready to confirm. One last thing — your monthly number."
                else "No past spends found. Set your monthly number to begin.",
                color = softInk,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
            )
            Spacer(modifier = Modifier.height(24.dp))
            when {
                suggestion == null -> {
                    Card(
                        shape = CornerRisoCard,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(2.dp, stroke),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 3.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                "Calculating suggestion…",
                                color = softInk,
                                fontSize = 14.sp,
                                style = TextStyle(fontFamily = AppFontFamily)
                            )
                        }
                    }
                }
                suggestion!! > 0 && !manual -> {
                    Card(
                        shape = CornerRisoCard,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(2.dp, stroke),
                        modifier = Modifier
                            .fillMaxWidth()
                            .risoHardShadow(offset = 4.dp, shadowColor = shadow, radius = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .risoHalftone(
                                    progress = 0.14f,
                                    dotColor = MaterialTheme.colorScheme.primary.copy(alpha = if (dark) 0.12f else 0.24f)
                                )
                        ) {
                            Column(modifier = Modifier.padding(18.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "SUGGESTED FROM LAST MONTH",
                                        color = softInk,
                                        style = risoLabelStyle(softInk)
                                    )
                                    RisoRegistrationMark(color = softInk, sizeDp = 12.dp)
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                    val numeralSp = fittedNumeralSp(
                                        availableWidthDp = maxWidth.value,
                                        glyphCount = formatRs(suggestion!!).length,
                                        minSp = 30f,
                                        maxSp = 48f
                                    )
                                    Text(
                                        formatRs(suggestion!!),
                                        color = numeralAccent,
                                        style = heroNumeralScaled(numeralSp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    "Rounded up to the nearest ₹5,000 for breathing room.",
                                    color = softInk,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                                )
                            }
                        }
                    }
                }
                else -> {
                    Card(
                        shape = CornerRisoCard,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(2.dp, stroke),
                        modifier = Modifier
                            .fillMaxWidth()
                            .risoHardShadow(offset = 3.dp, shadowColor = shadow, radius = 6.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                "MONTHLY SPENDING TARGET",
                                color = softInk,
                                style = risoLabelStyle(softInk)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = manualText,
                                onValueChange = { raw ->
                                    var s = raw.filter { c -> c.isDigit() || c == '.' }
                                    if (s.count { c -> c == '.' } > 1) {
                                        val d = s.indexOf('.')
                                        s = s.take(d + 1) + s.drop(d + 1).filter { c -> c != '.' }
                                    }
                                    val dot = s.indexOf('.')
                                    if (dot >= 0) s = s.take(dot + 1) + s.drop(dot + 1).take(2)
                                    manualText = s.take(13)
                                },
                                prefix = {
                                    Text(
                                        "₹ ",
                                        color = softInk,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Bold,
                                        style = TextStyle(fontFamily = DisplayFontFamily)
                                    )
                                },
                                placeholder = {
                                    Text(
                                        "per month",
                                        color = softInk.copy(alpha = 0.7f),
                                        fontSize = 16.sp,
                                        style = TextStyle(fontFamily = AppFontFamily)
                                    )
                                },
                                textStyle = TextStyle(
                                    fontFamily = DisplayFontFamily,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 22.sp,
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
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        when {
            suggestion == null -> Unit
            suggestion!! > 0 && !manual -> {
                LimeButton("Set ${formatRs(suggestion!!)} target", onClick = {
                    viewModel.setMonthlyTarget(suggestion!!)
                    onFinished()
                })
                CenterSkip("Enter a different number", onClick = { manual = true })
            }
            else -> {
                LimeButton("Set target", onClick = {
                    scope.launch {
                        val amt = withContext(Dispatchers.Default) { parseRupees(manualText) } ?: 0L
                        if (amt > 0) {
                            viewModel.setMonthlyTarget(amt)
                            onFinished()
                        } else {
                            viewModel.toast("Enter an amount above zero.")
                        }
                    }
                })
                if (suggestion!! > 0) {
                    CenterSkip("Back to suggestion", onClick = { manual = false })
                }
            }
        }
        CenterSkip("Skip for now", onClick = onFinished)
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
fun LimeButton(label: String, onClick: () -> Unit) {
    val shadow = risoShadowColor()
    val stroke = risoStrokeColor()
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = RisoInk
        ),
        border = BorderStroke(2.dp, stroke),
        shape = CornerRisoCard,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .risoHardShadow(offset = 4.dp, shadowColor = shadow, radius = 6.dp)
    ) {
        Text(
            label.uppercase(Locale.getDefault()),
            style = risoLabelStyle(RisoInk).copy(
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Black,
                fontFeatureSettings = "tnum"
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
    Spacer(modifier = Modifier.height(6.dp))
}

@Composable
private fun CenterSkip(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(
                label.uppercase(Locale.getDefault()),
                style = risoLabelStyle(risoSoftInkColor())
            )
        }
    }
}
