package dev.ponkotuapps.picTsumu.common.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
    Text(stringResource(Res.string.pref_language), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(Res.string.pref_language_desc), style = MaterialTheme.typography.bodySmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppLanguage.entries.forEach { option ->
            val label = when (option) {
                AppLanguage.System -> Res.string.pref_system
                AppLanguage.English -> Res.string.pref_language_english
                AppLanguage.Japanese -> Res.string.pref_language_japanese
            }
            FilterChip(selected = language == option, onClick = { preferences.language.set(option) }, enabled = enabled,
                label = { Text(stringResource(label)) })
        }
    }
    Spacer(Modifier.height(12.dp))
    Text(stringResource(Res.string.pref_ui_scale), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(Res.string.pref_ui_scale_restart), style = MaterialTheme.typography.bodySmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DesktopUiScale.entries.forEach { option ->
            val percent = option.percent
            FilterChip(selected = scale == option, onClick = { preferences.desktopUiScale.set(option) }, enabled = enabled,
                label = {
                    Text(if (percent == null) stringResource(Res.string.pref_system)
                    else "$percent%")
                })
        }
    }
}
