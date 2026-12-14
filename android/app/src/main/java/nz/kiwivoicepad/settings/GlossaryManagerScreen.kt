package nz.kiwivoicepad.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
import nz.kiwivoicepad.glossary.GlossaryCategory
import nz.kiwivoicepad.glossary.GlossaryEntry
import nz.kiwivoicepad.ui.components.DictationCard
import nz.kiwivoicepad.ui.theme.KiwiVoiceTheme

@Composable
fun GlossaryManagerScreen(
    entries: List<GlossaryEntry>,
    onBackClick: () -> Unit,
    onToggleEntry: (GlossaryEntry, Boolean) -> Unit,
    onAddEntry: (term: String, category: GlossaryCategory, soundsLike: String?) -> Unit,
    onDeleteCustomEntry: (GlossaryEntry) -> Unit,
) {
    val extendedColors = KiwiVoiceTheme.extendedColors
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<GlossaryCategory?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val filteredEntries = remember(entries, searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase()
        entries.filter { entry ->
            val categoryMatches = selectedCategory == null || entry.category == selectedCategory
            val queryMatches = q.isEmpty() ||
                entry.term.lowercase().contains(q) ||
                entry.variants.any { it.lowercase().contains(q) } ||
                (entry.soundsLike?.lowercase()?.contains(q) == true)
            categoryMatches && queryMatches
        }
    }

    if (showAddDialog) {
        AddGlossaryEntryDialog(
            onDismiss = { showAddDialog = false },
            onSave = { term, category, soundsLike ->
                onAddEntry(term, category, soundsLike)
                showAddDialog = false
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
                    text = stringResource(R.string.glossary_manager_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                IconButton(onClick = { showAddDialog = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.cd_add_glossary_entry),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = {
                    Text(
                        text = stringResource(R.string.glossary_search_placeholder),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(imageVector = Icons.Rounded.Search, contentDescription = null)
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_clear_search),
                            )
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text(text = stringResource(R.string.glossary_category_all)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                GlossaryCategory.entries.forEach { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = {
                            selectedCategory = if (selectedCategory == category) null else category
                        },
                        label = { Text(text = categoryLabel(category)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                if (filteredEntries.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.glossary_empty_search),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 390.dp),
                    ) {
                        items(
                            items = filteredEntries,
                            key = { it.id },
                        ) { entry ->
                            GlossaryEntryRow(
                                entry = entry,
                                onToggle = { enabled -> onToggleEntry(entry, enabled) },
                                onDelete = { onDeleteCustomEntry(entry) },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlossaryEntryRow(
    entry: GlossaryEntry,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = entry.term,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (entry.enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                if (!entry.isBuiltIn) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = stringResource(R.string.glossary_badge_custom),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            Text(
                text = categoryLabel(entry.category),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (entry.variants.isNotEmpty()) {
                Text(
                    text = stringResource(
                        R.string.glossary_variants_prefix,
                        entry.variants.joinToString(", "),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!entry.soundsLike.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.glossary_sounds_like_prefix, entry.soundsLike),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (!entry.isBuiltIn) {
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.cd_delete_entry),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        val toggleCd = stringResource(R.string.cd_toggle_entry, entry.term)
        Switch(
            checked = entry.enabled,
            onCheckedChange = onToggle,
            modifier = Modifier.semantics { contentDescription = toggleCd },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddGlossaryEntryDialog(
    onDismiss: () -> Unit,
    onSave: (term: String, category: GlossaryCategory, soundsLike: String?) -> Unit,
) {
    var term by remember { mutableStateOf("") }
    var soundsLike by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(GlossaryCategory.PLACES_AND_REGIONS) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.glossary_add_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = term,
                    onValueChange = { term = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.glossary_field_term_label)) },
                    placeholder = { Text(stringResource(R.string.glossary_field_term_placeholder)) },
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
                Text(
                    text = stringResource(R.string.glossary_field_category_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    GlossaryCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(text = categoryLabel(cat)) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(term, category, soundsLike.takeIf { it.isNotBlank() }) },
                enabled = term.trim().isNotEmpty(),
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

@Composable
private fun categoryLabel(category: GlossaryCategory): String {
    return when (category) {
        GlossaryCategory.PLACES_AND_REGIONS -> stringResource(R.string.glossary_category_places)
        GlossaryCategory.IWI_AND_HAPU -> stringResource(R.string.glossary_category_iwi)
        GlossaryCategory.MAORI_LOANWORDS -> stringResource(R.string.glossary_category_maori)
        GlossaryCategory.GOVERNMENT_AND_LOCAL -> stringResource(R.string.glossary_category_govt)
        GlossaryCategory.BRANDS_AND_ABBREVIATIONS -> stringResource(R.string.glossary_category_brands)
    }
}
