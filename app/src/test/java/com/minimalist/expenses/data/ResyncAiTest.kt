package com.minimalist.expenses.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/**
 * AI-PARSER resync tests, exercising the real [SmsBackfill.resyncPaged] engine
 * with a fake inbox and a seam-injected model verdict (`ResyncAi.decide`).
 *
 * The real model is NEVER run on JVM (per the task brief): every LLM branch
 * is driven by a fake verdict function. Pins: LLM-primary routing (the model
 * is consulted FIRST for every candidate, even regex-parseable ones),
 * `Extract` acceptance with the regex-amount-wins validator, `Error` →
 * per-SMS regex fallback counting, clean-`Skip` finality (overrides regex),
 * and the missing-model `aiUnavailable` flag with the frozen regex behavior
 * underneath.
 */
class ResyncAiTest {

    private val date = FIXTURE_DAY + 3600_000L
    private val sender = "VM-HDFCBK"
    private val body =
        "Rs 250.00 debited from HDFC Bank A/c XX1234 towards SWIGGY on 12-Sep-26. " +
            "UPI Ref 123456789012. Avl Bal Rs 5000.00"

    /** Pre-existing row whose note/category a re-parse should refresh. */
    private fun existingTx(): Transaction = Transaction(
        id = 0,
        amountMinor = 25000L,
        isIncome = false,
        category = "Other",
        // Merchant tag mirrors the deterministic parser output for [body]
        // (bank tag includes card digits: "HDFC · 1234").
        note = "SWIGGY · HDFC · 1234 · Auto-imported via SMS",
        timestamp = date,
        autoTagged = true
    )

    private fun runResync(
        store: FakeScanStore,
        ai: ResyncAi,
        rows: List<SmsRow> = listOf(SmsRow(sender, body, date))
    ): SmsScanResult = runBlocking {
        SmsBackfill.resyncPaged(pagedSource(rows), store, emptyList(), ai, ScanOptions())
    }

    private fun regexExtract(): LlmDecision.Extract {
        val parsed = SmsParser.parse(body, sender)!!
        // Sanity on the fixture: deterministic parse names the bank-tagged
        // merchant and the Food & Drink category, so a category refresh proves
        // the update path ran.
        assertEquals("SWIGGY · HDFC · 1234", parsed.merchant)
        assertEquals("Food & Drink", parsed.category)
        return LlmDecision.Extract(parsed)
    }

    @Test
    fun llmExtract_isPrimaryAndUpdates() {
        var decideCalls = 0
        val store = FakeScanStore(listOf(existingTx()))
        val r = runResync(store, ResyncAi(true, true, { _, _ -> decideCalls++; regexExtract() }))
        assertEquals("model must be consulted first, even for regex-parseable SMS", 1, decideCalls)
        assertEquals(1, r.llmUsed)
        assertEquals(0, r.llmFallback)
        assertFalse(r.aiUnavailable)
        assertEquals(1, r.updated)
        assertEquals("Food & Drink", store.rows.single().category)
    }

    @Test
    fun llmError_fallsBackToRegexPerSms() {
        val store = FakeScanStore(listOf(existingTx()))
        val r = runResync(store, ResyncAi(true, true, { _, _ -> LlmDecision.Error }))
        assertEquals(0, r.llmUsed)
        assertEquals(1, r.llmFallback)
        assertEquals(1, r.updated)
        assertEquals("Food & Drink", store.rows.single().category)
    }

    @Test
    fun llmException_fallsBackToRegexPerSms() {
        val store = FakeScanStore(listOf(existingTx()))
        val r = runResync(store, ResyncAi(true, true, { _, _ -> throw IllegalStateException("boom") }))
        assertEquals(0, r.llmUsed)
        assertEquals(1, r.llmFallback)
        assertEquals(1, r.updated)
    }

    @Test
    fun llmSkip_overridesRegex() {
        // LLM-primary means the model is the import-worthiness decider: a
        // clean skip verdict stands even though the regex would have parsed.
        val store = FakeScanStore(listOf(existingTx()))
        val r = runResync(store, ResyncAi(true, true, { _, _ -> LlmDecision.Skip }))
        assertEquals(1, r.llmUsed)
        assertEquals(0, r.llmFallback)
        assertEquals(0, r.scanned)
        assertEquals(0, r.updated)
        assertEquals("Other", store.rows.single().category)
    }

    @Test
    fun llmExtract_regexAmountWinsOnDisagreement() {
        // A test double claiming a different amount must not retarget the
        // match: the deterministic regex amount wins (documented validator).
        val store = FakeScanStore(listOf(existingTx()))
        val wrong = regexExtract().parsed.copy(amountMinor = 99999L)
        val r = runResync(store, ResyncAi(true, true, { _, _ -> LlmDecision.Extract(wrong) }))
        assertEquals(1, r.llmUsed)
        assertEquals(1, r.updated)
        assertEquals(25000L, store.updated.single().amountMinor)
    }

