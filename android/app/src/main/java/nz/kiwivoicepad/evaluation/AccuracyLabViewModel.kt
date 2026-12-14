package nz.kiwivoicepad.evaluation

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import nz.kiwivoicepad.R
import nz.kiwivoicepad.audio.AudioPreprocessor
import nz.kiwivoicepad.audio.PcmAudioRecorder
import nz.kiwivoicepad.audio.PreprocessingResult
import nz.kiwivoicepad.audio.RecordedAudioClip
import nz.kiwivoicepad.audio.RecordingStopReason
import nz.kiwivoicepad.data.LanguagePreferencesStore
import nz.kiwivoicepad.data.LanguageSettingsSnapshot
import nz.kiwivoicepad.domain.model.AccentProfile
import nz.kiwivoicepad.domain.model.DictationMicState
import nz.kiwivoicepad.glossary.BundledGlossaryLoader
import nz.kiwivoicepad.glossary.CorrectionEngine
import nz.kiwivoicepad.glossary.GlossaryEntry
import nz.kiwivoicepad.transcription.GeminiTranscriptionEngine
import nz.kiwivoicepad.transcription.TranscriptionEngine
import nz.kiwivoicepad.transcription.TranscriptionOutcome
import nz.kiwivoicepad.ui.dictation.DictationUiState
import nz.kiwivoicepad.ui.dictation.MicPermissionDialogState
import java.io.File
import java.util.UUID

data class AccuracyLabUiState(
    val selectedSubgroup: AccuracySubgroup = AccuracySubgroup.GENERAL_NZ,
    val draftReferenceText: String = "",
    val samples: List<AccuracyLabSample> = emptyList(),
    val selectedSampleId: String? = null,
    val analytics: AccuracyLabAnalytics = AccuracyLabAnalytics(),
    val micState: DictationMicState = DictationMicState.IDLE,
    val elapsedSeconds: Int = 0,
    val audioLevels: List<Float> = DictationUiState.DEFAULT_IDLE_WAVEFORM,
    val permissionDialog: MicPermissionDialogState = MicPermissionDialogState.NONE,
    val pendingRetryClip: RecordedAudioClip? = null,
    val statusNotice: String? = null,
    val isStatusError: Boolean = false,
) {
    val activeSample: AccuracyLabSample?
        get() = samples.firstOrNull { it.id == selectedSampleId } ?: samples.firstOrNull()

    val canRetryTranscription: Boolean
        get() = pendingRetryClip != null && micState == DictationMicState.IDLE

    val formattedTimer: String
        get() {
            val minutes = elapsedSeconds / 60
            val seconds = elapsedSeconds % 60
            return "%02d:%02d".format(minutes, seconds)
        }
}

class AccuracyLabViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val store = AccuracyLabStore(appContext)
    private val languageStore = LanguagePreferencesStore(appContext)
    private val recorder = PcmAudioRecorder(appContext)
    private val preprocessor = AudioPreprocessor()
    private val correctionEngine = CorrectionEngine()
    private val transcriptionEngine: TranscriptionEngine = GeminiTranscriptionEngine(appContext)

    private val bundledGlossary = MutableStateFlow<List<GlossaryEntry>>(emptyList())
    private val latestSettings = MutableStateFlow(LanguageSettingsSnapshot())
    private val persistMutex = Mutex()
    private var persistJob: Job? = null

    private val _uiState = MutableStateFlow(AccuracyLabUiState())
    val uiState: StateFlow<AccuracyLabUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val loadedGlossary = runCatching { BundledGlossaryLoader.load(appContext) }
                .getOrElse { emptyList() }
            bundledGlossary.value = loadedGlossary
        }

        viewModelScope.launch {
            languageStore.settingsFlow.collect { snapshot ->
                latestSettings.value = snapshot
            }
        }

        viewModelScope.launch {
            val savedSamples = store.loadSamples()
            val analytics = withContext(Dispatchers.Default) {
                WerCalculator.analyze(savedSamples)
            }
            _uiState.update { current ->
                current.copy(
                    samples = savedSamples,
                    selectedSampleId = savedSamples.firstOrNull()?.id,
                    analytics = analytics,
                )
            }
        }
    }

    fun hasRequestedMicPermissionBefore(): Boolean {
        return prefs.getBoolean(KEY_MIC_PERMISSION_REQUESTED, false)
    }

    fun markMicPermissionRequested() {
        prefs.edit().putBoolean(KEY_MIC_PERMISSION_REQUESTED, true).apply()
    }

    fun showPermissionRationale() {
        _uiState.update { it.copy(permissionDialog = MicPermissionDialogState.RATIONALE) }
    }

    fun showPermissionPermanentlyDenied() {
        _uiState.update { it.copy(permissionDialog = MicPermissionDialogState.PERMANENTLY_DENIED) }
    }

    fun dismissPermissionDialog() {
        _uiState.update { it.copy(permissionDialog = MicPermissionDialogState.NONE) }
    }

    fun selectSubgroup(subgroup: AccuracySubgroup) {
        _uiState.update { it.copy(selectedSubgroup = subgroup) }
    }

    fun updateDraftReferenceText(text: String) {
        _uiState.update { it.copy(draftReferenceText = text) }
    }

    fun applyStarterPromptForSelectedSubgroup() {
        val subgroup = _uiState.value.selectedSubgroup
        val prompt = AccuracyLabStore.STARTER_PROMPTS.firstOrNull { it.subgroup == subgroup }
            ?: return
        _uiState.update { it.copy(draftReferenceText = prompt.sentence) }
    }

    fun selectSample(sampleId: String) {
        _uiState.update { current ->
            val matched = current.samples.firstOrNull { it.id == sampleId } ?: return@update current
            current.copy(
                selectedSampleId = matched.id,
                selectedSubgroup = matched.subgroup,
            )
        }
    }

    fun updateSampleReferenceText(sampleId: String, updatedReference: String) {
        updateSamplesAndRecompute { existing ->
            existing.map { sample ->
                if (sample.id == sampleId) sample.copy(referenceText = updatedReference) else sample
            }
        }
    }

    fun updateSampleSubgroup(sampleId: String, subgroup: AccuracySubgroup) {
        updateSamplesAndRecompute(newSelectedSubgroup = subgroup) { existing ->
            existing.map { sample ->
                if (sample.id == sampleId) sample.copy(subgroup = subgroup) else sample
            }
        }
    }

    fun deleteSample(sampleId: String) {
        updateSamplesAndRecompute { existing ->
            existing.filterNot { it.id == sampleId }
        }
    }

    fun clearAllSamples() {
        updateSamplesAndRecompute { emptyList() }
    }

    fun startRecording() {
        if (_uiState.value.micState != DictationMicState.IDLE) return

        _uiState.update {
            it.copy(
                permissionDialog = MicPermissionDialogState.NONE,
                micState = DictationMicState.LISTENING,
                elapsedSeconds = 0,
                audioLevels = DictationUiState.DEFAULT_IDLE_WAVEFORM.map { 0.14f },
                statusNotice = null,
                isStatusError = false,
            )
        }

        val started = recorder.startRecording(
            scope = viewModelScope,
            onLevelUpdate = { level ->
                _uiState.update { current ->
                    if (current.micState != DictationMicState.LISTENING) {
                        current
                    } else {
                        current.copy(audioLevels = current.audioLevels.drop(1) + level)
                    }
                }
            },
            onElapsedSecondsUpdate = { seconds ->
                _uiState.update { current ->
                    if (current.micState == DictationMicState.LISTENING) {
                        current.copy(elapsedSeconds = seconds)
                    } else {
                        current
                    }
                }
            },
            onMaxDurationReached = {
                stopRecording(RecordingStopReason.MAX_DURATION_REACHED)
            },
            onStartFailed = {
                _uiState.update {
                    it.copy(
                        micState = DictationMicState.IDLE,
                        elapsedSeconds = 0,
                        audioLevels = DictationUiState.DEFAULT_IDLE_WAVEFORM,
                        statusNotice = appContext.getString(R.string.recording_failed_error),
                        isStatusError = true,
                    )
                }
            },
        )

        if (!started) {
            _uiState.update {
                it.copy(
                    micState = DictationMicState.IDLE,
                    elapsedSeconds = 0,
                    audioLevels = DictationUiState.DEFAULT_IDLE_WAVEFORM,
                    statusNotice = appContext.getString(R.string.recording_failed_error),
                    isStatusError = true,
                )
            }
        }
    }

    fun stopRecording(reason: RecordingStopReason = RecordingStopReason.USER_STOPPED) {
        if (!recorder.isRecording && _uiState.value.micState != DictationMicState.LISTENING) {
            return
        }

        _uiState.update {
            it.copy(
                micState = DictationMicState.PROCESSING,
                audioLevels = DictationUiState.DEFAULT_IDLE_WAVEFORM,
            )
        }

        viewModelScope.launch {
            val outcome = recorder.stopRecording(reason)
            if (outcome == null) {
                _uiState.update {
                    it.copy(
                        micState = DictationMicState.IDLE,
                        elapsedSeconds = 0,
                        audioLevels = DictationUiState.DEFAULT_IDLE_WAVEFORM,
                    )
                }
                return@launch
            }

            if (outcome.reason == RecordingStopReason.FAILED) {
                if (outcome.rawPcmFile.exists()) {
                    outcome.rawPcmFile.delete()
                }
                _uiState.update {
                    it.copy(
                        micState = DictationMicState.IDLE,
                        elapsedSeconds = 0,
                        audioLevels = DictationUiState.DEFAULT_IDLE_WAVEFORM,
                        statusNotice = appContext.getString(R.string.recording_failed_error),
                        isStatusError = true,
                    )
                }
                return@launch
            }

            val preprocessed = withContext(Dispatchers.Default) {
                preprocessor.processRawPcmToWav(
                    rawPcmFile = outcome.rawPcmFile,
                    outputWavFile = outcome.targetWavFile,
                )
            }

            when (preprocessed) {
                is PreprocessingResult.Success -> {
                    val clip = preprocessed.clip
                    _uiState.update {
                        it.copy(
                            pendingRetryClip = clip,
                            elapsedSeconds = 0,
                        )
                    }
                    transcribeLabClip(clip)
                }

                PreprocessingResult.EmptyAudio -> {
                    _uiState.update {
                        it.copy(
                            micState = DictationMicState.IDLE,
                            elapsedSeconds = 0,
                            audioLevels = DictationUiState.DEFAULT_IDLE_WAVEFORM,
                            statusNotice = appContext.getString(R.string.recording_empty_audio_error),
                            isStatusError = true,
                        )
                    }
                }

                PreprocessingResult.TooShort -> {
                    _uiState.update {
                        it.copy(
                            micState = DictationMicState.IDLE,
                            elapsedSeconds = 0,
                            audioLevels = DictationUiState.DEFAULT_IDLE_WAVEFORM,
                            statusNotice = appContext.getString(R.string.recording_too_short_error),
                            isStatusError = true,
                        )
                    }
                }

                PreprocessingResult.SilenceOrNoiseOnly -> {
                    _uiState.update {
                        it.copy(
                            micState = DictationMicState.IDLE,
                            elapsedSeconds = 0,
                            audioLevels = DictationUiState.DEFAULT_IDLE_WAVEFORM,
                            statusNotice = appContext.getString(R.string.recording_silence_or_noise_error),
                            isStatusError = true,
                        )
                    }
                }

                is PreprocessingResult.Failed -> {
                    _uiState.update {
                        it.copy(
                            micState = DictationMicState.IDLE,
                            elapsedSeconds = 0,
                            audioLevels = DictationUiState.DEFAULT_IDLE_WAVEFORM,
                            statusNotice = appContext.getString(R.string.recording_failed_error),
                            isStatusError = true,
                        )
                    }
                }
            }
        }
    }

    fun retryTranscription() {
        val clip = _uiState.value.pendingRetryClip ?: return
        if (_uiState.value.micState != DictationMicState.IDLE) return

        if (!clip.file.exists()) {
            _uiState.update {
                it.copy(
                    pendingRetryClip = null,
                    statusNotice = appContext.getString(R.string.transcription_missing_local_file),
                    isStatusError = true,
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                micState = DictationMicState.PROCESSING,
                statusNotice = null,
                isStatusError = false,
            )
        }

        viewModelScope.launch {
            transcribeLabClip(clip)
        }
    }

    private suspend fun transcribeLabClip(clip: RecordedAudioClip) {
        val subgroup = _uiState.value.selectedSubgroup
        val accentProfile = when (subgroup) {
            AccuracySubgroup.SOUTHLAND_OTAGO -> AccentProfile.SOUTHLAND_OTAGO
            else -> AccentProfile.GENERAL_NZ
        }

        when (val outcome = transcriptionEngine.transcribe(clip.file, accentProfile, clip.durationSeconds)) {
            is TranscriptionOutcome.Success -> {
                withContext(Dispatchers.IO) {
                    if (clip.file.exists()) {
                        clip.file.delete()
                    }
                }

                val rawText = outcome.result.transcript.trim()
                if (rawText.isBlank()) {
                    _uiState.update {
                        it.copy(
                            micState = DictationMicState.IDLE,
                            elapsedSeconds = 0,
                            audioLevels = DictationUiState.DEFAULT_IDLE_WAVEFORM,
                            pendingRetryClip = null,
                            statusNotice = appContext.getString(R.string.transcription_empty_result),
                            isStatusError = true,
                        )
                    }
                    return
                }

                val snapshot = latestSettings.value
                val mergedGlossary = snapshot.customGlossaryEntries + bundledGlossary.value.map { entry ->
                    entry.copy(enabled = entry.id !in snapshot.disabledBuiltInGlossaryIds)
                }

                val correction = withContext(Dispatchers.Default) {
                    correctionEngine.applyCorrections(
                        text = rawText,
                        glossaryEntries = mergedGlossary,
                        personalDictionaryEntries = snapshot.personalDictionaryEntries,
                        accentProfile = accentProfile,
                        uncertainSpans = outcome.result.lowConfidenceSpans,
                    )
                }

                val newSample = AccuracyLabSample(
                    id = UUID.randomUUID().toString(),
                    createdAtEpochMs = System.currentTimeMillis(),
                    subgroup = subgroup,
                    referenceText = _uiState.value.draftReferenceText.trim(),
                    rawTranscript = rawText,
                    correctedTranscript = correction.correctedText,
                    rawUncertainSpans = outcome.result.lowConfidenceSpans,
                    correctedUncertainSpans = correction.adjustedUncertainSpans,
                    durationSeconds = outcome.result.durationSeconds ?: clip.durationSeconds,
                    engineName = snapshot.selectedEngine.name,
                    accentProfileName = accentProfile.name,
                )

                val updatedSamples = listOf(newSample) + _uiState.value.samples
                val analytics = withContext(Dispatchers.Default) {
                    WerCalculator.analyze(updatedSamples)
                }

                _uiState.update {
                    it.copy(
                        samples = updatedSamples,
                        selectedSampleId = newSample.id,
                        draftReferenceText = "",
                        analytics = analytics,
                        micState = DictationMicState.IDLE,
                        elapsedSeconds = 0,
                        audioLevels = DictationUiState.DEFAULT_IDLE_WAVEFORM,
                        pendingRetryClip = null,
                        statusNotice = null,
                        isStatusError = false,
                    )
                }

                persistSamples(updatedSamples)
            }

            is TranscriptionOutcome.Error -> {
                _uiState.update {
                    it.copy(
                        micState = DictationMicState.IDLE,
                        elapsedSeconds = 0,
                        audioLevels = DictationUiState.DEFAULT_IDLE_WAVEFORM,
                        pendingRetryClip = if (outcome.isRetryable && clip.file.exists()) clip else null,
                        statusNotice = outcome.message,
                        isStatusError = true,
                    )
                }
            }
        }
    }

    fun prepareCsvExport(onExportReady: (File, String) -> Unit) {
        val snapshot = _uiState.value
        if (snapshot.samples.isEmpty()) return

        viewModelScope.launch {
            val csvText = withContext(Dispatchers.Default) {
                WerCalculator.exportCsv(snapshot.samples, snapshot.analytics)
            }
            val file = store.writeCsvExport(csvText)
            onExportReady(file, csvText)
        }
    }

    fun onAppBackgrounded() {
        if (recorder.isRecording || _uiState.value.micState == DictationMicState.LISTENING) {
            stopRecording(RecordingStopReason.BACKGROUNDED)
        }
    }

    private fun updateSamplesAndRecompute(
        newSelectedSubgroup: AccuracySubgroup? = null,
        transform: (List<AccuracyLabSample>) -> List<AccuracyLabSample>,
    ) {
        val current = _uiState.value
        val updatedSamples = transform(current.samples)
        val nextSelectedId = when {
            updatedSamples.isEmpty() -> null
            current.selectedSampleId != null && updatedSamples.any { it.id == current.selectedSampleId } ->
                current.selectedSampleId
            else -> updatedSamples.firstOrNull()?.id
        }
        val analytics = WerCalculator.analyze(updatedSamples)

        _uiState.update { state ->
            state.copy(
                samples = updatedSamples,
                selectedSampleId = nextSelectedId,
                selectedSubgroup = newSelectedSubgroup ?: state.selectedSubgroup,
                analytics = analytics,
            )
        }
        persistSamples(updatedSamples)
    }

    private fun persistSamples(samples: List<AccuracyLabSample>) {
        persistJob = viewModelScope.launch {
            persistMutex.withLock {
                store.saveSamples(_uiState.value.samples)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        recorder.releaseImmediately()
    }

    private companion object {
        const val PREFS_NAME = "kiwi_voice_prefs"
        const val KEY_MIC_PERMISSION_REQUESTED = "mic_permission_requested"
    }
}
