package nz.kiwivoicepad.evaluation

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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import nz.kiwivoicepad.R
import nz.kiwivoicepad.domain.model.DictationMicState
import nz.kiwivoicepad.domain.model.UncertainSpan
import nz.kiwivoicepad.ui.components.ConfidenceText
import nz.kiwivoicepad.ui.components.DictationCard
import nz.kiwivoicepad.ui.components.MicPermissionDeniedDialog
import nz.kiwivoicepad.ui.components.MicPermissionRationaleDialog
import nz.kiwivoicepad.ui.components.WaveformIndicator
import nz.kiwivoicepad.ui.dictation.MicPermissionDialogState
import nz.kiwivoicepad.ui.theme.KiwiVoicePadTheme
import nz.kiwivoicepad.ui.theme.KiwiVoiceTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccuracyLabScreen(
    uiState: AccuracyLabUiState,
    hasRequestedMicPermissionBefore: () -> Boolean = { false },
    onMarkMicPermissionRequested: () -> Unit = {},
    onShowPermissionRationale: () -> Unit = {},
    onShowPermissionPermanentlyDenied: () -> Unit = {},
    onDismissPermissionDialog: () -> Unit = {},
    onBackClick: () -> Unit,
    onSelectSubgroup: (AccuracySubgroup) -> Unit = {},
    onDraftReferenceChanged: (String) -> Unit = {},
    onUseStarterPrompt: () -> Unit = {},
    onStartRecording: () -> Unit = {},
    onStopRecording: () -> Unit = {},
    onRetryTranscription: () -> Unit = {},
    onAppBackgrounded: () -> Unit = {},
    onSelectSample: (String) -> Unit = {},
    onUpdateSampleReferenceText: (String, String) -> Unit = { _, _ -> },
    onUpdateSampleSubgroup: (String, AccuracySubgroup) -> Unit = { _, _ -> },
    onDeleteSample: (String) -> Unit = {},
    onClearAllSamples: () -> Unit = {},
    onExportCsvClick: () -> Unit = {},
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val extendedColors = KiwiVoiceTheme.extendedColors
    val scrollState = rememberScrollState()
    var showClearDialog by remember { mutableStateOf(false) }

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

    val handleRecordClick = {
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
                        shouldShowRationale -> onShowPermissionRationale()
                        hasRequestedMicPermissionBefore() -> onShowPermissionPermanentlyDenied()
                        else -> {
                            onMarkMicPermissionRequested()
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                }
            }
        }
    }

    when (uiState.permissionDialog) {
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

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(text = stringResource(R.string.accuracy_lab_clear_dialog_title)) },
            text = { Text(text = stringResource(R.string.accuracy_lab_clear_dialog_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        onClearAllSamples()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.accuracy_lab_clear_all),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(text = stringResource(R.string.mic_permission_cancel))
                }
            },
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(extendedColors.scrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onBackClick,
            )
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        DictationCard(maxWidth = 520.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = stringResource(R.string.accuracy_lab_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = stringResource(R.string.accuracy_lab_debug_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 580.dp)
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 1. Subgroup selection & recording control
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.accuracy_lab_subgroup_label),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            TextButton(
                                onClick = onUseStarterPrompt,
                                enabled = uiState.micState == DictationMicState.IDLE,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(text = stringResource(R.string.accuracy_lab_use_starter_prompt))
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            AccuracySubgroup.entries.forEach { subgroup ->
                                FilterChip(
                                    selected = uiState.selectedSubgroup == subgroup,
                                    onClick = { onSelectSubgroup(subgroup) },
                                    enabled = uiState.micState == DictationMicState.IDLE,
                                    label = { Text(text = subgroupLabel(subgroup)) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                            }
                        }

                        OutlinedTextField(
                            value = uiState.draftReferenceText,
                            onValueChange = onDraftReferenceChanged,
                            enabled = uiState.micState != DictationMicState.PROCESSING,
                            label = { Text(text = stringResource(R.string.accuracy_lab_prompt_label)) },
                            placeholder = {
                                Text(text = stringResource(R.string.accuracy_lab_reference_placeholder))
                            },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (uiState.micState == DictationMicState.LISTENING) {
                            WaveformIndicator(
                                levels = uiState.audioLevels,
                                micState = uiState.micState,
                                modifier = Modifier.align(Alignment.CenterHorizontally),
                            )
                        }

                        Button(
                            onClick = handleRecordClick,
                            enabled = uiState.micState != DictationMicState.PROCESSING,
                            colors = if (uiState.micState == DictationMicState.LISTENING) {
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                )
                            } else {
                                ButtonDefaults.buttonColors()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            when (uiState.micState) {
                                DictationMicState.IDLE -> {
                                    Icon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(text = stringResource(R.string.accuracy_lab_record_sample))
                                }

                                DictationMicState.LISTENING -> {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(
                                            R.string.accuracy_lab_stop_and_transcribe,
                                            uiState.formattedTimer,
                                        ),
                                    )
                                }

                                DictationMicState.PROCESSING -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(text = stringResource(R.string.accuracy_lab_transcribing))
                                }
                            }
                        }

                        if (!uiState.statusNotice.isNullOrBlank()) {
                            Text(
                                text = uiState.statusNotice,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.isStatusError) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        if (uiState.canRetryTranscription) {
                            OutlinedButton(
                                onClick = onRetryTranscription,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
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

                // 2. Side-by-side Raw vs Corrected comparison for active sample
                val activeSample = uiState.activeSample
                if (activeSample != null) {
                    val sampleMetrics = uiState.analytics.sampleMetricsById[activeSample.id]
                    SideBySideComparisonSection(
                        sample = activeSample,
                        metrics = sampleMetrics,
                        onReferenceChanged = { updated ->
                            onUpdateSampleReferenceText(activeSample.id, updated)
                        },
                        onSubgroupChanged = { subgroup ->
                            onUpdateSampleSubgroup(activeSample.id, subgroup)
                        },
                    )
                }

                // 3. Subgroup WER summary (always reported separately, never one aggregate score)
                SubgroupSummarySection(summaries = uiState.analytics.subgroupSummaries)

                // 4. Worst-performing words & most frequent substitution patterns
                ErrorPatternsSection(
                    worstWords = uiState.analytics.worstWords,
                    frequentSubstitutions = uiState.analytics.frequentSubstitutions,
                )

                // 5. Saved samples list & CSV export
                SavedSamplesSection(
                    samples = uiState.samples,
                    activeSampleId = activeSample?.id,
                    sampleMetricsById = uiState.analytics.sampleMetricsById,
                    onSelectSample = onSelectSample,
                    onDeleteSample = onDeleteSample,
                    onExportCsvClick = onExportCsvClick,
                    onClearAllClick = { showClearDialog = true },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SideBySideComparisonSection(
    sample: AccuracyLabSample,
    metrics: SampleWerMetrics?,
    onReferenceChanged: (String) -> Unit,
    onSubgroupChanged: (AccuracySubgroup) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.accuracy_lab_side_by_side_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(
                        R.string.accuracy_lab_sample_meta,
                        subgroupLabel(sample.subgroup),
                        sample.durationSeconds,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            OutlinedTextField(
                value = sample.referenceText,
                onValueChange = onReferenceChanged,
                label = { Text(text = stringResource(R.string.accuracy_lab_prompt_label)) },
                placeholder = {
                    Text(text = stringResource(R.string.accuracy_lab_reference_placeholder))
                },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ComparisonPane(
                    label = stringResource(R.string.accuracy_lab_raw_label),
                    text = sample.rawTranscript,
                    uncertainSpans = sample.rawUncertainSpans,
                    werPercent = metrics?.rawWerPercent,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
                ComparisonPane(
                    label = stringResource(R.string.accuracy_lab_corrected_label),
                    text = sample.correctedTranscript,
                    uncertainSpans = sample.correctedUncertainSpans,
                    werPercent = metrics?.correctedWerPercent,
                    highlightBorder = sample.rawTranscript != sample.correctedTranscript,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }

            if (metrics == null || !metrics.isEvaluated) {
                Text(
                    text = stringResource(R.string.accuracy_lab_sample_needs_ref),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                text = stringResource(R.string.accuracy_lab_retag_subgroup_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AccuracySubgroup.entries.forEach { subgroup ->
                    FilterChip(
                        selected = sample.subgroup == subgroup,
                        onClick = { onSubgroupChanged(subgroup) },
                        label = { Text(text = subgroupLabel(subgroup)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ComparisonPane(
    label: String,
    text: String,
    uncertainSpans: List<UncertainSpan>,
    werPercent: Float?,
    modifier: Modifier = Modifier,
    highlightBorder: Boolean = false,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (highlightBorder) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (highlightBorder) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                if (werPercent != null) {
                    Text(
                        text = stringResource(R.string.accuracy_lab_sample_wer_badge, werPercent),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            ConfidenceText(
                text = text,
                uncertainSpans = uncertainSpans,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun SubgroupSummarySection(
    summaries: List<SubgroupEvaluationSummary>,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.accuracy_lab_wer_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.accuracy_lab_wer_separate_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            summaries.forEachIndexed { index, summary ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = subgroupLabel(summary.subgroup),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        val countLabel = when {
                            summary.sampleCount == 0 -> stringResource(R.string.accuracy_lab_subgroup_counts_zero)
                            summary.evaluatedSampleCount == 0 && summary.sampleCount == 1 ->
                                stringResource(R.string.accuracy_lab_subgroup_counts_unevaluated_one)
                            summary.evaluatedSampleCount == 0 ->
                                stringResource(
                                    R.string.accuracy_lab_subgroup_counts_unevaluated_other,
                                    summary.sampleCount,
                                )
                            summary.sampleCount == 1 ->
                                stringResource(
                                    R.string.accuracy_lab_subgroup_counts_one,
                                    summary.totalReferenceWords,
                                )
                            else ->
                                stringResource(
                                    R.string.accuracy_lab_subgroup_counts_other,
                                    summary.sampleCount,
                                    summary.totalReferenceWords,
                                )
                        }
                        Text(
                            text = countLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    val werText = if (summary.rawWerPercent != null && summary.wordErrorRatePercent != null) {
                        stringResource(
                            R.string.accuracy_lab_wer_progression,
                            summary.rawWerPercent,
                            summary.wordErrorRatePercent,
                        )
                    } else {
                        stringResource(R.string.accuracy_lab_wer_placeholder)
                    }
                    Text(
                        text = werText,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (summary.wordErrorRatePercent != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ErrorPatternsSection(
    worstWords: List<WordErrorStat>,
    frequentSubstitutions: List<SubstitutionPattern>,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.accuracy_lab_worst_words_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (worstWords.isEmpty()) {
                Text(
                    text = stringResource(R.string.accuracy_lab_worst_words_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                worstWords.forEachIndexed { index, stat ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stat.referenceWord,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(
                                R.string.accuracy_lab_worst_word_stat,
                                stat.errorCount,
                                stat.totalCount,
                                stat.errorRatePercent,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Text(
                text = stringResource(R.string.accuracy_lab_substitutions_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (frequentSubstitutions.isEmpty()) {
                Text(
                    text = stringResource(R.string.accuracy_lab_substitutions_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                frequentSubstitutions.forEachIndexed { index, sub ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(
                                R.string.accuracy_lab_substitution_arrow,
                                sub.expectedWord,
                                sub.actualWord,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(
                                R.string.accuracy_lab_substitution_count,
                                sub.count,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedSamplesSection(
    samples: List<AccuracyLabSample>,
    activeSampleId: String?,
    sampleMetricsById: Map<String, SampleWerMetrics>,
    onSelectSample: (String) -> Unit,
    onDeleteSample: (String) -> Unit,
    onExportCsvClick: () -> Unit,
    onClearAllClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.accuracy_lab_samples_title, samples.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = onExportCsvClick,
                        enabled = samples.isNotEmpty(),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = stringResource(R.string.accuracy_lab_export_csv))
                    }
                    if (samples.isNotEmpty()) {
                        TextButton(
                            onClick = onClearAllClick,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.accuracy_lab_clear_all),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            if (samples.isEmpty()) {
                Text(
                    text = stringResource(R.string.accuracy_lab_samples_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                samples.forEach { sample ->
                    val isSelected = sample.id == activeSampleId
                    val metrics = sampleMetricsById[sample.id]
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectSample(sample.id) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = subgroupLabel(sample.subgroup),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    val werBadge = if (metrics?.rawWerPercent != null && metrics.correctedWerPercent != null) {
                                        stringResource(
                                            R.string.accuracy_lab_wer_progression,
                                            metrics.rawWerPercent,
                                            metrics.correctedWerPercent,
                                        )
                                    } else {
                                        stringResource(R.string.accuracy_lab_wer_placeholder)
                                    }
                                    Text(
                                        text = werBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                Text(
                                    text = sample.correctedTranscript,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            IconButton(onClick = { onDeleteSample(sample.id) }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.cd_delete_accuracy_sample),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun subgroupLabel(subgroup: AccuracySubgroup): String {
    return when (subgroup) {
        AccuracySubgroup.GENERAL_NZ -> stringResource(R.string.subgroup_general_nz)
        AccuracySubgroup.SOUTHLAND_OTAGO -> stringResource(R.string.subgroup_southland_otago)
        AccuracySubgroup.MAORI_CONTENT -> stringResource(R.string.subgroup_maori_content)
        AccuracySubgroup.NOISY_AUDIO -> stringResource(R.string.subgroup_noisy_audio)
        AccuracySubgroup.OLDER_SPEAKERS -> stringResource(R.string.subgroup_older_speakers)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Preview(showBackground = true, backgroundColor = 0xFF8C867A, name = "Accuracy Lab Light")
@Composable
private fun AccuracyLabPreview() {
    val sample = AccuracyLabSample(
        id = "preview_1",
        createdAtEpochMs = 1_700_000_000_000L,
        subgroup = AccuracySubgroup.SOUTHLAND_OTAGO,
        referenceText = "The nurse works near Invercargill and Ōtautahi.",
        rawTranscript = "The nuss works near Invercargill and Otautahi.",
        correctedTranscript = "The nuss works near Invercargill and Ōtautahi.",
        durationSeconds = 4.2f,
    )
    KiwiVoicePadTheme(darkTheme = false) {
        AccuracyLabScreen(
            uiState = AccuracyLabUiState(
                selectedSubgroup = AccuracySubgroup.SOUTHLAND_OTAGO,
                samples = listOf(sample),
                selectedSampleId = sample.id,
                analytics = WerCalculator.analyze(listOf(sample)),
            ),
            onBackClick = {},
        )
    }
}
