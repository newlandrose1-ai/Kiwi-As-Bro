package nz.kiwivoicepad.transcription

import nz.kiwivoicepad.domain.model.AccentProfile
import nz.kiwivoicepad.domain.model.UncertainSpan
import java.io.File

data class TranscriptionResult(
    val transcript: String,
    val durationSeconds: Float?,
    val confidence: Float?,
    val lowConfidenceSpans: List<UncertainSpan> = emptyList(),
)

sealed interface TranscriptionOutcome {
    data class Success(val result: TranscriptionResult) : TranscriptionOutcome
    data class Error(
        val message: String,
        val isRetryable: Boolean = true,
    ) : TranscriptionOutcome
}

interface TranscriptionEngine {
    suspend fun transcribe(
        audioFile: File,
        accentProfile: AccentProfile,
        durationSeconds: Float? = null,
    ): TranscriptionOutcome
}
