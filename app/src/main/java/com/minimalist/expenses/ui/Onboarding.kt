package com.minimalist.expenses.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.minimalist.expenses.data.formatRs
import com.minimalist.expenses.data.parseRupees
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
/** v4 first-run: value before asking. Gated in ExpenseRoot. */
@Composable
fun OnboardingScreen(viewModel: ExpenseViewModel, onFinished: () -> Unit) {
    // Saveable: a rotation mid-tour returns to the same page.
    var page by rememberSaveable { mutableStateOf(0) }
    // System back walks the tour backwards rather than leaving the app.
    BackHandler(enabled = page > 0) { page -= 1 }
    val reducedMotion = LocalReducedMotion.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .padding(horizontal = 24.dp)
    ) {
        // Page-to-page travel: horizontal slide + fade on the product's
        // enter springs, direction-aware (forward slides left, back slides
        // right) — the tour feels like walking through rooms, not swapping
        // cards. Creative decision (not M3): M3 publishes no page-travel
        // choreography; springs + fade here mirror the feed's own motion
        // language. Reduced motion: content swaps with no travel.
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val forward = targetState > initialState
                val offset = if (reducedMotion) {
                    M3SnapOffset
                } else {
                    M3EnterSpringOffset
                }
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
            // Play SMS policy: prominent disclosure BEFORE any system SMS
            // permission request. Declining routes to the manual-entry path.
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
        Spacer(modifier = Modifier.height(72.dp))
        Text(
            "MONEY, TRACKED\nBY ITSELF.",
            color = MaterialTheme.colorScheme.onSurface,
            // Expressive pass (Sep 2026): the onboarding hero speaks in the
            // product's Fraunces editorial voice (SemiBold 36/44) instead of
            // Inter — this is the first screen, so it sets the voice the hero
            // numerals continue. My design decision (not M3): M3's display
            // scale has no serif slot in this product's mapping.
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFamily = DisplayFontFamily, fontSize = 36.sp, lineHeight = 44.sp, letterSpacing = 0.sp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            "Your bank SMS already lists every spend. This app just reads them — on your phone, never uploaded — and turns them into one monthly number.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 15.sp,
            style = TextStyle(fontFamily = AppFontFamily)
        )
        Spacer(modifier = Modifier.height(28.dp))
        OnboardingBullet(Icons.Rounded.Sms, "Auto-capture", "Every debit SMS becomes an entry. No typing.")
        OnboardingBullet(Icons.Rounded.Sell, "Auto-tagged", "Food, travel, bills — sorted instantly, you confirm.")
        OnboardingBullet(Icons.Rounded.DonutLarge, "One number", "A monthly target plus pace. That's the whole system.")
        Spacer(modifier = Modifier.weight(1f))
        LimeButton("How it works — next", onClick = onNext)
        CenterSkip("Skip tour", onClick = onSkip)
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun OnboardingBullet(icon: ImageVector, title: String, sub: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .border(2.dp, RisoInk, CornerRisoChip)
                .clip(CornerRisoChip)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.padding(horizontal = 6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title.uppercase(java.util.Locale.getDefault()),
                color = MaterialTheme.colorScheme.onSurface,
                style = risoLabelStyle(MaterialTheme.colorScheme.onSurface)
            )
            Text(
                sub,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                style = TextStyle(fontFamily = AppFontFamily)
            )
        }
    }
}

/**
 * Prominent SMS-access disclosure (Play policy), shown BEFORE the system
 * permission request. Static layout — no motion, reduced-motion safe.
 * Copy is short and honest: why, what is (and isn't) read, on-device, and
 * the decline path (manual entry, which already exists).
 */
