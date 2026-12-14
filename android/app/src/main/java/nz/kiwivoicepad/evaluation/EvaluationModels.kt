package nz.kiwivoicepad.evaluation

import nz.kiwivoicepad.domain.model.AccentProfile
import nz.kiwivoicepad.domain.model.UncertainSpan
import nz.kiwivoicepad.transcription.TranscriptionEngineType

enum class AccuracySubgroup {
    GENERAL_NZ,
    SOUTHLAND_OTAGO,
    MAORI_CONTENT,
    NOISY_AUDIO,
    OLDER_SPEAKERS,
}

data class AccuracyLabSample(
    val id: String,
    val createdAtEpochMs: Long,
    val subgroup: AccuracySubgroup,
    val referenceText: String,
    val rawTranscript: String,
    val correctedTranscript: String,
    val rawUncertainSpans: List<UncertainSpan> = emptyList(),
    val correctedUncertainSpans: List<UncertainSpan> = emptyList(),
    val durationSeconds: Float = 0f,
    val engineName: String = TranscriptionEngineType.GEMINI.name,
    val accentProfileName: String = AccentProfile.GENERAL_NZ.name,
)

data class SampleWerMetrics(
    val rawWerPercent: Float? = null,
    val correctedWerPercent: Float? = null,
    val rawSubstitutions: Int = 0,
    val rawDeletions: Int = 0,
    val rawInsertions: Int = 0,
    val substitutions: Int = 0,
    val deletions: Int = 0,
    val insertions: Int = 0,
    val referenceWordCount: Int = 0,
) {
    val isEvaluated: Boolean
        get() = referenceWordCount > 0 && correctedWerPercent != null
}

data class SubgroupEvaluationSummary(
    val subgroup: AccuracySubgroup,
    val sampleCount: Int = 0,
    val wordErrorRatePercent: Float? = null,
    val rawWerPercent: Float? = null,
    val evaluatedSampleCount: Int = 0,
    val totalReferenceWords: Int = 0,
    val rawErrors: Int = 0,
    val correctedErrors: Int = 0,
)

data class WordErrorStat(
    val referenceWord: String,
    val errorCount: Int,
    val totalCount: Int,
    val errorRatePercent: Float,
)

data class SubstitutionPattern(
    val expectedWord: String,
    val actualWord: String,
    val count: Int,
)

data class AccuracyLabAnalytics(
    val subgroupSummaries: List<SubgroupEvaluationSummary> = AccuracySubgroup.entries.map {
        SubgroupEvaluationSummary(subgroup = it)
    },
    val worstWords: List<WordErrorStat> = emptyList(),
    val frequentSubstitutions: List<SubstitutionPattern> = emptyList(),
    val sampleMetricsById: Map<String, SampleWerMetrics> = emptyMap(),
)

data class AccuracyTestPrompt(
    val id: String,
    val subgroup: AccuracySubgroup,
    val sentence: String,
)
