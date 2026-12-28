package com.minimalist.expenses.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

val Context.expenseDataStore: DataStore<Preferences> by preferencesDataStore(name = "expense_prefs")

data class MerchantRule(
    val pattern: String,
    val alias: String,
    val category: String
)

data class CustomSubscription(
    val id: String,
    val name: String,
    val amountMinor: Long,
    val category: String,
    val billingCycleDays: Int = 30,
    val nextDueDateMillis: Long = 0L
)

object ExpensePrefKeys {
    val SMS_ENABLED = booleanPreferencesKey("sms_enabled")
    val AI_PARSING_ENABLED = booleanPreferencesKey("ai_parsing_enabled")
    val MONTHLY_TARGET_MINOR = longPreferencesKey("monthly_target_minor")
    val TAXONOMY_V3_DONE = booleanPreferencesKey("taxonomy_v3_done")
    val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
    val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
    val FEEDBACK_SOUND_ENABLED = booleanPreferencesKey("feedback_sound_enabled")
    val MERCHANT_RULES = stringPreferencesKey("merchant_rules")
    val CUSTOM_SUBSCRIPTIONS = stringPreferencesKey("custom_subscriptions")
}

// --- JSON list codecs -------------------------------------------------------
// Both stored blobs are JSON arrays in a String preference. The codecs are
// file-private so the read path and every read-modify-write edit share one
// implementation (they used to be copy-pasted four times per blob, which is how
// the id fallback below drifted between the read and the delete paths).
// Malformed/unreadable blobs decode to an empty list, exactly as before.

private fun decodeMerchantRules(raw: String): List<MerchantRule> {
    if (raw.isBlank()) return emptyList()
    return try {
        val arr = JSONArray(raw)
        val list = ArrayList<MerchantRule>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            list.add(
                MerchantRule(
                    pattern = obj.optString("pattern", ""),
                    alias = obj.optString("alias", ""),
                    category = obj.optString("category", "")
                )
            )
        }
        list
    } catch (_: Exception) {
        emptyList()
    }
}

private fun encodeMerchantRules(rules: List<MerchantRule>): String {
    val arr = JSONArray()
    for (r in rules) {
        arr.put(
            JSONObject()
                .put("pattern", r.pattern)
                .put("alias", r.alias)
                .put("category", r.category)
        )
    }
    return arr.toString()
}

/**
 * Deterministic id for a subscription persisted without one (legacy rows).
 *
 * Must NOT be clock-derived: this runs inside a Flow mapping, so a fresh
 * `System.currentTimeMillis()` per emission gave the same row a new identity
 * every time the preference changed, and the delete path (which re-read the
 * blob and compared ids) could never match it again.
 */
internal fun legacySubscriptionId(name: String, amountMinor: Long): String =
    "legacy:" + name.trim().lowercase() + ":" + amountMinor

private fun decodeSubscriptions(raw: String): List<CustomSubscription> {
    if (raw.isBlank()) return emptyList()
    return try {
        val arr = JSONArray(raw)
        val list = ArrayList<CustomSubscription>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val name = obj.optString("name", "")
            val amountMinor = obj.optLong("amountMinor", 0L)
            list.add(
                CustomSubscription(
                    id = obj.optString("id", "").ifBlank { legacySubscriptionId(name, amountMinor) },
                    name = name,
                    amountMinor = amountMinor,
                    category = obj.optString("category", "Bills & Utilities"),
                    billingCycleDays = obj.optInt("billingCycleDays", 30),
                    nextDueDateMillis = obj.optLong("nextDueDateMillis", 0L)
                )
            )
        }
        list
    } catch (_: Exception) {
        emptyList()
    }
}

private fun encodeSubscriptions(subs: List<CustomSubscription>): String {
    val arr = JSONArray()
    for (s in subs) {
        arr.put(
            JSONObject()
                .put("id", s.id)
                .put("name", s.name)
                .put("amountMinor", s.amountMinor)
                .put("category", s.category)
                .put("billingCycleDays", s.billingCycleDays)
                .put("nextDueDateMillis", s.nextDueDateMillis)
        )
    }
    return arr.toString()
}

class ExpensePrefs(private val context: Context) {

    val smsEnabled: Flow<Boolean> = context.expenseDataStore.data
        .map { it[ExpensePrefKeys.SMS_ENABLED] ?: false }

    val aiParsingEnabled: Flow<Boolean> = context.expenseDataStore.data
        .map { it[ExpensePrefKeys.AI_PARSING_ENABLED] ?: false }

    val monthlyTargetMinor: Flow<Long> = context.expenseDataStore.data
        .map { it[ExpensePrefKeys.MONTHLY_TARGET_MINOR] ?: 0L }

