package nz.kiwivoicepad.data

import nz.kiwivoicepad.domain.model.AccentProfile
import nz.kiwivoicepad.evaluation.AccuracySubgroup
import nz.kiwivoicepad.evaluation.SubgroupEvaluationSummary
import nz.kiwivoicepad.transcription.TranscriptionEngineType

data class FoundationSettingsState(
    val selectedEngine: TranscriptionEngineType = TranscriptionEngineType.GEMINI,
    val selectedAccentProfile: AccentProfile = AccentProfile.GENERAL_NZ,
    val personalDictionaryCount: Int = 0,
)

object StaticFoundationFixtures {
    val defaultSubgroupSummaries: List<SubgroupEvaluationSummary> = AccuracySubgroup.entries.map { subgroup ->
        SubgroupEvaluationSummary(subgroup = subgroup)
    }
}
