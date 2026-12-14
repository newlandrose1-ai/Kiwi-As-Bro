package nz.kiwivoicepad.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

class AudioPreprocessorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val preprocessor = AudioPreprocessor()

    @Test
    fun rejectsEmptyPcmFile() {
        val pcm = tempFolder.newFile("empty.pcm")
        val wav = File(tempFolder.root, "empty.wav")

        val result = preprocessor.processRawPcmToWav(pcm, wav)

        assertEquals(PreprocessingResult.EmptyAudio, result)
    }

    @Test
    fun rejectsVeryShortClipUnderHalfSecond() {
        val sampleCount = (AudioConfig.SAMPLE_RATE_HZ * 0.25f).toInt()
        val samples = ShortArray(sampleCount) { idx ->
            (sin(2.0 * PI * 440.0 * idx / AudioConfig.SAMPLE_RATE_HZ) * 6000.0).roundToInt().toShort()
        }
        val pcm = writePcmFile("short.pcm", samples)
        val wav = File(tempFolder.root, "short.wav")

        val result = preprocessor.processRawPcmToWav(pcm, wav)

        assertEquals(PreprocessingResult.TooShort, result)
    }

    @Test
    fun rejectsPureSilence() {
        val samples = ShortArray(AudioConfig.SAMPLE_RATE_HZ * 2) { 0 }
        val pcm = writePcmFile("silence.pcm", samples)
        val wav = File(tempFolder.root, "silence.wav")

        val result = preprocessor.processRawPcmToWav(pcm, wav)

        assertEquals(PreprocessingResult.SilenceOrNoiseOnly, result)
    }

    @Test
    fun rejectsStationaryLowLevelBackgroundNoise() {
        val random = Random(42)
        val samples = ShortArray(AudioConfig.SAMPLE_RATE_HZ * 2) {
            random.nextInt(-260, 261).toShort()
        }
        val pcm = writePcmFile("noise_only.pcm", samples)
        val wav = File(tempFolder.root, "noise_only.wav")

        val result = preprocessor.processRawPcmToWav(pcm, wav)

        assertEquals(PreprocessingResult.SilenceOrNoiseOnly, result)
    }

    @Test
    fun trimsLeadingAndTrailingSilenceAndNormalisesSpeechOverNoise() {
        val random = Random(7)
        val totalSamples = AudioConfig.SAMPLE_RATE_HZ * 3 // 3.0s
        val speechStart = AudioConfig.SAMPLE_RATE_HZ // 1.0s
        val speechEnd = (AudioConfig.SAMPLE_RATE_HZ * 2.2).toInt() // 2.2s (1.2s speech)

        val samples = ShortArray(totalSamples) { idx ->
            val noise = random.nextInt(-180, 181)
            val speech = if (idx in speechStart until speechEnd) {
                (sin(2.0 * PI * 320.0 * idx / AudioConfig.SAMPLE_RATE_HZ) * 4000.0).roundToInt()
            } else {
                0
            }
            (noise + speech).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        val pcm = writePcmFile("speech.pcm", samples)
        val wav = File(tempFolder.root, "speech.wav")

        val result = preprocessor.processRawPcmToWav(pcm, wav)

        assertTrue(result is PreprocessingResult.Success)
        val success = result as PreprocessingResult.Success
        assertTrue(success.clip.file.exists())
        assertTrue(success.clip.durationSeconds in 1.1f..1.6f)
        assertTrue(success.clip.sizeBytes > 44L)
    }

    private fun writePcmFile(name: String, samples: ShortArray): File {
        val file = tempFolder.newFile(name)
        val buffer = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        buffer.asShortBuffer().put(samples)
        file.writeBytes(buffer.array())
        return file
    }
}
