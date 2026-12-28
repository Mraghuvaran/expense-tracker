package com.minimalist.expenses.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import kotlin.coroutines.cancellation.CancellationException

/**
 * Item-7 chunked scan tests, exercising the real [SmsBackfill.scanPaged]
 * engine with a fake inbox ([SmsPageSource]) and a fake store ([FakeScanStore]).
 *
 * Pins: chunked-vs-unchunked count parity on fixture data, date-DESC order
 * preservation, per-chunk batch sizes, progress emissions, cooperative
 * cancellation, the LIMIT-ignoring-provider fallback, and the unreadable/empty
 * inbox contracts.
 */
internal class FakeScanStore(initial: List<Transaction> = emptyList()) : ScanStore {
    val rows = initial.toMutableList()
    val batches = mutableListOf<Int>()
    val updated = mutableListOf<Transaction>()
    private var nextId = (initial.maxOfOrNull { it.id } ?: 0L) + 1

    private fun smsRowsIn(from: Long, to: Long) =
        rows.filter { !it.isIncome && it.note.contains("Auto-imported via SMS") && it.timestamp in from until to }

    override suspend fun smsKeysInRange(from: Long, to: Long): List<SmsKeyRow> =
        smsRowsIn(from, to).map { SmsKeyRow(it.amountMinor, it.note, it.timestamp, it.smsRef, it.smsSender) }

    override suspend fun smsTransactionsInRange(from: Long, to: Long): List<Transaction> =
        smsRowsIn(from, to)

    override suspend fun smsImportCount(): Long =
        rows.count { !it.isIncome && it.note.contains("Auto-imported via SMS") }.toLong()

    override suspend fun insertTransactions(txs: List<Transaction>) {
        batches.add(txs.size)
        for (t in txs) rows.add(t.copy(id = nextId++))
    }

    override suspend fun updateTransaction(tx: Transaction) {
        updated.add(tx)
        val i = rows.indexOfFirst { it.id == tx.id }
        if (i >= 0) rows[i] = tx
    }
}

/** In-memory date-DESC inbox honoring limit/offset (the compliant-provider case). */
internal fun pagedSource(all: List<SmsRow>): SmsPageSource =
    SmsPageSource { limit, offset -> all.drop(offset).take(limit) }

internal const val FIXTURE_DAY = 1_788_998_400_000L // 2026-09-10T00:00:00Z

/** Genuine HDFC debit body; [ref] varies per row, [merchant] names the payee. */
internal fun debitBody(merchant: String, ref: String): String =
    "Rs 250.00 debited from HDFC Bank A/c XX1234 towards $merchant on 12-Sep-26. " +
        "UPI Ref $ref. Avl Bal Rs 5000.00"

internal fun debitRow(merchant: String, ref: String, date: Long): SmsRow =
    SmsRow("VM-HDFCBK", debitBody(merchant, ref), date)

class ScanPagingTest {

    private fun runScan(
        rows: List<SmsRow>,
        store: FakeScanStore = FakeScanStore(),
        pageSize: Int = DEFAULT_PAGE_SIZE,
        isCancelled: (() -> Boolean)? = null,
        onProgress: ((Int, Int) -> Unit)? = null
    ): SmsScanResult = runBlocking {
        SmsBackfill.scanPaged(
            pagedSource(rows), store, emptyList(),
            ScanOptions(pageSize = pageSize, onProgress = onProgress, isCancelled = isCancelled)
        )
    }

    @Test
    fun chunkedVsUnchunked_rowCountParity() {
        // 1200 same-day/same-amount repeats across 20 merchants, distinct refs:
        // every row must import exactly once under both pagings.
        val rows = (0 until 1200).map { i ->
            debitRow("MERCH%03d".format(i % 20), (111111111111L + i).toString(), FIXTURE_DAY + i * 60_000L)
        }
        val chunkedStore = FakeScanStore()
        val chunked = runScan(rows, chunkedStore, pageSize = 500)
        val singleStore = FakeScanStore()
        val single = runScan(rows, singleStore, pageSize = 10_000)
        assertEquals(1200, chunked.scanned)
        assertEquals(1200, chunked.imported)
        assertEquals(0, chunked.skippedDup)
        assertEquals(single, chunked)
        assertEquals(
            singleStore.rows.map { it.note },
            chunkedStore.rows.map { it.note }
        )
    }

