package com.minimalist.expenses.data

/**
 * Sender-keyed SMS templates: a regex plus POSITIONAL capture-group indices.
 *
 * ## Why
 *
 * [SmsParser] describes formats with an ordered pile of keyword gates and
 * merchant regexes that all fire on any body. That works, but it has two costs
 * that grow with every new bank:
 *
 *  1. **No sender discrimination.** `parse(body, sender)` only uses the sender
 *     for the bank *tag*; every bank's SMS is run through the same guesswork.
 *     The sender ID (`VM-HDFCBK`, `AD-ICICIB`) is the single highest-signal
 *     discriminator in an Indian bank SMS and it was going unused.
 *  2. **Rules interfere.** Widening a verb for one bank's phrasing silently
 *     changes what another bank's body does, which is why the existing code
 *     carries "previously mis-filed as X" comments.
 *
 * A template binds ONE sender to ONE exact body shape. When it matches, the
 * result is deterministic and cannot be perturbed by another bank's rules.
 *
 * ## Design (adapted from the template engine recovered from Moneyview's
 * `com.whizdm.sms.a`, v KOI-7711.719 — data-driven parsing rather than
 * per-bank code)
 *
 *  - **Keyed by sender**, normalised so `VM-HDFCBK`/`AD-HDFCBK`/`HDFCBK` agree.
 *  - **Full match only** (`Regex.matches`, not `containsMatchIn`). A template
 *    must account for the WHOLE body. This is what keeps templates from
 *    half-matching and producing confident garbage, and it is why a body with
 *    an unrecognised extra clause falls back to the heuristics instead.
 *  - **Positional group indices** (`posAmount`, `posMerchant`, …). `0` means
 *    "this template does not capture that field". Integer indices — not named
 *    groups — because that is what makes a template a piece of *data* that can
 *    be added or replaced without touching parser code.
 *  - **Weight-ordered precedence**, descending, so a specific shape beats a
 *    general one for the same sender.
 *  - **Explicit veto.** A template can declare [SmsTemplate.notATransaction]
 *    (OTP, statement, promo) to assert "this sender sent this shape and it is
 *    not a spend", which is stronger and cheaper than hoping a skip-word list
 *    catches it — and it stops the body being handed to the on-device model.
 *
 * ## Adding a template
 *
 * Add one entry to [all]. Keep it anchored and full-body; if it does not match
 * a real message the parser falls back to the existing heuristics unchanged, so
 * a wrong template costs accuracy only for the exact shape it matches.
 *
 * NOTE: the seed templates here are written to the documented bank shapes used
 * by the existing synthetic tests. They are demonstrations of the mechanism,
 * not a claimed-complete bank corpus — real coverage needs real samples.
 */
internal sealed interface TemplateResult {
    /** A template matched and describes a real spend. */
    data class Spend(val parsed: ParsedSms, val templateId: String) : TemplateResult

    /** A template matched a known NON-transaction (OTP, statement, promo). */
    object NotATransaction : TemplateResult

    /** Nothing matched — the caller must fall back to heuristic parsing. */
    object NoMatch : TemplateResult
}

/**
 * One sender-specific body shape.
 *
 * @param posAmount 1-based regex group index, or 0 when not captured.
 * @param posMerchant 1-based group index for the merchant, or 0.
 * @param posBalance RESERVED — captured but not consumed. [ParsedSms] has no
 *   balance field, so a template's balance group is currently discarded. Kept
 *   because the group is what makes the pattern anchored, and it is the input a
 *   future balance/reconciliation pass would need.
 * @param posDate RESERVED — the transaction timestamp comes from the SMS
 *   provider `date` column (`SmsRow.date`), which also backs the dedup
 *   `dayBucket` key. Wiring a body-parsed date into import would change dedup
 *   behaviour, so it is deliberately not done here.
 */
internal data class SmsTemplate(
    val id: String,
    val senders: List<String>,
    val pattern: Regex,
    val weight: Int = 0,
    val posAmount: Int = 0,
    val posMerchant: Int = 0,
    val posBalance: Int = 0,
    val posDate: Int = 0,
    val amountNegative: Boolean = false,
    val merchantOverride: String? = null,
    val notATransaction: Boolean = false
)

internal object SmsTemplates {

    /**
     * Sender normalisation, matching the convention already used by
     * [SmsParser.extractBankSource] for its fallback label: drop the two-letter
     * operator prefix (`VM-`, `AD-`, `JD-`, `AX-`, `DM-`, `CP-`) and a trailing
     * `-S`/`-P` service suffix.
     */
    fun normalizeSender(sender: String): String =
        sender.uppercase()
            .replace(Regex("^[A-Z]{2}-"), "")
            .replace(Regex("-[A-Z]$"), "")
            .replace(Regex("[^A-Z0-9]"), "")

