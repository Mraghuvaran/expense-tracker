package com.minimalist.expenses.ui

import com.minimalist.expenses.data.Categories
import com.minimalist.expenses.data.Transaction
import com.minimalist.expenses.data.monthRange
import java.util.Calendar
import kotlin.math.roundToInt

data class MonthlyCashflow(
    val monthOffset: Int,
    val label: String,
    val incomeMinor: Long,
    val spendMinor: Long,
    val netMinor: Long,
    val savingsRatePct: Int?,
    val momSpendDeltaPct: Int?
)

data class CategoryInsight(
    val category: String,
    val amountMinor: Long,
    val share: Float,
    val count: Int,
    val avgTicketMinor: Long,
    val prevMonthMinor: Long,
    val momDeltaPct: Int?
)

data class DaySpendCell(
    val day: Int,
    val dayStartMillis: Long,
    val amountMinor: Long,
    val count: Int,
    val level: Int, // 0 = empty, 1..4 intensity tier
    val topMerchant: String?,
    val transactions: List<Transaction>
)

data class MerchantStat(
    val merchant: String,
    val category: String,
    val totalMinor: Long,
    val count: Int,
    val share: Float
)

data class ProjectionResult(
    val linearEndMinor: Long,
    val weighted7DayEndMinor: Long,
    val projectedOverrunDay: Int?
)

/**
 * Pure JVM analytics engine for interactive charts and InsightsScreen.
 * Every spend sum excludes `Transfers` and income (`AGENTS.md` §5).
 */
object AnalyticsEngine {

