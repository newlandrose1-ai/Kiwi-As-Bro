package nz.kiwivoicepad.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import nz.kiwivoicepad.R
import nz.kiwivoicepad.glossary.PersonalDictionaryEntry

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordCorrectionSheet(
    target: WordTarget,
    isUncertainWord: Boolean,
    existingEntry: PersonalDictionaryEntry?,
    onDismiss: () -> Unit,
    onKeepWord: (WordTarget) -> Unit,
    onReplaceOnce: (WordTarget, replacement: String) -> Unit,
    onAlwaysReplace: (WordTarget, replacement: String, soundsLike: String?) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var replacement by remember(target, existingEntry) {
        mutableStateOf(existingEntry?.replacement ?: target.word)
    }
    var soundsLike by remember(target, existingEntry) {
        mutableStateOf(existingEntry?.soundsLike.orEmpty())
    }

    val cleanReplacement = replacement.trim()
    val canApply = cleanReplacement.isNotEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.correction_sheet_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.correction_sheet_original, target.word),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (isUncertainWord) {
                    TextButton(
                        onClick = { onKeepWord(target) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(text = stringResource(R.string.correction_keep_word))
                    }
                }
            }

            OutlinedTextField(
                value = replacement,
                onValueChange = { replacement = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(R.string.dictionary_field_replacement_label)) },
                placeholder = { Text(stringResource(R.string.dictionary_field_replacement_placeholder)) },
                shape = RoundedCornerShape(14.dp),
            )

            OutlinedTextField(
                value = soundsLike,
                onValueChange = { soundsLike = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(R.string.field_sounds_like_label)) },
                placeholder = { Text(stringResource(R.string.correction_sheet_sounds_like_placeholder)) },
                shape = RoundedCornerShape(14.dp),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { onReplaceOnce(target, cleanReplacement) },
                    enabled = canApply,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(text = stringResource(R.string.correction_replace_once))
                }

                Button(
                    onClick = {
                        onAlwaysReplace(
                            target,
                            cleanReplacement,
                            soundsLike.trim().takeIf { it.isNotEmpty() },
                        )
                    },
                    enabled = canApply,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(text = stringResource(R.string.correction_always_replace))
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