    val all: List<SmsTemplate> = listOf(
        // ---- OTP: an explicit veto, highest weight ----
        // "otp" is already a skip word, but declaring it here makes the intent
        // explicit and sender-independent, and guarantees the body is never
        // handed to the on-device model.
        SmsTemplate(
            id = "otp-any",
            senders = listOf("*"),
            pattern = Regex(""".*\bOTP\b.*""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
            weight = 100,
            notATransaction = true
        ),

        // ---- HDFC: "Rs X debited from HDFC Bank A/c XX1234 towards M on D. Avl Bal Rs Y" ----
        // groups: 1 amount, 2 bank phrase, 3 masked account, 4 merchant, 5 date, 6 balance
        SmsTemplate(
            id = "hdfc-debit-towards-avlbal",
            senders = listOf("HDFCBK"),
            pattern = Regex(
                """Rs\.?\s*([\d,]+(?:\.\d{1,2})?)\s+debited from\s+([A-Za-z ]+?)\s*A/c\s*""" +
                    """([Xx*]*\d{3,4})\s+towards\s+(.+?)\s+on\s+(\d{1,2}-[A-Za-z]{3}-\d{2,4})\.\s*""" +
                    """Avl Bal Rs\.?\s*([\d,]+(?:\.\d{1,2})?)"""
            ),
            weight = 80,
            posAmount = 1,
            posMerchant = 4,
            posBalance = 6,
            posDate = 5
        ),

        // ---- ICICI: "Rs X spent using ICICI Bank Card XX1000 on D on M. Call N for dispute." ----
        // groups: 1 amount, 2 bank phrase, 3 masked card, 4 merchant
        SmsTemplate(
            id = "icici-spent-card-on",
            senders = listOf("ICICIB"),
            pattern = Regex(
                """Rs\.?\s*([\d,]+(?:\.\d{1,2})?)\s+spent using\s+([A-Za-z ]+?)\s*Card\s*""" +
                    """([Xx*]*\d{3,4})\s+on\s+\d{1,2}-[A-Za-z]{3}-\d{2,4}\s+on\s+(.+?)\.\s*""" +
                    """Call\s+\d+\s+for dispute\.?"""
            ),
            weight = 80,
            posAmount = 1,
            posMerchant = 4
        ),

        // ---- ATM withdrawal: "Rs X withdrawn from ATM LOC on D. Avl Bal Rs Y" ----
        // groups: 1 amount, 2 location, 3 date, 4 balance
        SmsTemplate(
            id = "atm-withdrawal-avlbal",
            senders = listOf("AXISBK", "HDFCBK", "ICICIB", "SBIBNK", "KOTAKB"),
            pattern = Regex(
                """Rs\.?\s*([\d,]+(?:\.\d{1,2})?)\s+withdrawn from\s+(?:ATM\s*)?(.+?)\s+on\s+""" +
                    """(\d{1,2}-[A-Za-z]{3}-\d{2,4})\.\s*Avl Bal Rs\.?\s*([\d,]+(?:\.\d{1,2})?)\.?"""
            ),
            weight = 70,
            posAmount = 1,
            posMerchant = 2,
            posBalance = 4,
            posDate = 3
        )
    )

    /** Sender-normalised buckets, each sorted by weight DESC. Built once. */
    private val bySender: Map<String, List<SmsTemplate>> = run {
        val buckets = HashMap<String, MutableList<SmsTemplate>>()
        for (t in all) {
            for (s in t.senders) {
                buckets.getOrPut(s) { mutableListOf() }.add(t)
            }
        }
        buckets.mapValues { (_, v) -> v.sortedByDescending { it.weight } }
    }

    /** Templates that apply to every sender (the `"*"` bucket). */
    private val wildcard: List<SmsTemplate> =
        (bySender["*"] ?: emptyList()).sortedByDescending { it.weight }

    /**
     * Consult the layer for [body] from [sender].
     *
     * Wildcard templates (OTP) run first so a veto cannot be pre-empted by a
     * spend template for the same sender.
     */
    fun match(body: String, sender: String): TemplateResult {
        val key = normalizeSender(sender)
        val candidates = wildcard + (bySender[key] ?: emptyList())
        for (t in candidates) {
            val m = t.pattern.matchEntire(body) ?: continue   // FULL match
            if (t.notATransaction) return TemplateResult.NotATransaction

            val amountRaw = t.group(m, t.posAmount) ?: continue
            var minor = SmsParser.toMinor(amountRaw) ?: continue
            if (minor <= 0) continue
            if (t.amountNegative) minor = -minor

            val merchant = t.merchantOverride
                ?: t.group(m, t.posMerchant)?.trim()?.trimEnd('.', ',', ';', ':')
                ?: continue

            // Reuse the shipped bank-tagging so a template result is
            // indistinguishable from a heuristic one (same "· bank · digits"
            // composite the rest of the app and its tests expect).
            val bankSource = SmsParser.extractBankSource(body, sender)
            val tagged = if (bankSource != null && !merchant.contains(bankSource, ignoreCase = true)) {
                "$merchant · $bankSource"
            } else {
                merchant
            }

            return TemplateResult.Spend(
                ParsedSms(
                    amountMinor = minor,
                    merchant = tagged.trim().take(45),
                    category = SmsParser.guessCategory(body.lowercase(), merchant),
                    bank = bankSource
                ),
                templateId = t.id
            )
        }
        return TemplateResult.NoMatch
    }

    private fun SmsTemplate.group(m: MatchResult, index: Int): String? {
        if (index < 1 || index >= m.groupValues.size) return null
        return m.groupValues[index].takeIf { it.isNotEmpty() }
    }
}
