package nz.kiwivoicepad.ui.dictation

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import nz.kiwivoicepad.BuildConfig
import nz.kiwivoicepad.R
import nz.kiwivoicepad.domain.model.AccentProfile
import nz.kiwivoicepad.domain.model.DictationMicState
import nz.kiwivoicepad.ui.components.AccentProfileChip
import nz.kiwivoicepad.ui.components.ActionRow
import nz.kiwivoicepad.ui.components.DebugPlaybackBar
import nz.kiwivoicepad.ui.components.DictationCard
import nz.kiwivoicepad.ui.components.MicButton
import nz.kiwivoicepad.ui.components.MicPermissionDeniedDialog
import nz.kiwivoicepad.ui.components.MicPermissionFirstRunDialog
import nz.kiwivoicepad.ui.components.MicPermissionRationaleDialog
import nz.kiwivoicepad.ui.components.TranscriptField
import nz.kiwivoicepad.ui.components.WaveformIndicator
import nz.kiwivoicepad.ui.theme.KiwiVoicePadTheme
import nz.kiwivoicepad.ui.theme.KiwiVoiceTheme

@Composable
fun DictationPopupScreen(
    uiState: DictationUiState,
    hasRequestedMicPermissionBefore: () -> Boolean = { false },
    onMarkMicPermissionRequested: () -> Unit = {},
    onShowFirstRunPermissionExplanation: () -> Unit = {},
    onShowPermissionRationale: () -> Unit = {},
    onShowPermissionPermanentlyDenied: () -> Unit = {},
    onDismissPermissionDialog: () -> Unit = {},
    onStartRecording: () -> Unit = {},
    onStopRecording: () -> Unit = {},
    onRetryTranscription: () -> Unit = {},
    onAppBackgrounded: () -> Unit = {},
    onToggleDebugPlayback: () -> Unit = {},
    onTranscriptChanged: (String) -> Unit,
    onWordCorrectionRequested: (nz.kiwivoicepad.ui.components.WordTarget) -> Unit = {},
    onDismissWordCorrection: () -> Unit = {},
    onFindExistingDictionaryEntry: (String) -> nz.kiwivoicepad.glossary.PersonalDictionaryEntry? = { null },
    onKeepUncertainWord: (nz.kiwivoicepad.ui.components.WordTarget) -> Unit = {},
    onReplaceOnce: (nz.kiwivoicepad.ui.components.WordTarget, String) -> Unit = { _, _ -> },
    onAlwaysReplace: (nz.kiwivoicepad.ui.components.WordTarget, String, String?) -> Unit = { _, _, _ -> },
    onUndoRecentCorrection: (RecentCorrectionHistoryItem) -> Unit = {},
    onUndoClearClick: () -> Unit = {},
    onSimulateLowConfidence: () -> Unit = {},
    onAccentChipClick: () -> Unit = {},
    onHistoryClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    onCloseClick: () -> Unit = {},
    onReopenClick: () -> Unit = {},
    onPasteClick: () -> Unit = {},
    onClearClick: () -> Unit = {},
    onCopyClick: () -> Unit = {},
    onShareClick: () -> Unit = {},
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val extendedColors = KiwiVoiceTheme.extendedColors

    DisposableEffect(lifecycleOwner, activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && activity?.isChangingConfigurations != true) {
                onAppBackgrounded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        onMarkMicPermissionRequested()
        if (granted) {
            onStartRecording()
        } else {
            val shouldShowRationale = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.RECORD_AUDIO,
                )
            if (!shouldShowRationale) {
                onShowPermissionPermanentlyDenied()
            }
        }
    }

    val handleMicClick = {
        when (uiState.micState) {
            DictationMicState.LISTENING -> onStopRecording()
            DictationMicState.PROCESSING -> Unit
            DictationMicState.IDLE -> {
                val hasPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED

                if (hasPermission) {
                    onStartRecording()
                } else {
                    val shouldShowRationale = activity != null &&
                        ActivityCompat.shouldShowRequestPermissionRationale(
                            activity,
                            Manifest.permission.RECORD_AUDIO,
                        )
                    when {
                        !hasRequestedMicPermissionBefore() -> onShowFirstRunPermissionExplanation()
                        shouldShowRationale -> onShowPermissionRationale()
                        else -> onShowPermissionPermanentlyDenied()
                    }
                }
            }
        }
    }

    when (uiState.permissionDialog) {
        MicPermissionDialogState.FIRST_RUN_EXPLANATION -> {
            MicPermissionFirstRunDialog(
                onContinue = {
                    onDismissPermissionDialog()
                    onMarkMicPermissionRequested()
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
                onDismiss = onDismissPermissionDialog,
            )
        }

        MicPermissionDialogState.RATIONALE -> {
            MicPermissionRationaleDialog(
                onAllow = {
                    onDismissPermissionDialog()
                    onMarkMicPermissionRequested()
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
                onDismiss = onDismissPermissionDialog,
            )
        }

        MicPermissionDialogState.PERMANENTLY_DENIED -> {
            MicPermissionDeniedDialog(
                onOpenSettings = {
                    onDismissPermissionDialog()
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                },
                onDismiss = onDismissPermissionDialog,
            )
        }

        MicPermissionDialogState.NONE -> Unit
    }

    val activeTarget = uiState.activeWordTarget
    if (activeTarget != null) {
        val isUncertainTarget = uiState.uncertainSpans.any { span ->
            activeTarget.start < span.endExclusive && activeTarget.endExclusive > span.start
        }
        nz.kiwivoicepad.ui.components.WordCorrectionSheet(
            target = activeTarget,
            isUncertainWord = isUncertainTarget,
            existingEntry = onFindExistingDictionaryEntry(activeTarget.word),
            onDismiss = onDismissWordCorrection,
            onKeepWord = onKeepUncertainWord,
            onReplaceOnce = onReplaceOnce,
            onAlwaysReplace = onAlwaysReplace,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(extendedColors.scrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (uiState.isCardVisible) onCloseClick()
                },
            )
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (uiState.isCardVisible) {
            DictationCard {
                PopupTitleRow(
                    accentProfile = uiState.accentProfile,
                    onAccentChipClick = onAccentChipClick,
                    onHistoryClick = onHistoryClick,
                    onSettingsClick = onSettingsClick,
                    onCloseClick = onCloseClick,
                )

                Spacer(modifier = Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (uiState.isInitialLoading || uiState.micState == DictationMicState.PROCESSING) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                        )
                        val progressLabel = uiState.processingMessage
                            ?: stringResource(R.string.progress_loading_saved_state)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = progressLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    TranscriptField(
                        transcript = uiState.transcript,
                        uncertainSpans = uiState.uncertainSpans,
                        confidence = uiState.lastConfidence,
                        glossaryApplied = uiState.glossaryApplied,
                        personalDictionaryApplied = uiState.personalDictionaryApplied,
                        wordCount = uiState.wordCount,
                        formattedTimer = uiState.formattedTimer,
                        isRecording = uiState.micState == DictationMicState.LISTENING,
                        onTranscriptChanged = onTranscriptChanged,
                        onWordCorrectionRequested = onWordCorrectionRequested,
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    WaveformIndicator(
                        levels = uiState.audioLevels,
                        micState = uiState.micState,
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    MicButton(
                        micState = uiState.micState,
                        onClick = handleMicClick,
                    )

                    if (!uiState.statusNotice.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = uiState.statusNotice,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (uiState.isStatusError) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }

                    if (uiState.canRetryTranscription) {
                        Spacer(modifier = Modifier.height(10.dp))
                        RetryTranscriptionBanner(
                            queuedCount = uiState.queuedRetryCount,
                            onRetryClick = onRetryTranscription,
                        )
                    }

                    if (uiState.pendingClearUndo != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        ClearUndoBanner(onUndoClick = onUndoClearClick)
                    }

                    if (uiState.recentCorrections.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        nz.kiwivoicepad.ui.components.RecentCorrectionsStrip(
                            items = uiState.recentCorrections,
                            onUndoClick = onUndoRecentCorrection,
                        )
                    }

                    if (BuildConfig.ENABLE_DEBUG_PLAYBACK && uiState.appliedCorrections.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        nz.kiwivoicepad.ui.components.DebugCorrectionLog(
                            corrections = uiState.appliedCorrections,
                        )
                    }

                    if (BuildConfig.ENABLE_DEBUG_PLAYBACK && uiState.lastSavedClip != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        DebugPlaybackBar(
                            clip = uiState.lastSavedClip,
                            isPlaying = uiState.isDebugAudioPlaying,
                            onTogglePlayback = onToggleDebugPlayback,
                        )
                    }

                    if (BuildConfig.ENABLE_DEBUG_PLAYBACK && uiState.micState == DictationMicState.IDLE) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onSimulateLowConfidence,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.debug_simulate_low_confidence),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Spacer(modifier = Modifier.height(6.dp))

                ActionRow(
                    hasText = uiState.transcript.isNotBlank(),
                    onPasteClick = onPasteClick,
                    onClearClick = onClearClick,
                    onCopyClick = onCopyClick,
                    onShareClick = onShareClick,
                )
            }
        } else {
            ClosedCardLauncher(onReopenClick = onReopenClick)
        }
    }
}

@Composable
private fun ClearUndoBanner(
    onUndoClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.clear_undo_message),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            androidx.compose.material3.TextButton(
                onClick = onUndoClick,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    text = stringResource(R.string.action_undo),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun RetryTranscriptionBanner(
    queuedCount: Int,
    onRetryClick: () -> Unit,
) {
    val retryCd = stringResource(R.string.cd_retry_transcription)
    val hintText = when {
        queuedCount == 1 -> stringResource(R.string.retry_queue_status_one)
        queuedCount > 1 -> stringResource(R.string.retry_queue_status_other, queuedCount)
        else -> stringResource(R.string.transcription_retry_hint)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = hintText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = onRetryClick,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = retryCd },
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.action_retry))
            }
        }
    }
}

