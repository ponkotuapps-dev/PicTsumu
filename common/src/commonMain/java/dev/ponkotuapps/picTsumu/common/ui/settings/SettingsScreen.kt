package dev.ponkotuapps.picTsumu.common.ui.settings

import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.dp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.em
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceInfo
import me.zhanghai.compose.preference.SwitchPreference
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceButton
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceSpinner
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceAction
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceHeading
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceTab
import dev.ponkotuapps.picTsumu.common.AppVersion
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.AppTheme
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.failure_history
import dev.ponkotuapps.picTsumu.common.resources.oss_title
import dev.ponkotuapps.picTsumu.common.resources.pref_system
import dev.ponkotuapps.picTsumu.common.resources.pref_theme
import dev.ponkotuapps.picTsumu.common.resources.pref_theme_chic
import dev.ponkotuapps.picTsumu.common.resources.pref_theme_light_chic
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
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_size
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_size_checking
import dev.ponkotuapps.picTsumu.common.ui.formatStorageSpace
import dev.ponkotuapps.picTsumu.common.ui.icon.RefreshIcon
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SettingsScreen(
    preferences: AppPref?,
    enabled: Boolean,
    onFailureHistory: () -> Unit,
    temporaryWorkBytes: Long?,
    onRefreshTemporaryWork: () -> Unit,
    onClearTemporaryWork: () -> Unit,
    platformSettings: @Composable (Boolean) -> Unit,
    appearanceSettings: @Composable (Boolean) -> Unit,
    onOssInfo: () -> Unit,
    showFailureHistory: Boolean = true,
) {
    var confirmingTemporaryWork by remember { mutableStateOf(false) }
    val refreshTemporaryWork by rememberUpdatedState(onRefreshTemporaryWork)
    LaunchedEffect(Unit) { refreshTemporaryWork() }
    if (confirmingTemporaryWork) AlertDialog(
        onDismissRequest = { confirmingTemporaryWork = false },
        text = { Text(stringResource(Res.string.temporary_work_confirm)) },
        confirmButton = {
            TextButton(
                enabled = enabled,
                onClick = {
                    confirmingTemporaryWork = false; onClearTemporaryWork()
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
    PreferenceTab("settings-scroll", "settings-content") {
        PreferenceHeading(stringResource(Res.string.settings_about)) {
            PreferenceInfo(title = stringResource(Res.string.settings_version, AppVersion.versionName))
            PreferenceAction(title = stringResource(Res.string.oss_title), onClick = onOssInfo)
        }
        if (preferences != null) {
            PreferenceHeading(stringResource(Res.string.settings_ui)) {
                appearanceSettings(enabled)
                val theme by preferences.theme.flow.collectAsState(preferences.theme.value)
                val themeLabels = AppTheme.entries.associateWith { option ->
                    stringResource(when (option) {
                        AppTheme.System -> Res.string.pref_system
                        AppTheme.Light -> Res.string.pref_theme_light
                        AppTheme.Dark -> Res.string.pref_theme_dark
                        AppTheme.Chic -> Res.string.pref_theme_chic
                        AppTheme.LightChic -> Res.string.pref_theme_light_chic
                    })
                }
                PreferenceSpinner(
                    value = theme, onValueChange = preferences.theme::set,
                    items = AppTheme.entries.sortedBy { themeLabels.getValue(it) },
                    title = stringResource(Res.string.pref_theme),
                    enabled = enabled,
                    itemTextProvider = { themeLabels.getValue(it) },
                )
            }
        }
        if (preferences != null) {
            PreferenceHeading(stringResource(Res.string.settings_performance)) {
                PreviewPixelLimitPreference(preferences.previewMaxPixels, enabled)
            }
        }
        PreferenceHeading(stringResource(Res.string.settings_maintenance)) {
            PreferenceButton(
                title = when (temporaryWorkBytes) {
                    null -> stringResource(Res.string.temporary_work_size_checking)
                    else -> stringResource(Res.string.temporary_work_size, formatStorageSpace(temporaryWorkBytes))
                },
                subtitle = stringResource(Res.string.temporary_work_description),
                onClick = onRefreshTemporaryWork,
                enabled = enabled,
                subtitleRenderer = { text ->
                    Text(
                        buildAnnotatedString {
                            append(text)
                            append(" ")
                            appendInlineContent("refresh", " ")
                        },
                        inlineContent = mapOf("refresh" to InlineTextContent(
                            Placeholder(1.em, 1.em, PlaceholderVerticalAlign.TextCenter),
                        ) {
                            Icon(RefreshIcon, contentDescription = null,
                                modifier = Modifier.fillMaxSize().testTag("temporary-work-refresh-icon"))
                        }),
                    )
                },
            )
            PreferenceAction(title = stringResource(Res.string.temporary_work_clear),
                onClick = { confirmingTemporaryWork = true },
                enabled = (enabled && temporaryWorkBytes != null && temporaryWorkBytes > 0))
            platformSettings(enabled)
        }
        if (showFailureHistory || preferences != null) {
            PreferenceHeading(stringResource(Res.string.settings_usage_statistics)) {
                if (showFailureHistory) PreferenceAction(title = stringResource(Res.string.failure_history),
                    onClick = onFailureHistory, enabled = enabled)
                if (preferences != null) {
                    val sendStatistics by preferences.sendUsageStatistics.flow.collectAsState(preferences.sendUsageStatistics.value)
                    SwitchPreference(value = sendStatistics, onValueChange = preferences.sendUsageStatistics::set,
                        title = { Text(stringResource(Res.string.pref_usage_statistics)) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = enabled)
                }
            }
        }
    }
}
