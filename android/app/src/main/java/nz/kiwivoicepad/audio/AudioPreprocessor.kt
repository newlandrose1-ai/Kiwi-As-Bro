package nz.kiwivoicepad.audio

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

class AudioPreprocessor {

    fun processRawPcmToWav(
        rawPcmFile: File,
        outputWavFile: File,
    ): PreprocessingResult {
        return try {
            if (!rawPcmFile.exists() || rawPcmFile.length() < 2L) {
                return PreprocessingResult.EmptyAudio
            }

            val rawBytes = rawPcmFile.readBytes()
            val totalSamples = rawBytes.size / 2
            if (totalSamples == 0) {
                return PreprocessingResult.EmptyAudio
            }
            if (totalSamples < AudioConfig.MIN_SAMPLES) {
                return PreprocessingResult.TooShort
            }

            val rawSamples = ShortArray(totalSamples)
            ByteBuffer.wrap(rawBytes, 0, totalSamples * 2)
                .order(ByteOrder.LITTLE_ENDIAN)
                .asShortBuffer()
                .get(rawSamples)

            // High-pass filter (~80 Hz) removes DC offset, wind thumps, and low-frequency rumble
            val filteredSamples = applyHighPassFilter(rawSamples)

            val analysis = analyzeSpeechFrames(filteredSamples)
                ?: return PreprocessingResult.SilenceOrNoiseOnly

            if (analysis.isSilenceOrFlatNoise) {
                return PreprocessingResult.SilenceOrNoiseOnly
            }

            val trimmedLength = analysis.trimmedRange.last - analysis.trimmedRange.first + 1
            if (trimmedLength < AudioConfig.MIN_SAMPLES) {
                return PreprocessingResult.TooShort
            }

            val normalised = ShortArray(trimmedLength)
            var maxAbs = 0
            for (i in 0 until trimmedLength) {
                val sample = filteredSamples[analysis.trimmedRange.first + i]
                val magnitude = abs(sample.toInt())
                if (magnitude > maxAbs) {
                    maxAbs = magnitude
                }
                normalised[i] = sample
            }

            if (maxAbs == 0) {
                return PreprocessingResult.SilenceOrNoiseOnly
            }

            val gain = (TARGET_PEAK / maxAbs.toFloat()).coerceIn(MIN_GAIN, MAX_GAIN)
            for (i in normalised.indices) {
                val scaled = (normalised[i].toFloat() * gain).roundToInt()
                normalised[i] = scaled
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }

            outputWavFile.parentFile?.mkdirs()
            writeWavFile(outputWavFile, normalised)

            val durationSeconds = trimmedLength.toFloat() / AudioConfig.SAMPLE_RATE_HZ.toFloat()
            PreprocessingResult.Success(
                RecordedAudioClip(
                    file = outputWavFile,
                    fileName = outputWavFile.name,
                    durationSeconds = durationSeconds,
                    sizeBytes = outputWavFile.length(),
                )
            )
        } catch (t: Throwable) {
            if (outputWavFile.exists()) {
                outputWavFile.delete()
            }
            PreprocessingResult.Failed(t)
        } finally {
            if (rawPcmFile.exists()) {
                rawPcmFile.delete()
            }
        }
    }

