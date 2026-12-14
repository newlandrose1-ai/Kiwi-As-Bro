package nz.kiwivoicepad.settings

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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import nz.kiwivoicepad.R
import nz.kiwivoicepad.glossary.PersonalDictionaryEntry
import nz.kiwivoicepad.ui.components.DictationCard
import nz.kiwivoicepad.ui.theme.KiwiVoiceTheme

@Composable
fun PersonalDictionaryScreen(
    entries: List<PersonalDictionaryEntry>,
    onBackClick: () -> Unit,
    onUpsertEntry: (id: String?, misheard: String, replacement: String, soundsLike: String?) -> Unit,
    onToggleEntry: (PersonalDictionaryEntry, Boolean) -> Unit,
    onDeleteEntry: (PersonalDictionaryEntry) -> Unit,
) {
    val extendedColors = KiwiVoiceTheme.extendedColors
    var editingEntry by remember { mutableStateOf<PersonalDictionaryEntry?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    if (showAddDialog || editingEntry != null) {
        PersonalDictionaryEntryDialog(
            existing = editingEntry,
            onDismiss = {
                showAddDialog = false
                editingEntry = null
            },
            onSave = { misheard, replacement, soundsLike ->
                onUpsertEntry(editingEntry?.id, misheard, replacement, soundsLike)
                showAddDialog = false
                editingEntry = null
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
        DictationCard(maxWidth = 480.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBackClick) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                    )
                }
                Text(
                    text = stringResource(R.string.dictionary_manager_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                IconButton(onClick = { showAddDialog = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.cd_add_dictionary_entry),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                if (entries.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.dictionary_empty_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 440.dp),
                    ) {
                        items(
                            items = entries,
                            key = { it.id },
                        ) { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { editingEntry = entry }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (entry.misheard.isNotBlank()) {
                                            "${entry.misheard} → ${entry.replacement}"
                                        } else {
                                            entry.replacement
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (entry.enabled) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                    if (!entry.soundsLike.isNullOrBlank()) {
                                        Text(
                                            text = stringResource(
                                                R.string.glossary_sounds_like_prefix,
                                                entry.soundsLike,
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                IconButton(onClick = { onDeleteEntry(entry) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = stringResource(R.string.cd_delete_entry),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                val toggleCd = stringResource(
                                    R.string.cd_toggle_entry,
                                    entry.misheard.ifBlank { entry.replacement },
                                )
                                Switch(
                                    checked = entry.enabled,
                                    onCheckedChange = { enabled -> onToggleEntry(entry, enabled) },
                                    modifier = Modifier.semantics { contentDescription = toggleCd },
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonalDictionaryEntryDialog(
    existing: PersonalDictionaryEntry?,
    onDismiss: () -> Unit,
    onSave: (misheard: String, replacement: String, soundsLike: String?) -> Unit,
) {
    var misheard by remember(existing) { mutableStateOf(existing?.misheard.orEmpty()) }
    var replacement by remember(existing) { mutableStateOf(existing?.replacement.orEmpty()) }
    var soundsLike by remember(existing) { mutableStateOf(existing?.soundsLike.orEmpty()) }

    val canSave = replacement.trim().isNotEmpty() &&
        (misheard.trim().isNotEmpty() || soundsLike.trim().isNotEmpty())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (existing == null) R.string.dictionary_add_dialog_title
                    else R.string.dictionary_edit_dialog_title
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = misheard,
                    onValueChange = { misheard = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.dictionary_field_misheard_label)) },
                    placeholder = { Text(stringResource(R.string.dictionary_field_misheard_placeholder)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = replacement,
                    onValueChange = { replacement = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.dictionary_field_replacement_label)) },
                    placeholder = { Text(stringResource(R.string.dictionary_field_replacement_placeholder)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = soundsLike,
                    onValueChange = { soundsLike = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.field_sounds_like_label)) },
                    placeholder = { Text(stringResource(R.string.field_sounds_like_placeholder)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(misheard, replacement, soundsLike.takeIf { it.isNotBlank() }) },
                enabled = canSave,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(text = stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(text = stringResource(R.string.mic_permission_cancel))
            }
        },
    )
}
