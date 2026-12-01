package dev.ponkotuapps.picTsumu.common.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceSpinner
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferencePanel
import dev.ponkotuapps.picTsumu.common.ui.preference.preferenceEnabled
import dev.ponkotuapps.picTsumu.common.pref.AppLanguage
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.DesktopUiScale
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.pref_language
import dev.ponkotuapps.picTsumu.common.resources.pref_language_desc
import dev.ponkotuapps.picTsumu.common.resources.pref_language_english
import dev.ponkotuapps.picTsumu.common.resources.pref_language_japanese
import dev.ponkotuapps.picTsumu.common.resources.pref_system
import dev.ponkotuapps.picTsumu.common.resources.pref_ui_scale
import dev.ponkotuapps.picTsumu.common.resources.pref_ui_scale_restart
import org.jetbrains.compose.resources.stringResource

/** Desktop固有の言語・UI倍率設定。言語は即時、倍率は次回起動時に反映する。 */
@Composable
fun DesktopAppearanceSettings(preferences: AppPref, enabled: Boolean) {
    val language by preferences.language.flow.collectAsState(preferences.language.value)
    val scale by preferences.desktopUiScale.flow.collectAsState(preferences.desktopUiScale.value)
    PreferencePanel {
        PreferenceSpinner(
            value = language, onValueChange = preferences.language::set,
            items = AppLanguage.entries, title = stringResource(Res.string.pref_language),
            subtitle = stringResource(Res.string.pref_language_desc), enabled = enabled.preferenceEnabled(),
            itemTextProvider = { option -> stringResource(when (option) {
                AppLanguage.System -> Res.string.pref_system
                AppLanguage.English -> Res.string.pref_language_english
                AppLanguage.Japanese -> Res.string.pref_language_japanese
            }) },
        )
        PreferenceSpinner(
            value = scale, onValueChange = preferences.desktopUiScale::set,
            items = DesktopUiScale.entries, title = stringResource(Res.string.pref_ui_scale),
            subtitle = stringResource(Res.string.pref_ui_scale_restart), enabled = enabled.preferenceEnabled(),
            itemTextProvider = { option -> option.percent?.let { "$it%" } ?: stringResource(Res.string.pref_system) },
        )
    }
}