    @Test
    fun llmExtractOnAbstainBody_countsAsScanned() {
        // Regex abstains (amount, no debit word); the model extracts via the
        // deterministic builder. Proves the LLM-first path is not limited to
        // regex-parseable bodies.
        val abstainBody = "Rs 1,200.00 at AMAZON. Avl Bal Rs 5,000.00."
        assertTrue(SmsParser.abstains(abstainBody))
        // Non-empty store (unrelated row) so resync passes its empty short-circuit.
        val store = FakeScanStore(listOf(existingTx()))
        var calls = 0
        val ai = ResyncAi(
            requested = true, available = true,
            decide = { b, s -> calls++; LlmDecision.Extract(SmsParser.buildParsed(b, s)!!) }
        )
        val r = runBlocking {
            SmsBackfill.resyncPaged(
                pagedSource(listOf(SmsRow(sender, abstainBody, date))),
                store, emptyList(), ai, ScanOptions()
            )
        }
        assertEquals(1, calls)
        assertEquals(1, r.llmUsed)
        assertEquals(1, r.scanned)
        assertEquals(0, r.updated) // no matching DB row; verdict still counted
    }

    @Test
    fun llmConsultedForEveryCandidate_notJustAbstains() {
        // Two candidates (one matching a row, one not): both go through the
        // model FIRST. Old last-resort behavior would have called it zero times.
        val other = SmsRow(sender, debitBody("ZOMATO", "999999999999"), date + 60_000L)
        val store = FakeScanStore(listOf(existingTx()))
        var calls = 0
        val r = runResync(
            store,
            ResyncAi(true, true, { b, s -> calls++; LlmDecision.Extract(SmsParser.parse(b, s)!!) }),
            rows = listOf(SmsRow(sender, body, date), other)
        )
        assertEquals(2, calls)
        assertEquals(2, r.llmUsed)
        assertEquals(2, r.scanned)
        assertEquals(1, r.updated)
    }

    @Test
    fun missingModel_flaggedButRegexStillWorks() {
        // useAi=true, no model file: frozen regex behavior + aiUnavailable flag
        // for the UI wave (never a silent degrade).
        val store = FakeScanStore(listOf(existingTx()))
        val r = runResync(store, ResyncAi(requested = true, available = false, decide = null))
        assertTrue(r.aiUnavailable)
        assertEquals(0, r.llmUsed)
        assertEquals(0, r.llmFallback)
        assertEquals(1, r.updated)
        assertEquals("Food & Drink", store.rows.single().category)
    }

    @Test
    fun aiNotRequested_pureRegexNoFlag() {
        val store = FakeScanStore(listOf(existingTx()))
        val r = runResync(store, ResyncAi(requested = false, available = false, decide = null))
        assertFalse(r.aiUnavailable)
        assertEquals(0, r.llmUsed)
        assertEquals(0, r.llmFallback)
        assertEquals(1, r.updated)
    }

    @Test
    fun availableButNoDecide_defensiveRegexPath() {
        // Structural guard: availability without a verdict function must not
        // crash; the engine degrades to regex with zero LLM counts.
        val store = FakeScanStore(listOf(existingTx()))
        val r = runResync(store, ResyncAi(requested = true, available = true, decide = null))
        assertEquals(0, r.llmUsed)
        assertEquals(0, r.llmFallback)
        assertEquals(1, r.updated)
    }

    @Test
    fun emptyStore_shortCircuitsWithFlag() {
        // QA defect #1 fix: the zero-imported-rows short-circuit now reports
        // noImportedRows=true so the UI can say "nothing to re-tag yet"
        // instead of claiming the inbox has no bank SMS.
        val r = runResync(FakeScanStore(), ResyncAi(requested = true, available = false, decide = null))
        assertEquals(
            SmsScanResult(0, 0, 0, 0, aiUnavailable = true, noImportedRows = true),
            r
        )
        val r2 = runResync(FakeScanStore(), ResyncAi(requested = false, available = false, decide = null))
        assertEquals(SmsScanResult(0, 0, 0, 0, noImportedRows = true), r2)
    }

    @Test
    fun nonEmptyStore_doesNotReportNoImportedRows() {
        // The flag must stay exclusive to the short-circuit: once the store
        // holds an SMS-imported row, a full resync never reports it.
        val store = FakeScanStore(listOf(existingTx()))
        val r = runResync(store, ResyncAi(requested = false, available = false, decide = null))
        assertEquals(false, r.noImportedRows)
    }
}
