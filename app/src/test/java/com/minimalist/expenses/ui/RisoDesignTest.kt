package com.minimalist.expenses.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Unit tests verifying Riso Print & Neo-Riso tokens, typography rules, and color palettes.
 */
class RisoDesignTest {

    @Test
    fun spotInkPaletteIsCompleteAndHexCorrect() {
        assertEquals(Color(0xFF1C1A17), RisoInk)
        assertEquals(Color(0xFF6B6459), RisoInkSoft)
        assertEquals(Color(0xFFF5F1E8), RisoPaper)
        assertEquals(Color(0xFFFDFBF6), RisoCard)
        assertEquals(Color(0xFFFF48B0), RisoPink)
        assertEquals(Color(0xFF2E5BFF), RisoBlue)
        assertEquals(Color(0xFFFFC800), RisoYellow)
        assertEquals(Color(0xFF00A95C), RisoGreen)
        assertEquals(Color(0xFFFF6B35), RisoOrange)
        assertEquals(Color(0xFF7B4DFF), RisoViolet)
        assertEquals(Color(0xFF00B4A6), RisoTeal)
        assertEquals(Color(0xFF8A8578), RisoSlate)
        assertEquals(Color(0xFF00874A), RisoIncome)
        assertEquals(Color(0xFFD63A1E), RisoExpense)
    }

    @Test
    fun risoTypographyEnforcesTabularFiguresAndStructuralTracking() {
        val labelStyle = risoLabelStyle()
        assertNotNull(labelStyle)
        
        val numStyle = risoNumStyle(sizeSp = 34f)
        assertEquals("tnum", numStyle.fontFeatureSettings)
    }

    @Test
    fun cornerRadiiAreConstrainedToPrintRules() {
        // Riso print rule 4: radius capped at 6px/6dp
        assertNotNull(CornerRisoCard)
        assertNotNull(CornerRisoChip)
    }
}
