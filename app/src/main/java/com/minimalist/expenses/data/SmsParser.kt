package com.minimalist.expenses.data

data class ParsedSms(
    val amountMinor: Long,
    val merchant: String,
    val category: String,
    val bank: String? = null
)

/** Detailed deterministic parse carrying provenance for DB v6 validation. */
data class DetailedParse(
    val parsed: ParsedSms,
    val matchSource: String, // template | fingerprint | kb | keyword | other
    val txnType: SmsParser.TxnType,
    val templateId: String? = null
)

object SmsParser {

    private val debitWords = listOf(
        "debited", "debit", "spent", "paid", "purchase", "payment of",
        "withdrawn", "withdrawal", "success", "transfer", "deduct", "autopay",
        "nach", "ecs", "mandate"
    )
    // "sent" is a real UPI verb ("Rs 2,500 sent to ...") but a bare substring
    // also matches "present/absent/consent", so it is matched on word
    // boundaries only (synthetic-eval family A).
    private val sentWordRegex = Regex("""\bsent\b""", RegexOption.IGNORE_CASE)
    // "charged" as a bare substring matches "recharged", which turned Airtel
    // recharge-reminder adverts ("Recharge now with Rs449 ... Please ignore if
    // already recharged") into spend rows. Same bug class as the bare "sent"
    // and "auto" cases already fixed in this file: match the word, not the run
    // of characters.
    private val chargedWordRegex = Regex("""\bcharged\b""", RegexOption.IGNORE_CASE)
    /**
     * Bodies that describe an ANTICIPATED or ADVERTISED event, never a completed
     * transaction.
     *
     * Deliberately high-precision phrases only. "will be debited" is future
     * tense (a real confirmation says "has been debited"); "about to expire" and
     * "ignore if already/paid" are notice/advert boilerplate that explicitly
     * tells the reader the message may not apply to them. A real bank debit
     * confirmation carries none of these.
     */
    private val noticeRegex = Regex(
        """\b(?:will be debited|is due on|are due on|about to expire|""" +
            """ignore if (?:already |)(?:paid|recharged)|please ignore|""" +
            """recharge now|get up to|avail (?:this |)offer)\b""",
        RegexOption.IGNORE_CASE
    )
    // "balance" is deliberately NOT a parse-time skip word: genuine debits
    // carry "Available balance Rs ..." / "Total balance Rs ..." lines
    // (synthetic-eval family F) and must still import. Pure balance-enquiry
    // SMS ("Your balance is Rs ...", no debit verb) still return null via the
    // debit gate below, and [abstains] still treats "balance" as a skip so
    // those rows are never handed to the on-device model. "statement" stays a
    // parse-time skip (pinned by SmsParserTest.creditCardBillSettlement).
    private val skipWords = listOf("otp", "one-time", "one time", "verification", "statement", "credited", "received", "reward", "offer", "refund", "cashback")
    private val amountRegex = Regex("""(?:rs\.?|inr\.?|₹)\s*[:\-–]*\s*([\d,]+(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
    private val onMerchantRegex = Regex("""\bon\s+([A-Za-z0-9 .&'\-]{2,40}?)(?:\.\s|\s+Avl|\s+If\b|\s+call\b|[.,;]|$)""", RegexOption.IGNORE_CASE)
    private val atRegex = Regex("""(?:at|to|towards)\s+([A-Za-z0-9 .&'\-]{2,40}?)(?:\s+(?:on|for|via|using|with|dated|dt|txn|ref|upi|id|no|is|are|was)\b|[.,;]|$)""", RegexOption.IGNORE_CASE)
    private val atmRegex = Regex("""withdrawn\s+from\s+(.{2,40}?)(?:\s+(?:on|dated|txn|ref|card)\b|[.,;]|$)""", RegexOption.IGNORE_CASE)
    private val creditedToRegex = Regex("""(?:&\s+)?([A-Za-z0-9 .&'\-]{2,40}?)\s+credited\b""", RegexOption.IGNORE_CASE)
    private val vpaRegex = Regex("""(?:to\s+)?([a-zA-Z0-9._\-]{2,64}@[a-zA-Z]{2,32})""")
    private val upiRefRegex = Regex("""(?:upi|ref|txn|rrn)[^\d]{0,12}(\d{6,})""", RegexOption.IGNORE_CASE)
    private val infoBilRegex = Regex("""InfoBIL\*([A-Za-z0-9]+)\*([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)

    /**
     * Parse a bank SMS into a spend.
     *
     * The sender-keyed template layer ([SmsTemplates]) is consulted first: when a
     * template matches the whole body the result is deterministic and cannot be
     * perturbed by another bank's rules. When no template matches, the
     * keyword/regex heuristics below run exactly as before, so un-templated
     * senders are unaffected.
     */
    fun parse(body: String, sender: String): ParsedSms? =
        parseDetailed(body, sender)?.parsed

    /**
     * Same extraction as [parse], plus provenance metadata ([matchSource],
     * [txnType], [templateId]) used by [ClassificationValidator].
     */
    fun parseDetailed(body: String, sender: String): DetailedParse? =
        when (val templated = SmsTemplates.match(body, sender)) {
            is TemplateResult.Spend -> DetailedParse(
                parsed = templated.parsed,
                matchSource = "template",
                txnType = txnType(body),
                templateId = templated.templateId
            )
            TemplateResult.NotATransaction -> null
            TemplateResult.NoMatch -> parseHeuristicDetailed(body, sender)
        }

    /** The pre-existing keyword/regex path, now reporting match source. */
    private fun parseHeuristicDetailed(body: String, sender: String): DetailedParse? {
        val lower = body.lowercase()
        if (skipWords.any { lower.contains(it) }) return null
        if (noticeRegex.containsMatchIn(body)) return null
        if (!hasDebitIntent(lower)) return null
        val (parsed, source) = buildParsedWithSource(body, sender, lower) ?: return null
        return DetailedParse(
            parsed = parsed,
            matchSource = source,
            txnType = txnType(body)
        )
    }

    private fun hasDebitIntent(lower: String): Boolean =
        debitWords.any { lower.contains(it) } ||
            sentWordRegex.containsMatchIn(lower) ||
            chargedWordRegex.containsMatchIn(lower)

    /**
     * True when regex found an amount but could not commit (no debit word)
     * and nothing says skip — the on-device model may help here.
     */
    fun abstains(body: String, sender: String = ""): Boolean {
        // A template that matched has already decided this body — spend or veto.
        // Either way it must never be handed to the on-device model.
        if (sender.isNotEmpty() && SmsTemplates.match(body, sender) != TemplateResult.NoMatch) return false
        val lower = body.lowercase()
        // Notices/adverts must never reach the on-device model either: they are
        // not transactions, so "should this be extracted?" is already answered.
        if (noticeRegex.containsMatchIn(body)) return false
        if (lower.contains("balance")) return false
        if (skipWords.any { lower.contains(it) }) return false
        if (hasDebitIntent(lower)) return false
        return amountRegex.find(body) != null
    }

    /** Extract source bank/card name (e.g. HDFC, ICICI, Axis, SBI, Kotak). */
    fun extractBankSource(body: String, sender: String): String? {
        // Sender code first (highest signal), then word-boundary body aliases.
        // See SmsBankSource for why this replaced the ordered contains() chain:
        // that version matched "YES" inside "YESTERDAY", and any new bank added
        // to it silently stole the matches of the entries below.
        val bankName = SmsBankSource.resolve(body, sender) ?: return null

        // Mask-tolerant: "XX1234", "XXXXXX1234", "***1234", "XX 1234" and the
        // "ending 1234" phrasing (synthetic-eval family C). The "[xX*]*\s*"
        // run swallows any mask length plus an optional gap before the digits.
        val cardMatch = Regex("""(?:card|a/c|acct|acc|ending)\s*(?:no\.?\s*)?(?:[xX*]*\s*)?(\d{3,4})\b""", RegexOption.IGNORE_CASE).find(body)
        return if (cardMatch != null) {
            "$bankName · ${cardMatch.groupValues[1]}"
        } else {
            bankName
        }
    }

    private fun isNoiseOrDispute(str: String): Boolean {
        val s = str.trim().lowercase()
        // Never allow dispute helpline numbers as merchant names (e.g. "9215676766", "18002662")
        if (s.matches(Regex("""\d{7,}"""))) return true
        if (s.startsWith("block ") || s.startsWith("sms block") || s.startsWith("call ")) return true
        if (s.contains("dispute") || s.contains("helpline") || s.contains("toll free")) return true
        if (s.startsWith("just rs") || s.startsWith("rs.") || s.startsWith("rs ") || s.startsWith("inr ") || s.startsWith("inr.")) return true
        if (s.contains("avl lmt") || s.contains("avl limit") || s.contains("available limit") || s.contains("total due") || s.contains("min due")) return true
        return false
    }

    /**
     * Account-figure phrasings that mark a nearby amount as something other than
     * the transaction amount (available balance, credit limit, amount due).
     *
     * Deliberately NOT a bare `due`/`limit`: "card due date is 5th" must not
     * poison a following transaction amount, so `due` requires a qualifier and
     * a bare `limit` only counts with `is`/`:` after it.
     */
    private val nonTxnAmountMarkerRegex = Regex(
        """(?:(?:avl|avbl|avail|available|total|closing|opening|ledger|current)\s*bal(?:ance)?|""" +
            """(?:avl|avbl|avail|available|total|credit)\s*(?:lmt|limit)|""" +
            """(?:min|minimum|total|amount|amt)\s*due|""" +
            // "Minimum Amount of Rs 5,000.00 due on ..." puts words between the
            // qualifier and "due", so the adjacent form above misses it.
            """(?:min|minimum)\s+(?:amount|amt)|""" +
            """outstanding|balance\s*(?:is|:)|limit\s*(?:is|:))""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Amount selection with positional anchoring.
     *
     * `amountRegex.find()` alone takes the FIRST amount in the body, which is the
     * wrong one whenever the bank leads with an account figure — the common
     * "Avl Bal Rs 10,000.00. Rs 500.00 debited …", "Min Due … Total Due …",
     * "Your monthly limit is Rs 50,000. … Rs 750 debited …" shapes. A wrong
     * amount is worse than a missed one: it imports silently and corrupts every
     * total and pace figure, where a miss is at least visible as an empty month.
     *
     * Rule: a marker claims only the amount that IMMEDIATELY follows it, i.e.
     * the text between the previous amount and this one. So
     * "Avl Bal Rs 10,000.00. Rs 500.00 debited" marks 10,000 and keeps 500,
     * while the historical "Rs 500.00 debited … Avl Bal Rs 5000.00" is unchanged
     * (500 is unmarked, wins on the first pass).
     *
     * The first unmarked amount wins. If every amount is marked — a body whose
     * only figure is a balance — the first amount is kept, preserving the
     * previous behaviour rather than returning null.
     */
    internal fun extractAmountMinor(body: String): Long? {
        val matches = amountRegex.findAll(body).toList()
        if (matches.isEmpty()) return null
        var previousEnd = 0
        var firstOverall: Long? = null
        for (m in matches) {
            val minor = toMinor(m.groupValues[1])
            if (firstOverall == null) firstOverall = minor
            // A marker only claims the amount directly after it: look at the
            // text since the previous amount, not a fixed character window
            // (which would let "Avl Bal Rs 10,000" poison a later "Rs 500").
            val preceding = body.substring(previousEnd, m.range.first)
            previousEnd = m.range.last + 1
            val marked = nonTxnAmountMarkerRegex.containsMatchIn(preceding)
            if (!marked && minor != null && minor > 0) return minor
        }
        return firstOverall
    }

    /** "1,23,456.5" -> 12345650 paise. Null when the digits don't parse. */
    internal fun toMinor(clean: String): Long? = try {
        val parts = clean.replace(",", "").split(".")
        val rupees = parts[0].toLong()
        val paise = if (parts.size > 1) parts[1].padEnd(2, '0').take(2).toLong() else 0L
        rupees * 100 + paise
    } catch (_: Exception) {
        null
    }

    /** Deterministic amount + merchant + category extraction, with bank tagging. */
    internal fun buildParsed(body: String, sender: String, lower: String = body.lowercase()): ParsedSms? =
        buildParsedWithSource(body, sender, lower)?.first

    private fun buildParsedWithSource(
        body: String,
        sender: String,
        lower: String = body.lowercase()
    ): Pair<ParsedSms, String>? {
        val amountMinor = extractAmountMinor(body) ?: return null
        if (amountMinor <= 0) return null

        val rawMerchant = extractMerchant(body)
        val p2pNumber = rawMerchant?.matches(Regex("""\d{10}""")) == true
        val weakMerchant = rawMerchant == null ||
            (!p2pNumber && isNoiseOrDispute(rawMerchant)) ||
            rawMerchant.matches(upiMerchantFallbackRegex)
        val appMerchant = if (weakMerchant) detectApp(body) else null
        val cleanMerchant = when {
            appMerchant != null -> appMerchant
            rawMerchant != null && (!isNoiseOrDispute(rawMerchant) || p2pNumber) -> rawMerchant
            else -> {
                val fallback = sender.replace(Regex("^[A-Z]{2}-"), "").replace(Regex("-[A-Z]$"), "").take(20).trim()
                if (fallback.isNotBlank() && !fallback.all { it.isDigit() }) fallback else "Bank Debit"
            }
        }

        val bankSource = extractBankSource(body, sender)
        val fullMerchantTag = if (bankSource != null && !cleanMerchant.contains(bankSource, ignoreCase = true)) {
            "$cleanMerchant · $bankSource"
        } else {
            cleanMerchant
        }

        val (category, source) = guessCategoryWithSource(lower, cleanMerchant, body)
        return ParsedSms(
            amountMinor = amountMinor,
            merchant = fullMerchantTag.trim().take(45),
            category = category,
            bank = bankSource
        ) to source
    }

    private fun extractMerchant(body: String): String? {
        // 1. "on WAKEFITCO" / "spent using ICICI Bank Card XX1000 on 16-Sep-26 on WAKEFITCO"
        val onMatches = onMerchantRegex.findAll(body).toList()
        for (m in onMatches.reversed()) {
            var candidate = m.groupValues[1].trim().trimEnd('.', ',', ';', ':')
            candidate = candidate.replace(Regex("""^\d{1,2}-[A-Za-z]{3}-\d{2,4}(?:\s+(?:at|on))?\s*""", RegexOption.IGNORE_CASE), "").trim()
            // QA observation: "spent on card to BLINKIT" captured "card to
            // BLINKIT" as the merchant; strip the leading card phrase so the
            // app name (and its category hint) is what survives.
            candidate = candidate.replace(Regex("""^card\s+to\s+""", RegexOption.IGNORE_CASE), "").trim()
            if (candidate.contains(" on ", ignoreCase = true)) {
                candidate = candidate.substringAfterLast(" on ").trim()
            }
            // Ignore date matches like "16-Sep-26"
            if (!candidate.matches(Regex("""\d{1,2}-[A-Za-z]{3}-\d{2,4}""")) && !isNoiseOrDispute(candidate) && candidate.length >= 2) {
                return candidate
            }
        }

        // 2. "CHANDRABABU NAI credited"
        creditedToRegex.find(body)?.let {
            val name = it.groupValues[1].trim().trimEnd('.', ',', ';', ':')
            if (!isNoiseOrDispute(name) && name.length >= 2) return name
        }

        // 3. InfoBIL*INFT*FIK0 -> InfoBIL
        infoBilRegex.find(body)?.let {
            return "Transfer (" + it.groupValues[1] + ")"
        }

        // 4. ATM withdrawal
        atmRegex.find(body)?.let {
            val name = it.groupValues[1].trim().trimEnd('.', ',', ';', ':')
            if (!isNoiseOrDispute(name) && name.length >= 2) return name
        }

        // 5. UPI VPA (e.g. swiggy@hdfcbank)
        vpaRegex.find(body)?.let { return it.groupValues[1].substringBefore("@") }

        // 6. "at / towards / to"
        atRegex.find(body)?.let {
            var name = it.groupValues[1].trim().trimEnd('.', ',', ';', ':')
            val li = name.lowercase().lastIndexOf(" at ")
            if (li >= 0) name = name.substring(li + 4)
            if (!isNoiseOrDispute(name) && name.length >= 2) return name
        }

        // 6b. Bare 10-digit UPI number ("UPI/9810012345", "sent to
        // 9810012345"): a person-to-person transfer. Dispute-gated: a
        // 10-digit helpline ("Call 9215676766 ... dispute") must never become
        // the merchant, so numbers sitting right after a dispute marker are
        // skipped (synthetic-eval family A).
        run {
            val disputeWindow =
                Regex("""(call|helpline|dispute|toll|block|sms)[^\d]{0,12}\d{10}""", RegexOption.IGNORE_CASE)
            val disputeNumbers = disputeWindow.findAll(body)
                .mapNotNull { Regex("""\d{10}""").find(it.value)?.value }.toSet()
            for (m10 in Regex("""\b\d{10}\b""").findAll(body)) {
                if (m10.value !in disputeNumbers) return m10.value
            }
        }

        // 7. UPI Ref last 4 digits
        upiRefRegex.find(body)?.let { return "UPI " + it.groupValues[1].takeLast(4) }
        return null
    }

    internal fun guessCategory(lower: String, merchant: String): String =
        guessCategoryWithSource(lower, merchant, lower).first

    /**
     * Same deterministic category rules as [guessCategory], returning
     * `(category, source)` so DB v6 provenance records whether the tag came
     * from a keyword rule, a known-app fingerprint, the 637-entry KB, or fell
     * back to `Other`.
     */
    internal fun guessCategoryWithSource(
        lower: String,
        merchant: String,
        rawBody: String = lower
    ): Pair<String, String> {
        if (lower.contains("credit card")) return "Transfers" to "keyword"
        if (lower.contains("cardbillpay")) return "Transfers" to "keyword"
        if (lower.contains("infobil") || lower.contains("inft")) return "Transfers" to "keyword"

        // Person-to-person
        val m = merchant.lowercase()
        if (m.matches(Regex("[a-z]+\\.[a-z]+.*")) || m.matches(Regex("\\d{10,}"))) return "Transfers" to "keyword"
        if (m.contains(".") && lower.contains("@") && !m.contains(" ") &&
            m.matches(Regex("[a-z0-9._\\-]+"))
        ) return "Transfers" to "keyword"
        run {
            val norm = m.replace(Regex("[\\s\\-.]"), "")
            if (norm.length >= 10 && norm.matches(Regex("[\\dXx*]+")) &&
                norm.count { it.isDigit() } >= 4
            ) return "Transfers" to "keyword"
        }
        if (m.trim() == "auto" || lower.contains("autorickshaw") ||
            lower.contains("auto-rickshaw") || lower.contains("auto ride") ||
            lower.contains("auto fare")
        ) return "Transport" to "keyword"
        fun has(vararg words: String) = words.any { lower.contains(it) || m.contains(it) }
        when {
            has("swiggy", "zomato", "restaurant", "hotel", "food", "dominos", "pizza", "cafe", "canteen", "dhaba") -> return "Food & Drink" to "keyword"
            has("uber", "ola", "rapido", "fuel", "petrol", "diesel", "metro", "bus", "train", "irctc", "parking", "toll", "flight", "indigo", "spicejet", "blusmart") -> return "Transport" to "keyword"
            has("rent") -> return "Rent & Home" to "keyword"
            has("electricity", "bijli", "water", "gas bill", "broadband", "jio", "airtel", "vi recharge", "recharge", "maintenance", "dth", "dish", "tata sky", "netflix", "spotify", "prime", "hotstar", "subscription") -> return "Bills & Utilities" to "keyword"
            has("apollo", "pharmacy", "medplus", "hospital", "clinic", "doctor", "lab", "diagnostic", "netmeds", "pharmeasy") -> return "Health" to "keyword"
            has("bigbasket", "blinkit", "zepto", "dmart", "grocery", "supermarket", "kirana", "milk", "vegetable", "atta") -> return "Groceries" to "keyword"
            has("wakefit", "amazon", "flipkart", "myntra", "shopping", "mall", "decathlon", "shop", "bookmyshow", "pvr", "inox", "movie", "game", "entertainment") -> return "Shopping" to "keyword"
        }
        // Known-app fingerprint hint (wired safely below pinned keywords & Transfers guards).
        detectAppFingerprint(rawBody)?.let { fp ->
            return fp.categoryHint to "fingerprint"
        }
        // 637-entry merchant knowledge base.
        SmsMerchantCategories.lookup(lower)?.let { kbCat ->
            return kbCat to "kb"
        }
        return "Other" to "other"
    }

    // =======================================================================
    // LAYER 1 — known-app fingerprints (additive)
    //
    // Evaluated and ported from the public Indian-SMS classifier blueprint's
    // app-fingerprint layer (rules only — no model, weights or tokenizer
    // imported). Every name/hint below was re-verified against our corpus;
    // deviations from the blueprint are called out inline.
    // =======================================================================

    /** Canonical app identity + category hint resolved from a merchant fingerprint. */
    data class AppFingerprint(val canonical: String, val categoryHint: String)

    private class AppPattern(val keys: List<String>, val canonical: String, val categoryHint: String)

    /**
     * Curated known-app table: merchant fingerprint -> canonical name + category hint.
     *
     * PORTED (blueprint app-fingerprint layer): the fingerprint families
     * Swiggy/Zomato/Blinkit/Zepto/Instamart, Uber/Ola/Rapido/IRCTC/FASTag/BluSmart,
     * Amazon/Flipkart/Myntra/Ajio, Jio/Airtel/Vi/DTH/Netflix/Spotify/Hotstar/Prime.
     *
     * OUR RULES:
     *  - the Food & Drink vs Groceries split mirrors [guessCategory]
     *    (Swiggy/Zomato -> Food & Drink; Blinkit/Zepto/Instamart -> Groceries);
     *  - "Amazon Prime"/"Prime Video" sit before bare "Amazon" so the
     *    subscription hint wins over the marketplace one;
     *  - wallet handles (PhonePe/Paytm/GPay) are deliberately NOT fingerprinted
     *    here — they keep their existing VPA/[extractBankSource] handling and
     *    must not be second-guessed by this layer.
     *
     * The category hints are exposed for the upcoming category pass but are NOT
     * wired into [guessCategory] in this slice (feature freeze).
     */
    private val appPatterns = listOf(
        AppPattern(listOf("instamart"), "Instamart", "Groceries"),
        AppPattern(listOf("amazon prime", "prime video", "prime"), "Prime Video", "Bills & Utilities"),
        AppPattern(listOf("swiggy"), "Swiggy", "Food & Drink"),
        AppPattern(listOf("zomato"), "Zomato", "Food & Drink"),
        AppPattern(listOf("blinkit"), "Blinkit", "Groceries"),
        AppPattern(listOf("zepto"), "Zepto", "Groceries"),
        AppPattern(listOf("uber"), "Uber", "Transport"),
        AppPattern(listOf("ola"), "Ola", "Transport"),
        AppPattern(listOf("rapido"), "Rapido", "Transport"),
        AppPattern(listOf("irctc"), "IRCTC", "Transport"),
        AppPattern(listOf("fastag"), "FASTag", "Transport"),
        AppPattern(listOf("blusmart"), "BluSmart", "Transport"),
        AppPattern(listOf("amazon"), "Amazon", "Shopping"),
        AppPattern(listOf("flipkart"), "Flipkart", "Shopping"),
        AppPattern(listOf("myntra"), "Myntra", "Shopping"),
        AppPattern(listOf("ajio"), "Ajio", "Shopping"),
        AppPattern(listOf("jio"), "Jio", "Bills & Utilities"),
        AppPattern(listOf("airtel"), "Airtel", "Bills & Utilities"),
        AppPattern(listOf("vi"), "Vi", "Bills & Utilities"),
        AppPattern(listOf("dth"), "DTH", "Bills & Utilities"),
        AppPattern(listOf("netflix"), "Netflix", "Bills & Utilities"),
        AppPattern(listOf("spotify"), "Spotify", "Bills & Utilities"),
        AppPattern(listOf("hotstar"), "Hotstar", "Bills & Utilities"),
    )

    private val nonAlnumRegex = Regex("[^a-z0-9]+")

    /** Matches exactly the [extractMerchant] UPI-ref fallback shape, e.g. "UPI 1098". */
    private val upiMerchantFallbackRegex = Regex("""UPI \d{4}""")

    /**
     * Strongest known-app fingerprint in [body], or null when unknown —
     * this layer never forces a guess.
     *
     * Matching is whole-token: the body is lowercased and every non-alphanumeric
     * run collapses to one space, so "swiggy@hdfcbank" / "SWIGGY." match
     * `swiggy`, while "VILAS" does not match `vi` and "OLANDIA" does not match
     * `ola`. Table order is precedence: most specific brand first.
     */
    fun detectAppFingerprint(body: String): AppFingerprint? {
        val normalized = " " + body.lowercase().replace(nonAlnumRegex, " ").trim() + " "
        for (pattern in appPatterns) {
            if (pattern.keys.any { normalized.contains(" $it ") }) {
                return AppFingerprint(pattern.canonical, pattern.categoryHint)
            }
        }
        return null
    }

    /** Canonical app name for a known fingerprint in [body]; null when unknown. */
    fun detectApp(body: String): String? = detectAppFingerprint(body)?.canonical

    // =======================================================================
    // LAYER 2 — transaction-type detection (additive, NOT wired into import)
    //
    // Evaluated and ported from the public Indian-SMS classifier blueprint's
    // transaction-type layer (rules only — no model, weights or tokenizer
    // imported), then re-verified against our corpus.
    // =======================================================================

    /** Transaction event type; [UNKNOWN] when no verified rule matches. */
    enum class TxnType { DEBIT, CREDIT, RECHARGE, REFUND, PROMO, UNKNOWN }

    // PORTED keyword sets from the blueprint's transaction-type card.
    private val txnRefundWords = listOf("refund")
    private val txnRechargeWords = listOf("recharged")
    private val txnPromoWords = listOf("offer", "discount", "cashback", "congratulations", "claim")
    private val txnCreditWords = listOf("credited", "received", "salary")
    // OUR stem "withdraw" covers the blueprint's "withdrawn" + "withdrawal";
    // OUR corpus addition "payment of" covers e.g. "Payment of Rs 320.00 to
    // blinkit@paytm successful" (the blueprint omits it).
    private val txnDebitWords = listOf("debited", "spent", "paid", "purchase", "charged", "withdraw", "payment of")

    /**
     * Keyword transaction-type classifier.
     *
     * PORTED (blueprint): credited/received/salary -> CREDIT; recharged ->
     * RECHARGE; refund -> REFUND; offer/discount/cashback/congratulations/claim
     * -> PROMO; debited/spent/paid/purchase/charged/withdrawn -> DEBIT; else
     * UNKNOWN.
     *
     * OUR RULES (precedence decisions, all tested):
     *  - order is REFUND > RECHARGE > PROMO > CREDIT > DEBIT, so mixed-word
     *    bodies resolve by intent: "refund credited" -> REFUND (reversal, not
     *    income); "Rs 150 discount applied ... purchase at DMART" -> PROMO (not
     *    debit); "Rs 200 cashback received" -> PROMO (not credit) — the import
     *    path already skips cashback bodies, and REFUND is reserved for actual
     *    reversal language;
     *  - only the past tense "recharged" triggers RECHARGE, because the noun
     *    "recharge" appears in promo copy ("cashback on recharge") and must
     *    resolve to PROMO. Known limitation shared with the blueprint: a
     *    confirmation phrased as "Recharge successful" (no past tense) stays
     *    UNKNOWN rather than being forced.
     *
     * NOT wired into import: the income module excludes credits by product
     * design, so this is a tested utility for future use. It never consults or
     * alters [parse].
     */
    fun txnType(body: String): TxnType {
        val lower = body.lowercase()
        return when {
            txnRefundWords.any { lower.contains(it) } -> TxnType.REFUND
            txnRechargeWords.any { lower.contains(it) } -> TxnType.RECHARGE
            txnPromoWords.any { lower.contains(it) } -> TxnType.PROMO
            txnCreditWords.any { lower.contains(it) } -> TxnType.CREDIT
            txnDebitWords.any { lower.contains(it) } -> TxnType.DEBIT
            else -> TxnType.UNKNOWN
        }
    }
}
