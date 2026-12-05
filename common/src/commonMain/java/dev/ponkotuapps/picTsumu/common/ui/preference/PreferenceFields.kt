package dev.ponkotuapps.picTsumu.common.ui.preference

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_size_limit_mode
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_area_fixed
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_area_within
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_long_fixed
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_long_within
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_none
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_short_fixed
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_short_within
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColors
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SizeLimitModePreference(
    mode: ProjectTable.LimitMode,
    onChange: (ProjectTable.LimitMode) -> Unit,
    enabled: Boolean,
    title: String = stringResource(Res.string.pref_cell_size_limit_mode),
) {
    PreferencePanel(backgroundColor = appColors().transparent) {
        PreferenceSpinner(
            value = mode, onValueChange = onChange,
            items = ProjectTable.LimitMode.entries,
            title = title,
            enabled = enabled,
            itemTextProvider = { limitModeName(it) },
        )
    }
}

@Composable
internal fun limitModeName(mode: ProjectTable.LimitMode): String = stringResource(
    when (mode) {
        ProjectTable.LimitMode.NONE -> Res.string.pref_limit_none
        ProjectTable.LimitMode.LONG_WITHIN -> Res.string.pref_limit_long_within
        ProjectTable.LimitMode.LONG_FIXED -> Res.string.pref_limit_long_fixed
        ProjectTable.LimitMode.SHORT_WITHIN -> Res.string.pref_limit_short_within
        ProjectTable.LimitMode.SHORT_FIXED -> Res.string.pref_limit_short_fixed
        ProjectTable.LimitMode.AREA_WITHIN -> Res.string.pref_limit_area_within
        ProjectTable.LimitMode.AREA_FIXED -> Res.string.pref_limit_area_fixed
    },
)

/** 既存の文字列ドラフトと検証を使い、数値に適した入力欄を共通化する。 */
@Composable
internal fun NumericPreferenceField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    enabled: Boolean,
    isError: Boolean,
    errorText: String,
    @Suppress("ModifierParameter")
    modifier: Modifier = Modifier.fillMaxWidth(),
    help: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        enabled = enabled,
        isError = isError,
        textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.End),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        supportingText = {
            when {
                isError -> Text(errorText)
                help != null -> Text(help)
            }
        },
        modifier = modifier,
        singleLine = true,
    )
}
