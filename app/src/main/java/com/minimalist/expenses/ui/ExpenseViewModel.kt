package com.minimalist.expenses.ui

import android.app.Application
import android.content.Context
import android.util.Log
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.minimalist.expenses.data.Budget
import com.minimalist.expenses.data.Categories
import com.minimalist.expenses.data.CategoryTotal
import com.minimalist.expenses.data.ClassificationFeedback
import com.minimalist.expenses.data.ClassificationValidator
import com.minimalist.expenses.data.ConfidenceTier
import com.minimalist.expenses.data.CustomSubscription
import com.minimalist.expenses.data.ExpensePrefs
import com.minimalist.expenses.data.ExpenseRepository
import com.minimalist.expenses.data.MerchantRule
import com.minimalist.expenses.data.SmsBackfill
import com.minimalist.expenses.data.SplitBill
import com.minimalist.expenses.data.SplitShare
import com.minimalist.expenses.data.Transaction
import com.minimalist.expenses.data.ValidationFlag
import com.minimalist.expenses.data.ValidationMetrics
import com.minimalist.expenses.data.ValidationReport
import com.minimalist.expenses.data.formatRs
import com.minimalist.expenses.data.monthRange
import com.minimalist.expenses.ai.ModelManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

enum class Tab { HOME, HISTORY, BUDGET, SPLIT, MORE }

data class SplitBalance(val owedToMeMinor: Long, val iOweMinor: Long)

/**
 * ITEM AI-UI: resync outcome for the History sheet. [message] is the human
 * readout (already carrying "parsed with on-device AI · N fallbacks" when
 * the model did work); [aiUnavailable] routes to the model-download prompt.
 */
data class ResyncUiResult(
    val message: String,
    val aiUnavailable: Boolean = false,
    val llmUsed: Int = 0,
    val llmFallback: Int = 0
)

data class RecurringBill(
    val id: String,
    val name: String,
    val amountMinor: Long,
    val category: String,
    val occurrences: Int,
    val lastPaidDateMillis: Long,
    val nextDueDateMillis: Long,
    val isAutoDetected: Boolean
)

class ExpenseViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = ExpenseRepository(application)
    private val prefs = ExpensePrefs(application)

    private val _tab = MutableStateFlow(Tab.HOME)
    val tab: StateFlow<Tab> = _tab

    private val _monthOffset = MutableStateFlow(0)
    val monthOffset: StateFlow<Int> = _monthOffset

    private val range = MutableStateFlow(monthRange(0))

    @OptIn(ExperimentalCoroutinesApi::class)
    val transactions: StateFlow<List<Transaction>> = range
        .flatMapLatest { (from, to) -> repo.transactionsInRange(from, to) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val spent: StateFlow<Long> = range
        .flatMapLatest { (from, to) -> repo.spentInRange(from, to) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    @OptIn(ExperimentalCoroutinesApi::class)
    val earned: StateFlow<Long> = range
        .flatMapLatest { (from, to) -> repo.earnedInRange(from, to) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    @OptIn(ExperimentalCoroutinesApi::class)
    val byCategory: StateFlow<List<CategoryTotal>> = range
        .flatMapLatest { (from, to) -> repo.spendByCategory(from, to) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val budgets: StateFlow<List<Budget>> = repo.allBudgets()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // ---- v3/v4: wide history is public (searchable History screen) ----

    /**
     * Complete activity list, newest first. Unbounded on purpose: the History
     * screen's count/total and its search both run over this list, so a row cap
     * here silently hid older entries and under-reported the header total.
     */
    val history: StateFlow<List<Transaction>> =
        repo.allTransactions()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // ---- v4/v6: AI review queue + classification validation metrics ----

    val reviewQueue: StateFlow<List<Transaction>> = repo.reviewQueue(100)
        .map { list ->
            // Priority sort: FLAGGED -> CHECK -> HIGH, then newest first.
            list.sortedWith(
                compareBy<Transaction> { tx ->
                    val flags = ValidationFlag.parseAll(tx.validationFlags)
                    when (ClassificationValidator.tierFor(tx.classificationConfidence, flags)) {
                        ConfidenceTier.FLAGGED -> 0
                        ConfidenceTier.CHECK -> 1
                        ConfidenceTier.HIGH -> 2
                    }
                }.thenByDescending { it.timestamp }
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val classificationFeedback: StateFlow<List<ClassificationFeedback>> = repo.allFeedback()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val validationReport: StateFlow<ValidationReport> =
        combine(classificationFeedback, history) { fb, txs ->
            ValidationMetrics.compute(fb, txs)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ValidationReport())

    fun confirmReview(tx: Transaction, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val predicted = tx.predictedCategory.ifBlank { tx.category }
            repo.updateTransaction(tx.copy(reviewed = true))
            repo.recordFeedback(
                ClassificationFeedback(
                    txId = tx.id,
                    predictedCategory = predicted,
                    finalCategory = tx.category,
                    predictedSource = tx.classificationSource.ifBlank { "keyword" },
                    predictedConfidence = tx.classificationConfidence,
                    corrected = false,
                    smsSender = tx.smsSender,
                    timestamp = System.currentTimeMillis()
                )
            )
            onDone()
        }
    }

    fun fixAndConfirmReview(
        tx: Transaction,
        category: String,
        saveRuleForMerchant: Boolean = false,
        onDone: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val predicted = tx.predictedCategory.ifBlank { tx.category }
            val corrected = predicted != category
            repo.updateTransaction(tx.copy(category = category, reviewed = true))
            repo.recordFeedback(
                ClassificationFeedback(
                    txId = tx.id,
                    predictedCategory = predicted,
                    finalCategory = category,
                    predictedSource = tx.classificationSource.ifBlank { "keyword" },
                    predictedConfidence = tx.classificationConfidence,
                    corrected = corrected,
                    smsSender = tx.smsSender,
                    timestamp = System.currentTimeMillis()
                )
            )
            if (saveRuleForMerchant) {
                val pattern = tx.shortTitle().substringBefore(" ·").trim()
                if (pattern.length >= 3 && !ClassificationValidator.isGenericMerchant(pattern)) {
                    prefs.saveMerchantRule(pattern, pattern, category)
                    repo.applyMerchantRuleToExisting(pattern, pattern, category)
                }
            }
            onDone()
        }
    }

    /** Bulk-confirms all HIGH-confidence pending rows and logs every confirmation. */
    fun confirmAllHighConfidence(onDone: (Int) -> Unit = {}) {
        viewModelScope.launch {
            val eligible = reviewQueue.value.filter { tx ->
                val flags = ValidationFlag.parseAll(tx.validationFlags)
                ClassificationValidator.tierFor(tx.classificationConfidence, flags) == ConfidenceTier.HIGH
            }
            if (eligible.isEmpty()) {
                onDone(0)
                return@launch
            }
            val now = System.currentTimeMillis()
            val feedbackRows = mutableListOf<ClassificationFeedback>()
            for (tx in eligible) {
                repo.updateTransaction(tx.copy(reviewed = true))
                feedbackRows.add(
                    ClassificationFeedback(
                        txId = tx.id,
                        predictedCategory = tx.predictedCategory.ifBlank { tx.category },
                        finalCategory = tx.category,
                        predictedSource = tx.classificationSource.ifBlank { "keyword" },
                        predictedConfidence = tx.classificationConfidence,
                        corrected = false,
                        smsSender = tx.smsSender,
                        timestamp = now
                    )
                )
            }
            repo.recordFeedbackAll(feedbackRows)
            onDone(eligible.size)
        }
    }

    suspend fun exportScrubbedTrainingJsonl(): String = repo.exportScrubbedTrainingJsonl()

    val onboardingDone: StateFlow<Boolean> = prefs.onboardingDone
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    /**
     * First-run gate input: has this install ever recorded a transaction?
     * A one-shot suspend read (not a flow) so the tour decision cannot race the
     * Room flow's empty seed — see `ExpenseRoot`.
     */
    suspend fun hasAnyTransaction(): Boolean = repo.hasAnyTransaction()

    fun setOnboardingDone() {
        viewModelScope.launch { prefs.setOnboardingDone() }
    }

    // ---- v2: SMS toggle ----

    val smsEnabled: StateFlow<Boolean> = prefs.smsEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    // Feedback toggles (Feel & Finish pass) — More-screen rows + the
    // provisioned LocalFeedbackConfig.
    val hapticsEnabled: StateFlow<Boolean> = prefs.hapticsEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val feedbackSoundEnabled: StateFlow<Boolean> = prefs.feedbackSoundEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    private val _scanningSms = MutableStateFlow(false)
    val scanningSms: StateFlow<Boolean> = _scanningSms

    /** One-time backfill of old bank SMS. [monthsBack] null = all messages. */
    fun importOldSms(context: Context, monthsBack: Int?, onDone: (String) -> Unit) {
        if (_scanningSms.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _scanningSms.value = true
            val msg = try {
                val r = SmsBackfill.scan(context.applicationContext, repo, monthsBack)
                when {
                    r.scanned == 0 -> "No bank debit SMS found in that range"
                    r.imported == 0 -> "${r.scanned} bank SMS checked · all already imported"
                    else -> "Imported ${r.imported} expenses from bank SMS" +
                        if (r.skippedDup > 0) " · ${r.skippedDup} already there" else ""
                }
            } catch (e: SecurityException) {
                "SMS permission needed for the scan"
            } catch (e: Exception) {
                Log.e("Expenses", "sms backfill failed: ${e.message}")
                "Scan failed"
            } finally {
                _scanningSms.value = false
            }
            withContext(Dispatchers.Main) { onDone(msg) }
        }
    }

    /** Re-syncs and re-analyzes SMS transactions using regex or on-device AI. */
    fun resyncSmsTransactions(context: Context, useAi: Boolean, onDone: (ResyncUiResult) -> Unit) {
        if (_scanningSms.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _scanningSms.value = true
            val result = try {
                val r = SmsBackfill.resync(context.applicationContext, repo, useAi)
                val base = when {
                    // QA defect #1: accurate guidance when there is nothing to
                    // re-tag, even if the inbox is full of bank SMS.
                    r.noImportedRows -> "No SMS-imported entries to re-tag yet — use Scan old bank SMS to import"
                    r.scanned == 0 -> "No bank SMS found in inbox"
                    r.updated == 0 -> "All ${r.scanned} SMS already have clean tags"
                    else -> "Updated ${r.updated} transactions with clean bank & merchant tags"
                }
                // AI-UI: surface on-device-AI attribution when the model did work.
                val aiSuffix = if (r.llmUsed > 0) {
                    " · parsed with on-device AI" +
                        if (r.llmFallback > 0) " · ${r.llmFallback} fallbacks" else ""
                } else ""
                ResyncUiResult(base + aiSuffix, r.aiUnavailable, r.llmUsed, r.llmFallback)
            } catch (e: SecurityException) {
                ResyncUiResult("SMS permission needed for re-sync")
            } catch (e: Exception) {
                Log.e("Expenses", "sms resync failed: ${e.message}")
                ResyncUiResult("Re-sync failed: ${e.message}")
            } finally {
                _scanningSms.value = false
            }
            withContext(Dispatchers.Main) { onDone(result) }
        }
    }

    fun setSmsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setSmsEnabled(enabled) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setHapticsEnabled(enabled) }
    }

    fun setFeedbackSoundEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setFeedbackSoundEnabled(enabled) }
    }

    // ---- v2.1: on-device AI parsing ----

    val aiParsingEnabled: StateFlow<Boolean> = prefs.aiParsingEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    /** null = idle, otherwise (downloadedBytes, totalBytes or -1). */
    private val _aiDownload = MutableStateFlow<Pair<Long, Long>?>(null)
    val aiDownload: StateFlow<Pair<Long, Long>?> = _aiDownload
    private var aiDownloadJob: Job? = null

    fun setAiParsingEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setAiParsingEnabled(enabled) }
    }

    /** Downloads the model if needed, then enables AI parsing. */
    fun enableAiParsing(context: Context) {
        if (aiDownloadJob?.isActive == true) return
        aiDownloadJob = viewModelScope.launch {
            _aiDownload.value = 0L to -1L
            val app = context.applicationContext
            // Prefer THX-01 v2 ONNX decision model (100% OOD real direction, 0% FPR, 88.2% 9-cat).
            var ok = withContext(Dispatchers.IO) {
                ModelManager.hasThxModel(app) || ModelManager.isDownloaded(app)
            }
            if (!ok) {
                ok = try {
                    ModelManager.downloadThx(app) { done, total ->
                        _aiDownload.value = done to total
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("Expenses", "thx01 model setup failed: ${e.message}")
                    false
                }
            }
            _aiDownload.value = null
            if (ok) {
                prefs.setAiParsingEnabled(true)
            } else {
                toast("Model download failed — check connection and retry")
            }
        }
    }

    fun cancelAiDownload() {
        aiDownloadJob?.cancel()
        aiDownloadJob = null
        _aiDownload.value = null
        viewModelScope.launch(Dispatchers.IO) { ModelManager.delete(getApplication()) }
    }

    /** Deletes downloaded on-device AI models (THX-01 v2 + GGUF) and disables AI parsing. */
    fun deleteAiModels(onDone: () -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            com.minimalist.expenses.ai.ModelSmsParser.endSession()
            ModelManager.delete(getApplication())
            prefs.setAiParsingEnabled(false)
            withContext(Dispatchers.Main) {
                toast("On-device AI model deleted")
                onDone()
            }
        }
    }

    // ---- v2: split & settle ----

    val bills: StateFlow<List<SplitBill>> = repo.allBills()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    suspend fun sharesForBill(billId: Long): List<SplitShare> = repo.sharesForBill(billId)

    suspend fun splitBalance(): SplitBalance {
        var owedToMe = 0L
        var iOwe = 0L
        for (bill in repo.allBillsOnce()) {
            val shares = repo.sharesForBill(bill.id).filter { !it.settled }
            if (bill.paidByMe) {
                owedToMe += shares.filter { !it.person.equals("Me", ignoreCase = true) }
                    .sumOf { it.shareMinor }
            } else {
                iOwe += shares.firstOrNull { it.person.equals("Me", ignoreCase = true) }
                    ?.shareMinor ?: 0L
            }
        }
        return SplitBalance(owedToMe, iOwe)
    }

    fun createSplitBill(title: String, totalMinor: Long, people: List<String>, payer: String, paidByMe: Boolean, onDone: () -> Unit) {
        viewModelScope.launch {
            repo.createSplitBill(title, totalMinor, people, payer, paidByMe)
            onDone()
        }
    }

    fun toggleShareSettled(share: SplitShare, onDone: () -> Unit) {
        viewModelScope.launch {
            repo.updateShare(share.copy(settled = !share.settled))
            onDone()
        }
    }

    fun deleteBill(bill: SplitBill) {
        viewModelScope.launch {
            repo.deleteSharesForBill(bill.id)
            repo.deleteBill(bill)
        }
    }

    private val _overBudgetNotice = MutableStateFlow<String?>(null)
    val overBudgetNotice: StateFlow<String?> = _overBudgetNotice

    init {
        runTaxonomyMigration()
    }

    /** One-time heal of pre-v3 category names; guarded by DataStore flag. */
    private fun runTaxonomyMigration() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!prefs.taxonomyV3Done.first()) {
                    repo.migrateTaxonomyV3()
                    prefs.setTaxonomyV3Done()
                }
            } catch (_: Exception) {
            }
        }
    }

    fun openTab(tab: Tab) {
        _tab.value = tab
    }

    fun shiftMonth(delta: Int) {
        _monthOffset.value += delta
        range.value = monthRange(_monthOffset.value)
    }

    fun addTransaction(
        amountMinor: Long,
        isIncome: Boolean,
        category: String,
        note: String,
        timestamp: Long = System.currentTimeMillis(),
        onDone: () -> Unit
    ) {
        viewModelScope.launch {
            repo.addTransaction(
                Transaction(
                    amountMinor = amountMinor,
                    isIncome = isIncome,
                    category = category,
                    note = note.trim(),
                    timestamp = timestamp
                )
            )
            if (!isIncome && _monthOffset.value == 0) {
                val (from, to) = monthRange(0)
                // Check budget for this category (simple same-month check)
                val budgetsNow = repo.allBudgetsOnce()
                val cap = budgetsNow.firstOrNull { it.category == category }?.monthlyCapMinor
                if (cap != null && cap > 0) {
                    val spentNow = repo.spentForCategory(category, from, to)
                    if (spentNow > cap) {
                        _overBudgetNotice.value = "$category over budget"
                    }
                }
            }
            onDone()
        }
    }

    fun consumeNotice() {
        _overBudgetNotice.value = null
    }

    fun deleteTransaction(id: Long) {
        viewModelScope.launch {
            repo.deleteTransaction(id)
        }
    }

    fun updateTransaction(tx: Transaction, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repo.updateTransaction(tx)
            onDone()
        }
    }

    // ---- v4: structured smart move (actionable insight) ----

    data class SmartMove(
        val eyebrow: String,
        val body: String,
        val cta: String,
        val category: String,
        val suggestedCapMinor: Long
    )

    // ---- v3: month overview (safe-to-spend hero + pace) ----

    val monthlyTargetMinor: StateFlow<Long> = prefs.monthlyTargetMinor
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    fun setMonthlyTarget(minor: Long) {
        viewModelScope.launch { prefs.setMonthlyTargetMinor(minor) }
    }

    /** Spend (Transfers-excluded) for a month offset; used for target suggestions. */
    suspend fun spendForMonthOffset(offset: Int): Long {
        val (from, to) = monthRange(offset)
        return repo.spentInRange(from, to).first()
    }

    data class MonthOverview(
        val spentMinor: Long,
        val targetMinor: Long,
        val dayOfMonth: Int,
        val daysInMonth: Int,
        val daysLeft: Int,
        val safePerDayMinor: Long,
        val paceExpectedMinor: Long,
        val overPace: Boolean
    )

    val monthOverview: StateFlow<MonthOverview> =
        combine(transactions, monthlyTargetMinor, monthOffset) { txs, target, offset ->
            computeMonthOverview(txs, target, offset)
        }.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000),
            MonthOverview(0, 0, 1, 30, 30, 0, 0, false)
        )

    // ---- v4: smart move combine (declared after monthOverview) ----

    val smartMove: StateFlow<SmartMove?> =
        combine(history, byCategory, budgets, monthOverview) { hist, cats, caps, ov ->
            computeSmartMove(hist, cats, caps.map { it.category }.toSet(), ov.overPace)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun setBudget(category: String, capMinor: Long) {
        viewModelScope.launch {
            if (capMinor <= 0) repo.deleteBudget(category)
            else repo.upsertBudget(Budget(category, capMinor))
        }
    }

    val merchantRules: StateFlow<List<MerchantRule>> = prefs.merchantRules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun saveMerchantRule(pattern: String, alias: String, category: String, updateExisting: Boolean = true, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            prefs.saveMerchantRule(pattern, alias, category)
            if (updateExisting) {
                repo.applyMerchantRuleToExisting(pattern, alias, category)
            }
            onDone()
        }
    }

    fun deleteMerchantRule(pattern: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            prefs.deleteMerchantRule(pattern)
            onDone()
        }
    }

    val recurringBills: StateFlow<List<RecurringBill>> =
        combine(history, prefs.customSubscriptions) { hist, customs ->
            computeRecurringBills(hist, customs)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalRecurringCommitmentMinor: StateFlow<Long> = recurringBills
        .map { list -> list.sumOf { it.amountMinor } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    fun addCustomSubscription(name: String, amountMinor: Long, category: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val sub = CustomSubscription(
                id = System.currentTimeMillis().toString(),
                name = name.trim(),
                amountMinor = amountMinor,
                category = category,
                billingCycleDays = 30,
                nextDueDateMillis = System.currentTimeMillis() + 30L * 24 * 3600 * 1000
            )
            prefs.saveCustomSubscription(sub)
            onDone()
        }
    }

    fun deleteCustomSubscription(id: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            prefs.deleteCustomSubscription(id)
            onDone()
        }
    }

    // ---- ITEM 13: hoisted screen states (pure combines of existing flows) ----
    // No new data sources, no behavior change: screens collect one state each
    // and receive lambdas, keeping composition free of ViewModel reads.

    /** Everything HomeV3Screen renders, combined from the existing flows. */
    data class HomeUiState(
        val monthOffset: Int = 0,
        val transactions: List<Transaction> = emptyList(),
        val overview: MonthOverview = MonthOverview(0, 0, 1, 30, 30, 0, 0, false),
        val monthlyTargetMinor: Long = 0L,
        val smartMove: SmartMove? = null,
        val reviewCount: Int = 0
    )

    val homeUiState: StateFlow<HomeUiState> =
        combine(
            combine(monthOffset, transactions, monthOverview, monthlyTargetMinor) { off, txs, ov, tgt ->
                HomeUiState(off, txs, ov, tgt)
            },
            combine(smartMove, reviewQueue) { move, queue -> move to queue.size }
        ) { basis, moveCount ->
            basis.copy(smartMove = moveCount.first, reviewCount = moveCount.second)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    // ---- ITEM 14: debounced History search (300ms-class, labeled) ----
    // Raw keystrokes land in [_historyQuery] instantly (field stays snappy);
    // the expensive list filter observes the debounced query, so filtering
    // runs off composition at most ~3x/sec while typing.

    /** Debounce window for the History search field. */
    val historySearchDebounceMs: Long = 300L

    private val _historyQuery = MutableStateFlow("")
    val historyQuery: StateFlow<String> = _historyQuery

    private val _historyFilter = MutableStateFlow("All")
    val historyFilter: StateFlow<String> = _historyFilter

    fun setHistoryQuery(query: String) {
        _historyQuery.value = query
    }

    fun setHistoryFilter(filter: String?) {
        _historyFilter.value = filter ?: "All"
    }

    @OptIn(FlowPreview::class)
    val debouncedHistoryQuery: StateFlow<String> = _historyQuery
        .debounce(historySearchDebounceMs)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    /** Filtered list derived from the debounced query — never from composition. */
    val filteredHistory: StateFlow<List<Transaction>> =
        combine(history, debouncedHistoryQuery, _historyFilter) { all, q, f ->
            filterHistory(all, q, f)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val historyTotalSpend: StateFlow<Long> =
        combine(filteredHistory, _historyFilter) { list, f ->
            computeHistoryTotal(list, f)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    /** Everything HistoryScreen renders, combined from the existing flows. */
    data class HistoryUiState(
        val query: String = "",
        val filter: String = "All",
        val filtered: List<Transaction> = emptyList(),
        val totalSpendMinor: Long = 0L,
        val reviewCount: Int = 0,
        val isScanning: Boolean = false,
        val aiParsingEnabled: Boolean = false
    )

    val historyUiState: StateFlow<HistoryUiState> =
        combine(
            combine(_historyQuery, _historyFilter, filteredHistory, historyTotalSpend) { q, f, list, spend ->
                HistoryUiState(query = q, filter = f, filtered = list, totalSpendMinor = spend)
            },
            combine(reviewQueue, scanningSms, aiParsingEnabled) { queue, scanning, aiOn ->
                Triple(queue.size, scanning, aiOn)
            }
        ) { basis, rest ->
            basis.copy(reviewCount = rest.first, isScanning = rest.second, aiParsingEnabled = rest.third)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HistoryUiState())

    suspend fun exportCsvAll(): String = repo.exportAllCsv()

    suspend fun exportBackup(): String = repo.exportJson()

    /** Returns imported count, or -1 on invalid file. */
    suspend fun importBackup(json: String): Int {
        val count = repo.importJson(json)
        // Backups predating v3 carry legacy category names; heal them on the way in.
        // Idempotent: renameCategory is a no-op when no rows match.
        if (count >= 0) repo.migrateTaxonomyV3()
        return count
    }

    fun toast(msg: String) {
        Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
    }
}

/**
 * Pure History filter (ITEM 14): identical predicate to the old composable-side
 * filter, hoisted so the debounced [ExpenseViewModel.filteredHistory] flow and
 * @Preview helpers share one implementation. "All"/null = no category filter.
 */
fun filterHistory(
    all: List<Transaction>,
    query: String,
    filter: String?
): List<Transaction> {
    val q = query.trim().lowercase(java.util.Locale.getDefault())
    return all.filter { tx ->
        val matchesCategory = when (filter) {
            null, "All" -> true
            "Needs Review" -> tx.autoTagged && !tx.reviewed
            "Income" -> tx.isIncome
            else -> tx.category == filter
        }
        val matchesQuery = if (q.isEmpty()) true else {
            tx.note.lowercase(java.util.Locale.getDefault()).contains(q) ||
                tx.category.lowercase(java.util.Locale.getDefault()).contains(q) ||
                formatRs(tx.amountMinor).contains(q)
        }
        matchesCategory && matchesQuery
    }
}

/**
 * Pure History total calculation: context-aware sum matching the active filter.
 * When filtering by "Income", computes total income.
 * When filtering by "Transfers", computes total transfers.
 * Otherwise, computes total spend (excluding Transfers and Income).
 */
fun computeHistoryTotal(filtered: List<Transaction>, filter: String?): Long {
    return when (filter) {
        "Income" -> filtered.filter { it.isIncome }.sumOf { it.amountMinor }
        Categories.TRANSFER -> filtered.filter { it.category == Categories.TRANSFER }.sumOf { it.amountMinor }
        else -> filtered.filter { !it.isIncome && it.category != Categories.TRANSFER }.sumOf { it.amountMinor }
    }
}

/**
 * Pure month overview for the browsed month (`monthOffset` relative to [nowMillis]).
 *
 * Every field follows the *browsed* month's calendar, not today's. Browsing
 * March used to keep March spend but grade it against September's day-of-month,
 * so a finished month could read "on pace" with 18 days "left". Semantics now:
 *  - current month: live day counters, pace against the elapsed fraction;
 *  - past month (offset < 0): `dayOfMonth` = days in month and `daysLeft` = 0,
 *    so pace equals the full target and `overPace` means "over target";
 *  - future month (offset > 0): `dayOfMonth` = 0, pace = 0, nothing overdue.
 *
 * `Transfers` is excluded from spend, as in every other spend sum.
 */
fun computeMonthOverview(
    txs: List<Transaction>,
    targetMinor: Long,
    monthOffset: Int,
    nowMillis: Long = System.currentTimeMillis()
): ExpenseViewModel.MonthOverview {
    val spent = txs.filter { !it.isIncome && it.category != Categories.TRANSFER }.sumOf { it.amountMinor }
    val monthCal = Calendar.getInstance().apply {
        timeInMillis = nowMillis
        set(Calendar.DAY_OF_MONTH, 1)
        add(Calendar.MONTH, monthOffset)
    }
    val daysInMonth = monthCal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val isCurrent = monthOffset == 0
    val dayOfMonth = when {
        isCurrent -> Calendar.getInstance().apply { timeInMillis = nowMillis }.get(Calendar.DAY_OF_MONTH)
        monthOffset < 0 -> daysInMonth
        else -> 0
    }
    val daysLeft = if (isCurrent) (daysInMonth - dayOfMonth + 1).coerceAtLeast(1) else 0
    val safe = if (isCurrent && targetMinor > 0) (targetMinor - spent).coerceAtLeast(0) / daysLeft else 0L
    val pace = if (targetMinor > 0) targetMinor * dayOfMonth / daysInMonth else 0L
    return ExpenseViewModel.MonthOverview(
        spentMinor = spent,
        targetMinor = targetMinor,
        dayOfMonth = dayOfMonth,
        daysInMonth = daysInMonth,
        daysLeft = daysLeft,
        safePerDayMinor = safe,
        paceExpectedMinor = pace,
        overPace = targetMinor > 0 && spent > pace
    )
}

/** Pure smart-move picker; first match wins. Null = nothing actionable right now. */
fun computeSmartMove(
    hist: List<Transaction>,
    cats: List<CategoryTotal>,
    capped: Set<String>,
    overPace: Boolean
): ExpenseViewModel.SmartMove? {
    val expenses = hist.filter { !it.isIncome && it.category != Categories.TRANSFER }
    if (expenses.isEmpty()) return null
    fun roundCap(v: Long): Long {
        val step = 50_000L
        return ((v + step - 1) / step * step).coerceAtLeast(100_000L)
    }
    // Repeat subscription: same merchant + amount across 2+ months → cap the category.
    val monthOf = { ts: Long ->
        java.util.Calendar.getInstance().apply { timeInMillis = ts }.let {
            "${it.get(java.util.Calendar.YEAR)}-${it.get(java.util.Calendar.MONTH)}"
        }
    }
    val repeat = expenses.filter { it.note.isNotBlank() }
        .groupBy { it.note.trim() + "|" + it.amountMinor }
        .entries.firstOrNull { e -> e.value.map { monthOf(it.timestamp) }.distinct().size >= 2 }
    if (repeat != null) {
        val first = repeat.value.first()
        if (first.category !in capped && first.category != "Other") {
            return ExpenseViewModel.SmartMove(
                "REPEAT SPEND",
                "${first.shortTitle()} ${formatRs(first.amountMinor)} every month",
                "CAP ${first.category.uppercase()}",
                first.category,
                roundCap(first.amountMinor)
            )
        }
    }
    // Top merchant habit (3+ txns) on an uncapped category.
    val byMerchant = expenses.filter { it.note.isNotBlank() }.groupBy { it.note.trim() }
        .filter { it.value.size >= 3 }
        .maxByOrNull { it.value.sumOf { t -> t.amountMinor } }
    if (byMerchant != null) {
        val cat = byMerchant.value.first().category
        if (cat !in capped && cat != "Other") {
            val total = byMerchant.value.sumOf { it.amountMinor }
            return ExpenseViewModel.SmartMove(
                "TOP HABIT",
                "${byMerchant.value.first().shortTitle()} ×${byMerchant.value.size} · ${formatRs(total)}",
                "CAP ${cat.uppercase()}",
                cat,
                roundCap(total)
            )
        }
    }
    // Over pace: cap the biggest uncapped category at its projected run-rate.
    if (overPace) {
        val top = cats.firstOrNull { it.category !in capped }
        if (top != null) {
            return ExpenseViewModel.SmartMove(
                "OVER PACE",
                "${top.category} is driving the overshoot",
                "CAP ${top.category.uppercase()}",
                top.category,
                roundCap(top.total * 6 / 5)
            )
        }
    }
    return null
}
/** Pure recurring bills detector; combines explicit user subscriptions and repeat transactions. */
fun computeRecurringBills(hist: List<Transaction>, customs: List<CustomSubscription>): List<RecurringBill> {
    val results = mutableListOf<RecurringBill>()
    val customNames = customs.map { it.name.trim().lowercase() }.toSet()

    for (c in customs) {
        results.add(
            RecurringBill(
                id = c.id,
                name = c.name,
                amountMinor = c.amountMinor,
                category = c.category,
                occurrences = 1,
                lastPaidDateMillis = 0L,
                nextDueDateMillis = if (c.nextDueDateMillis > 0) c.nextDueDateMillis else System.currentTimeMillis() + 30L * 24 * 3600 * 1000,
                isAutoDetected = false
            )
        )
    }

    val expenses = hist.filter { !it.isIncome && it.category != Categories.TRANSFER && it.note.isNotBlank() }
    val monthOf = { ts: Long ->
        Calendar.getInstance().apply { timeInMillis = ts }.let {
            "${it.get(Calendar.YEAR)}-${it.get(Calendar.MONTH)}"
        }
    }

    val recurringKeywords = listOf(
        "netflix", "spotify", "prime", "hotstar", "youtube", "broadband",
        "wifi", "gym", "recharge", "subscription", "rent", "electricity",
        "bill", "cloud", "google one", "icloud", "apple", "adobe"
    )

    val groups = expenses.groupBy { tx ->
        tx.note.substringBefore(" ·").trim().lowercase()
    }

    for ((normName, txs) in groups) {
        if (normName in customNames) continue
        val distinctMonths = txs.map { monthOf(it.timestamp) }.distinct().size
        val hasKeyword = recurringKeywords.any { normName.contains(it) }
        val isBillCategory = txs.first().category == "Bills & Utilities" || txs.first().category == "Rent & Home"

        if (distinctMonths >= 2 || (hasKeyword && txs.isNotEmpty()) || (isBillCategory && txs.size >= 2)) {
            val sorted = txs.sortedByDescending { it.timestamp }
            val latest = sorted.first()
            val cleanName = latest.shortTitle()

            val cal = Calendar.getInstance().apply { timeInMillis = latest.timestamp }
            val now = System.currentTimeMillis()
            while (cal.timeInMillis < now) {
                cal.add(Calendar.MONTH, 1)
            }
            val nextDate = cal.timeInMillis

            results.add(
                RecurringBill(
                    id = "auto_$normName",
                    name = cleanName,
                    amountMinor = latest.amountMinor,
                    category = latest.category,
                    occurrences = txs.size,
                    lastPaidDateMillis = latest.timestamp,
                    nextDueDateMillis = nextDate,
                    isAutoDetected = true
                )
            )
        }
    }

    return results.sortedBy { it.nextDueDateMillis }
}
