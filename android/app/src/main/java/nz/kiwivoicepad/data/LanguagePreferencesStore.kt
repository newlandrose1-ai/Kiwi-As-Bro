package nz.kiwivoicepad.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import nz.kiwivoicepad.domain.model.AccentProfile
import nz.kiwivoicepad.domain.model.UncertainSpan
import nz.kiwivoicepad.glossary.GlossaryCategory
import nz.kiwivoicepad.glossary.GlossaryEntry
import nz.kiwivoicepad.glossary.PersonalDictionaryEntry
import nz.kiwivoicepad.transcription.TranscriptionEngineType
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.kiwiVoiceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "kiwi_voice_settings",
)

data class LanguageSettingsSnapshot(
    val selectedEngine: TranscriptionEngineType = TranscriptionEngineType.GEMINI,
    val accentProfile: AccentProfile = AccentProfile.GENERAL_NZ,
    val autoCopyEnabled: Boolean = true,
    val disabledBuiltInGlossaryIds: Set<String> = emptySet(),
    val customGlossaryEntries: List<GlossaryEntry> = emptyList(),
    val personalDictionaryEntries: List<PersonalDictionaryEntry> = emptyList(),
)

data class DraftSnapshot(
    val hasSavedDraft: Boolean = false,
    val text: String = "",
    val uncertainSpans: List<UncertainSpan> = emptyList(),
    val glossaryApplied: Boolean = false,
    val personalDictionaryApplied: Boolean = false,
)

