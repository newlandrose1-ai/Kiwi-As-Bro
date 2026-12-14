package nz.kiwivoicepad.ui.dictation

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import nz.kiwivoicepad.BuildConfig
import nz.kiwivoicepad.R
import nz.kiwivoicepad.audio.AudioPreprocessor
import nz.kiwivoicepad.audio.DebugAudioPlayer
import nz.kiwivoicepad.audio.PcmAudioRecorder
import nz.kiwivoicepad.audio.PreprocessingResult
import nz.kiwivoicepad.audio.RecordedAudioClip
import nz.kiwivoicepad.audio.RecordingStopReason
import nz.kiwivoicepad.data.LanguagePreferencesStore
import nz.kiwivoicepad.data.LanguageSettingsSnapshot
import nz.kiwivoicepad.data.local.KiwiVoiceDatabase
import nz.kiwivoicepad.data.local.TranscriptHistoryEntity
import nz.kiwivoicepad.domain.model.AccentProfile
import nz.kiwivoicepad.domain.model.DictationMicState
import nz.kiwivoicepad.domain.model.TranscriptHistoryRecord
import nz.kiwivoicepad.domain.model.UncertainSpan
import nz.kiwivoicepad.glossary.BundledGlossaryLoader
import nz.kiwivoicepad.glossary.CorrectionEngine
import nz.kiwivoicepad.glossary.GlossaryCategory
import nz.kiwivoicepad.glossary.GlossaryEntry
import nz.kiwivoicepad.glossary.PersonalDictionaryEntry
import nz.kiwivoicepad.settings.SettingsUiState
import nz.kiwivoicepad.transcription.GeminiTranscriptionEngine
import nz.kiwivoicepad.transcription.NetworkConnectivityObserver
import nz.kiwivoicepad.transcription.PendingTranscriptionJob
import nz.kiwivoicepad.transcription.PendingTranscriptionQueue
import nz.kiwivoicepad.transcription.TranscriptionEngine
import nz.kiwivoicepad.transcription.TranscriptionEngineType
import nz.kiwivoicepad.transcription.TranscriptionOutcome
import nz.kiwivoicepad.ui.components.WordTarget
import java.util.UUID

class DictationViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val languageStore = LanguagePreferencesStore(appContext)
    private val historyDao = KiwiVoiceDatabase.getInstance(appContext).transcriptHistoryDao()
    private val recorder = PcmAudioRecorder(appContext)
    private val preprocessor = AudioPreprocessor()
    private val debugAudioPlayer = DebugAudioPlayer()
    private val correctionEngine = CorrectionEngine()
    private val transcriptionEngine: TranscriptionEngine = GeminiTranscriptionEngine(appContext)
    private val retryQueue = PendingTranscriptionQueue(appContext)
    private val networkObserver = NetworkConnectivityObserver(appContext)
    private val queueProcessingMutex = Mutex()

    private val bundledGlossary = MutableStateFlow<List<GlossaryEntry>>(emptyList())
    private val latestSnapshot = MutableStateFlow(LanguageSettingsSnapshot())
    private var clearUndoJob: Job? = null
    private var draftSaveJob: Job? = null

    private val _autoCopyEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val autoCopyEvents: SharedFlow<String> = _autoCopyEvents.asSharedFlow()

    val glossaryEntries: StateFlow<List<GlossaryEntry>> = combine(
        bundledGlossary,
        languageStore.settingsFlow,
    ) { builtIn, snapshot ->
        val updatedBuiltIn = builtIn.map { entry ->
            entry.copy(enabled = entry.id !in snapshot.disabledBuiltInGlossaryIds)
        }
        snapshot.customGlossaryEntries + updatedBuiltIn
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList(),
    )

    val personalDictionaryEntries: StateFlow<List<PersonalDictionaryEntry>> = combine(
        languageStore.settingsFlow,
        bundledGlossary,
    ) { snapshot, _ ->
        snapshot.personalDictionaryEntries
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList(),
    )

    val historyRecords: StateFlow<List<TranscriptHistoryRecord>> = historyDao
        .observeRecentTranscripts()
        .map { entities -> entities.map { it.toDomain() } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList(),
        )

    val settingsUiState: StateFlow<SettingsUiState> = combine(
        languageStore.settingsFlow,
        glossaryEntries,
        historyRecords,
    ) { snapshot, mergedGlossary, history ->
        SettingsUiState(
            selectedEngine = snapshot.selectedEngine,
            accentProfile = snapshot.accentProfile,
            autoCopyEnabled = snapshot.autoCopyEnabled,
            historyCount = history.size,
            enabledGlossaryCount = mergedGlossary.count { it.enabled },
            totalGlossaryCount = mergedGlossary.size,
            personalDictionaryCount = snapshot.personalDictionaryEntries.count { it.enabled },
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = SettingsUiState(),
    )

    private val _uiState = MutableStateFlow(
        DictationUiState.staticPlaceholder(
            sampleTranscript = application.getString(R.string.preview_placeholder_transcript),
            uncertainWord = application.getString(R.string.preview_uncertain_word),
        )
    )
    val uiState: StateFlow<DictationUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val loaded = runCatching { BundledGlossaryLoader.load(appContext) }
                .getOrElse { emptyList() }
            bundledGlossary.value = loaded
        }

        viewModelScope.launch {
            val draft = languageStore.readLatestDraft()
            val queuedJobs = retryQueue.loadJobs()
            _uiState.update { current ->
                val withDraft = if (draft.hasSavedDraft &&
                    current.micState == DictationMicState.IDLE &&
                    current.isPlaceholderSample
                ) {
                    current.copy(
                        transcript = draft.text,
                        isPlaceholderSample = false,
                        uncertainSpans = draft.uncertainSpans,
                        glossaryApplied = draft.glossaryApplied,
                        personalDictionaryApplied = draft.personalDictionaryApplied,
                    )
                } else {
                    current
                }
                withDraft.copy(
                    isInitialLoading = false,
                    queuedRetryCount = queuedJobs.size,
                    pendingRetryClip = queuedJobs.firstOrNull()?.toClip(),
                    isOnline = networkObserver.isOnline.value,
                )
            }
            if (queuedJobs.isNotEmpty() && networkObserver.isOnline.value) {
                processRetryQueue()
            }
        }

        viewModelScope.launch {
            languageStore.settingsFlow.collect { snapshot ->
                latestSnapshot.value = snapshot
                _uiState.update { current ->
                    current.copy(accentProfile = snapshot.accentProfile)
                }
            }
        }

        viewModelScope.launch {
            networkObserver.isOnline.collect { online ->
                _uiState.update { it.copy(isOnline = online) }
            }
        }

        viewModelScope.launch {
            networkObserver.networkRestoredEvents.collect {
                processRetryQueue()
            }
        }
    }

    fun hasRequestedMicPermissionBefore(): Boolean {
        return prefs.getBoolean(KEY_MIC_PERMISSION_REQUESTED, false)
    }

    fun markMicPermissionRequested() {
        prefs.edit().putBoolean(KEY_MIC_PERMISSION_REQUESTED, true).apply()
    }

    fun showFirstRunPermissionExplanation() {
        _uiState.update { it.copy(permissionDialog = MicPermissionDialogState.FIRST_RUN_EXPLANATION) }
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

    fun openWordCorrection(target: WordTarget) {
        if (_uiState.value.micState != DictationMicState.IDLE) return
        _uiState.update { it.copy(activeWordTarget = target) }
    }

    fun dismissWordCorrection() {
        _uiState.update { it.copy(activeWordTarget = null) }
    }

    fun keepUncertainWord(target: WordTarget) {
        _uiState.update { current ->
            val filtered = current.uncertainSpans.filterNot { span ->
                span.start < target.endExclusive && span.endExclusive > target.start
            }
            current.copy(
                uncertainSpans = filtered,
                activeWordTarget = null,
            )
        }
    }

    fun pasteText(clipboardText: String) {
        val incoming = clipboardText
        if (incoming.isBlank()) return

        clearUndoJob?.cancel()
        _uiState.update { current ->
            val updatedText = when {
                current.isPlaceholderSample || current.transcript.isBlank() -> incoming
                current.transcript.last().isWhitespace() || incoming.first().isWhitespace() ->
                    current.transcript + incoming
                else -> current.transcript + " " + incoming
            }
            val updatedSpans = if (current.isPlaceholderSample || current.transcript.isBlank()) {
                emptyList()
            } else {
                current.uncertainSpans
            }

            current.copy(
                transcript = updatedText,
                isPlaceholderSample = false,
                uncertainSpans = updatedSpans,
                pendingClearUndo = null,
                statusNotice = null,
                isStatusError = false,
            )
        }
    }

    fun clearTranscript() {
        val current = _uiState.value
        if (current.transcript.isBlank()) return

        val snapshot = ClearedTranscriptSnapshot(
            previousTranscript = current.transcript,
            previousIsPlaceholderSample = current.isPlaceholderSample,
            previousUncertainSpans = current.uncertainSpans,
            previousLastConfidence = current.lastConfidence,
            previousGlossaryApplied = current.glossaryApplied,
            previousPersonalDictionaryApplied = current.personalDictionaryApplied,
            previousAppliedCorrections = current.appliedCorrections,
            previousRecentCorrections = current.recentCorrections,
        )

        clearUndoJob?.cancel()
        _uiState.update {
            it.copy(
                transcript = "",
                isPlaceholderSample = false,
                uncertainSpans = emptyList(),
                lastConfidence = null,
                glossaryApplied = false,
                personalDictionaryApplied = false,
                appliedCorrections = emptyList(),
                activeWordTarget = null,
                recentCorrections = emptyList(),
                pendingClearUndo = snapshot,
                statusNotice = null,
                isStatusError = false,
            )
        }

        clearUndoJob = viewModelScope.launch {
            delay(CLEAR_UNDO_TIMEOUT_MS)
            _uiState.update { it.copy(pendingClearUndo = null) }
        }
    }

    fun undoClearTranscript() {
        val snapshot = _uiState.value.pendingClearUndo ?: return
        clearUndoJob?.cancel()
        _uiState.update {
            it.copy(
                transcript = snapshot.previousTranscript,
                isPlaceholderSample = snapshot.previousIsPlaceholderSample,
                uncertainSpans = snapshot.previousUncertainSpans,
                lastConfidence = snapshot.previousLastConfidence,
                glossaryApplied = snapshot.previousGlossaryApplied,
                personalDictionaryApplied = snapshot.previousPersonalDictionaryApplied,
                appliedCorrections = snapshot.previousAppliedCorrections,
                recentCorrections = snapshot.previousRecentCorrections,
                pendingClearUndo = null,
            )
        }
    }

    fun simulateLowConfidenceSample() {
        if (!BuildConfig.ENABLE_DEBUG_PLAYBACK) return
        clearUndoJob?.cancel()
        val sample = appContext.getString(R.string.debug_low_confidence_sample)
        val targets = listOf("Invercargill", "fush", "southerly")
        val spans = targets.mapNotNull { word ->
            val start = sample.indexOf(word)
            if (start >= 0) UncertainSpan(start, start + word.length) else null
        }
        _uiState.update {
            it.copy(
                transcript = sample,
                isPlaceholderSample = false,
                uncertainSpans = spans,
                lastConfidence = 0.64f,
                glossaryApplied = false,
                personalDictionaryApplied = false,
                appliedCorrections = emptyList(),
                activeWordTarget = null,
                pendingClearUndo = null,
                statusNotice = null,
                isStatusError = false,
            )
        }
    }

    fun findMatchingPersonalDictionaryEntry(word: String): PersonalDictionaryEntry? {
        val clean = word.trim()
        if (clean.isEmpty()) return null
        return personalDictionaryEntries.value.firstOrNull { entry ->
            entry.misheard.equals(clean, ignoreCase = true) ||
                entry.replacement.equals(clean, ignoreCase = true)
        }
    }

    fun applyReplaceOnce(target: WordTarget, replacement: String) {
        val cleanReplacement = replacement.trim()
        if (cleanReplacement.isEmpty()) return

        _uiState.update { current ->
            val currentText = current.transcript
            if (target.start < 0 || target.endExclusive > currentText.length || target.start >= target.endExclusive) {
                return@update current.copy(activeWordTarget = null)
            }
            if (currentText.substring(target.start, target.endExclusive) != target.word) {
                return@update current.copy(activeWordTarget = null)
            }

            val updatedText = currentText.replaceRange(target.start, target.endExclusive, cleanReplacement)
            val updatedSpans = shiftSpansAfterReplacement(
                spans = current.uncertainSpans,
                replacedStart = target.start,
                replacedEndExclusive = target.endExclusive,
                replacementLength = cleanReplacement.length,
            )

            val historyItem = RecentCorrectionHistoryItem(
                id = UUID.randomUUID().toString(),
                originalWord = target.word,
                replacementWord = cleanReplacement,
                replacedStart = target.start,
                replacedEndExclusive = target.start + cleanReplacement.length,
                isPermanent = false,
                previousTranscript = currentText,
                previousUncertainSpans = current.uncertainSpans,
            )

            current.copy(
                transcript = updatedText,
                isPlaceholderSample = false,
                uncertainSpans = updatedSpans,
                activeWordTarget = null,
                recentCorrections = (listOf(historyItem) + current.recentCorrections).take(MAX_RECENT_CORRECTIONS),
            )
        }
    }

    fun applyAlwaysReplace(target: WordTarget, replacement: String, soundsLike: String?) {
        val cleanReplacement = replacement.trim()
        if (cleanReplacement.isEmpty()) return

        viewModelScope.launch {
            val savedResult = languageStore.upsertPersonalDictionaryEntry(
                id = null,
                misheard = target.word,
                replacement = cleanReplacement,
                soundsLike = soundsLike,
                enabled = true,
            )

            _uiState.update { current ->
                val currentText = current.transcript
                if (target.start < 0 || target.endExclusive > currentText.length || target.start >= target.endExclusive) {
                    return@update current.copy(activeWordTarget = null)
                }
                if (currentText.substring(target.start, target.endExclusive) != target.word) {
                    return@update current.copy(activeWordTarget = null)
                }

                // Apply the newly learned rule on word boundaries across prefix and suffix separately
                // so the tapped replacement is never re-matched if it contains the original word.
                val tempRule = listOf(
                    PersonalDictionaryEntry(
                        id = savedResult?.first ?: "temp",
                        misheard = target.word,
                        replacement = cleanReplacement,
                        soundsLike = soundsLike,
                        enabled = true,
                    )
                )

                val prefix = currentText.substring(0, target.start)
                val suffix = currentText.substring(target.endExclusive)

                val prefixSpans = current.uncertainSpans.filter { it.endExclusive <= target.start }
                val suffixSpans = current.uncertainSpans
                    .filter { it.start >= target.endExclusive }
                    .map { span ->
                        UncertainSpan(
                            start = span.start - target.endExclusive,
                            endExclusive = span.endExclusive - target.endExclusive,
                        )
                    }

                val prefixCorrection = correctionEngine.applyCorrections(
                    text = prefix,
                    glossaryEntries = emptyList(),
                    personalDictionaryEntries = tempRule,
                    accentProfile = current.accentProfile,
                    uncertainSpans = prefixSpans,
                )
                val suffixCorrection = correctionEngine.applyCorrections(
                    text = suffix,
                    glossaryEntries = emptyList(),
                    personalDictionaryEntries = tempRule,
                    accentProfile = current.accentProfile,
                    uncertainSpans = suffixSpans,
                )

                val replacedStart = prefixCorrection.correctedText.length
                val replacedEndExclusive = replacedStart + cleanReplacement.length
                val updatedText = prefixCorrection.correctedText + cleanReplacement + suffixCorrection.correctedText
                val updatedSpans = prefixCorrection.adjustedUncertainSpans +
                    suffixCorrection.adjustedUncertainSpans.map { span ->
                        UncertainSpan(
                            start = span.start + replacedEndExclusive,
                            endExclusive = span.endExclusive + replacedEndExclusive,
                        )
                    }

                val historyItem = RecentCorrectionHistoryItem(
                    id = UUID.randomUUID().toString(),
                    originalWord = target.word,
                    replacementWord = cleanReplacement,
                    replacedStart = replacedStart,
                    replacedEndExclusive = replacedEndExclusive,
                    isPermanent = true,
                    savedDictionaryEntryId = savedResult?.first,
                    createdNewEntry = savedResult?.second == true,
                    previousTranscript = currentText,
                    previousUncertainSpans = current.uncertainSpans,
                )

                current.copy(
                    transcript = updatedText,
                    isPlaceholderSample = false,
                    uncertainSpans = updatedSpans,
                    personalDictionaryApplied = true,
                    activeWordTarget = null,
                    recentCorrections = (listOf(historyItem) + current.recentCorrections).take(MAX_RECENT_CORRECTIONS),
                )
            }
        }
    }

    fun undoRecentCorrection(item: RecentCorrectionHistoryItem) {
        viewModelScope.launch {
            if (item.isPermanent && item.createdNewEntry && item.savedDictionaryEntryId != null) {
                languageStore.deletePersonalDictionaryEntry(item.savedDictionaryEntryId)
            }

            _uiState.update { current ->
                val isTopItem = current.recentCorrections.firstOrNull()?.id == item.id
                val restoredText: String
                val restoredSpans: List<UncertainSpan>

                if (isTopItem) {
                    restoredText = item.previousTranscript
                    restoredSpans = item.previousUncertainSpans
                } else if (
                    item.replacedStart >= 0 &&
                    item.replacedEndExclusive <= current.transcript.length &&
                    current.transcript.substring(item.replacedStart, item.replacedEndExclusive) == item.replacementWord
                ) {
                    restoredText = current.transcript.replaceRange(
                        item.replacedStart,
                        item.replacedEndExclusive,
                        item.originalWord,
                    )
                    restoredSpans = shiftSpansAfterReplacement(
                        spans = current.uncertainSpans,
                        replacedStart = item.replacedStart,
                        replacedEndExclusive = item.replacedEndExclusive,
                        replacementLength = item.originalWord.length,
                    )
                } else {
                    restoredText = current.transcript
                    restoredSpans = current.uncertainSpans
                }

                current.copy(
                    transcript = restoredText,
                    uncertainSpans = restoredSpans,
                    recentCorrections = current.recentCorrections.filterNot { it.id == item.id },
                )
            }
        }
    }

    private fun shiftSpansAfterReplacement(
        spans: List<UncertainSpan>,
        replacedStart: Int,
        replacedEndExclusive: Int,
        replacementLength: Int,
    ): List<UncertainSpan> {
        val delta = replacementLength - (replacedEndExclusive - replacedStart)
        return spans.mapNotNull { span ->
            val overlaps = span.start < replacedEndExclusive && span.endExclusive > replacedStart
            when {
                overlaps -> null // User fixed this uncertain word
                span.start >= replacedEndExclusive -> UncertainSpan(
                    start = (span.start + delta).coerceAtLeast(0),
                    endExclusive = (span.endExclusive + delta).coerceAtLeast(0),
                )
                else -> span
            }
        }
    }

    fun startRecording() {
        if (_uiState.value.micState != DictationMicState.IDLE) return

        stopDebugPlayback()
        clearUndoJob?.cancel()
        _uiState.update {
            it.copy(
                permissionDialog = MicPermissionDialogState.NONE,
                activeWordTarget = null,
                pendingClearUndo = null,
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
                        val updatedBars = current.audioLevels.drop(1) + level
                        current.copy(audioLevels = updatedBars)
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
                processingMessage = appContext.getString(R.string.progress_preprocessing_audio),
                audioLevels = DictationUiState.DEFAULT_IDLE_WAVEFORM,
            )
        }

        viewModelScope.launch {
            val outcome = recorder.stopRecording(reason)
            if (outcome == null) {
                _uiState.update {
                    it.copy(
                        micState = DictationMicState.IDLE,
                        processingMessage = null,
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
                        processingMessage = null,
                        elapsedSeconds = 0,
                        audioLevels = DictationUiState.DEFAULT_IDLE_WAVEFORM,
                        statusNotice = appContext.getString(R.string.recording_failed_error),
                        isStatusError = true,
                    )
                }
                return@launch
            }

            val result = withContext(Dispatchers.Default) {
                preprocessor.processRawPcmToWav(
                    rawPcmFile = outcome.rawPcmFile,
                    outputWavFile = outcome.targetWavFile,
                )
            }

            when (result) {
                is PreprocessingResult.Success -> {
                    val clip = result.clip
                    _uiState.update {
                        it.copy(
                            lastSavedClip = if (BuildConfig.ENABLE_DEBUG_PLAYBACK) clip else null,
                            pendingRetryClip = clip,
                            elapsedSeconds = 0,
                            processingMessage = appContext.getString(R.string.progress_transcribing_audio),
                        )
                    }
                    transcribeClip(
                        clip = clip,
                        accentProfile = _uiState.value.accentProfile,
                        stopReason = outcome.reason,
                    )
                }

                PreprocessingResult.EmptyAudio -> {
                    _uiState.update {
                        it.copy(
                            micState = DictationMicState.IDLE,
                            processingMessage = null,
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
                            processingMessage = null,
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
                            processingMessage = null,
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
                            processingMessage = null,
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
        if (_uiState.value.micState != DictationMicState.IDLE) return

        viewModelScope.launch {
            val jobs = retryQueue.loadJobs()
            if (jobs.isNotEmpty()) {
                processRetryQueue()
                return@launch
            }

            val clip = _uiState.value.pendingRetryClip ?: return@launch
            stopDebugPlayback()
            if (!clip.file.exists()) {
                _uiState.update {
                    it.copy(
                        pendingRetryClip = null,
                        lastSavedClip = null,
                        statusNotice = appContext.getString(R.string.transcription_missing_local_file),
                        isStatusError = true,
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    micState = DictationMicState.PROCESSING,
                    processingMessage = appContext.getString(R.string.progress_transcribing_audio),
                    statusNotice = null,
                    isStatusError = false,
                )
            }

            transcribeClip(
                clip = clip,
                accentProfile = _uiState.value.accentProfile,
                stopReason = RecordingStopReason.USER_STOPPED,
            )
        }
    }

    private suspend fun processRetryQueue() {
        queueProcessingMutex.withLock {
            if (recorder.isRecording || _uiState.value.micState == DictationMicState.LISTENING) {
                return
            }

            val pendingJobs = retryQueue.loadJobs()
            if (pendingJobs.isEmpty()) {
                _uiState.update { it.copy(queuedRetryCount = 0) }
                return
            }

            stopDebugPlayback()
            var completedCount = 0
            val totalJobs = pendingJobs.size

            for ((index, job) in pendingJobs.withIndex()) {
                val clip = job.toClip()
                if (!clip.file.exists()) {
                    val remaining = retryQueue.removeJob(job.id)
                    _uiState.update {
                        it.copy(
                            queuedRetryCount = remaining.size,
                            pendingRetryClip = remaining.firstOrNull()?.toClip(),
                        )
                    }
                    continue
                }

                _uiState.update {
                    it.copy(
                        micState = DictationMicState.PROCESSING,
                        processingMessage = appContext.getString(
                            R.string.progress_retrying_queue,
                            index + 1,
                            totalJobs,
                        ),
                        statusNotice = null,
                        isStatusError = false,
                    )
                }

                val succeeded = transcribeQueuedJob(job, clip)
                if (succeeded) {
                    completedCount++
                } else {
                    // Stop draining if network dropped again
                    break
                }
            }

            val remaining = retryQueue.loadJobs()
            _uiState.update { current ->
                val completionNotice = when {
                    completedCount == 1 && remaining.isEmpty() ->
                        appContext.getString(R.string.retry_queue_completed_one)
                    completedCount > 1 && remaining.isEmpty() ->
                        appContext.getString(R.string.retry_queue_completed_other, completedCount)
                    else -> current.statusNotice
                }
                val isError = if (completedCount > 0 && remaining.isEmpty()) false else current.isStatusError
                current.copy(
                    micState = DictationMicState.IDLE,
                    processingMessage = null,
                    queuedRetryCount = remaining.size,
                    pendingRetryClip = remaining.firstOrNull()?.toClip(),
                    statusNotice = completionNotice,
                    isStatusError = isError,
                )
            }
        }
    }

    private suspend fun transcribeQueuedJob(
        job: PendingTranscriptionJob,
        clip: RecordedAudioClip,
    ): Boolean {
        return when (val outcome = transcriptionEngine.transcribe(clip.file, job.accentProfile, clip.durationSeconds)) {
            is TranscriptionOutcome.Success -> {
                withContext(Dispatchers.IO) {
                    if (clip.file.exists()) {
                        clip.file.delete()
                    }
                }
                val remaining = retryQueue.removeJob(job.id)
                _uiState.update {
                    it.copy(
                        queuedRetryCount = remaining.size,
                        pendingRetryClip = remaining.firstOrNull()?.toClip(),
                    )
                }
                handleSuccessfulTranscription(
                    rawText = outcome.result.transcript,
                    lowConfidenceSpans = outcome.result.lowConfidenceSpans,
                    confidence = outcome.result.confidence,
                    durationSeconds = outcome.result.durationSeconds ?: clip.durationSeconds,
                    accentProfile = job.accentProfile,
                    stopReason = RecordingStopReason.USER_STOPPED,
                )
                true
            }

            is TranscriptionOutcome.Error -> {
                if (outcome.isRetryable && clip.file.exists()) {
                    val remaining = retryQueue.markAttemptFailed(job.id, outcome.message)
                    _uiState.update {
                        it.copy(
                            queuedRetryCount = remaining.size,
                            pendingRetryClip = remaining.firstOrNull()?.toClip(),
                            statusNotice = outcome.message,
                            isStatusError = true,
                        )
                    }
                } else {
                    val remaining = retryQueue.removeJob(job.id)
                    _uiState.update {
                        it.copy(
                            queuedRetryCount = remaining.size,
                            pendingRetryClip = remaining.firstOrNull()?.toClip(),
                            statusNotice = outcome.message,
                            isStatusError = true,
                        )
                    }
                }
                false
            }
        }
    }

    private suspend fun transcribeClip(
        clip: RecordedAudioClip,
        accentProfile: AccentProfile,
        stopReason: RecordingStopReason,
    ) {
        when (val outcome = transcriptionEngine.transcribe(clip.file, accentProfile, clip.durationSeconds)) {
            is TranscriptionOutcome.Success -> {
                withContext(Dispatchers.IO) {
                    if (clip.file.exists()) {
                        clip.file.delete()
                    }
                }
                stopDebugPlayback()

                handleSuccessfulTranscription(
                    rawText = outcome.result.transcript,
                    lowConfidenceSpans = outcome.result.lowConfidenceSpans,
                    confidence = outcome.result.confidence,
                    durationSeconds = outcome.result.durationSeconds ?: clip.durationSeconds,
                    accentProfile = accentProfile,
                    stopReason = stopReason,
                )

                val remaining = retryQueue.loadJobs()
                _uiState.update {
                    it.copy(
                        micState = DictationMicState.IDLE,
                        processingMessage = null,
                        elapsedSeconds = 0,
                        audioLevels = DictationUiState.DEFAULT_IDLE_WAVEFORM,
                        queuedRetryCount = remaining.size,
                        pendingRetryClip = remaining.firstOrNull()?.toClip(),
                        lastSavedClip = null,
                    )
                }
            }

            is TranscriptionOutcome.Error -> {
                if (outcome.isRetryable && clip.file.exists()) {
                    val updatedQueue = retryQueue.enqueue(
                        clip = clip,
                        accentProfile = accentProfile,
                        lastError = outcome.message,
                    )
                    _uiState.update { current ->
                        current.copy(
                            micState = DictationMicState.IDLE,
                            processingMessage = null,
                            elapsedSeconds = 0,
                            audioLevels = DictationUiState.DEFAULT_IDLE_WAVEFORM,
                            queuedRetryCount = updatedQueue.size,
                            pendingRetryClip = clip,
                            lastSavedClip = if (BuildConfig.ENABLE_DEBUG_PLAYBACK && clip.file.exists()) clip else null,
                            statusNotice = outcome.message,
                            isStatusError = true,
                        )
                    }
                } else {
                    _uiState.update { current ->
                        current.copy(
                            micState = DictationMicState.IDLE,
                            processingMessage = null,
                            elapsedSeconds = 0,
                            audioLevels = DictationUiState.DEFAULT_IDLE_WAVEFORM,
                            pendingRetryClip = null,
                            lastSavedClip = if (BuildConfig.ENABLE_DEBUG_PLAYBACK && clip.file.exists()) clip else null,
                            statusNotice = outcome.message,
                            isStatusError = true,
                        )
                    }
                }
            }
        }
    }

    private suspend fun handleSuccessfulTranscription(
        rawText: String,
        lowConfidenceSpans: List<UncertainSpan>,
        confidence: Float?,
        durationSeconds: Float,
        accentProfile: AccentProfile,
        stopReason: RecordingStopReason,
    ) {
        _uiState.update {
            it.copy(processingMessage = appContext.getString(R.string.progress_applying_nz_layer))
        }

        val currentGlossary = glossaryEntries.value
        val currentPersonal = personalDictionaryEntries.value

        val correction = withContext(Dispatchers.Default) {
            correctionEngine.applyCorrections(
                text = rawText,
                glossaryEntries = currentGlossary,
                personalDictionaryEntries = currentPersonal,
                accentProfile = accentProfile,
                uncertainSpans = lowConfidenceSpans,
            )
        }

        val correctedText = correction.correctedText
        val notice = when {
            correctedText.isBlank() -> appContext.getString(R.string.transcription_empty_result)
            stopReason == RecordingStopReason.MAX_DURATION_REACHED ->
                appContext.getString(R.string.recording_max_duration_reached)
            else -> null
        }

        _uiState.update { current ->
            val replacePlaceholder = current.isPlaceholderSample
            val updatedTranscript: String
            val updatedSpans: List<UncertainSpan>

            if (correctedText.isBlank()) {
                updatedTranscript = current.transcript
                updatedSpans = current.uncertainSpans
            } else if (replacePlaceholder || current.transcript.isBlank()) {
                updatedTranscript = correctedText
                updatedSpans = correction.adjustedUncertainSpans
            } else {
                val prefix = current.transcript.trimEnd() + "\n"
                val offset = prefix.length
                updatedTranscript = prefix + correctedText
                updatedSpans = current.uncertainSpans + correction.adjustedUncertainSpans.map { span ->
                    UncertainSpan(
                        start = span.start + offset,
                        endExclusive = span.endExclusive + offset,
                    )
                }
            }

            current.copy(
                transcript = updatedTranscript,
                isPlaceholderSample = if (correctedText.isNotBlank()) false else current.isPlaceholderSample,
                uncertainSpans = updatedSpans,
                lastConfidence = if (correctedText.isNotBlank()) confidence else current.lastConfidence,
                glossaryApplied = if (correctedText.isNotBlank()) correction.glossaryApplied else current.glossaryApplied,
                personalDictionaryApplied = if (correctedText.isNotBlank()) correction.personalDictionaryApplied else current.personalDictionaryApplied,
                appliedCorrections = if (correctedText.isNotBlank()) correction.appliedCorrections else current.appliedCorrections,
                pendingClearUndo = if (correctedText.isNotBlank()) null else current.pendingClearUndo,
                statusNotice = notice,
                isStatusError = false,
            )
        }

        if (correctedText.isNotBlank()) {
            val activeEngine = latestSnapshot.value.selectedEngine
            withContext(Dispatchers.IO) {
                historyDao.insertAndPrune(
                    TranscriptHistoryEntity(
                        createdAtEpochMs = System.currentTimeMillis(),
                        text = correctedText,
                        durationSeconds = durationSeconds,
                        engine = activeEngine.name,
                        accentProfile = accentProfile.name,
                        glossaryApplied = correction.glossaryApplied,
                        personalDictionaryApplied = correction.personalDictionaryApplied,
                    ),
                    keepLimit = MAX_HISTORY_ITEMS,
                )
            }

            val latestUi = _uiState.value
            languageStore.saveDraft(
                text = latestUi.transcript,
                uncertainSpans = latestUi.uncertainSpans,
                glossaryApplied = latestUi.glossaryApplied,
                personalDictionaryApplied = latestUi.personalDictionaryApplied,
            )

            if (latestSnapshot.value.autoCopyEnabled) {
                clearUndoJob?.cancel()
                val fullTranscript = latestUi.transcript
                if (fullTranscript.isNotBlank()) {
                    _autoCopyEvents.tryEmit(fullTranscript)
                }
            }
        }
    }

    fun onAppBackgrounded() {
        stopDebugPlayback()
        if (recorder.isRecording || _uiState.value.micState == DictationMicState.LISTENING) {
            stopRecording(RecordingStopReason.BACKGROUNDED)
        } else {
            persistCurrentDraftIfReady()
        }
    }

    fun toggleDebugPlayback() {
        if (!BuildConfig.ENABLE_DEBUG_PLAYBACK) return
        val clip = _uiState.value.lastSavedClip ?: return
        if (_uiState.value.isDebugAudioPlaying) {
            stopDebugPlayback()
            return
        }

        _uiState.update { it.copy(isDebugAudioPlaying = true) }
        debugAudioPlayer.play(
            file = clip.file,
            onCompleted = {
                _uiState.update { it.copy(isDebugAudioPlaying = false) }
            },
            onError = {
                _uiState.update {
                    it.copy(
                        isDebugAudioPlaying = false,
                        statusNotice = appContext.getString(R.string.debug_playback_error),
                        isStatusError = true,
                    )
                }
            },
        )
    }

    fun stopDebugPlayback() {
        debugAudioPlayer.stop()
        if (_uiState.value.isDebugAudioPlaying) {
            _uiState.update { it.copy(isDebugAudioPlaying = false) }
        }
    }

    fun onTranscriptChanged(updatedText: String) {
        clearUndoJob?.cancel()
        _uiState.update { current ->
            val adjustedSpans = if (updatedText == current.transcript) {
                current.uncertainSpans
            } else {
                adjustSpansForManualEdit(
                    oldText = current.transcript,
                    newText = updatedText,
                    oldSpans = current.uncertainSpans,
                )
            }
            current.copy(
                transcript = updatedText,
                isPlaceholderSample = false,
                uncertainSpans = adjustedSpans,
                pendingClearUndo = null,
            )
        }
    }

    private fun adjustSpansForManualEdit(
        oldText: String,
        newText: String,
        oldSpans: List<UncertainSpan>,
    ): List<UncertainSpan> {
        if (oldSpans.isEmpty() || newText.isEmpty()) return emptyList()
        val minLen = minOf(oldText.length, newText.length)
        var prefix = 0
        while (prefix < minLen && oldText[prefix] == newText[prefix]) {
            prefix++
        }
        var suffix = 0
        while (
            suffix < (minLen - prefix) &&
            oldText[oldText.length - 1 - suffix] == newText[newText.length - 1 - suffix]
        ) {
            suffix++
        }
        val oldEnd = oldText.length - suffix
        val newReplacementLen = newText.length - prefix - suffix
        return shiftSpansAfterReplacement(
            spans = oldSpans,
            replacedStart = prefix,
            replacedEndExclusive = oldEnd,
            replacementLength = newReplacementLen,
        )
    }

    fun onEngineSelected(engine: TranscriptionEngineType) {
        viewModelScope.launch {
            languageStore.setEngine(engine)
        }
    }

    fun onAccentProfileSelected(profile: AccentProfile) {
        viewModelScope.launch {
            languageStore.setAccentProfile(profile)
        }
    }

    fun onAutoCopyChanged(enabled: Boolean) {
        viewModelScope.launch {
            languageStore.setAutoCopyEnabled(enabled)
        }
    }

    fun onToggleAccentProfile() {
        val next = when (_uiState.value.accentProfile) {
            AccentProfile.GENERAL_NZ -> AccentProfile.SOUTHLAND_OTAGO
            AccentProfile.SOUTHLAND_OTAGO -> AccentProfile.GENERAL_NZ
        }
        onAccentProfileSelected(next)
    }

    fun toggleGlossaryEntry(entry: GlossaryEntry, enabled: Boolean) {
        viewModelScope.launch {
            if (entry.isBuiltIn) {
                languageStore.setBuiltInGlossaryEnabled(entry.id, enabled)
            } else {
                languageStore.setCustomGlossaryEnabled(entry.id, enabled)
            }
        }
    }

    fun addCustomGlossaryEntry(term: String, category: GlossaryCategory, soundsLike: String?) {
        viewModelScope.launch {
            languageStore.addCustomGlossaryEntry(term, category, soundsLike)
        }
    }

    fun deleteCustomGlossaryEntry(entry: GlossaryEntry) {
        if (entry.isBuiltIn) return
        viewModelScope.launch {
            languageStore.deleteCustomGlossaryEntry(entry.id)
        }
    }

    fun upsertPersonalDictionaryEntry(
        id: String?,
        misheard: String,
        replacement: String,
        soundsLike: String?,
    ) {
        viewModelScope.launch {
            languageStore.upsertPersonalDictionaryEntry(id, misheard, replacement, soundsLike)
        }
    }

    fun togglePersonalDictionaryEntry(entry: PersonalDictionaryEntry, enabled: Boolean) {
        viewModelScope.launch {
            languageStore.setPersonalDictionaryEnabled(entry.id, enabled)
        }
    }

    fun deletePersonalDictionaryEntry(entry: PersonalDictionaryEntry) {
        viewModelScope.launch {
            languageStore.deletePersonalDictionaryEntry(entry.id)
        }
    }

    fun reopenHistoryRecord(record: TranscriptHistoryRecord) {
        clearUndoJob?.cancel()
        _uiState.update { current ->
            current.copy(
                transcript = record.text,
                isPlaceholderSample = false,
                uncertainSpans = emptyList(),
                lastConfidence = null,
                glossaryApplied = record.glossaryApplied,
                personalDictionaryApplied = record.personalDictionaryApplied,
                appliedCorrections = emptyList(),
                activeWordTarget = null,
                recentCorrections = emptyList(),
                pendingClearUndo = null,
                isCardVisible = true,
                statusNotice = appContext.getString(R.string.history_reopened_notice),
                isStatusError = false,
            )
        }
        viewModelScope.launch {
            languageStore.saveDraft(
                text = record.text,
                uncertainSpans = emptyList(),
                glossaryApplied = record.glossaryApplied,
                personalDictionaryApplied = record.personalDictionaryApplied,
            )
        }
    }

    fun deleteHistoryRecord(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            historyDao.deleteById(id)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            historyDao.deleteAll()
        }
    }

    private fun persistCurrentDraftIfReady() {
        val snapshot = _uiState.value
        if (snapshot.isPlaceholderSample) return
        draftSaveJob?.cancel()
        draftSaveJob = viewModelScope.launch {
            languageStore.saveDraft(
                text = snapshot.transcript,
                uncertainSpans = snapshot.uncertainSpans,
                glossaryApplied = snapshot.glossaryApplied,
                personalDictionaryApplied = snapshot.personalDictionaryApplied,
            )
        }
    }

    fun closeCard() {
        val wasListening = recorder.isRecording || _uiState.value.micState == DictationMicState.LISTENING
        if (wasListening) {
            stopRecording(RecordingStopReason.USER_STOPPED)
        } else {
            persistCurrentDraftIfReady()
        }
        stopDebugPlayback()
        _uiState.update { it.copy(isCardVisible = false, activeWordTarget = null) }
    }

    fun openCard() {
        viewModelScope.launch {
            draftSaveJob?.join()
            val draft = languageStore.readLatestDraft()
            _uiState.update { current ->
                if (draft.hasSavedDraft && current.micState == DictationMicState.IDLE && !current.isPlaceholderSample) {
                    current.copy(
                        isCardVisible = true,
                        transcript = draft.text,
                        uncertainSpans = draft.uncertainSpans,
                        glossaryApplied = draft.glossaryApplied,
                        personalDictionaryApplied = draft.personalDictionaryApplied,
                    )
                } else {
                    current.copy(isCardVisible = true)
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        clearUndoJob?.cancel()
        networkObserver.unregister()
        recorder.releaseImmediately()
        debugAudioPlayer.stop()
    }

    private companion object {
        const val PREFS_NAME = "kiwi_voice_prefs"
        const val KEY_MIC_PERMISSION_REQUESTED = "mic_permission_requested"
        const val MAX_RECENT_CORRECTIONS = 6
        const val MAX_HISTORY_ITEMS = 50
        const val CLEAR_UNDO_TIMEOUT_MS = 5_000L
    }
}
