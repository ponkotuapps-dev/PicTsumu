package dev.ponkotuapps.picTsumu.common.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.AppVersion
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.AppTheme
import dev.ponkotuapps.picTsumu.common.pref.PrefItemLong
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.failure_history
import dev.ponkotuapps.picTsumu.common.resources.nonnegative_integer_required
import dev.ponkotuapps.picTsumu.common.resources.oss_title
import dev.ponkotuapps.picTsumu.common.resources.positive_integer_required
import dev.ponkotuapps.picTsumu.common.resources.pref_system
import dev.ponkotuapps.picTsumu.common.resources.pref_temporary_data
import dev.ponkotuapps.picTsumu.common.resources.pref_theme
import dev.ponkotuapps.picTsumu.common.resources.pref_theme_dark
import dev.ponkotuapps.picTsumu.common.resources.pref_theme_light
import dev.ponkotuapps.picTsumu.common.resources.pref_usage_statistics
import dev.ponkotuapps.picTsumu.common.resources.settings_about
import dev.ponkotuapps.picTsumu.common.resources.settings_ui
import dev.ponkotuapps.picTsumu.common.resources.settings_performance
import dev.ponkotuapps.picTsumu.common.resources.settings_maintenance
import dev.ponkotuapps.picTsumu.common.resources.settings_usage_statistics
import dev.ponkotuapps.picTsumu.common.resources.settings_version
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_clear
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_confirm
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_description
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_refresh
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_size
import dev.ponkotuapps.picTsumu.common.resources.workspace_checking
import dev.ponkotuapps.picTsumu.common.ui.dragVerticalScroll
import dev.ponkotuapps.picTsumu.common.ui.formatStorageSpace
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SettingsScreen(
    preferences: AppPref?,
    enabled: Boolean,
    onFailureHistory: (() -> Unit)?,
    temporaryWorkBytes: Long?,
    onRefreshTemporaryWork: (() -> Unit)?,
    onClearTemporaryWork: (() -> Unit)?,
    platformSettings: (@Composable (Boolean) -> Unit)?,
    appearanceSettings: (@Composable (Boolean) -> Unit)?,
    onOssInfo: (() -> Unit)?,
) {
    var confirmingTemporaryWork by remember { mutableStateOf(false) }
    val refreshTemporaryWork by rememberUpdatedState(onRefreshTemporaryWork)
    LaunchedEffect(Unit) { refreshTemporaryWork?.invoke() }
    if (confirmingTemporaryWork) AlertDialog(
        onDismissRequest = { confirmingTemporaryWork = false },
        text = { Text(stringResource(Res.string.temporary_work_confirm)) },
        confirmButton = {
            TextButton(
                enabled = enabled,
                onClick = {
                    confirmingTemporaryWork = false; onClearTemporaryWork?.invoke()
                },
            ) { Text(stringResource(Res.string.temporary_work_clear)) }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    confirmingTemporaryWork = false
                },
            ) { Text(stringResource(Res.string.cancel)) }
        },
    )
    Column(
        modifier = Modifier.fillMaxSize().dragVerticalScroll().testTag("settings-scroll"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 500.dp).fillMaxWidth().testTag("settings-content").padding(16.dp)) {
            SettingsSectionHeader(stringResource(Res.string.settings_about))
            Text(stringResource(Res.string.settings_version, AppVersion.versionName),
                style = MaterialTheme.typography.bodyLarge)
            if (onOssInfo != null) TextButton(onClick = onOssInfo) { Text(stringResource(Res.string.oss_title)) }

            if (appearanceSettings != null || preferences != null) {
                Spacer(Modifier.height(16.dp))
                SettingsSectionHeader(stringResource(Res.string.settings_ui))
                appearanceSettings?.invoke(enabled)
                if (preferences != null) {
                    Spacer(Modifier.height(12.dp))
                    val theme by preferences.theme.flow.collectAsState(preferences.theme.value)
                    Text(stringResource(Res.string.pref_theme), style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppTheme.entries.forEach { option ->
                            val label = when (option) {
                                AppTheme.System -> Res.string.pref_system
                                AppTheme.Light -> Res.string.pref_theme_light
                                AppTheme.Dark -> Res.string.pref_theme_dark
                            }
                            FilterChip(
                                selected = theme == option, onClick = { preferences.theme.set(option) }, enabled = enabled,
                                label = { Text(stringResource(label)) },
                            )
                        }
                    }
                }
            }

            if (preferences != null) {
                Spacer(Modifier.height(16.dp))
                SettingsSectionHeader(stringResource(Res.string.settings_performance))
                MinimumSizeField(preferences.previewMaxPixels, enabled, minimum = 1L)
            }

            if (platformSettings != null || (onRefreshTemporaryWork != null && onClearTemporaryWork != null)) {
                Spacer(Modifier.height(16.dp))
                SettingsSectionHeader(stringResource(Res.string.settings_maintenance))
                if (onRefreshTemporaryWork != null && onClearTemporaryWork != null) {
                    Text(stringResource(Res.string.pref_temporary_data), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(Res.string.temporary_work_description), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        if (temporaryWorkBytes == null) stringResource(Res.string.workspace_checking)
                        else stringResource(Res.string.temporary_work_size, formatStorageSpace(temporaryWorkBytes)),
                    )
                    FlowRow {
                        TextButton(onClick = onRefreshTemporaryWork, enabled = enabled) {
                            Text(stringResource(Res.string.temporary_work_refresh))
                        }
                        TextButton(
                            onClick = { confirmingTemporaryWork = true },
                            enabled = enabled && temporaryWorkBytes != null && temporaryWorkBytes > 0,
                        ) {
                            Text(stringResource(Res.string.temporary_work_clear))
                        }
                    }
                }
                // Android の画像アクセス権限もアプリの保守に分類する。
                platformSettings?.invoke(enabled)
            }

            if (onFailureHistory != null || preferences != null) {
                Spacer(Modifier.height(16.dp))
                SettingsSectionHeader(stringResource(Res.string.settings_usage_statistics))
                if (onFailureHistory != null) TextButton(onClick = onFailureHistory, enabled = enabled) {
                    Text(stringResource(Res.string.failure_history))
                }
                if (preferences != null) {
                    val statisticsLabel = stringResource(Res.string.pref_usage_statistics)
                    val sendStatistics by preferences.sendUsageStatistics.flow.collectAsState(preferences.sendUsageStatistics.value)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(statisticsLabel, modifier = Modifier.weight(1f))
                        Switch(
                            checked = sendStatistics,
                            onCheckedChange = { preferences.sendUsageStatistics.set(it) },
                            enabled = enabled,
                            modifier = Modifier.semantics { contentDescription = statisticsLabel },
                        )
                    }
                }
            }
        }
    }
}

/** セクションを視覚的・読み上げ上の見出しとして区切る。 */
@Composable
private fun SettingsSectionHeader(title: String) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() })
        HorizontalDivider(Modifier.weight(1f))
    }
}

@Composable
private fun MinimumSizeField(item: PrefItemLong, enabled: Boolean, minimum: Long = 0L) {
    val current by item.flow.collectAsState(item.value)
    var draft by remember(item, current) { mutableStateOf(current.toString()) }
    val parsed = draft.toLongOrNull()
    val valid = parsed != null && parsed >= minimum
    OutlinedTextField(
        value = draft,
        textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.End),
        onValueChange = {
            draft = it;
            val number = it.toLongOrNull(); if (number != null && number >= minimum) item.set(number)
        },
        label = { Text(stringResource(item.titleId)) },
        supportingText = {
            if (!valid) Text(stringResource(if (minimum > 0) Res.string.positive_integer_required else Res.string.nonnegative_integer_required)) else item.descId?.let {
                Text(stringResource(it))
            }
        },
        isError = !valid,
        enabled = enabled,
        singleLine = true,
    )
}