class LanguagePreferencesStore(
    private val context: Context,
) {
    private val dataStore = context.kiwiVoiceDataStore

    val settingsFlow: Flow<LanguageSettingsSnapshot> = dataStore.data.map { prefs ->
        val engine = prefs[KEY_ENGINE]
            ?.let { runCatching { TranscriptionEngineType.valueOf(it) }.getOrNull() }
            ?: TranscriptionEngineType.GEMINI

        val accent = prefs[KEY_ACCENT_PROFILE]
            ?.let { runCatching { AccentProfile.valueOf(it) }.getOrNull() }
            ?: AccentProfile.GENERAL_NZ

        val autoCopyEnabled = prefs[KEY_AUTO_COPY_ENABLED] ?: true
        val disabledIds = prefs[KEY_DISABLED_GLOSSARY_IDS] ?: emptySet()
        val customGlossary = parseCustomGlossary(prefs[KEY_CUSTOM_GLOSSARY_JSON])
        val personalDictionary = parsePersonalDictionary(prefs[KEY_PERSONAL_DICTIONARY_JSON])

        LanguageSettingsSnapshot(
            selectedEngine = engine,
            accentProfile = accent,
            autoCopyEnabled = autoCopyEnabled,
            disabledBuiltInGlossaryIds = disabledIds,
            customGlossaryEntries = customGlossary,
            personalDictionaryEntries = personalDictionary,
        )
    }

    val draftFlow: Flow<DraftSnapshot> = dataStore.data.map { prefs ->
        val hasSaved = prefs[KEY_HAS_SAVED_DRAFT] ?: false
        val text = prefs[KEY_DRAFT_TEXT].orEmpty()
        val spans = parseUncertainSpans(prefs[KEY_DRAFT_UNCERTAIN_SPANS_JSON], text.length)
        DraftSnapshot(
            hasSavedDraft = hasSaved,
            text = text,
            uncertainSpans = spans,
            glossaryApplied = prefs[KEY_DRAFT_GLOSSARY_APPLIED] ?: false,
            personalDictionaryApplied = prefs[KEY_DRAFT_DICTIONARY_APPLIED] ?: false,
        )
    }

    suspend fun readLatestDraft(): DraftSnapshot {
        return draftFlow.first()
    }

    suspend fun saveDraft(
        text: String,
        uncertainSpans: List<UncertainSpan>,
        glossaryApplied: Boolean,
        personalDictionaryApplied: Boolean,
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_HAS_SAVED_DRAFT] = true
            prefs[KEY_DRAFT_TEXT] = text
            prefs[KEY_DRAFT_UNCERTAIN_SPANS_JSON] = serializeUncertainSpans(uncertainSpans)
            prefs[KEY_DRAFT_GLOSSARY_APPLIED] = glossaryApplied
            prefs[KEY_DRAFT_DICTIONARY_APPLIED] = personalDictionaryApplied
        }
    }

    suspend fun setEngine(engine: TranscriptionEngineType) {
        dataStore.edit { prefs ->
            prefs[KEY_ENGINE] = engine.name
        }
    }

    suspend fun setAccentProfile(profile: AccentProfile) {
        dataStore.edit { prefs ->
            prefs[KEY_ACCENT_PROFILE] = profile.name
        }
    }

    suspend fun setAutoCopyEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_AUTO_COPY_ENABLED] = enabled
        }
    }

    suspend fun setBuiltInGlossaryEnabled(entryId: String, enabled: Boolean) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_DISABLED_GLOSSARY_IDS]?.toMutableSet() ?: mutableSetOf()
            if (enabled) {
                current.remove(entryId)
            } else {
                current.add(entryId)
            }
            prefs[KEY_DISABLED_GLOSSARY_IDS] = current
        }
    }

    suspend fun addCustomGlossaryEntry(
        term: String,
        category: GlossaryCategory,
        soundsLike: String?,
    ) {
        val cleanTerm = term.trim()
        if (cleanTerm.isEmpty()) return

        val entry = GlossaryEntry(
            id = "custom_${UUID.randomUUID()}",
            term = cleanTerm,
            category = category,
            variants = emptyList(),
            soundsLike = soundsLike?.trim()?.takeIf { it.isNotEmpty() },
            enabled = true,
            isBuiltIn = false,
        )

        dataStore.edit { prefs ->
            val current = parseCustomGlossary(prefs[KEY_CUSTOM_GLOSSARY_JSON]).toMutableList()
            current.add(0, entry)
            prefs[KEY_CUSTOM_GLOSSARY_JSON] = serializeCustomGlossary(current)
        }
    }

    suspend fun setCustomGlossaryEnabled(entryId: String, enabled: Boolean) {
        dataStore.edit { prefs ->
            val updated = parseCustomGlossary(prefs[KEY_CUSTOM_GLOSSARY_JSON]).map { entry ->
                if (entry.id == entryId) entry.copy(enabled = enabled) else entry
            }
            prefs[KEY_CUSTOM_GLOSSARY_JSON] = serializeCustomGlossary(updated)
        }
    }

    suspend fun deleteCustomGlossaryEntry(entryId: String) {
        dataStore.edit { prefs ->
            val updated = parseCustomGlossary(prefs[KEY_CUSTOM_GLOSSARY_JSON])
                .filterNot { it.id == entryId }
            prefs[KEY_CUSTOM_GLOSSARY_JSON] = serializeCustomGlossary(updated)
        }
    }

    suspend fun upsertPersonalDictionaryEntry(
        id: String?,
        misheard: String,
        replacement: String,
        soundsLike: String?,
        enabled: Boolean = true,
    ): Pair<String, Boolean>? {
        val cleanMisheard = misheard.trim()
        val cleanReplacement = replacement.trim()
        val cleanSoundsLike = soundsLike?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanReplacement.isEmpty() || (cleanMisheard.isEmpty() && cleanSoundsLike == null)) {
            return null
        }

        var savedId = ""
        var createdNew = false

        dataStore.edit { prefs ->
            val current = parsePersonalDictionary(prefs[KEY_PERSONAL_DICTIONARY_JSON]).toMutableList()
            val existingIndex = when {
                id != null -> current.indexOfFirst { it.id == id }
                cleanMisheard.isNotEmpty() -> current.indexOfFirst {
                    it.misheard.equals(cleanMisheard, ignoreCase = true)
                }
                else -> -1
            }

            if (existingIndex >= 0) {
                val existing = current[existingIndex]
                savedId = existing.id
                createdNew = false
                current[existingIndex] = existing.copy(
                    misheard = cleanMisheard,
                    replacement = cleanReplacement,
                    soundsLike = cleanSoundsLike,
                    enabled = enabled,
                )
            } else {
                savedId = "pd_${UUID.randomUUID()}"
                createdNew = true
                current.add(
                    0,
                    PersonalDictionaryEntry(
                        id = savedId,
                        misheard = cleanMisheard,
                        replacement = cleanReplacement,
                        soundsLike = cleanSoundsLike,
                        enabled = enabled,
                    )
                )
            }
            prefs[KEY_PERSONAL_DICTIONARY_JSON] = serializePersonalDictionary(current)
        }

        return savedId to createdNew
    }

    suspend fun setPersonalDictionaryEnabled(entryId: String, enabled: Boolean) {
        dataStore.edit { prefs ->
            val updated = parsePersonalDictionary(prefs[KEY_PERSONAL_DICTIONARY_JSON]).map { entry ->
                if (entry.id == entryId) entry.copy(enabled = enabled) else entry
            }
            prefs[KEY_PERSONAL_DICTIONARY_JSON] = serializePersonalDictionary(updated)
        }
    }

    suspend fun deletePersonalDictionaryEntry(entryId: String) {
        dataStore.edit { prefs ->
            val updated = parsePersonalDictionary(prefs[KEY_PERSONAL_DICTIONARY_JSON])
                .filterNot { it.id == entryId }
            prefs[KEY_PERSONAL_DICTIONARY_JSON] = serializePersonalDictionary(updated)
        }
    }

    private fun parseCustomGlossary(raw: String?): List<GlossaryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val term = obj.optString("term").trim()
                    if (id.isEmpty() || term.isEmpty()) continue
                    val category = runCatching {
                        GlossaryCategory.valueOf(obj.optString("category"))
                    }.getOrElse { GlossaryCategory.MAORI_LOANWORDS }
                    val soundsLike = obj.optString("soundsLike").trim().takeIf { it.isNotEmpty() }
                    val enabled = obj.optBoolean("enabled", true)
                    add(
                        GlossaryEntry(
                            id = id,
                            term = term,
                            category = category,
                            variants = emptyList(),
                            soundsLike = soundsLike,
                            enabled = enabled,
                            isBuiltIn = false,
                        )
                    )
                }
            }
        }.getOrElse { emptyList() }
    }

    private fun serializeCustomGlossary(entries: List<GlossaryEntry>): String {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("term", entry.term)
                    put("category", entry.category.name)
                    put("soundsLike", entry.soundsLike ?: "")
                    put("enabled", entry.enabled)
                }
            )
        }
        return array.toString()
    }

    private fun parsePersonalDictionary(raw: String?): List<PersonalDictionaryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val misheard = obj.optString("misheard").trim()
                    val replacement = obj.optString("replacement").trim()
                    val soundsLike = obj.optString("soundsLike").trim().takeIf { it.isNotEmpty() }
                    if (id.isEmpty() || replacement.isEmpty()) continue
                    add(
                        PersonalDictionaryEntry(
                            id = id,
                            misheard = misheard,
                            replacement = replacement,
                            soundsLike = soundsLike,
                            enabled = obj.optBoolean("enabled", true),
                        )
                    )
                }
            }
        }.getOrElse { emptyList() }
    }

    private fun serializePersonalDictionary(entries: List<PersonalDictionaryEntry>): String {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("misheard", entry.misheard)
                    put("replacement", entry.replacement)
                    put("soundsLike", entry.soundsLike ?: "")
                    put("enabled", entry.enabled)
                }
            )
        }
        return array.toString()
    }

    private fun parseUncertainSpans(raw: String?, maxLength: Int): List<UncertainSpan> {
        if (raw.isNullOrBlank() || maxLength <= 0) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val start = obj.optInt("start", -1).coerceIn(0, maxLength)
                    val end = obj.optInt("endExclusive", -1).coerceIn(start, maxLength)
                    if (start < end) {
                        add(UncertainSpan(start = start, endExclusive = end))
                    }
                }
            }
        }.getOrElse { emptyList() }
    }

    private fun serializeUncertainSpans(spans: List<UncertainSpan>): String {
        val array = JSONArray()
        spans.forEach { span ->
            array.put(
                JSONObject().apply {
                    put("start", span.start)
                    put("endExclusive", span.endExclusive)
                }
            )
        }
        return array.toString()
    }

    private companion object {
        val KEY_ENGINE = stringPreferencesKey("selected_engine")
        val KEY_ACCENT_PROFILE = stringPreferencesKey("accent_profile")
        val KEY_AUTO_COPY_ENABLED = booleanPreferencesKey("auto_copy_enabled")
        val KEY_DISABLED_GLOSSARY_IDS = stringSetPreferencesKey("disabled_glossary_ids")
        val KEY_CUSTOM_GLOSSARY_JSON = stringPreferencesKey("custom_glossary_entries_json")
        val KEY_PERSONAL_DICTIONARY_JSON = stringPreferencesKey("personal_dictionary_entries_json")
        val KEY_HAS_SAVED_DRAFT = booleanPreferencesKey("has_saved_draft")
        val KEY_DRAFT_TEXT = stringPreferencesKey("draft_text")
        val KEY_DRAFT_UNCERTAIN_SPANS_JSON = stringPreferencesKey("draft_uncertain_spans_json")
        val KEY_DRAFT_GLOSSARY_APPLIED = booleanPreferencesKey("draft_glossary_applied")
        val KEY_DRAFT_DICTIONARY_APPLIED = booleanPreferencesKey("draft_dictionary_applied")
    }
}
