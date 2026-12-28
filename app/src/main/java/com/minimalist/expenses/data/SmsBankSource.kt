package com.minimalist.expenses.data

/**
 * Bank/card identification for a debit SMS: which institution sent it.
 *
 * ## Why this replaces the old `when` chain
 *
 * [SmsParser.extractBankSource] used an ordered `contains()` chain over
 * `"$sender $body"`. That has two defects:
 *
 *  1. **Unanchored substring matching.** `combined.contains("YES")` matches
 *     "YESTERDAY" just as happily as "YES BANK". The same class of bug is
 *     already documented in this codebase for bare `"auto"` (matching
 *     "auto-debited") and `"sent"` (matching "present"/"absent").
 *  2. **Order dependence.** A new bank inserted above an existing one silently
 *     steals its matches, so the table could not be extended safely.
 *
 * ## How it works
 *
 * Two separate lookups, because a bank names itself differently in the two
 * places it appears:
 *
 *  - **Sender codes** — the compact token after the operator prefix. Real
 *    senders observed in the wild look like `VM-HDFCBK`, `AD-ICICIT-S`,
 *    `JD-SBIBNK`. This is the highest-signal discriminator available and the
 *    body text never needs to be consulted.
 *  - **Body aliases** — matched on **word boundaries** over the body, so
 *    "YES BANK" matches but "YESTERDAY" does not, and the longest alias is
 *    tried first so "YES BANK" beats a hypothetical bare "YES".
 *
 * Aliases are matched over the body only, never `sender + body` concatenated,
 * which is what allowed a sender prefix to bleed into a body match.
 *
 * ## Provenance
 *
 * The alias/code vocabulary here is **curated by hand** for the institutions
 * that actually appear in Indian retail bank SMS, informed by but not copied
 * from a reference dataset of 584 active banks. Deliberately NOT vendored
 * wholesale: the reference set contains hundreds of co-operative banks whose
 * normalised aliases are long and brittle (e.g. a 28-character run), which
 * would add false-positive surface without adding real matches.
 */
internal object SmsBankSource {

    /**
     * Sender-code -> display name. Codes are matched against the sender token
     * exactly, then by 5- and 4-character prefix (so `ICICIT` resolves via
     * `ICICI`, and a `-S`/`-P` service suffix needs no special case).
     */
    private val SENDER_CODES: Map<String, String> = mapOf(
        // Private banks
        "HDFC" to "HDFC", "HDFCBK" to "HDFC",
        "ICICI" to "ICICI", "ICICIB" to "ICICI",
        "AXIS" to "Axis", "AXISBK" to "Axis", "UTIB" to "Axis",
        "KOTAK" to "Kotak", "KOTAKB" to "Kotak", "KKBK" to "Kotak",
        "YES" to "Yes Bank", "YESBK" to "Yes Bank", "YESB" to "Yes Bank",
        "IDFC" to "IDFC", "IDFCFB" to "IDFC", "IDFB" to "IDFC",
        "INDUS" to "IndusInd", "INDB" to "IndusInd",
        "FEDERAL" to "Federal", "FEDBNK" to "Federal", "FDRL" to "Federal",
        "RBL" to "RBL", "RBLB" to "RBL", "RATN" to "RBL",
        "KARB" to "Karnataka Bank", "KVBL" to "Karur Vysya",
        "SIBL" to "South Indian", "CIUB" to "City Union",
        "TMBL" to "Tamilnad Mercantile", "CSBK" to "CSB", "DCBL" to "DCB",
        "AUBL" to "AU Bank", "BDBL" to "Bandhan", "BANDHAN" to "Bandhan",
        "HSBC" to "HSBC", "CITI" to "Citi", "SCBL" to "StanChart",
        "DBSS" to "DBS",
        // Public sector
        "SBI" to "SBI", "SBIN" to "SBI", "SBIBNK" to "SBI", "ATMSBI" to "SBI",
        "PNB" to "PNB", "PUNB" to "PNB", "PNBSMS" to "PNB",
        "BOB" to "BOB", "BARB" to "BOB", "BOBSMS" to "BOB",
        "CANARA" to "Canara", "CANBNK" to "Canara", "CNRB" to "Canara",
        "UNION" to "Union", "UNIONB" to "Union", "UBIN" to "Union",
        "IOB" to "IOB", "IOBA" to "IOB",
        "CENTBK" to "Central Bank", "CBIN" to "Central Bank",
        "UCO" to "UCO", "UCOB" to "UCO", "UCBA" to "UCO",
        "MAHB" to "Bank of Maharashtra", "BOM" to "Bank of Maharashtra",
        "PSIB" to "Punjab & Sind", "STBP" to "Punjab & Sind",
        "JKB" to "J&K Bank", "JAKA" to "J&K Bank",
        // Wallets / UPI apps
        "PAYTM" to "Paytm", "PYTM" to "Paytm", "PTMB" to "Paytm",
        "PHONEPE" to "PhonePe", "PPBL" to "PhonePe",
        "GPAY" to "GPay", "GOOGLEPAY" to "GPay",
        "AMZPAY" to "Amazon Pay", "AMAZONPAY" to "Amazon Pay",
        "MOBIKWIK" to "Mobikwik", "MBKWRP" to "Mobikwik",
        "AIRTEL" to "Airtel", "AIRTELM" to "Airtel",
        "JIO" to "Jio", "JIOPAY" to "Jio",
    )

