package nz.kiwivoicepad.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import nz.kiwivoicepad.R
import nz.kiwivoicepad.domain.model.AccentProfile
import nz.kiwivoicepad.domain.model.TranscriptHistoryRecord
import nz.kiwivoicepad.transcription.TranscriptionEngineType
import nz.kiwivoicepad.ui.components.DictationCard
import nz.kiwivoicepad.ui.theme.KiwiVoicePadTheme
import nz.kiwivoicepad.ui.theme.KiwiVoiceTheme

@Composable
fun HistoryScreen(
    records: List<TranscriptHistoryRecord>,
    onBackClick: () -> Unit,
    onSelectRecord: (TranscriptHistoryRecord) -> Unit,
    onDeleteRecord: (Long) -> Unit,
    onClearAll: () -> Unit,
) {
    val extendedColors = KiwiVoiceTheme.extendedColors
    var showClearDialog by remember { mutableStateOf(false) }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(text = stringResource(R.string.history_clear_dialog_title)) },
            text = { Text(text = stringResource(R.string.history_clear_dialog_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        onClearAll()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.history_clear_all),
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
            .padding(horizontal = 16.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        DictationCard(maxWidth = 480.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBackClick) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.history_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (records.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.history_subtitle_count, records.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TextButton(
                    onClick = { showClearDialog = true },
                    enabled = records.isNotEmpty(),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.history_clear_all),
                        color = if (records.isNotEmpty()) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                if (records.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.history_empty_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.history_empty_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 470.dp),
                    ) {
                        itemsIndexed(
                            items = records,
                            key = { _, item -> item.id },
                        ) { index, record ->
                            if (index > 0) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                            HistoryItemRow(
                                record = record,
                                onClick = { onSelectRecord(record) },
                                onDeleteClick = { onDeleteRecord(record.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryItemRow(
    record: TranscriptHistoryRecord,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val formattedTimestamp = remember(record.createdAtEpochMs) {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            .format(Date(record.createdAtEpochMs))
    }
    val engineLabel = when (record.engine) {
        TranscriptionEngineType.GEMINI -> stringResource(R.string.settings_engine_gemini_title)
        TranscriptionEngineType.NZ_WHISPER -> stringResource(R.string.settings_engine_whisper_title)
    }
    val accentLabel = when (record.accentProfile) {
        AccentProfile.GENERAL_NZ -> stringResource(R.string.accent_general_nz)
        AccentProfile.SOUTHLAND_OTAGO -> stringResource(R.string.accent_southland_otago)
    }
    val durationLabel = stringResource(R.string.history_duration_label, record.durationSeconds)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = record.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "$formattedTimestamp · $durationLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "$engineLabel · $accentLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (record.glossaryApplied || record.personalDictionaryApplied) {
                    LanguageLayerBadge(
                        glossaryApplied = record.glossaryApplied,
                        personalDictionaryApplied = record.personalDictionaryApplied,
                    )
                }
            }
        }

        IconButton(onClick = onDeleteClick) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = stringResource(R.string.history_delete_item_cd),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LanguageLayerBadge(
    glossaryApplied: Boolean,
    personalDictionaryApplied: Boolean,
) {
    val labelRes = when {
        glossaryApplied && personalDictionaryApplied -> R.string.badge_glossary_and_dictionary
        glossaryApplied -> R.string.badge_glossary
        else -> R.string.badge_dictionary
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(11.dp),
            )
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF8C867A, name = "History Light")
@Composable
private fun HistoryScreenPreview() {
    KiwiVoicePadTheme(darkTheme = false) {
        HistoryScreen(
            records = listOf(
                TranscriptHistoryRecord(
                    id = 1L,
                    createdAtEpochMs = 1765600000000L,
                    text = "Kia ora, heading down to Ōtautahi for fish and chips near New World.",
                    durationSeconds = 4.2f,
                    engine = TranscriptionEngineType.GEMINI,
                    accentProfile = AccentProfile.GENERAL_NZ,
                    glossaryApplied = true,
                    personalDictionaryApplied = true,
                ),
                TranscriptHistoryRecord(
                    id = 2L,
                    createdAtEpochMs = 1765595000000L,
                    text = "The nurse works on the third floor near Gore.",
                    durationSeconds = 3.1f,
                    engine = TranscriptionEngineType.GEMINI,
                    accentProfile = AccentProfile.SOUTHLAND_OTAGO,
                    glossaryApplied = false,
                    personalDictionaryApplied = false,
                ),
            ),
            onBackClick = {},
            onSelectRecord = {},
            onDeleteRecord = {},
            onClearAll = {},
        )
    }
}
