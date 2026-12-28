package com.minimalist.expenses.ui

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// =========================================================================
// Feel & Finish pass (Sep 2026) — the shared sensory vocabulary.
//
// Creative decision (not M3): M3 publishes no haptic or sound language, so
// this layer is the product's own. Two channels, one vocabulary each:
//
//   Haptics (existing vocabulary, now named — was Design.kt:367-374):
//     TICK          = TextHandleMove  (selection step: tabs, month, chips)
//     CONFIRM       = Confirm         (a commit: saved, reviewed, imported)
//     NUDGE         = Reject          (refused input, over-limit attempts)
//     PRESS         = LongPress       (touch-down weight on hero CTAs)
//     OVERFLOW_OPEN = TextHandleMove  (menu/chip surface opens)
//     DESTRUCTIVE   = LongPress       (irreversible action commit)
//
//   Sound (new channel): short system-prop tones on STREAM_SYSTEM at a low
//   fixed volume — no asset files, near-zero latency. Cues mirror haptic
//   semantics, so the two channels never contradict:
//     CONFIRM     soft tick        (add entry, review confirmed, cap saved)
//     ALL_CLEAR   rising two-note  (queue emptied, all settled up)
//     WARNING     low brief tone   (over-pace appears — once per state change)
//     DESTRUCTIVE double tick      (replace-everything confirmed)
//
// Gating rules (hard):
//   - Haptics run through LocalHapticFeedback at call sites (Compose route,
//     honors system haptics settings); the pre-composed non-Compose route
//     exists only for background importers with no composition.
//   - Sound plays only when the in-app toggle is ON and the ringer is NORMAL
//     — it must never betray silent or vibrate mode.
//   - Both channels are user-toggleable (More screen); defaults preserve the
//     legacy behavior (haptics on; sound is new, so it ships on but gated).
//   - Never behind a permission. Never on navigation or per-recomposition.
// =========================================================================

enum class HapticKind { TICK, CONFIRM, NUDGE, PRESS, OVERFLOW_OPEN, DESTRUCTIVE }

enum class SoundCue { CONFIRM, ALL_CLEAR, WARNING, DESTRUCTIVE }

/** Both feedback toggles, provisioned once at MainActivity (see Prefs keys). */
data class FeedbackConfig(
    val hapticsEnabled: Boolean = true,
    val soundEnabled: Boolean = true
)

val LocalFeedbackConfig = staticCompositionLocalOf { FeedbackConfig() }

// --- Pure mappers (no Android types — unit-testable) ------------------------

/** Intent -> platform haptic type. The only place the mapping lives. */
fun hapticEventFor(kind: HapticKind): HapticFeedbackType = when (kind) {
    HapticKind.TICK -> HapticFeedbackType.TextHandleMove
    HapticKind.CONFIRM -> HapticFeedbackType.Confirm
    HapticKind.NUDGE -> HapticFeedbackType.Reject
    HapticKind.PRESS -> HapticFeedbackType.LongPress
    HapticKind.OVERFLOW_OPEN -> HapticFeedbackType.TextHandleMove
    HapticKind.DESTRUCTIVE -> HapticFeedbackType.LongPress
}

/** Sound gate: user toggle AND normal ringer. Silent/vibrate never beep. */
fun shouldPlaySound(cue: SoundCue, soundEnabled: Boolean, ringerModeNormal: Boolean): Boolean =
    soundEnabled && ringerModeNormal

/** Cue -> ToneGenerator system-prop tone. */
fun toneForCue(cue: SoundCue): Int = when (cue) {
    SoundCue.CONFIRM -> ToneGenerator.TONE_PROP_BEEP
    SoundCue.ALL_CLEAR -> ToneGenerator.TONE_PROP_ACK
    SoundCue.WARNING -> ToneGenerator.TONE_PROP_NACK
    SoundCue.DESTRUCTIVE -> ToneGenerator.TONE_PROP_BEEP2
}

// --- Haptic execution --------------------------------------------------------

/** Compose route — the default. Enhancement only: never crashes a tap. */
fun performHaptic(
    haptics: HapticFeedback?,
    kind: HapticKind,
    hapticsEnabled: Boolean
) {
    if (!hapticsEnabled) return
    haptics?.performHapticFeedback(hapticEventFor(kind))
}

/**
 * Non-Compose route for background flows (e.g. the synthetic-data importer)
 * that have no composition. Uses predefined vibration effects, which map to
 * the same system click primitives the Compose haptic types resolve to.
 */
fun performHaptic(
    context: Context,
    kind: HapticKind,
    hapticsEnabled: Boolean
) {
    if (!hapticsEnabled) return
    try {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                ?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        val effect = when (kind) {
            HapticKind.TICK, HapticKind.PRESS, HapticKind.OVERFLOW_OPEN,
            HapticKind.DESTRUCTIVE -> VibrationEffect.EFFECT_CLICK
            HapticKind.CONFIRM -> VibrationEffect.EFFECT_HEAVY_CLICK
            HapticKind.NUDGE -> VibrationEffect.EFFECT_DOUBLE_CLICK
        }
        vibrator?.vibrate(VibrationEffect.createPredefined(effect))
    } catch (_: Exception) {
        // Haptics are enhancement only — never crash the interaction.
    }
}

// --- Sound execution ---------------------------------------------------------

fun isRingerModeNormal(context: Context): Boolean {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    return am?.ringerMode == AudioManager.RINGER_MODE_NORMAL
}

/**
 * Fires [cue] as a short system tone if [soundEnabled] and the ringer is
 * NORMAL. Runs on IO: ToneGenerator construction can take tens of
 * milliseconds. Volume 45/100 on STREAM_SYSTEM — audible in a quiet room,
 * never intrusive; there is deliberately no per-cue volume.
 */
suspend fun performSound(
    context: Context,
    cue: SoundCue,
    soundEnabled: Boolean
) {
    if (!shouldPlaySound(cue, soundEnabled, isRingerModeNormal(context))) return
    val tone = toneForCue(cue)
    withContext(Dispatchers.IO) {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_SYSTEM, 45)
            try {
                tg.startTone(tone, 120)
                // ToneGenerator must not be released while the tone plays.
                Thread.sleep(150)
            } finally {
                tg.release()
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (_: RuntimeException) {
            // Out of tone-generator resources / audio stack busy: silence is
            // an acceptable degradation.
        }
    }
}