@Composable
private fun PopupTitleRow(
    accentProfile: AccentProfile,
    onAccentChipClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onCloseClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            AccentProfileChip(
                accentProfile = accentProfile,
                onClick = onAccentChipClick,
            )
        }

        IconButton(onClick = onHistoryClick) {
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = stringResource(R.string.cd_history),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        IconButton(onClick = onSettingsClick) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = stringResource(R.string.cd_settings),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        IconButton(onClick = onCloseClick) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.cd_close),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ClosedCardLauncher(
    onReopenClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        shadowElevation = 10.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.card_closed_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onReopenClick,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(text = stringResource(R.string.reopen_card_button))
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Preview(showBackground = true, backgroundColor = 0xFF8C867A, name = "Light - Placeholder Transcript")
@Composable
private fun DictationPopupLightPreview() {
    KiwiVoicePadTheme(darkTheme = false) {
        DictationPopupScreen(
            uiState = DictationUiState.staticPlaceholder(
                sampleTranscript = "Kia ora, just popping down to Te Whanganui-a-Tara to grab some kai from New World before the southerly reaches Ōtautahi.",
                uncertainWord = "southerly",
            ).copy(lastConfidence = 0.92f),
            onTranscriptChanged = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF8C867A, name = "Light - Listening")
@Composable
private fun DictationPopupListeningPreview() {
    KiwiVoicePadTheme(darkTheme = false) {
        DictationPopupScreen(
            uiState = DictationUiState(
                transcript = "Heading out to Gore for work this morning…",
                accentProfile = AccentProfile.SOUTHLAND_OTAGO,
                micState = DictationMicState.LISTENING,
                elapsedSeconds = 7,
                audioLevels = listOf(
                    0.25f, 0.42f, 0.65f, 0.48f, 0.82f,
                    0.56f, 0.90f, 0.72f, 0.95f, 0.64f,
                    0.88f, 0.70f, 0.92f, 0.50f, 0.76f,
                    0.44f, 0.62f, 0.36f, 0.24f,
                ),
            ),
            onTranscriptChanged = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF20201E, name = "Dark - Processing")
@Composable
private fun DictationPopupDarkProcessingPreview() {
    KiwiVoicePadTheme(darkTheme = true) {
        DictationPopupScreen(
            uiState = DictationUiState.staticPlaceholder(
                sampleTranscript = "Kia ora, just popping down to Te Whanganui-a-Tara to grab some kai from New World before the southerly reaches Ōtautahi.",
                uncertainWord = "southerly",
            ).copy(micState = DictationMicState.PROCESSING),
            onTranscriptChanged = {},
        )
    }
}