@Composable
private fun OnboardingSmsDisclosure(onNext: () -> Unit, onSkip: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        Spacer(modifier = Modifier.height(72.dp))
        Text(
            "WHAT SMS ACCESS\nMEANS.",
            color = MaterialTheme.colorScheme.onSurface,
            // Same Fraunces hero voice as the value prop: every onboarding
            // headline speaks the product's editorial voice.
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFamily = DisplayFontFamily, fontSize = 36.sp, lineHeight = 44.sp, letterSpacing = 0.sp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            "Plain facts before you decide — nothing here asks for permission yet.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 15.sp,
            style = TextStyle(fontFamily = AppFontFamily)
        )
        Spacer(modifier = Modifier.height(28.dp))
        OnboardingBullet(Icons.Rounded.Sms, "Why we ask", "Bank debit alerts become entries by themselves. That is the only reason.")
        OnboardingBullet(Icons.Rounded.Shield, "Only bank senders", "Only bank sender IDs are read. Personal chats and OTPs are never opened.")
        OnboardingBullet(Icons.Rounded.Smartphone, "Stays on your phone", "Reading and parsing happen on-device. Nothing is uploaded, ever.")
        OnboardingBullet(Icons.Rounded.TouchApp, "Your choice", "Say no and add entries by hand — the app works fully either way.")
        Spacer(modifier = Modifier.weight(1f))
        LimeButton("I understand — continue", onClick = onNext)
        CenterSkip("I'll add entries by hand", onClick = onSkip)
        Spacer(modifier = Modifier.height(24.dp))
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
    // Scan completion answers with a Confirm haptic + the rising two-note:
    // the tour's biggest payoff moment (entries materialize from SMS) gets
    // tactile AND aural weight.
    // Creative decision (not M3): M3 has no haptic or sound language at all.
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val feedback = LocalFeedbackConfig.current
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
        Spacer(modifier = Modifier.height(72.dp))
        Text(
            "LET YOUR BANK\nSMS DO THE WORK.",
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFamily = DisplayFontFamily, fontSize = 36.sp, lineHeight = 44.sp, letterSpacing = 0.sp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            "Enable SMS access and we'll pull your last 6 months of spends in seconds. Only bank senders are read — personal chats are never opened.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 15.sp,
            style = TextStyle(fontFamily = AppFontFamily)
        )
        Spacer(modifier = Modifier.height(28.dp))
        if (!smsEnabled) {
            LimeButton("Enable SMS access", onClick = ::request)
        } else if (!scanned && !scanning) {
            LimeButton("Scan last 6 months", onClick = ::scan)
        } else if (scanning) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 3.dp
                )
                Spacer(modifier = Modifier.padding(horizontal = 6.dp))
                Text(
                    "Reading bank SMS…",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp,
                    style = TextStyle(fontFamily = AppFontFamily)
                )
            }
        } else {
            LimeButton("See what we found", onClick = onNext)
        }
        status?.let {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                it,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
                style = TextStyle(fontFamily = AppFontFamily)
            )
            if (scanned) {
                Spacer(modifier = Modifier.height(4.dp))
                LimeButton("See what we found", onClick = onNext)
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        if (!smsEnabled) {
            CenterSkip("I'll add entries by hand", onClick = onSkip)
        } else if (!scanning) {
            CenterSkip("Skip scan", onClick = onNext)
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun OnboardingSuggest(viewModel: ExpenseViewModel, onFinished: () -> Unit) {
    val scope = rememberCoroutineScope()
    val history by viewModel.history.collectAsState()
    var suggestion by remember { mutableStateOf<Long?>(null) }
    var manual by remember { mutableStateOf(false) }
    var manualText by remember { mutableStateOf("") }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        val lastMonth = withContext(Dispatchers.IO) { viewModel.spendForMonthOffset(-1) }
        suggestion = if (lastMonth > 0) {
            val step = 500_000L
            ((lastMonth + step - 1) / step * step).coerceAtLeast(1_000_000L)
        } else {
            0L
        }
    }

    val found = history.size
    Column(modifier = Modifier.fillMaxSize()) {
        Spacer(modifier = Modifier.height(72.dp))
        Text(
            if (found > 0) "WE FOUND $found EXPENSES." else "A FRESH START.",
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFamily = DisplayFontFamily, fontSize = 36.sp, lineHeight = 44.sp, letterSpacing = 0.sp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            if (found > 0) "Auto-tagged and ready to confirm. One last thing — your monthly number."
            else "No past spends found. Set your monthly number to begin.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 15.sp,
            style = TextStyle(fontFamily = AppFontFamily)
        )
        Spacer(modifier = Modifier.height(28.dp))
        when {
            suggestion == null -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                }
            }
            suggestion!! > 0 && !manual -> {
                Text(
                    "SUGGESTED FROM LAST MONTH",
                    color = MaterialTheme.colorScheme.outline,
                    style = eyebrowStyle(),
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    formatRs(suggestion!!),
                    color = MaterialTheme.colorScheme.primary,
                    style = heroNumeral(),
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(16.dp))
                LimeButton("Set ${formatRs(suggestion!!)} as target", onClick = {
                    viewModel.setMonthlyTarget(suggestion!!)
                    onFinished()
                })
                CenterSkip("Enter a different number", onClick = { manual = true })
            }
            else -> {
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
                    placeholder = {
                        Text(
                            "₹ per month",
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = 16.sp,
                            style = TextStyle(fontFamily = AppFontFamily)
                        )
                    },
                    textStyle = TextStyle(fontFamily = DisplayFontFamily, color = MaterialTheme.colorScheme.onSurface, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                    singleLine = true,
                    shape = CornerRisoChip,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                LimeButton("SET TARGET", onClick = {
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
                    CenterSkip("BACK TO SUGGESTION", onClick = { manual = false })
                }
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        CenterSkip("SKIP FOR NOW", onClick = onFinished)
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
fun LimeButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
        border = BorderStroke(2.dp, RisoInk),
        shape = CornerRisoCard,
        modifier = Modifier
            .fillMaxWidth()
            .risoHardShadow(offset = 4.dp, shadowColor = RisoInk, radius = 6.dp)
            .heightIn(min = 52.dp)
    ) {
        Text(label.uppercase(java.util.Locale.getDefault()), style = risoTitleStyle(MaterialTheme.colorScheme.onPrimary))
    }
    Spacer(modifier = Modifier.height(8.dp))
}

@Composable
private fun CenterSkip(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(
                label.uppercase(java.util.Locale.getDefault()),
                style = risoLabelStyle(MaterialTheme.colorScheme.onSurfaceVariant)
            )
        }
    }
}
