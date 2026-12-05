package dev.ponkotuapps.picTsumu.common.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import dev.ponkotuapps.picTsumu.common.AppVersion
import dev.ponkotuapps.picTsumu.common.model.SettingsController
import dev.ponkotuapps.picTsumu.common.pref.AppTheme
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.failure_history
import dev.ponkotuapps.picTsumu.common.resources.oss_title
import dev.ponkotuapps.picTsumu.common.resources.pref_system
import dev.ponkotuapps.picTsumu.common.resources.pref_theme
import dev.ponkotuapps.picTsumu.common.resources.pref_theme_chic
import dev.ponkotuapps.picTsumu.common.resources.pref_theme_dark
import dev.ponkotuapps.picTsumu.common.resources.pref_theme_light
import dev.ponkotuapps.picTsumu.common.resources.pref_theme_light_chic
import dev.ponkotuapps.picTsumu.common.resources.pref_usage_statistics
import dev.ponkotuapps.picTsumu.common.resources.settings_about
import dev.ponkotuapps.picTsumu.common.resources.settings_maintenance
import dev.ponkotuapps.picTsumu.common.resources.settings_performance
import dev.ponkotuapps.picTsumu.common.resources.settings_ui
import dev.ponkotuapps.picTsumu.common.resources.settings_usage_statistics
import dev.ponkotuapps.picTsumu.common.resources.settings_version
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_clear
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_description
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_size
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_size_checking
import dev.ponkotuapps.picTsumu.common.ui.formatStorageSpace
import dev.ponkotuapps.picTsumu.common.ui.icon.RefreshIcon
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceAction
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceButton
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceHeading
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceInfo
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceSpinner
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceTab
import dev.ponkotuapps.picTsumu.common.ui.progress.WindowProgressKind
import me.zhanghai.compose.preference.SwitchPreference
import org.jetbrains.compose.resources.stringResource

val AppTheme.toTextId
    get() = when (this) {
        AppTheme.System -> Res.string.pref_system
        AppTheme.Light -> Res.string.pref_theme_light
        AppTheme.Dark -> Res.string.pref_theme_dark
        AppTheme.Chic -> Res.string.pref_theme_chic
        AppTheme.LightChic -> Res.string.pref_theme_light_chic
    }

@Composable
internal fun SettingsScreen(
    settingsController: SettingsController,
    windowProgressKind: WindowProgressKind?,
) {
    val parent = settingsController.picTsumuController
    val preferences = parent.preferences
    val snapshot = parent.uiState.snapshot.collectAsState().value
    val temporaryWorkBytes = snapshot.temporaryWorkBytes
    val enabled = !snapshot.isBusy && windowProgressKind == null
    LaunchedEffect(settingsController) {
        settingsController.inspectTemporaryWork(clear = false)
    }
    PreferenceTab("settings-scroll", "settings-content") {
        PreferenceHeading(stringResource(Res.string.settings_about)) {
            PreferenceInfo(
                stringResource(
                    Res.string.settings_version,
                    AppVersion.versionName
                )
            )
            PreferenceAction(
                title = stringResource(Res.string.oss_title),
                onClick = settingsController::onShowOssInfo,
            )
        }

        PreferenceHeading(stringResource(Res.string.settings_ui)) {
            settingsController.AppearanceSettings(enabled)
            val theme by preferences.theme.state()
            val themeLabels = AppTheme.entries
                .associateWith { option -> stringResource(option.toTextId) }

            PreferenceSpinner(
                value = theme,
                onValueChange = preferences.theme::set,
                items = AppTheme.entries.sortedBy { themeLabels.getValue(it) },
                title = stringResource(Res.string.pref_theme),
                enabled = enabled,
                itemTextProvider = { themeLabels.getValue(it) },
            )
        }
        PreferenceHeading(stringResource(Res.string.settings_performance)) {
            PreviewPixelLimitPreference(settingsController, enabled)
        }
        PreferenceHeading(stringResource(Res.string.settings_maintenance)) {
            PreferenceButton(
                title = when (temporaryWorkBytes) {
                    null -> stringResource(Res.string.temporary_work_size_checking)
                    else -> stringResource(Res.string.temporary_work_size, formatStorageSpace(temporaryWorkBytes))
                },
                subtitle = stringResource(Res.string.temporary_work_description),
                onClick = { settingsController.inspectTemporaryWork(clear = false) },
                enabled = enabled,
                subtitleRenderer = { text ->
                    Text(
                        buildAnnotatedString {
                            append(text)
                            append(" ")
                            appendInlineContent("refresh", " ")
                        },
                        inlineContent = mapOf(
                            "refresh" to InlineTextContent(
                                Placeholder(1.em, 1.em, PlaceholderVerticalAlign.TextCenter),
                            ) {
                                Icon(
                                    RefreshIcon, contentDescription = null,
                                    modifier = Modifier.fillMaxSize().testTag("temporary-work-refresh-icon"),
                                )
                            },
                        ),
                    )
                },
            )
            PreferenceAction(
                title = stringResource(Res.string.temporary_work_clear),
                enabled = (enabled && temporaryWorkBytes != null && temporaryWorkBytes > 0),
                onClick = settingsController::onConfirmClearTemporaryWork,
            )
            settingsController.PlatformSettings(enabled)
        }
        PreferenceHeading(stringResource(Res.string.settings_usage_statistics)) {
            PreferenceAction(
                title = stringResource(Res.string.failure_history),
                onClick = settingsController::onFailureHistory,
                enabled = enabled,
            )
            val sendStatistics by preferences.sendUsageStatistics.state()
            SwitchPreference(
                value = sendStatistics,
                onValueChange = preferences.sendUsageStatistics::set,
                title = { Text(stringResource(Res.string.pref_usage_statistics)) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                enabled = enabled,
            )
        }
    }
}
