package nz.kiwivoicepad.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import nz.kiwivoicepad.domain.model.AccentProfile
import nz.kiwivoicepad.domain.model.TranscriptHistoryRecord
import nz.kiwivoicepad.transcription.TranscriptionEngineType

@Entity(tableName = "transcript_history")
data class TranscriptHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val createdAtEpochMs: Long,
    val text: String,
    val durationSeconds: Float,
    val engine: String,
    val accentProfile: String,
    val glossaryApplied: Boolean,
    val personalDictionaryApplied: Boolean,
) {
    fun toDomain(): TranscriptHistoryRecord {
        val parsedEngine = runCatching { TranscriptionEngineType.valueOf(engine) }
            .getOrElse { TranscriptionEngineType.GEMINI }
        val parsedAccent = runCatching { AccentProfile.valueOf(accentProfile) }
            .getOrElse { AccentProfile.GENERAL_NZ }

        return TranscriptHistoryRecord(
            id = id,
            createdAtEpochMs = createdAtEpochMs,
            text = text,
            durationSeconds = durationSeconds,
            engine = parsedEngine,
            accentProfile = parsedAccent,
            glossaryApplied = glossaryApplied,
            personalDictionaryApplied = personalDictionaryApplied,
        )
    }
}