    /**
     * Body aliases, longest-first. Word-boundary anchored on both sides so a
     * name embedded in a longer word never matches.
     */
    private val BODY_ALIASES: List<Pair<String, String>> = listOf(
        "STANDARD CHARTERED" to "StanChart",
        "BANK OF MAHARASHTRA" to "Bank of Maharashtra",
        "TAMILNAD MERCANTILE" to "Tamilnad Mercantile",
        "PUNJAB AND SIND" to "Punjab & Sind",
        "KARUR VYSYA" to "Karur Vysya",
        "SOUTH INDIAN" to "South Indian",
        "CITY UNION" to "City Union",
        "KARNATAKA BANK" to "Karnataka Bank",
        "CENTRAL BANK" to "Central Bank",
        "AMAZON PAY" to "Amazon Pay",
        "GOOGLE PAY" to "GPay",
        "YES BANK" to "Yes Bank",
        "AU BANK" to "AU Bank",
        "J&K BANK" to "J&K Bank",
        "BANDHAN" to "Bandhan",
        "HDFC" to "HDFC",
        "ICICI" to "ICICI",
        "KOTAK" to "Kotak",
        "INDUSIND" to "IndusInd",
        "FEDERAL" to "Federal",
        "CANARA" to "Canara",
        "UNION" to "Union",
        "IDFC" to "IDFC",
        "AXIS" to "Axis",
        "SBI" to "SBI",
        "STATE BANK" to "SBI",
        "PNB" to "PNB",
        "PUNJAB NATIONAL" to "PNB",
        "BOB" to "BOB",
        "BANK OF BARODA" to "BOB",
        "PAYTM" to "Paytm",
        "PHONEPE" to "PhonePe",
        "GPAY" to "GPay",
        "MOBIKWIK" to "Mobikwik",
        "AIRTEL" to "Airtel",
        "RBL" to "RBL",
        "DBS" to "DBS",
        "HSBC" to "HSBC",
        "CITI" to "Citi",
    )

    private val ALIAS_REGEXES: List<Pair<Regex, String>> = BODY_ALIASES
        .sortedByDescending { it.first.length }
        .map { (alias, name) ->
            // \b on both sides: "YES BANK" matches, "YESTERDAY" does not.
            Regex("""\b${Regex.escape(alias)}\b""", RegexOption.IGNORE_CASE) to name
        }

    /**
     * Sender token: operator prefix (`VM-`, `AD-`, `JD-`, `AX-`, `DM-`, `CP-`)
     * and any trailing service suffix stripped.
     */
    fun senderToken(sender: String): String =
        sender.uppercase()
            .replace(Regex("^[A-Z]{2}-"), "")
            .replace(Regex("-[A-Z]$"), "")
            .replace(Regex("[^A-Z0-9]"), "")

    /**
     * Resolve the institution from the sender ID first (highest signal), then
     * from the body on word boundaries. Null when nothing matches — the caller
     * must then simply omit the bank tag rather than guess.
     */
    fun resolve(body: String, sender: String): String? {
        fromSender(sender)?.let { return it }
        for ((regex, name) in ALIAS_REGEXES) {
            if (regex.containsMatchIn(body)) return name
        }
        return null
    }

    private fun fromSender(sender: String): String? {
        val token = senderToken(sender)
        if (token.isEmpty()) return null
        SENDER_CODES[token]?.let { return it }
        // Prefix fallback for suffixed/variant codes such as ICICIT or HDFCBKX.
        for (len in intArrayOf(5, 4)) {
            if (token.length > len) SENDER_CODES[token.substring(0, len)]?.let { return it }
        }
        return null
    }
}
