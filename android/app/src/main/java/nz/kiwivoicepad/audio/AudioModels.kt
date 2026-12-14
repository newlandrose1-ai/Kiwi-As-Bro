package nz.kiwivoicepad.audio

import java.io.File

enum class RecordingStopReason {
    USER_STOPPED,
    MAX_DURATION_REACHED,
    BACKGROUNDED,
    FAILED,
}

data class RecordedAudioClip(
    val file: File,
    val fileName: String,
    val durationSeconds: Float,
    val sizeBytes: Long,
    val sampleRateHz: Int = AudioConfig.SAMPLE_RATE_HZ,
    val channelCount: Int = AudioConfig.CHANNEL_COUNT,
)

sealed interface PreprocessingResult {
    data class Success(val clip: RecordedAudioClip) : PreprocessingResult
    data object EmptyAudio : PreprocessingResult
    data object TooShort : PreprocessingResult
    data object SilenceOrNoiseOnly : PreprocessingResult
    data class Failed(val cause: Throwable? = null) : PreprocessingResult
}

object AudioConfig {
    const val SAMPLE_RATE_HZ = 16_000
    const val CHANNEL_COUNT = 1
    const val BITS_PER_SAMPLE = 16
    const val MAX_DURATION_SECONDS = 300
    const val MAX_DURATION_MS = MAX_DURATION_SECONDS * 1000L
    const val MIN_DURATION_SECONDS = 0.5f
    const val MIN_SAMPLES = (SAMPLE_RATE_HZ * MIN_DURATION_SECONDS).toInt()
    const val MAX_SAMPLES = SAMPLE_RATE_HZ * MAX_DURATION_SECONDS
    const val RECORDINGS_DIR_NAME = "recordings"
}
