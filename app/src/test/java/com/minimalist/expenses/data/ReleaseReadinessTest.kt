package com.minimalist.expenses.data

import com.minimalist.expenses.ai.ModelManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM checks for DB v6 migration contract & model integrity pins.
 * Guards against silent schema drift or accidental checksum removal before release.
 */
class ReleaseReadinessTest {

    @Test
    fun migrationsCoverEveryVersionStepToV6() {
        assertEquals(2, MIGRATION_2_3.startVersion)
        assertEquals(3, MIGRATION_2_3.endVersion)
        assertEquals(3, MIGRATION_3_4.startVersion)
        assertEquals(4, MIGRATION_3_4.endVersion)
        assertEquals(4, MIGRATION_4_5.startVersion)
        assertEquals(5, MIGRATION_4_5.endVersion)
        assertEquals(5, MIGRATION_5_6.startVersion)
        assertEquals(6, MIGRATION_5_6.endVersion)
    }

    @Test
    fun transactionDefaultsMatchMigrationV6Columns() {
        val tx = Transaction(
            amountMinor = 1000L,
            isIncome = false,
            category = "Food & Drink",
            note = "Test",
            timestamp = 1L
        )
        assertEquals("", tx.smsRef)
        assertEquals("", tx.smsSender)
        assertEquals("", tx.smsBody)
        assertEquals("", tx.classificationSource)
        assertEquals(0f, tx.classificationConfidence, 1e-6f)
        assertEquals("", tx.predictedCategory)
        assertEquals("", tx.predictedTxnType)
        assertEquals("", tx.validationFlags)
        assertEquals(1f, tx.validationScore, 1e-6f)
    }

    @Test
    fun thx01ModelChecksumsAreValidSha256Hex() {
        val hex64 = Regex("^[0-9a-f]{64}$")
        assertTrue(hex64.matches(ModelManager.THX_MODEL_SHA256))
        assertTrue(hex64.matches(ModelManager.THX_TOKENIZER_SHA256))
    }
}
