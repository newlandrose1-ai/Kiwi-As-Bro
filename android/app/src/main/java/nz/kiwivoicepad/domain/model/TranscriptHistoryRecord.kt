package nz.kiwivoicepad.domain.model

import nz.kiwivoicepad.transcription.TranscriptionEngineType

data class TranscriptHistoryRecord(
    val id: Long,
    val createdAtEpochMs: Long,
    val text: String,
    val durationSeconds: Float,
    val engine: TranscriptionEngineType,
    val accentProfile: AccentProfile,
    val glossaryApplied: Boolean,
    val personalDictionaryApplied: Boolean,
)
