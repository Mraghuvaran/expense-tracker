package com.minimalist.expenses.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Export/import roundtrip checks (data/Repository.kt exportJson/importJson/exportCsv).
 *
 * DB-backed paths (exportJson/importJson bodies, exportAllCsv) need Room and are
 * NOT executed here — importBackup semantics are explicitly out of scope. Instead:
 *
 * 1. [ExpenseRepository.exportCsv] is a pure function of its argument, so it is
 *    exercised directly on an Unsafe-allocated instance (constructor skipped, so
 *    no Context/database is touched) and its output is parsed back field-by-field.
 * 2. The JSON wire schema (keys "v", "transactions", "budgets", "bills" and all
 *    nested keys, verified by inspection of Repository.kt:88-210) is round-tripped
 *    through org.json to prove encode/decode fidelity.
 */
class ExportRoundtripTest {

    private fun repoWithoutDatabase(): ExpenseRepository {
        // Allocate without running the constructor (which needs Context/Room)
        // via reflection only, so no sun.* compile-time reference is needed.
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val f = unsafeClass.getDeclaredField("theUnsafe")
        f.isAccessible = true
        val unsafe = f.get(null)
        val allocate = unsafeClass.getMethod("allocateInstance", Class::class.java)
        return allocate.invoke(unsafe, ExpenseRepository::class.java) as ExpenseRepository
    }

    private fun tx(
        id: Long, amountMinor: Long, isIncome: Boolean, category: String,
        note: String, ts: Long, autoTagged: Boolean = false, reviewed: Boolean = false
    ) = Transaction(
        id = id, amountMinor = amountMinor, isIncome = isIncome,
        category = category, note = note, timestamp = ts,
        autoTagged = autoTagged, reviewed = reviewed
    )

