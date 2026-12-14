package nz.kiwivoicepad.transcription

enum class TranscriptionEngineType {
    GEMINI,
    NZ_WHISPER,
}

data class TranscriptionEngineDescriptor(
    val type: TranscriptionEngineType,
    val isDefault: Boolean,
)
