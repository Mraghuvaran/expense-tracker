package com.minimalist.expenses.ui

import android.media.ToneGenerator
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pure half of the sensory vocabulary (`ui/Feedback.kt`).
 *
 * These mappings are the contract every screen shares: if a kind drifts to a
 * different platform haptic, or a cue drifts to a different tone, the whole
 * app's feel changes silently. Pin them here. The execution half (Compose
 * haptics, ToneGenerator I/O) is device-bound and verified on the emulator.
 */
class FeedbackMappingTest {

    // --- Haptic vocabulary ----------------------------------------------------

    @Test
    fun everyHapticKindMapsToAPlatformType() {
        // Exhaustive: adding a kind without a mapping must fail here. Every
        // kind must resolve to one of the four platform primitives.
        val platformTypes = setOf(
            HapticFeedbackType.TextHandleMove,
            HapticFeedbackType.Confirm,
            HapticFeedbackType.Reject,
            HapticFeedbackType.LongPress
        )
        for (kind in HapticKind.values()) {
            assertTrue(
                "$kind mapped outside the platform vocabulary",
                hapticEventFor(kind) in platformTypes
            )
        }
    }

    @Test
    fun legacyVocabularyIsPreserved() {
        // The pre-pass vocabulary (Design.kt:367-374) must not shift.
        assertEquals(HapticFeedbackType.TextHandleMove, hapticEventFor(HapticKind.TICK))
        assertEquals(HapticFeedbackType.Confirm, hapticEventFor(HapticKind.CONFIRM))
        assertEquals(HapticFeedbackType.Reject, hapticEventFor(HapticKind.NUDGE))
        assertEquals(HapticFeedbackType.LongPress, hapticEventFor(HapticKind.PRESS))
    }

    @Test
    fun newKindMapToLightAndWeightyTouches() {
        // Menu/chip-surface opens stay light (a tick, not a thud).
        assertEquals(HapticFeedbackType.TextHandleMove, hapticEventFor(HapticKind.OVERFLOW_OPEN))
        // Irreversible commits get the weighty long-press primitive.
        assertEquals(HapticFeedbackType.LongPress, hapticEventFor(HapticKind.DESTRUCTIVE))
    }

    // --- Sound gate -------------------------------------------------------------

    @Test
    fun soundOffMeansNoSoundEvenWithNormalRinger() {
        assertFalse(shouldPlaySound(SoundCue.CONFIRM, soundEnabled = false, ringerModeNormal = true))
    }

    @Test
    fun silentOrVibrateRingerNeverBeeps() {
        // The hard politeness rule: the toggle alone is not enough.
        assertFalse(shouldPlaySound(SoundCue.WARNING, soundEnabled = true, ringerModeNormal = false))
    }

    @Test
    fun soundPlaysOnlyWhenToggleAndRingerAllow() {
        assertTrue(shouldPlaySound(SoundCue.ALL_CLEAR, soundEnabled = true, ringerModeNormal = true))
    }

    // --- Cue -> tone mapping ------------------------------------------------------

    @Test
    fun everyCueHasADistinctSystemTone() {
        // Four cues, four different tones: if two cues shared a tone, the
        // ear could not tell a commit from a warning.
        val tones = SoundCue.values().map { toneForCue(it) }
        assertEquals(SoundCue.values().size, tones.toSet().size)
    }

    @Test
    fun cuesUseSystemPropTones() {
        // All four are ToneGenerator built-ins — no asset files anywhere.
        assertEquals(ToneGenerator.TONE_PROP_BEEP, toneForCue(SoundCue.CONFIRM))
        assertEquals(ToneGenerator.TONE_PROP_ACK, toneForCue(SoundCue.ALL_CLEAR))
        assertEquals(ToneGenerator.TONE_PROP_NACK, toneForCue(SoundCue.WARNING))
        assertEquals(ToneGenerator.TONE_PROP_BEEP2, toneForCue(SoundCue.DESTRUCTIVE))
    }
}