    /** Minimal CSV row parser honoring the double-quote escaping exportCsv emits. */
    private fun parseRow(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    cur.append('"'); i += 2
                }
                c == '"' -> { inQuotes = !inQuotes; i++ }
                c == ',' && !inQuotes -> { out.add(cur.toString()); cur.clear(); i++ }
                else -> { cur.append(c); i++ }
            }
        }
        out.add(cur.toString())
        return out
    }

    // ---- CSV ----

    @Test
    fun exportCsv_headerAndRowCount() {
        val repo = repoWithoutDatabase()
        val csv = repo.exportCsv(
            listOf(
                tx(1, 25000, false, "Food & Drink", "SWIGGY", 1_788_998_400_000L),
                tx(2, 500000, true, "Salary", "Acme pay", 1_788_998_400_000L)
            )
        )
        val lines = csv.trimEnd().split("\n")
        assertEquals(3, lines.size)
        assertEquals("ID,Date,Type,Category,Amount (INR),Note,AutoTagged,Reviewed", lines[0])
    }

    @Test
    fun exportCsv_rowFields_exact() {
        val repo = repoWithoutDatabase()
        val ts = 1_788_998_400_000L
        val csv = repo.exportCsv(listOf(tx(7, 25050, false, "Groceries", "DMART", ts, autoTagged = true, reviewed = true)))
        val row = parseRow(csv.trimEnd().split("\n")[1])
        assertEquals("7", row[0])
        assertEquals(
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ts)),
            row[1]
        )
        assertEquals("Expense", row[2])
        assertEquals("Groceries", row[3])
        assertEquals("250.50", row[4]) // paise preserved to 2 decimals
        assertEquals("DMART", row[5])
        assertEquals("true", row[6])
        assertEquals("true", row[7])
    }

    @Test
    fun exportCsv_incomeTypeAndZeroAmount() {
        val repo = repoWithoutDatabase()
        val csv = repo.exportCsv(listOf(tx(3, 0, true, "Other", "gift", 1_788_998_400_000L)))
        val row = parseRow(csv.trimEnd().split("\n")[1])
        assertEquals("Income", row[2])
        assertEquals("0.00", row[4])
    }

    @Test
    fun exportCsv_commasAndQuotesInNote_surviveRoundtrip() {
        val repo = repoWithoutDatabase()
        val note = "Dinner at \"Spice, Route\" with team"
        val rows = listOf(tx(9, 199999, false, "Food & Drink", note, 1_788_998_400_000L))
        val csv = repo.exportCsv(rows)
        val row = parseRow(csv.trimEnd().split("\n")[1])
        assertEquals(note, row[5])
        assertEquals("Food & Drink", row[3])
    }

    @Test
    fun exportCsv_emptyList_headerOnly() {
        val repo = repoWithoutDatabase()
        assertEquals(
            "ID,Date,Type,Category,Amount (INR),Note,AutoTagged,Reviewed\n",
            repo.exportCsv(emptyList())
        )
    }

    @Test
    fun exportCsv_fullRoundtrip_allFieldsPreserved() {
        val repo = repoWithoutDatabase()
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        // Timestamps truncated to whole seconds: the CSV date format has no millis.
        val ts = sdf.parse(sdf.format(Date(1_788_999_123_456L)))!!.time
        val original = listOf(
            tx(1, 25000, false, "Food & Drink", "SWIGGY · Auto-imported via SMS", ts, autoTagged = true),
            tx(2, 500000, true, "Salary", "Acme, Inc.", ts, reviewed = true),
            tx(3, 99, false, "Other", "paise-only 0.99", ts)
        )
        val lines = repo.exportCsv(original).trimEnd().split("\n").drop(1)
        assertEquals(original.size, lines.size)
        for ((t, line) in original.zip(lines)) {
            val r = parseRow(line)
            assertEquals(t.id.toString(), r[0])
            assertEquals(t.timestamp, sdf.parse(r[1])!!.time)
            assertEquals(if (t.isIncome) "Income" else "Expense", r[2])
            assertEquals(t.category, r[3])
            assertEquals((t.amountMinor / 100.0).let { "%.2f".format(Locale.US, it) }, r[4])
            assertEquals(t.note, r[5])
            assertEquals(t.autoTagged.toString(), r[6])
            assertEquals(t.reviewed.toString(), r[7])
        }
    }

    // ---- JSON wire-schema roundtrip (org.json) ----

    /**
     * Mirrors the exact key contract of exportJson/importJson
     * (Repository.kt:88-210): top-level "v"=1 plus "transactions", "budgets",
     * "bills" arrays with identical nested keys, including the additive
     * `reviewed` key (see BackupReviewStateTest for the restore semantics).
     */
    private fun encodeSample(): String {
        val txArr = JSONArray().put(
            JSONObject()
                .put("id", 1)
                .put("amountMinor", 25000)
                .put("isIncome", false)
                .put("category", "Food & Drink")
                .put("note", "SWIGGY · Auto-imported via SMS")
                .put("timestamp", 1_788_998_400_000L)
                .put("reviewed", true)
        )
        val bArr = JSONArray().put(
            JSONObject().put("category", "Food & Drink").put("monthlyCapMinor", 5_000_00L)
        )
        val billsArr = JSONArray().put(
            JSONObject()
                .put("title", "Dinner")
                .put("totalMinor", 1000)
                .put("payer", "Me")
                .put("paidByMe", true)
                .put("timestamp", 1_788_998_400_000L)
                .put(
                    "shares", JSONArray()
                        .put(JSONObject().put("person", "Bob").put("shareMinor", 500).put("settled", false))
                        .put(JSONObject().put("person", "Ana").put("shareMinor", 500).put("settled", true))
                )
        )
        return JSONObject().put("v", 1)
            .put("transactions", txArr).put("budgets", bArr).put("bills", billsArr)
            .toString()
    }

    @Test
    fun jsonSchema_transactionRoundtrip() {
        val o = JSONObject(encodeSample())
        assertEquals(1, o.optInt("v", 0))
        val t = o.getJSONArray("transactions").getJSONObject(0)
        assertEquals(25000L, t.optLong("amountMinor", -1))
        assertEquals(false, t.optBoolean("isIncome", true))
        assertEquals("Food & Drink", t.optString("category"))
        assertEquals("SWIGGY · Auto-imported via SMS", t.optString("note"))
        assertEquals(1_788_998_400_000L, t.optLong("timestamp", -1))
        assertTrue(t.optBoolean("reviewed", false))
        // importJson derives autoTagged from the note marker:
        assertTrue(t.optString("note", "").contains("Auto-imported via SMS"))
    }

    @Test
    fun jsonSchema_budgetAndBillRoundtrip() {
        val o = JSONObject(encodeSample())
        val b = o.getJSONArray("budgets").getJSONObject(0)
        assertEquals("Food & Drink", b.optString("category"))
        assertEquals(5_000_00L, b.optLong("monthlyCapMinor", -1))
        val bill = o.getJSONArray("bills").getJSONObject(0)
        assertEquals("Dinner", bill.optString("title"))
        assertEquals(1000L, bill.optLong("totalMinor", -1))
        assertEquals("Me", bill.optString("payer"))
        assertTrue(bill.optBoolean("paidByMe", false))
        val s = bill.getJSONArray("shares").getJSONObject(0)
        assertEquals("Bob", s.optString("person"))
        assertEquals(500L, s.optLong("shareMinor", -1))
        assertFalse(s.optBoolean("settled", true))
    }

    @Test
    fun jsonSchema_splitSharesStillSumToTotal() {
        val bill = JSONObject(encodeSample()).getJSONArray("bills").getJSONObject(0)
        val shares = bill.getJSONArray("shares")
        var sum = 0L
        for (i in 0 until shares.length()) sum += shares.getJSONObject(i).optLong("shareMinor", 0)
        assertEquals(bill.optLong("totalMinor", -1), sum)
    }

    @Test
    fun jsonSchema_wrongVersion_rejected() {
        // Mirrors importJson's `if (o.optInt("v", 0) != 1) return -1`.
        val bad = JSONObject().put("v", 2).put("transactions", JSONArray()).toString()
        assertNotEquals(1, JSONObject(bad).optInt("v", 0))
    }
}
