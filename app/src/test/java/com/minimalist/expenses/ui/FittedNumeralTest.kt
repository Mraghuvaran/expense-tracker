package com.minimalist.expenses.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fluid band numerals (`fittedNumeralSp`, ui/Design.kt).
 *
 * The M3 type scale is fixed, so the band numeral is sized from the window
 * instead. The owner's phone is 384dp wide (344dp of band inside 20dp
 * gutters) while the test emulator is 411dp (371dp of band); these tests pin
 * the behaviour that matters on both: a long amount must fit, a short one
 * must still reach display scale, and the floor/ceiling must hold.
 */
class FittedNumeralTest {

    private val advanceEm = 0.58f

    private fun renderedWidth(sp: Float, glyphs: Int) = glyphs * advanceEm * sp

    @Test
    fun longAmountFitsTheNarrowPhoneBand() {
        // "₹1,23,45,678" = 11 glyphs inside the 384dp phone's 344dp band.
        val sp = fittedNumeralSp(availableWidthDp = 344f, glyphCount = 11)
        assertTrue(
            "rendered ${renderedWidth(sp, 11)}dp must fit the 344dp band",
            renderedWidth(sp, 11) <= 344f
        )
    }

    @Test
    fun shortAmountReachesTheDisplayCeiling() {
        // "₹999" on either device should still look like a hero number.
        assertEquals(56f, fittedNumeralSp(availableWidthDp = 344f, glyphCount = 4), 0.01f)
        assertEquals(56f, fittedNumeralSp(availableWidthDp = 371f, glyphCount = 4), 0.01f)
    }

    @Test
    fun typicalTargetIsIdenticalOnPhoneAndEmulator() {
        // "₹1,00,000" (9 glyphs) already fits at the ceiling on both, so the
        // two devices agree — the fluid sizing only engages for longer values.
        val phone = fittedNumeralSp(availableWidthDp = 344f, glyphCount = 9)
        val emulator = fittedNumeralSp(availableWidthDp = 371f, glyphCount = 9)
        assertEquals(phone, emulator, 0.01f)
    }

    @Test
    fun widerWindowNeverShrinks() {
        val narrow = fittedNumeralSp(availableWidthDp = 304f, glyphCount = 12)
        val wide = fittedNumeralSp(availableWidthDp = 371f, glyphCount = 12)
        assertTrue("wider band must not produce a smaller numeral", wide >= narrow)
    }

    @Test
    fun floorAndCeilingAreRespected() {
        // Ultra-long value on a tiny band clamps to the floor, not to zero.
        assertEquals(30f, fittedNumeralSp(availableWidthDp = 120f, glyphCount = 16), 0.01f)
        // Absurdly wide band still clamps to the display ceiling.
        assertEquals(56f, fittedNumeralSp(availableWidthDp = 900f, glyphCount = 3), 0.01f)
    }

    @Test
    fun zeroGlyphCountDoesNotDivideByZero() {
        val sp = fittedNumeralSp(availableWidthDp = 344f, glyphCount = 0)
        assertEquals(56f, sp, 0.01f)
    }
}