    val taxonomyV3Done: Flow<Boolean> = context.expenseDataStore.data
        .map { it[ExpensePrefKeys.TAXONOMY_V3_DONE] ?: false }

    val onboardingDone: Flow<Boolean> = context.expenseDataStore.data
        .map { it[ExpensePrefKeys.ONBOARDING_DONE] ?: false }

    // Feedback toggles (Feel & Finish pass). Defaults preserve the legacy
    // behavior: haptics on; sound on (it did not exist before, so "on" is the
    // natural default for the new channel — the ringer gate keeps it polite).
    val hapticsEnabled: Flow<Boolean> = context.expenseDataStore.data
        .map { it[ExpensePrefKeys.HAPTICS_ENABLED] ?: true }

    val feedbackSoundEnabled: Flow<Boolean> = context.expenseDataStore.data
        .map { it[ExpensePrefKeys.FEEDBACK_SOUND_ENABLED] ?: true }

    val merchantRules: Flow<List<MerchantRule>> = context.expenseDataStore.data
        .map { decodeMerchantRules(it[ExpensePrefKeys.MERCHANT_RULES] ?: "") }

    suspend fun saveMerchantRule(pattern: String, alias: String, category: String) {
        context.expenseDataStore.edit { prefs ->
            val current = decodeMerchantRules(prefs[ExpensePrefKeys.MERCHANT_RULES] ?: "")
            val cleanPattern = pattern.trim().lowercase()
            val filtered = current.filter { !it.pattern.equals(cleanPattern, ignoreCase = true) }.toMutableList()
            filtered.add(MerchantRule(cleanPattern, alias.trim(), category.trim()))
            prefs[ExpensePrefKeys.MERCHANT_RULES] = encodeMerchantRules(filtered)
        }
    }

    suspend fun deleteMerchantRule(pattern: String) {
        context.expenseDataStore.edit { prefs ->
            val current = decodeMerchantRules(prefs[ExpensePrefKeys.MERCHANT_RULES] ?: "")
            val cleanPattern = pattern.trim().lowercase()
            val filtered = current.filter { !it.pattern.equals(cleanPattern, ignoreCase = true) }
            prefs[ExpensePrefKeys.MERCHANT_RULES] = encodeMerchantRules(filtered)
        }
    }

    val customSubscriptions: Flow<List<CustomSubscription>> = context.expenseDataStore.data
        .map { decodeSubscriptions(it[ExpensePrefKeys.CUSTOM_SUBSCRIPTIONS] ?: "") }

    suspend fun saveCustomSubscription(sub: CustomSubscription) {
        context.expenseDataStore.edit { prefs ->
            val current = decodeSubscriptions(prefs[ExpensePrefKeys.CUSTOM_SUBSCRIPTIONS] ?: "")
            val filtered = current.filter { it.id != sub.id }.toMutableList()
            filtered.add(sub)
            prefs[ExpensePrefKeys.CUSTOM_SUBSCRIPTIONS] = encodeSubscriptions(filtered)
        }
    }

    suspend fun deleteCustomSubscription(id: String) {
        context.expenseDataStore.edit { prefs ->
            val current = decodeSubscriptions(prefs[ExpensePrefKeys.CUSTOM_SUBSCRIPTIONS] ?: "")
            val filtered = current.filter { it.id != id }
            prefs[ExpensePrefKeys.CUSTOM_SUBSCRIPTIONS] = encodeSubscriptions(filtered)
        }
    }

    suspend fun setSmsEnabled(enabled: Boolean) {
        context.expenseDataStore.edit { prefs ->
            prefs[ExpensePrefKeys.SMS_ENABLED] = enabled
        }
    }

    suspend fun setAiParsingEnabled(enabled: Boolean) {
        context.expenseDataStore.edit { prefs ->
            prefs[ExpensePrefKeys.AI_PARSING_ENABLED] = enabled
        }
    }

    suspend fun setMonthlyTargetMinor(minor: Long) {
        context.expenseDataStore.edit { prefs ->
            prefs[ExpensePrefKeys.MONTHLY_TARGET_MINOR] = minor
        }
    }

    suspend fun setTaxonomyV3Done() {
        context.expenseDataStore.edit { prefs ->
            prefs[ExpensePrefKeys.TAXONOMY_V3_DONE] = true
        }
    }

    suspend fun setOnboardingDone() {
        context.expenseDataStore.edit { prefs ->
            prefs[ExpensePrefKeys.ONBOARDING_DONE] = true
        }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.expenseDataStore.edit { prefs ->
            prefs[ExpensePrefKeys.HAPTICS_ENABLED] = enabled
        }
    }

    suspend fun setFeedbackSoundEnabled(enabled: Boolean) {
        context.expenseDataStore.edit { prefs ->
            prefs[ExpensePrefKeys.FEEDBACK_SOUND_ENABLED] = enabled
        }
    }
}
