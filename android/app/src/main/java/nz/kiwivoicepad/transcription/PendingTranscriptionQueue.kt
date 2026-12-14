package nz.kiwivoicepad.transcription

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import nz.kiwivoicepad.audio.RecordedAudioClip
import nz.kiwivoicepad.domain.model.AccentProfile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class PendingTranscriptionJob(
    val id: String,
    val audioFilePath: String,
    val fileName: String,
    val durationSeconds: Float,
    val accentProfile: AccentProfile,
    val createdAtEpochMs: Long,
    val attemptCount: Int = 1,
    val lastError: String? = null,
) {
    fun toClip(): RecordedAudioClip {
        val file = File(audioFilePath)
        return RecordedAudioClip(
            file = file,
            fileName = fileName,
            durationSeconds = durationSeconds,
            sizeBytes = if (file.exists()) file.length() else 0L,
        )
    }
}

class PendingTranscriptionQueue(
    private val context: Context,
) {
    private val queueMutex = Mutex()

    private val queueFile: File
        get() {
            val dir = File(context.filesDir, QUEUE_DIR_NAME).apply { mkdirs() }
            return File(dir, QUEUE_FILE_NAME)
        }

    suspend fun loadJobs(): List<PendingTranscriptionJob> = withContext(Dispatchers.IO) {
        queueMutex.withLock {
            val existing = readJobsUnlocked()
            val valid = existing.filter { File(it.audioFilePath).exists() }
            if (valid.size != existing.size) {
                writeJobsUnlocked(valid)
            }
            valid
        }
    }

    suspend fun enqueue(
        clip: RecordedAudioClip,
        accentProfile: AccentProfile,
        lastError: String?,
    ): List<PendingTranscriptionJob> = withContext(Dispatchers.IO) {
        queueMutex.withLock {
            val current = readJobsUnlocked().filter { File(it.audioFilePath).exists() }.toMutableList()
            val existingIndex = current.indexOfFirst { it.audioFilePath == clip.file.absolutePath }
            if (existingIndex >= 0) {
                val existing = current[existingIndex]
                current[existingIndex] = existing.copy(
                    attemptCount = existing.attemptCount + 1,
                    lastError = lastError,
                )
            } else {
                current.add(
                    PendingTranscriptionJob(
                        id = UUID.randomUUID().toString(),
                        audioFilePath = clip.file.absolutePath,
                        fileName = clip.fileName,
                        durationSeconds = clip.durationSeconds,
                        accentProfile = accentProfile,
                        createdAtEpochMs = System.currentTimeMillis(),
                        attemptCount = 1,
                        lastError = lastError,
                    )
                )
            }
            writeJobsUnlocked(current)
            current.toList()
        }
    }

    suspend fun markAttemptFailed(
        jobId: String,
        lastError: String?,
    ): List<PendingTranscriptionJob> = withContext(Dispatchers.IO) {
        queueMutex.withLock {
            val updated = readJobsUnlocked()
                .filter { File(it.audioFilePath).exists() }
                .map { job ->
                    if (job.id == jobId) {
                        job.copy(
                            attemptCount = job.attemptCount + 1,
                            lastError = lastError,
                        )
                    } else {
                        job
                    }
                }
            writeJobsUnlocked(updated)
            updated
        }
    }

    suspend fun removeJob(jobId: String): List<PendingTranscriptionJob> = withContext(Dispatchers.IO) {
        queueMutex.withLock {
            val updated = readJobsUnlocked()
                .filterNot { it.id == jobId }
                .filter { File(it.audioFilePath).exists() }
            writeJobsUnlocked(updated)
            updated
        }
    }

    private fun readJobsUnlocked(): List<PendingTranscriptionJob> {
        val file = queueFile
        if (!file.exists()) return emptyList()
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return emptyList()
        if (raw.isBlank()) return emptyList()

        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val path = obj.optString("audioFilePath").trim()
                    val fileName = obj.optString("fileName").trim()
                    if (id.isEmpty() || path.isEmpty() || fileName.isEmpty()) continue
                    val profile = runCatching {
                        AccentProfile.valueOf(obj.optString("accentProfile"))
                    }.getOrElse { AccentProfile.GENERAL_NZ }
                    add(
                        PendingTranscriptionJob(
                            id = id,
                            audioFilePath = path,
                            fileName = fileName,
                            durationSeconds = obj.optDouble("durationSeconds", 0.0).toFloat(),
                            accentProfile = profile,
                            createdAtEpochMs = obj.optLong("createdAtEpochMs", 0L),
                            attemptCount = obj.optInt("attemptCount", 1).coerceAtLeast(1),
                            lastError = obj.optString("lastError").takeIf { it.isNotBlank() },
                        )
                    )
                }
            }
        }.getOrElse { emptyList() }
    }

    private fun writeJobsUnlocked(jobs: List<PendingTranscriptionJob>) {
        val array = JSONArray()
        jobs.forEach { job ->
            array.put(
                JSONObject().apply {
                    put("id", job.id)
                    put("audioFilePath", job.audioFilePath)
                    put("fileName", job.fileName)
                    put("durationSeconds", job.durationSeconds.toDouble())
                    put("accentProfile", job.accentProfile.name)
                    put("createdAtEpochMs", job.createdAtEpochMs)
                    put("attemptCount", job.attemptCount)
                    put("lastError", job.lastError ?: "")
                }
            )
        }
        val target = queueFile
        val temp = File(target.parentFile, "${QUEUE_FILE_NAME}.tmp")
        temp.writeText(array.toString(), Charsets.UTF_8)
        if (target.exists()) {
            target.delete()
        }
        temp.renameTo(target)
    }

    private companion object {
        const val QUEUE_DIR_NAME = "retry_queue"
        const val QUEUE_FILE_NAME = "pending_jobs.json"
    }
}
