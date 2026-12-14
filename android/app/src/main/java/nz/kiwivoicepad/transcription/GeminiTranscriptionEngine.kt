package nz.kiwivoicepad.transcription

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nz.kiwivoicepad.BuildConfig
import nz.kiwivoicepad.R
import nz.kiwivoicepad.domain.model.AccentProfile
import nz.kiwivoicepad.domain.model.UncertainSpan
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.UUID

class GeminiTranscriptionEngine(
    private val context: Context,
    private val baseUrl: String = BuildConfig.TRANSCRIPTION_BASE_URL,
) : TranscriptionEngine {

    override suspend fun transcribe(
        audioFile: File,
        accentProfile: AccentProfile,
        durationSeconds: Float?,
    ): TranscriptionOutcome = withContext(Dispatchers.IO) {
        if (!audioFile.exists() || audioFile.length() == 0L) {
            return@withContext TranscriptionOutcome.Error(
                message = context.getString(R.string.transcription_missing_local_file),
                isRetryable = false,
            )
        }

        if (!isNetworkAvailable()) {
            return@withContext TranscriptionOutcome.Error(
                message = context.getString(R.string.transcription_network_offline),
                isRetryable = true,
            )
        }

        val endpointUrl = "${baseUrl.trimEnd('/')}/api/transcribe"
        val boundary = "----KiwiVoicePadBoundary${UUID.randomUUID()}"
        var connection: HttpURLConnection? = null

        try {
            connection = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doInput = true
                doOutput = true
                useCaches = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setChunkedStreamingMode(0)
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }

            DataOutputStream(connection.outputStream).use { out ->
                writeFormField(out, boundary, "accentProfile", accentProfile.name)
                if (durationSeconds != null && durationSeconds > 0f) {
                    writeFormField(out, boundary, "durationSeconds", "%.2f".format(durationSeconds))
                }
                writeFileField(out, boundary, "audio", audioFile)
                out.writeBytes("--$boundary--\r\n")
                out.flush()
            }

            val statusCode = connection.responseCode
            val responseStream = if (statusCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream ?: connection.inputStream
            }
            val bodyText = responseStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (statusCode in 200..299) {
                parseSuccessResponse(bodyText)
            } else {
                val serverError = runCatching {
                    JSONObject(bodyText).optString("error").takeIf { it.isNotBlank() }
                }.getOrNull()
                TranscriptionOutcome.Error(
                    message = serverError ?: context.getString(R.string.transcription_server_error, statusCode),
                    isRetryable = statusCode >= 500 || statusCode == 429 || statusCode == 408,
                )
            }
        } catch (_: SocketTimeoutException) {
            TranscriptionOutcome.Error(
                message = context.getString(R.string.transcription_timeout_error),
                isRetryable = true,
            )
        } catch (_: IOException) {
            TranscriptionOutcome.Error(
                message = context.getString(R.string.transcription_network_error),
                isRetryable = true,
            )
        } catch (_: Throwable) {
            TranscriptionOutcome.Error(
                message = context.getString(R.string.transcription_generic_error),
                isRetryable = true,
            )
        } finally {
            connection?.disconnect()
        }
    }

    private fun parseSuccessResponse(bodyText: String): TranscriptionOutcome {
        return try {
            val json = JSONObject(bodyText)
            val transcript = json.optString("transcript", "").trim()
            val duration = if (json.isNull("duration")) null else json.optDouble("duration").toFloat()
            val confidence = if (json.isNull("confidence")) null else json.optDouble("confidence").toFloat()

            val spans = mutableListOf<UncertainSpan>()
            val spansArray = json.optJSONArray("lowConfidenceSpans")
            if (spansArray != null) {
                for (i in 0 until spansArray.length()) {
                    val item = spansArray.optJSONObject(i) ?: continue
                    val start = item.optInt("start", -1)
                    val endExclusive = item.optInt("endExclusive", -1)
                    if (start in 0 until endExclusive && endExclusive <= transcript.length) {
                        spans.add(UncertainSpan(start = start, endExclusive = endExclusive))
                    }
                }
            }

            TranscriptionOutcome.Success(
                TranscriptionResult(
                    transcript = transcript,
                    durationSeconds = duration,
                    confidence = confidence,
                    lowConfidenceSpans = spans,
                )
            )
        } catch (_: Throwable) {
            TranscriptionOutcome.Error(
                message = context.getString(R.string.transcription_invalid_response),
                isRetryable = true,
            )
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val activeNetwork = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun writeFormField(
        out: DataOutputStream,
        boundary: String,
        name: String,
        value: String,
    ) {
        out.writeBytes("--$boundary\r\n")
        out.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n")
        out.writeBytes("Content-Type: text/plain; charset=UTF-8\r\n\r\n")
        out.write(value.toByteArray(Charsets.UTF_8))
        out.writeBytes("\r\n")
    }

    private fun writeFileField(
        out: DataOutputStream,
        boundary: String,
        fieldName: String,
        file: File,
    ) {
        out.writeBytes("--$boundary\r\n")
        out.writeBytes(
            "Content-Disposition: form-data; name=\"$fieldName\"; filename=\"${file.name}\"\r\n"
        )
        out.writeBytes("Content-Type: audio/wav\r\n\r\n")

        val buffer = ByteArray(UPLOAD_BUFFER_SIZE)
        BufferedInputStream(FileInputStream(file)).use { input ->
            while (true) {
                val bytesRead = input.read(buffer)
                if (bytesRead == -1) break
                out.write(buffer, 0, bytesRead)
            }
        }
        out.writeBytes("\r\n")
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 50_000
        const val UPLOAD_BUFFER_SIZE = 8192
    }
}
