package nz.kiwivoicepad.ui.dictation

import nz.kiwivoicepad.audio.RecordedAudioClip
import nz.kiwivoicepad.domain.model.AccentProfile
import nz.kiwivoicepad.domain.model.DictationMicState
import nz.kiwivoicepad.domain.model.UncertainSpan
import nz.kiwivoicepad.glossary.AppliedCorrection
import nz.kiwivoicepad.ui.components.WordTarget

enum class MicPermissionDialogState {
    NONE,
    FIRST_RUN_EXPLANATION,
    RATIONALE,
    PERMANENTLY_DENIED,
}

data class RecentCorrectionHistoryItem(
    val id: String,
    val originalWord: String,
    val replacementWord: String,
    val replacedStart: Int,
    val replacedEndExclusive: Int,
    val isPermanent: Boolean,
    val savedDictionaryEntryId: String? = null,
    val createdNewEntry: Boolean = false,
    val previousTranscript: String,
    val previousUncertainSpans: List<UncertainSpan>,
)

data class ClearedTranscriptSnapshot(
    val previousTranscript: String,
    val previousIsPlaceholderSample: Boolean,
    val previousUncertainSpans: List<UncertainSpan>,
    val previousLastConfidence: Float?,
    val previousGlossaryApplied: Boolean,
    val previousPersonalDictionaryApplied: Boolean,
    val previousAppliedCorrections: List<AppliedCorrection>,
    val previousRecentCorrections: List<RecentCorrectionHistoryItem>,
)

data class DictationUiState(
    val transcript: String = "",
    val isPlaceholderSample: Boolean = false,
    val uncertainSpans: List<UncertainSpan> = emptyList(),
    val lastConfidence: Float? = null,
    val glossaryApplied: Boolean = false,
    val personalDictionaryApplied: Boolean = false,
    val appliedCorrections: List<AppliedCorrection> = emptyList(),
    val activeWordTarget: WordTarget? = null,
    val recentCorrections: List<RecentCorrectionHistoryItem> = emptyList(),
    val pendingClearUndo: ClearedTranscriptSnapshot? = null,
    val accentProfile: AccentProfile = AccentProfile.GENERAL_NZ,
    val micState: DictationMicState = DictationMicState.IDLE,
    val elapsedSeconds: Int = 0,
    val audioLevels: List<Float> = DEFAULT_IDLE_WAVEFORM,
    val isCardVisible: Boolean = true,
    val isInitialLoading: Boolean = true,
    val processingMessage: String? = null,
    val queuedRetryCount: Int = 0,
    val isOnline: Boolean = true,
    val permissionDialog: MicPermissionDialogState = MicPermissionDialogState.NONE,
    val statusNotice: String? = null,
    val isStatusError: Boolean = false,
    val pendingRetryClip: RecordedAudioClip? = null,
    val lastSavedClip: RecordedAudioClip? = null,
    val isDebugAudioPlaying: Boolean = false,
) {
    val canRetryTranscription: Boolean
        get() = (pendingRetryClip != null || queuedRetryCount > 0) && micState == DictationMicState.IDLE

    val wordCount: Int
        get() = transcript
            .trim()
            .takeIf { it.isNotEmpty() }
            ?.split(WHITESPACE_REGEX)
            ?.count { token -> token.any { ch -> ch.isLetterOrDigit() } }
            ?: 0

    val formattedTimer: String
        get() {
            val minutes = elapsedSeconds / 60
            val seconds = elapsedSeconds % 60
            return "%02d:%02d".format(minutes, seconds)
        }

    companion object {
        private val WHITESPACE_REGEX = Regex("\\s+")

        val DEFAULT_IDLE_WAVEFORM = listOf(
            0.14f, 0.18f, 0.24f, 0.16f, 0.28f,
            0.22f, 0.34f, 0.26f, 0.40f, 0.46f,
            0.40f, 0.26f, 0.34f, 0.22f, 0.28f,
            0.16f, 0.24f, 0.18f, 0.14f,
        )

        fun staticPlaceholder(
            sampleTranscript: String,
            uncertainWord: String,
        ): DictationUiState {
            val index = sampleTranscript.indexOf(uncertainWord)
            val spans = if (index >= 0) {
                listOf(UncertainSpan(index, index + uncertainWord.length))
            } else {
                emptyList()
            }
            return DictationUiState(
                transcript = sampleTranscript,
                isPlaceholderSample = true,
                uncertainSpans = spans,
                accentProfile = AccentProfile.GENERAL_NZ,
                micState = DictationMicState.IDLE,
                elapsedSeconds = 0,
                audioLevels = DEFAULT_IDLE_WAVEFORM,
                isCardVisible = true,
            )
        }
    }
}