    @Test
    fun chunkedVsUnchunked_dupParity() {
        // 300 unique rows each duplicated exactly (interleaved): parity of
        // scanned/imported/dup between chunked and one-shot folds.
        val unique = (0 until 300).map { i ->
            debitRow("DUPMERCH", (222222222222L + i).toString(), FIXTURE_DAY + i * 60_000L)
        }
        val rows = (unique + unique.map { it.copy() }).sortedBy { it.date }
        val chunked = runScan(rows, FakeScanStore(), pageSize = 100)
        val single = runScan(rows, FakeScanStore(), pageSize = 10_000)
        assertEquals(600, chunked.scanned)
        assertEquals(300, chunked.imported)
        assertEquals(300, chunked.skippedDup)
        assertEquals(single, chunked)
    }

    @Test
    fun dateDescOrder_preservedEndToEnd() {
        // Distinct merchants: insert order must equal inbox date-DESC order.
        val rows = (0 until 1200).map { i ->
            debitRow("ORD%04d".format(i), (333333333333L + i).toString(), FIXTURE_DAY + (1200 - i) * 60_000L)
        }.sortedByDescending { it.date }
        val store = FakeScanStore()
        runScan(rows, store, pageSize = 500)
        val expectedNotes = rows.map {
            val p = SmsParser.parse(it.body, it.sender)!!
            p.merchant + " · Auto-imported via SMS"
        }
        assertEquals(expectedNotes, store.rows.map { it.note })
    }

    @Test
    fun batchInserts_sizedPerChunk() {
        val rows = (0 until 1200).map { i ->
            debitRow("BATCH", (444444444444L + i).toString(), FIXTURE_DAY + i * 60_000L)
        }
        val store = FakeScanStore()
        runScan(rows, store, pageSize = 500)
        assertEquals(listOf(500, 500, 200), store.batches)
    }

    @Test
    fun progress_emittedPerPageAndMonotonic() {
        val rows = (0 until 1200).map { i ->
            debitRow("PROG", (555555555555L + i).toString(), FIXTURE_DAY + i * 60_000L)
        }
        val emissions = mutableListOf<Pair<Int, Int>>()
        val r = runScan(rows, FakeScanStore(), pageSize = 500) { s, im -> emissions.add(s to im) }
        assertTrue("expected >= 3 page emissions, got $emissions", emissions.size >= 3)
        assertEquals(r.scanned to r.imported, emissions.last())
        for (k in 1 until emissions.size) {
            assertTrue(emissions[k].first >= emissions[k - 1].first)
            assertTrue(emissions[k].second >= emissions[k - 1].second)
        }
    }

    @Test
    fun cancellation_throwsAndKeepsCommittedChunks() {
        val rows = (0 until 1200).map { i ->
            debitRow("CANCEL", (666666666666L + i).toString(), FIXTURE_DAY + i * 60_000L)
        }
        val store = FakeScanStore()
        // Cancel as soon as the first page reports progress: the page-2 start
        // check then throws, after chunk 1 committed atomically.
        var progressReports = 0
        try {
            runBlocking {
                SmsBackfill.scanPaged(
                    pagedSource(rows), store, emptyList(),
                    ScanOptions(
                        pageSize = 500,
                        onProgress = { _, _ -> progressReports++ },
                        isCancelled = { progressReports >= 1 }
                    )
                )
            }
            fail("expected CancellationException")
        } catch (e: CancellationException) {
            // Expected: cooperative cancel.
        }
        // First chunk committed atomically before the cancel fired.
        assertEquals(500, store.rows.size)
        assertEquals(listOf(500), store.batches)
    }

    @Test
    fun providerIgnoringLimitOffset_pagedInMemory() {
        // Non-compliant provider: every query returns the whole inbox.
        val all = (0 until 700).map { i ->
            debitRow("SNAP", (777777777777L + i).toString(), FIXTURE_DAY + i * 60_000L)
        }
        val store = FakeScanStore()
        val r = runBlocking {
            SmsBackfill.scanPaged(
                SmsPageSource { _, _ -> all }, store, emptyList(), ScanOptions(pageSize = 500)
            )
        }
        assertEquals(700, r.scanned)
        assertEquals(700, r.imported)
        assertEquals(0, r.skippedDup)
        assertEquals(700, store.rows.size)
    }

    @Test
    fun unreadableInbox_throwsIllegalState() {
        try {
            runBlocking {
                SmsBackfill.scanPaged(
                    SmsPageSource { _, _ -> null }, FakeScanStore(), emptyList(), ScanOptions()
                )
            }
            fail("expected IllegalStateException")
        } catch (e: IllegalStateException) {
            assertEquals("SMS inbox not readable", e.message)
        }
    }

    @Test
    fun emptyInbox_zeroResultAndProgress() {
        val emissions = mutableListOf<Pair<Int, Int>>()
        val r = runScan(emptyList(), FakeScanStore()) { s, im -> emissions.add(s to im) }
        assertEquals(SmsScanResult(0, 0, 0), r)
        assertEquals(listOf(0 to 0), emissions)
    }
}
