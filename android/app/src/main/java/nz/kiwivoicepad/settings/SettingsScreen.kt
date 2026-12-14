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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import nz.kiwivoicepad.R
import nz.kiwivoicepad.domain.model.AccentProfile
import nz.kiwivoicepad.transcription.TranscriptionEngineType
import nz.kiwivoicepad.ui.components.DictationCard
import nz.kiwivoicepad.ui.theme.KiwiVoicePadTheme
import nz.kiwivoicepad.ui.theme.KiwiVoiceTheme

@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    showAccuracyLab: Boolean,
    onBackClick: () -> Unit,
    onEngineSelected: (TranscriptionEngineType) -> Unit = {},
    onAccentProfileSelected: (AccentProfile) -> Unit = {},
    onAutoCopyChanged: (Boolean) -> Unit = {},
    onHistoryClick: () -> Unit = {},
    onGlossaryClick: () -> Unit = {},
    onPersonalDictionaryClick: () -> Unit = {},
    onAccuracyLabClick: () -> Unit = {},
) {
    val extendedColors = KiwiVoiceTheme.extendedColors
    val scrollState = rememberScrollState()

    val historyStatus = when (uiState.historyCount) {
        0 -> stringResource(R.string.settings_history_count_zero)
        1 -> stringResource(R.string.settings_history_count_one)
        else -> stringResource(R.string.settings_history_count_other, uiState.historyCount)
    }
    val glossaryStatus = stringResource(
        R.string.settings_glossary_count,
        uiState.enabledGlossaryCount,
        uiState.totalGlossaryCount,
    )
    val dictionaryStatus = when (uiState.personalDictionaryCount) {
        0 -> stringResource(R.string.settings_dictionary_count_zero)
        1 -> stringResource(R.string.settings_dictionary_count_one)
        else -> stringResource(R.string.settings_dictionary_count_other, uiState.personalDictionaryCount)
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
        DictationCard(maxWidth = 460.dp) {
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
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 540.dp)
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SettingsSection(title = stringResource(R.string.settings_section_engine)) {
                    SettingsRadioRow(
                        title = stringResource(R.string.settings_engine_gemini_title),
                        subtitle = stringResource(R.string.settings_engine_gemini_desc),
                        selected = uiState.selectedEngine == TranscriptionEngineType.GEMINI,
                        onClick = { onEngineSelected(TranscriptionEngineType.GEMINI) },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsRadioRow(
                        title = stringResource(R.string.settings_engine_whisper_title),
                        subtitle = stringResource(R.string.settings_engine_whisper_desc),
                        selected = uiState.selectedEngine == TranscriptionEngineType.NZ_WHISPER,
                        onClick = { onEngineSelected(TranscriptionEngineType.NZ_WHISPER) },
                    )
                }

                SettingsSection(title = stringResource(R.string.settings_section_accent)) {
                    SettingsRadioRow(
                        title = stringResource(R.string.accent_general_nz),
                        subtitle = stringResource(R.string.accent_general_nz_desc),
                        selected = uiState.accentProfile == AccentProfile.GENERAL_NZ,
                        onClick = { onAccentProfileSelected(AccentProfile.GENERAL_NZ) },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsRadioRow(
                        title = stringResource(R.string.accent_southland_otago),
                        subtitle = stringResource(R.string.accent_southland_otago_desc),
                        selected = uiState.accentProfile == AccentProfile.SOUTHLAND_OTAGO,
                        onClick = { onAccentProfileSelected(AccentProfile.SOUTHLAND_OTAGO) },
                    )
                }

                SettingsSection(title = stringResource(R.string.settings_section_dictation)) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_auto_copy_title),
                        subtitle = stringResource(R.string.settings_auto_copy_desc),
                        checked = uiState.autoCopyEnabled,
                        onCheckedChange = onAutoCopyChanged,
                    )
                }

                SettingsSection(title = stringResource(R.string.settings_section_history)) {
                    SettingsNavigationRow(
                        title = stringResource(R.string.settings_history_title),
                        subtitle = stringResource(R.string.settings_history_desc),
                        trailingText = historyStatus,
                        onClick = onHistoryClick,
                    )
                }

                SettingsSection(title = stringResource(R.string.settings_section_glossary)) {
                    SettingsNavigationRow(
                        title = stringResource(R.string.settings_glossary_title),
                        subtitle = stringResource(R.string.settings_glossary_desc),
                        trailingText = glossaryStatus,
                        onClick = onGlossaryClick,
                    )
                }

                SettingsSection(title = stringResource(R.string.settings_section_dictionary)) {
                    SettingsNavigationRow(
                        title = stringResource(R.string.settings_dictionary_title),
                        subtitle = stringResource(R.string.settings_dictionary_desc),
                        trailingText = dictionaryStatus,
                        onClick = onPersonalDictionaryClick,
                    )
                }

                SettingsSection(title = stringResource(R.string.settings_section_privacy)) {
                    SettingsInfoRow(
                        title = stringResource(R.string.settings_privacy_title),
                        subtitle = stringResource(R.string.settings_privacy_body),
                        trailingText = null,
                    )
                }

                SettingsSection(title = stringResource(R.string.settings_section_about)) {
                    SettingsInfoRow(
                        title = stringResource(R.string.app_name),
                        subtitle = stringResource(R.string.settings_about_summary),
                        trailingText = "${stringResource(R.string.settings_about_version_label)} ${
                            stringResource(R.string.settings_about_version_value)
                        }",
                    )
                }

                if (showAccuracyLab) {
                    SettingsSection(title = stringResource(R.string.settings_section_debug)) {
                        SettingsNavigationRow(
                            title = stringResource(R.string.settings_accuracy_lab_title),
                            subtitle = stringResource(R.string.settings_accuracy_lab_desc),
                            trailingText = null,
                            onClick = onAccuracyLabClick,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsRadioRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        RadioButton(
            selected = selected,
            onClick = null,
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val switchCd = stringResource(R.string.cd_toggle_auto_copy)
        Switch(
            checked = checked,
            onCheckedChange = null,
            modifier = Modifier.semantics { contentDescription = switchCd },
        )
    }
}

@Composable
private fun SettingsNavigationRow(
    title: String,
    subtitle: String,
    trailingText: String?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (trailingText != null) {
                    Text(
                        text = trailingText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingsInfoRow(
    title: String,
    subtitle: String,
    trailingText: String?,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (trailingText != null) {
                Text(
                    text = trailingText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF8C867A, name = "Settings Light (Debug)")
@Composable
private fun SettingsScreenLightPreview() {
    KiwiVoicePadTheme(darkTheme = false) {
        SettingsScreen(
            uiState = SettingsUiState(enabledGlossaryCount = 88, totalGlossaryCount = 90),
            showAccuracyLab = true,
            onBackClick = {},
        )
    }
}