    private fun applyHighPassFilter(samples: ShortArray): ShortArray {
        if (samples.isEmpty()) return samples
        val output = ShortArray(samples.size)
        var prevInput = samples[0].toDouble()
        var prevOutput = 0.0
        output[0] = 0

        for (i in 1 until samples.size) {
            val currentInput = samples[i].toDouble()
            val y = HIGH_PASS_ALPHA * (prevOutput + currentInput - prevInput)
            prevInput = currentInput
            prevOutput = y
            output[i] = y.roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return output
    }

    private data class SpeechFrameAnalysis(
        val trimmedRange: IntRange,
        val isSilenceOrFlatNoise: Boolean,
    )

    private fun analyzeSpeechFrames(samples: ShortArray): SpeechFrameAnalysis? {
        val frameSize = FRAME_SAMPLES
        val frameCount = samples.size / frameSize
        if (frameCount == 0) return null

        val frameRms = DoubleArray(frameCount)
        val framePeaks = IntArray(frameCount)
        var maxPeak = 0
        var maxRms = 0.0

        for (frame in 0 until frameCount) {
            val start = frame * frameSize
            val end = (start + frameSize).coerceAtMost(samples.size)
            var peak = 0
            var sumSquares = 0.0

            for (i in start until end) {
                val value = samples[i].toInt()
                val absValue = abs(value)
                if (absValue > peak) {
                    peak = absValue
                }
                sumSquares += value.toDouble() * value.toDouble()
            }

            val rms = sqrt(sumSquares / (end - start).coerceAtLeast(1))
            frameRms[frame] = rms
            framePeaks[frame] = peak
            if (peak > maxPeak) maxPeak = peak
            if (rms > maxRms) maxRms = rms
        }

        if (maxRms < BASE_SILENCE_RMS && maxPeak < BASE_SILENCE_PEAK) {
            return null
        }

        val sortedRms = frameRms.sortedArray()
        val p10Index = ((frameCount - 1) * 0.10).roundToInt().coerceIn(0, frameCount - 1)
        val p90Index = ((frameCount - 1) * 0.90).roundToInt().coerceIn(0, frameCount - 1)
        val p10Rms = sortedRms[p10Index]
        val p90Rms = sortedRms[p90Index]

        // Reject stationary low-level background noise (e.g. steady fan/traffic hum without speech)
        val dynamicRatio = p90Rms / maxOf(p10Rms, 1.0)
        if (p90Rms < STEADY_NOISE_MAX_RMS && dynamicRatio < MIN_SPEECH_DYNAMIC_RATIO) {
            return SpeechFrameAnalysis(
                trimmedRange = 0 until samples.size,
                isSilenceOrFlatNoise = true,
            )
        }

        val quietNoiseFloor = if (p10Rms < STEADY_NOISE_MAX_RMS) p10Rms else BASE_SILENCE_RMS
        val adaptiveRmsThreshold = maxOf(BASE_SILENCE_RMS, quietNoiseFloor * NOISE_FLOOR_RMS_MULTIPLIER)
        val adaptivePeakThreshold = maxOf(
            BASE_SILENCE_PEAK,
            (quietNoiseFloor * NOISE_FLOOR_PEAK_MULTIPLIER).roundToInt(),
        )

        var firstActiveFrame = -1
        var lastActiveFrame = -1
        var activeFrameCount = 0

        for (frame in 0 until frameCount) {
            val isActive = framePeaks[frame] >= adaptivePeakThreshold ||
                frameRms[frame] >= adaptiveRmsThreshold
            if (isActive) {
                activeFrameCount++
                if (firstActiveFrame == -1) {
                    firstActiveFrame = frame
                }
                lastActiveFrame = frame
            }
        }

        if (firstActiveFrame == -1 || lastActiveFrame == -1 || activeFrameCount < MIN_SPEECH_FRAMES) {
            return null
        }

        val paddedStartFrame = (firstActiveFrame - PADDING_FRAMES).coerceAtLeast(0)
        val paddedEndFrame = (lastActiveFrame + PADDING_FRAMES).coerceAtMost(frameCount - 1)

        val startSample = paddedStartFrame * frameSize
        val endSample = ((paddedEndFrame + 1) * frameSize - 1).coerceAtMost(samples.size - 1)
        if (startSample > endSample) return null

        return SpeechFrameAnalysis(
            trimmedRange = startSample..endSample,
            isSilenceOrFlatNoise = false,
        )
    }

    private fun writeWavFile(outputFile: File, samples: ShortArray) {
        val pcmByteSize = samples.size * 2
        val byteRate = AudioConfig.SAMPLE_RATE_HZ * AudioConfig.CHANNEL_COUNT * (AudioConfig.BITS_PER_SAMPLE / 8)
        val blockAlign = AudioConfig.CHANNEL_COUNT * (AudioConfig.BITS_PER_SAMPLE / 8)

        val header = ByteBuffer.allocate(WAV_HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + pcmByteSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM subchunk size
            putShort(1) // AudioFormat = 1 (PCM)
            putShort(AudioConfig.CHANNEL_COUNT.toShort())
            putInt(AudioConfig.SAMPLE_RATE_HZ)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(AudioConfig.BITS_PER_SAMPLE.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmByteSize)
        }.array()

        val payload = ByteBuffer.allocate(pcmByteSize).order(ByteOrder.LITTLE_ENDIAN)
        payload.asShortBuffer().put(samples)

        BufferedOutputStream(FileOutputStream(outputFile)).use { out ->
            out.write(header)
            out.write(payload.array())
            out.flush()
        }
    }

    private companion object {
        const val FRAME_SAMPLES = 320 // 20ms at 16 kHz
        const val PADDING_FRAMES = 5 // 100ms padding to avoid clipping consonants
        const val MIN_SPEECH_FRAMES = 5 // >= 100ms of actual speech energy
        const val HIGH_PASS_ALPHA = 0.968 // ~80 Hz rumble/DC filter at 16 kHz
        const val BASE_SILENCE_PEAK = 350
        const val BASE_SILENCE_RMS = 160.0
        const val STEADY_NOISE_MAX_RMS = 650.0
        const val MIN_SPEECH_DYNAMIC_RATIO = 1.45
        const val NOISE_FLOOR_RMS_MULTIPLIER = 2.0
        const val NOISE_FLOOR_PEAK_MULTIPLIER = 3.2
        const val TARGET_PEAK = 29_162f // ~ -1 dBFS
        const val MIN_GAIN = 0.5f
        const val MAX_GAIN = 10.0f
        const val WAV_HEADER_SIZE = 44
    }
}
