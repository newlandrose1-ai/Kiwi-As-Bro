package nz.kiwivoicepad.evaluation

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import nz.kiwivoicepad.domain.model.AccentProfile
import nz.kiwivoicepad.domain.model.UncertainSpan
import nz.kiwivoicepad.transcription.TranscriptionEngineType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AccuracyLabStore(
    private val context: Context,
) {
    private val fileMutex = Mutex()

    private val storageFile: File
        get() {
            val dir = File(context.filesDir, STORAGE_DIR).apply { mkdirs() }
            return File(dir, SAMPLES_FILE_NAME)
        }

    suspend fun loadSamples(): List<AccuracyLabSample> = withContext(Dispatchers.IO) {
        fileMutex.withLock {
            val file = storageFile
            if (!file.exists()) return@withLock emptyList()
            val rawJson = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
                ?: return@withLock emptyList()
            parseSamples(rawJson)
        }
    }

    suspend fun saveSamples(samples: List<AccuracyLabSample>) = withContext(Dispatchers.IO) {
        fileMutex.withLock {
            val file = storageFile
            val tempFile = File(file.parentFile, "${SAMPLES_FILE_NAME}.tmp")
            tempFile.writeText(serializeSamples(samples), Charsets.UTF_8)
            if (file.exists()) {
                file.delete()
            }
            tempFile.renameTo(file)
        }
    }

    suspend fun writeCsvExport(csvContent: String): File = withContext(Dispatchers.IO) {
        val exportDir = File(context.cacheDir, EXPORT_DIR).apply { mkdirs() }
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val exportFile = File(exportDir, "kiwi_accuracy_lab_${timestamp}.csv")
        exportFile.writeText(csvContent, Charsets.UTF_8)
        exportFile
    }

    private fun parseSamples(rawJson: String): List<AccuracyLabSample> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(rawJson)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    if (id.isEmpty()) continue
                    val subgroup = runCatching {
                        AccuracySubgroup.valueOf(obj.optString("subgroup"))
                    }.getOrElse { AccuracySubgroup.GENERAL_NZ }
                    val rawTranscript = obj.optString("rawTranscript")
                    val correctedTranscript = obj.optString("correctedTranscript")
                    add(
                        AccuracyLabSample(
                            id = id,
                            createdAtEpochMs = obj.optLong("createdAtEpochMs", 0L),
                            subgroup = subgroup,
                            referenceText = obj.optString("referenceText"),
                            rawTranscript = rawTranscript,
                            correctedTranscript = correctedTranscript,
                            rawUncertainSpans = parseSpans(obj.optJSONArray("rawUncertainSpans"), rawTranscript.length),
                            correctedUncertainSpans = parseSpans(
                                obj.optJSONArray("correctedUncertainSpans"),
                                correctedTranscript.length,
                            ),
                            durationSeconds = obj.optDouble("durationSeconds", 0.0).toFloat(),
                            engineName = obj.optString("engineName", TranscriptionEngineType.GEMINI.name),
                            accentProfileName = obj.optString("accentProfileName", AccentProfile.GENERAL_NZ.name),
                        )
                    )
                }
            }
        }.getOrElse { emptyList() }
    }

    private fun serializeSamples(samples: List<AccuracyLabSample>): String {
        val array = JSONArray()
        samples.forEach { sample ->
            array.put(
                JSONObject().apply {
                    put("id", sample.id)
                    put("createdAtEpochMs", sample.createdAtEpochMs)
                    put("subgroup", sample.subgroup.name)
                    put("referenceText", sample.referenceText)
                    put("rawTranscript", sample.rawTranscript)
                    put("correctedTranscript", sample.correctedTranscript)
                    put("rawUncertainSpans", serializeSpans(sample.rawUncertainSpans))
                    put("correctedUncertainSpans", serializeSpans(sample.correctedUncertainSpans))
                    put("durationSeconds", sample.durationSeconds.toDouble())
                    put("engineName", sample.engineName)
                    put("accentProfileName", sample.accentProfileName)
                }
            )
        }
        return array.toString()
    }

    private fun parseSpans(array: JSONArray?, maxLength: Int): List<UncertainSpan> {
        if (array == null || maxLength <= 0) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val start = obj.optInt("start", -1).coerceIn(0, maxLength)
                val end = obj.optInt("endExclusive", -1).coerceIn(start, maxLength)
                if (start < end) {
                    add(UncertainSpan(start = start, endExclusive = end))
                }
            }
        }
    }

    private fun serializeSpans(spans: List<UncertainSpan>): JSONArray {
        return JSONArray().apply {
            spans.forEach { span ->
                put(
                    JSONObject().apply {
                        put("start", span.start)
                        put("endExclusive", span.endExclusive)
                    }
                )
            }
        }
    }

    companion object {
        private const val STORAGE_DIR = "accuracy_lab"
        private const val SAMPLES_FILE_NAME = "samples.json"
        private const val EXPORT_DIR = "accuracy_exports"

        val STARTER_PROMPTS: List<AccuracyTestPrompt> = listOf(
            AccuracyTestPrompt(
                id = "prompt_general_nz",
                subgroup = AccuracySubgroup.GENERAL_NZ,
                sentence = "I bet six bucks that the bat bit the net near PAK'nSAVE in Te Whanganui-a-Tara.",
            ),
            AccuracyTestPrompt(
                id = "prompt_southland_otago",
                subgroup = AccuracySubgroup.SOUTHLAND_OTAGO,
                sentence = "The nurse works on the third floor near Invercargill and Gore before heading to Bluff.",
            ),
            AccuracyTestPrompt(
                id = "prompt_maori_content",
                subgroup = AccuracySubgroup.MAORI_CONTENT,
                sentence = "Kia ora, Ngāi Tahu whānau are meeting in Ōtautahi and Ōtepoti this Thursday.",
            ),
            AccuracyTestPrompt(
                id = "prompt_noisy_audio",
                subgroup = AccuracySubgroup.NOISY_AUDIO,
                sentence = "Grab some kai from Countdown in Waitematā before the southerly hits Petone.",
            ),
            AccuracyTestPrompt(
                id = "prompt_older_speakers",
                subgroup = AccuracySubgroup.OLDER_SPEAKERS,
                sentence = "Please send the KiwiSaver form from Whangārei to Wānaka via NZ Post.",
            ),
        )
    }
}