    private val SHORT_MONTHS = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )

    private fun shortMonthLabel(offset: Int, nowMillis: Long): String {
        val c = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, offset)
        }
        return SHORT_MONTHS[c.get(Calendar.MONTH)]
    }

    private fun isSpend(tx: Transaction): Boolean =
        !tx.isIncome && tx.category != Categories.TRANSFER

    private fun monthBoundsAt(offset: Int, nowMillis: Long): Pair<Long, Long> {
        val start = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MONTH, offset)
        }
        val end = (start.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
        return start.timeInMillis to end.timeInMillis
    }

    fun computeMonthlyCashflow(
        all: List<Transaction>,
        monthsCount: Int,
        endMonthOffset: Int = 0,
        nowMillis: Long = System.currentTimeMillis()
    ): List<MonthlyCashflow> {
        val count = monthsCount.coerceIn(1, 24)
        val raw = ((endMonthOffset - count + 1)..endMonthOffset).map { offset ->
            val (from, to) = monthBoundsAt(offset, nowMillis)
            val inMonth = all.filter { it.timestamp in from until to }
            val income = inMonth.filter { it.isIncome }.sumOf { it.amountMinor }
            val spend = inMonth.filter { isSpend(it) }.sumOf { it.amountMinor }
            val net = income - spend
            val savingsRate = if (income > 0L) ((net.toDouble() / income.toDouble()) * 100.0).roundToInt() else null
            Triple(offset, income to spend, savingsRate)
        }
        return raw.mapIndexed { idx, (offset, pair, savingsRate) ->
            val (income, spend) = pair
            val prevSpend = if (idx > 0) raw[idx - 1].second.second else 0L
            val delta = if (prevSpend > 0L) (((spend - prevSpend).toDouble() / prevSpend.toDouble()) * 100.0).roundToInt() else null
            MonthlyCashflow(
                monthOffset = offset,
                label = shortMonthLabel(offset, nowMillis),
                incomeMinor = income,
                spendMinor = spend,
                netMinor = income - spend,
                savingsRatePct = savingsRate,
                momSpendDeltaPct = delta
            )
        }
    }

    fun computeCategoryBreakdown(
        all: List<Transaction>,
        monthOffset: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): List<CategoryInsight> {
        val (from, to) = monthBoundsAt(monthOffset, nowMillis)
        val (prevFrom, prevTo) = monthBoundsAt(monthOffset - 1, nowMillis)
        val current = all.filter { isSpend(it) && it.timestamp in from until to }
        val prev = all.filter { isSpend(it) && it.timestamp in prevFrom until prevTo }
        val total = current.sumOf { it.amountMinor }.coerceAtLeast(1L)
        val prevByCat = prev.groupBy { it.category }.mapValues { (_, list) -> list.sumOf { it.amountMinor } }

        return current
            .groupBy { it.category }
            .map { (cat, list) ->
                val amt = list.sumOf { it.amountMinor }
                val prevAmt = prevByCat[cat] ?: 0L
                val delta = if (prevAmt > 0L) {
                    (((amt - prevAmt).toDouble() / prevAmt.toDouble()) * 100.0).roundToInt()
                } else null
                CategoryInsight(
                    category = cat,
                    amountMinor = amt,
                    share = amt.toFloat() / total.toFloat(),
                    count = list.size,
                    avgTicketMinor = if (list.isNotEmpty()) amt / list.size else 0L,
                    prevMonthMinor = prevAmt,
                    momDeltaPct = delta
                )
            }
            .sortedByDescending { it.amountMinor }
    }

    fun computeDailyHeatmap(
        all: List<Transaction>,
        monthOffset: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): List<DaySpendCell> {
        val (from, to) = monthBoundsAt(monthOffset, nowMillis)
        val cal = Calendar.getInstance().apply { timeInMillis = from }
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val inMonth = all.filter { isSpend(it) && it.timestamp in from until to }
        val byDay = inMonth.groupBy { tx ->
            Calendar.getInstance().apply { timeInMillis = tx.timestamp }.get(Calendar.DAY_OF_MONTH)
        }
        val maxDay = (byDay.values.maxOfOrNull { list -> list.sumOf { it.amountMinor } } ?: 0L).coerceAtLeast(1L)

        return (1..daysInMonth).map { day ->
            val dayStart = Calendar.getInstance().apply {
                timeInMillis = from
                set(Calendar.DAY_OF_MONTH, day)
            }.timeInMillis
            val list = byDay[day].orEmpty().sortedByDescending { it.timestamp }
            val amt = list.sumOf { it.amountMinor }
            val ratio = amt.toFloat() / maxDay.toFloat()
            val level = when {
                amt <= 0L -> 0
                ratio < 0.25f -> 1
                ratio < 0.50f -> 2
                ratio < 0.78f -> 3
                else -> 4
            }
            val topMerchant = list.maxByOrNull { it.amountMinor }?.note?.substringBefore(" ·")?.trim()
            DaySpendCell(
                day = day,
                dayStartMillis = dayStart,
                amountMinor = amt,
                count = list.size,
                level = level,
                topMerchant = topMerchant,
                transactions = list
            )
        }
    }

    fun computeTopMerchants(
        all: List<Transaction>,
        monthOffset: Int,
        limit: Int = 8,
        nowMillis: Long = System.currentTimeMillis()
    ): List<MerchantStat> {
        val (from, to) = monthBoundsAt(monthOffset, nowMillis)
        val inMonth = all.filter { isSpend(it) && it.timestamp in from until to }
        val total = inMonth.sumOf { it.amountMinor }.coerceAtLeast(1L)
        return inMonth
            .groupBy { tx ->
                tx.note.substringBefore(" · Auto-imported").substringBefore(" ·").trim().ifBlank { tx.category }
            }
            .map { (name, list) ->
                val sum = list.sumOf { it.amountMinor }
                MerchantStat(
                    merchant = name,
                    category = list.first().category,
                    totalMinor = sum,
                    count = list.size,
                    share = sum.toFloat() / total.toFloat()
                )
            }
            .sortedByDescending { it.totalMinor }
            .take(limit)
    }

    fun computeCategorySeries(
        all: List<Transaction>,
        category: String,
        monthsCount: Int = 6,
        endMonthOffset: Int = 0,
        nowMillis: Long = System.currentTimeMillis()
    ): List<Pair<String, Long>> {
        return ((endMonthOffset - monthsCount + 1)..endMonthOffset).map { offset ->
            val (from, to) = monthBoundsAt(offset, nowMillis)
            val sum = all.filter {
                isSpend(it) && it.category == category && it.timestamp in from until to
            }.sumOf { it.amountMinor }
            shortMonthLabel(offset, nowMillis) to sum
        }
    }

    fun computeProjectedMonthEnd(
        cumulative: List<Long>,
        targetMinor: Long,
        daysInMonth: Int
    ): ProjectionResult {
        val daysElapsed = cumulative.size.coerceAtLeast(1)
        val spentSoFar = cumulative.lastOrNull() ?: 0L
        val linearRate = spentSoFar.toDouble() / daysElapsed.toDouble()
        val linearEnd = (linearRate * daysInMonth).toLong()

        // 7-day weighted run rate captures recent surges better than flat average.
        val windowStartIdx = (daysElapsed - 7).coerceAtLeast(0)
        val baseSpent = if (windowStartIdx > 0) cumulative[windowStartIdx - 1] else 0L
        val windowDays = (daysElapsed - windowStartIdx).coerceAtLeast(1)
        val recentDailyRate = ((spentSoFar - baseSpent).coerceAtLeast(0L)).toDouble() / windowDays.toDouble()
        val remainingDays = (daysInMonth - daysElapsed).coerceAtLeast(0)
        val weightedEnd = spentSoFar + (recentDailyRate * remainingDays).toLong()

        val overrunDay = if (targetMinor > 0L && spentSoFar < targetMinor && recentDailyRate > 0.0) {
            val daysUntilCap = ((targetMinor - spentSoFar).toDouble() / recentDailyRate)
            val projectedDay = daysElapsed + kotlin.math.ceil(daysUntilCap).toInt()
            if (projectedDay in (daysElapsed + 1)..daysInMonth) projectedDay else null
        } else if (targetMinor > 0L && spentSoFar >= targetMinor) {
            daysElapsed
        } else null

        return ProjectionResult(
            linearEndMinor = linearEnd,
            weighted7DayEndMinor = weightedEnd,
            projectedOverrunDay = overrunDay
        )
    }

    /** First weekday column offset (0=Mon .. 6=Sun) for the 1st of the given month. */
    fun firstDayMondayOffset(monthOffset: Int, nowMillis: Long = System.currentTimeMillis()): Int {
        val c = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, monthOffset)
        }
        val dow = c.get(Calendar.DAY_OF_WEEK) // Sun=1, Mon=2 .. Sat=7
        return if (dow == Calendar.SUNDAY) 6 else dow - 2
    }
}
