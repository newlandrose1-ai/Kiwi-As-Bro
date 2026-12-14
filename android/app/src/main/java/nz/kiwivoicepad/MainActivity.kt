package nz.kiwivoicepad

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import nz.kiwivoicepad.evaluation.AccuracyLabScreen
import nz.kiwivoicepad.evaluation.AccuracyLabViewModel
import nz.kiwivoicepad.settings.GlossaryManagerScreen
import nz.kiwivoicepad.settings.PersonalDictionaryScreen
import nz.kiwivoicepad.settings.SettingsScreen
import nz.kiwivoicepad.ui.dictation.DictationPopupScreen
import nz.kiwivoicepad.ui.dictation.DictationViewModel
import nz.kiwivoicepad.ui.history.HistoryScreen
import nz.kiwivoicepad.ui.theme.KiwiVoicePadTheme

private enum class FoundationDestination {
    DICTATION,
    HISTORY,
    SETTINGS,
    GLOSSARY_MANAGER,
    PERSONAL_DICTIONARY,
    ACCURACY_LAB,
}

class MainActivity : ComponentActivity() {

    private val viewModel: DictationViewModel by viewModels()
    private var widgetLaunchSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handleWidgetLaunchIntent(intent)
        }

        setContent {
            val dictationState by viewModel.uiState.collectAsStateWithLifecycle()
            val settingsState by viewModel.settingsUiState.collectAsStateWithLifecycle()
            val historyRecords by viewModel.historyRecords.collectAsStateWithLifecycle()
            val glossaryEntries by viewModel.glossaryEntries.collectAsStateWithLifecycle()
            val dictionaryEntries by viewModel.personalDictionaryEntries.collectAsStateWithLifecycle()
            var destination by rememberSaveable { mutableStateOf(FoundationDestination.DICTATION) }
            val haptic = LocalHapticFeedback.current

            LaunchedEffect(widgetLaunchSignal) {
                if (widgetLaunchSignal > 0) {
                    destination = FoundationDestination.DICTATION
                    viewModel.openCard()
                }
            }

            val copyTranscriptToClipboard: (String, Int) -> Unit = { textToCopy, toastResId ->
                if (textToCopy.isNotBlank()) {
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(
                        ClipData.newPlainText(getString(R.string.app_name), textToCopy),
                    )
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    Toast.makeText(this, getString(toastResId), Toast.LENGTH_SHORT).show()
                }
            }

            LaunchedEffect(Unit) {
                viewModel.autoCopyEvents.collect { transcript ->
                    copyTranscriptToClipboard(transcript, R.string.toast_auto_copied_to_clipboard)
                }
            }

            BackHandler(
                enabled = destination != FoundationDestination.DICTATION || dictationState.isCardVisible,
            ) {
                when (destination) {
                    FoundationDestination.ACCURACY_LAB,
                    FoundationDestination.GLOSSARY_MANAGER,
                    FoundationDestination.PERSONAL_DICTIONARY -> {
                        destination = FoundationDestination.SETTINGS
                    }
                    FoundationDestination.SETTINGS,
                    FoundationDestination.HISTORY -> {
                        destination = FoundationDestination.DICTATION
                    }
                    FoundationDestination.DICTATION -> {
                        viewModel.closeCard()
                    }
                }
            }

            KiwiVoicePadTheme {
                when (destination) {
                    FoundationDestination.DICTATION -> {
                        DictationPopupScreen(
                            uiState = dictationState,
                            hasRequestedMicPermissionBefore = viewModel::hasRequestedMicPermissionBefore,
                            onMarkMicPermissionRequested = viewModel::markMicPermissionRequested,
                            onShowFirstRunPermissionExplanation = viewModel::showFirstRunPermissionExplanation,
                            onShowPermissionRationale = viewModel::showPermissionRationale,
                            onShowPermissionPermanentlyDenied = viewModel::showPermissionPermanentlyDenied,
                            onDismissPermissionDialog = viewModel::dismissPermissionDialog,
                            onStartRecording = viewModel::startRecording,
                            onStopRecording = { viewModel.stopRecording() },
                            onRetryTranscription = viewModel::retryTranscription,
                            onAppBackgrounded = viewModel::onAppBackgrounded,
                            onToggleDebugPlayback = viewModel::toggleDebugPlayback,
                            onTranscriptChanged = viewModel::onTranscriptChanged,
                            onWordCorrectionRequested = viewModel::openWordCorrection,
                            onDismissWordCorrection = viewModel::dismissWordCorrection,
                            onFindExistingDictionaryEntry = viewModel::findMatchingPersonalDictionaryEntry,
                            onKeepUncertainWord = viewModel::keepUncertainWord,
                            onReplaceOnce = viewModel::applyReplaceOnce,
                            onAlwaysReplace = viewModel::applyAlwaysReplace,
                            onUndoRecentCorrection = viewModel::undoRecentCorrection,
                            onUndoClearClick = viewModel::undoClearTranscript,
                            onSimulateLowConfidence = viewModel::simulateLowConfidenceSample,
                            onAccentChipClick = viewModel::onToggleAccentProfile,
                            onHistoryClick = {
                                destination = FoundationDestination.HISTORY
                            },
                            onSettingsClick = {
                                destination = FoundationDestination.SETTINGS
                            },
                            onCloseClick = viewModel::closeCard,
                            onReopenClick = viewModel::openCard,
                            onPasteClick = {
                                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clip = clipboard?.primaryClip
                                val pasted = if (clip != null && clip.itemCount > 0) {
                                    clip.getItemAt(0).coerceToText(this)?.toString().orEmpty()
                                } else {
                                    ""
                                }
                                if (pasted.isBlank()) {
                                    Toast.makeText(
                                        this,
                                        getString(R.string.toast_clipboard_empty),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                } else {
                                    viewModel.pasteText(pasted)
                                }
                            },
                            onClearClick = viewModel::clearTranscript,
                            onCopyClick = {
                                copyTranscriptToClipboard(
                                    dictationState.transcript,
                                    R.string.toast_copied_to_clipboard,
                                )
                            },
                            onShareClick = {
                                val textToShare = dictationState.transcript
                                if (textToShare.isNotBlank()) {
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, textToShare)
                                    }
                                    val chooser = Intent.createChooser(
                                        sendIntent,
                                        getString(R.string.share_transcript_chooser),
                                    )
                                    try {
                                        startActivity(chooser)
                                    } catch (_: ActivityNotFoundException) {
                                        Toast.makeText(
                                            this,
                                            getString(R.string.toast_share_unavailable),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                }
                            },
                        )
                    }

                    FoundationDestination.HISTORY -> {
                        HistoryScreen(
                            records = historyRecords,
                            onBackClick = {
                                destination = FoundationDestination.DICTATION
                            },
                            onSelectRecord = { record ->
                                viewModel.reopenHistoryRecord(record)
                                destination = FoundationDestination.DICTATION
                            },
                            onDeleteRecord = viewModel::deleteHistoryRecord,
                            onClearAll = viewModel::clearAllHistory,
                        )
                    }

                    FoundationDestination.SETTINGS -> {
                        SettingsScreen(
                            uiState = settingsState,
                            showAccuracyLab = BuildConfig.ENABLE_ACCURACY_LAB,
                            onBackClick = {
                                destination = FoundationDestination.DICTATION
                            },
                            onEngineSelected = viewModel::onEngineSelected,
                            onAccentProfileSelected = viewModel::onAccentProfileSelected,
                            onAutoCopyChanged = viewModel::onAutoCopyChanged,
                            onHistoryClick = {
                                destination = FoundationDestination.HISTORY
                            },
                            onGlossaryClick = {
                                destination = FoundationDestination.GLOSSARY_MANAGER
                            },
                            onPersonalDictionaryClick = {
                                destination = FoundationDestination.PERSONAL_DICTIONARY
                            },
                            onAccuracyLabClick = {
                                if (BuildConfig.ENABLE_ACCURACY_LAB) {
                                    destination = FoundationDestination.ACCURACY_LAB
                                }
                            },
                        )
                    }

                    FoundationDestination.GLOSSARY_MANAGER -> {
                        GlossaryManagerScreen(
                            entries = glossaryEntries,
                            onBackClick = {
                                destination = FoundationDestination.SETTINGS
                            },
                            onToggleEntry = viewModel::toggleGlossaryEntry,
                            onAddEntry = viewModel::addCustomGlossaryEntry,
                            onDeleteCustomEntry = viewModel::deleteCustomGlossaryEntry,
                        )
                    }

                    FoundationDestination.PERSONAL_DICTIONARY -> {
                        PersonalDictionaryScreen(
                            entries = dictionaryEntries,
                            onBackClick = {
                                destination = FoundationDestination.SETTINGS
                            },
                            onUpsertEntry = viewModel::upsertPersonalDictionaryEntry,
                            onToggleEntry = viewModel::togglePersonalDictionaryEntry,
                            onDeleteEntry = viewModel::deletePersonalDictionaryEntry,
                        )
                    }

                    FoundationDestination.ACCURACY_LAB -> {
                        if (BuildConfig.ENABLE_ACCURACY_LAB) {
                            val labViewModel: AccuracyLabViewModel = viewModel()
                            val labState by labViewModel.uiState.collectAsStateWithLifecycle()

                            AccuracyLabScreen(
                                uiState = labState,
                                hasRequestedMicPermissionBefore = labViewModel::hasRequestedMicPermissionBefore,
                                onMarkMicPermissionRequested = labViewModel::markMicPermissionRequested,
                                onShowPermissionRationale = labViewModel::showPermissionRationale,
                                onShowPermissionPermanentlyDenied = labViewModel::showPermissionPermanentlyDenied,
                                onDismissPermissionDialog = labViewModel::dismissPermissionDialog,
                                onBackClick = {
                                    labViewModel.onAppBackgrounded()
                                    destination = FoundationDestination.SETTINGS
                                },
                                onSelectSubgroup = labViewModel::selectSubgroup,
                                onDraftReferenceChanged = labViewModel::updateDraftReferenceText,
                                onUseStarterPrompt = labViewModel::applyStarterPromptForSelectedSubgroup,
                                onStartRecording = labViewModel::startRecording,
                                onStopRecording = { labViewModel.stopRecording() },
                                onRetryTranscription = labViewModel::retryTranscription,
                                onAppBackgrounded = labViewModel::onAppBackgrounded,
                                onSelectSample = labViewModel::selectSample,
                                onUpdateSampleReferenceText = labViewModel::updateSampleReferenceText,
                                onUpdateSampleSubgroup = labViewModel::updateSampleSubgroup,
                                onDeleteSample = labViewModel::deleteSample,
                                onClearAllSamples = labViewModel::clearAllSamples,
                                onExportCsvClick = {
                                    labViewModel.prepareCsvExport { csvFile, csvText ->
                                        val exportUri = FileProvider.getUriForFile(
                                            this,
                                            "${packageName}.fileprovider",
                                            csvFile,
                                        )
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/csv"
                                            putExtra(Intent.EXTRA_STREAM, exportUri)
                                            putExtra(Intent.EXTRA_SUBJECT, csvFile.name)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        val chooser = Intent.createChooser(
                                            shareIntent,
                                            getString(R.string.accuracy_lab_export_chooser),
                                        )
                                        try {
                                            startActivity(chooser)
                                        } catch (_: ActivityNotFoundException) {
                                            copyTranscriptToClipboard(
                                                csvText,
                                                R.string.accuracy_lab_export_copied_fallback,
                                            )
                                        }
                                    }
                                },
                            )
                        } else {
                            destination = FoundationDestination.SETTINGS
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetLaunchIntent(intent)
    }

    private fun handleWidgetLaunchIntent(intent: Intent?) {
        val openedFromWidget = intent?.let {
            it.getBooleanExtra(EXTRA_OPEN_DICTATION_CARD, false) ||
                it.action == ACTION_OPEN_DICTATION_FROM_WIDGET
        } == true

        if (openedFromWidget) {
            intent?.removeExtra(EXTRA_OPEN_DICTATION_CARD)
            viewModel.openCard()
            widgetLaunchSignal++
        }
    }

    companion object {
        const val ACTION_OPEN_DICTATION_FROM_WIDGET = "nz.kiwivoicepad.action.OPEN_DICTATION_FROM_WIDGET"
        const val EXTRA_OPEN_DICTATION_CARD = "nz.kiwivoicepad.extra.OPEN_DICTATION_CARD"

        fun createWidgetLaunchIntent(context: Context): Intent {
            return Intent(context, MainActivity::class.java).apply {
                action = ACTION_OPEN_DICTATION_FROM_WIDGET
                putExtra(EXTRA_OPEN_DICTATION_CARD, true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        }
    }
}
