package nz.kiwivoicepad.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

class PcmAudioRecorder(
    private val context: Context,
) {
    private val isRecordingFlag = AtomicBoolean(false)
    private val stopMutex = Mutex()
    private var recordingJob: Job? = null
    private var currentRawFile: File? = null
    private var currentBaseName: String? = null
    private var stopReason: RecordingStopReason = RecordingStopReason.USER_STOPPED

    val isRecording: Boolean
        get() = isRecordingFlag.get()

    @SuppressLint("MissingPermission")
    fun startRecording(
        scope: CoroutineScope,
        onLevelUpdate: (Float) -> Unit,
        onElapsedSecondsUpdate: (Int) -> Unit,
        onMaxDurationReached: () -> Unit,
        onStartFailed: () -> Unit,
    ): Boolean {
        if (!isRecordingFlag.compareAndSet(false, true)) {
            return false
        }

        val minBufferBytes = AudioRecord.getMinBufferSize(
            AudioConfig.SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBufferBytes == AudioRecord.ERROR || minBufferBytes == AudioRecord.ERROR_BAD_VALUE || minBufferBytes <= 0) {
            isRecordingFlag.set(false)
            onStartFailed()
            return false
        }

        val bufferSizeBytes = maxOf(minBufferBytes * 2, READ_CHUNK_SHORTS * 2 * 2)
        val audioRecord = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                AudioConfig.SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSizeBytes,
            )
        } catch (_: SecurityException) {
            isRecordingFlag.set(false)
            onStartFailed()
            return false
        } catch (_: IllegalArgumentException) {
            isRecordingFlag.set(false)
            onStartFailed()
            return false
        }

        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            audioRecord.release()
            isRecordingFlag.set(false)
            onStartFailed()
            return false
        }

        val recordingsDir = File(context.filesDir, AudioConfig.RECORDINGS_DIR_NAME).apply { mkdirs() }
        val baseName = generateUniqueBaseName()
        val rawFile = File(recordingsDir, "${baseName}.pcm")

        currentBaseName = baseName
        currentRawFile = rawFile
        stopReason = RecordingStopReason.USER_STOPPED

        recordingJob = scope.launch(Dispatchers.IO) {
            val shortBuffer = ShortArray(READ_CHUNK_SHORTS)
            val byteBuffer = ByteBuffer.allocate(READ_CHUNK_SHORTS * 2).order(ByteOrder.LITTLE_ENDIAN)
            var totalSamplesWritten = 0
            var lastReportedSecond = -1
            val startedAtMs = SystemClock.elapsedRealtime()
            var maxLimitTriggered = false

            try {
                audioRecord.startRecording()
                if (audioRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    stopReason = RecordingStopReason.FAILED
                    isRecordingFlag.set(false)
                    withContext(Dispatchers.Main) { onStartFailed() }
                    return@launch
                }

                BufferedOutputStream(FileOutputStream(rawFile)).use { output ->
                    while (isActive && isRecordingFlag.get()) {
                        val readCount = audioRecord.read(shortBuffer, 0, shortBuffer.size)
                        if (readCount > 0) {
                            val remainingSamples = AudioConfig.MAX_SAMPLES - totalSamplesWritten
                            val samplesToWrite = minOf(readCount, remainingSamples)

                            if (samplesToWrite > 0) {
                                byteBuffer.clear()
                                for (i in 0 until samplesToWrite) {
                                    byteBuffer.putShort(shortBuffer[i])
                                }
                                output.write(byteBuffer.array(), 0, samplesToWrite * 2)
                                totalSamplesWritten += samplesToWrite

                                val level = computeNormalisedRms(shortBuffer, samplesToWrite)
                                withContext(Dispatchers.Main) {
                                    if (isRecordingFlag.get()) {
                                        onLevelUpdate(level)
                                    }
                                }
                            }

                            val elapsedMs = SystemClock.elapsedRealtime() - startedAtMs
                            val elapsedSec = (elapsedMs / 1000L).toInt().coerceIn(0, AudioConfig.MAX_DURATION_SECONDS)
                            if (elapsedSec != lastReportedSecond) {
                                lastReportedSecond = elapsedSec
                                withContext(Dispatchers.Main) {
                                    if (isRecordingFlag.get()) {
                                        onElapsedSecondsUpdate(elapsedSec)
                                    }
                                }
                            }

                            if (totalSamplesWritten >= AudioConfig.MAX_SAMPLES || elapsedMs >= AudioConfig.MAX_DURATION_MS) {
                                stopReason = RecordingStopReason.MAX_DURATION_REACHED
                                isRecordingFlag.set(false)
                                maxLimitTriggered = true
                                break
                            }
                        } else if (readCount < 0) {
                            stopReason = RecordingStopReason.FAILED
                            isRecordingFlag.set(false)
                            break
                        }
                    }
                    output.flush()
                }
            } catch (_: Throwable) {
                stopReason = RecordingStopReason.FAILED
                isRecordingFlag.set(false)
            } finally {
                try {
                    if (audioRecord.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        audioRecord.stop()
                    }
                } catch (_: IllegalStateException) {
                    // Already stopped
                }
                audioRecord.release()
            }

            if (maxLimitTriggered) {
                withContext(Dispatchers.Main) {
                    onMaxDurationReached()
                }
            }
        }

        return true
    }

    suspend fun stopRecording(reason: RecordingStopReason): RecordingStopOutcome? = stopMutex.withLock {
        val job = recordingJob ?: return@withLock null
        if (stopReason == RecordingStopReason.USER_STOPPED) {
            stopReason = reason
        }
        isRecordingFlag.set(false)
        job.join()
        recordingJob = null

        val rawFile = currentRawFile
        val baseName = currentBaseName
        currentRawFile = null
        currentBaseName = null

        if (rawFile == null || baseName == null) {
            return@withLock null
        }

        val wavFile = File(rawFile.parentFile, "${baseName}.wav")
        RecordingStopOutcome(
            rawPcmFile = rawFile,
            targetWavFile = wavFile,
            reason = stopReason,
        )
    }

    fun releaseImmediately() {
        isRecordingFlag.set(false)
        recordingJob?.cancel()
        recordingJob = null
        currentRawFile?.takeIf { it.exists() }?.delete()
        currentRawFile = null
        currentBaseName = null
    }

    private fun computeNormalisedRms(samples: ShortArray, count: Int): Float {
        if (count <= 0) return 0.12f
        var sumSquares = 0.0
        for (i in 0 until count) {
            val s = samples[i].toDouble()
            sumSquares += s * s
        }
        val rms = sqrt(sumSquares / count.toDouble())
        // Map conversational speech RMS (~300..9000) smoothly into 0.14..1.0
        val normalised = (rms / 6500.0).toFloat()
        return normalised.coerceIn(0.14f, 1.0f)
    }

    private fun generateUniqueBaseName(): String {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val shortId = UUID.randomUUID().toString().substring(0, 8)
        return "kiwi_voice_${timestamp}_${shortId}"
    }

    private companion object {
        const val READ_CHUNK_SHORTS = 1024 // ~64ms at 16 kHz
    }
}

data class RecordingStopOutcome(
    val rawPcmFile: File,
    val targetWavFile: File,
    val reason: RecordingStopReason,
)
