package nz.kiwivoicepad.settings

import nz.kiwivoicepad.domain.model.AccentProfile
import nz.kiwivoicepad.transcription.TranscriptionEngineType

data class SettingsUiState(
    val selectedEngine: TranscriptionEngineType = TranscriptionEngineType.GEMINI,
    val accentProfile: AccentProfile = AccentProfile.GENERAL_NZ,
    val autoCopyEnabled: Boolean = true,
    val historyCount: Int = 0,
    val enabledGlossaryCount: Int = 0,
    val totalGlossaryCount: Int = 0,
    val personalDictionaryCount: Int = 0,
)
