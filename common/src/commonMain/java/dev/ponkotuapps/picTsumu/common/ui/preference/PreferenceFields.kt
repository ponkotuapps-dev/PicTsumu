package dev.ponkotuapps.picTsumu.common.ui.preference

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.*
import dev.ponkotuapps.picTsumu.common.ui.dialog.limitModeName
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SizeLimitModePreference(mode: ProjectTable.LimitMode, onChange: (ProjectTable.LimitMode) -> Unit, enabled: Boolean) {
    PreferencePanel {
        PreferenceSpinner(
            value = mode, onValueChange = onChange,
            items = ProjectTable.LimitMode.entries, title = stringResource(Res.string.pref_cell_size_limit_mode),
            enabled = enabled.preferenceEnabled(), itemTextProvider = { limitModeName(it) },
        )
    }
}

/** 既存の文字列ドラフトと検証を使い、数値に適した入力欄を共通化する。 */
@Composable
internal fun NumericPreferenceField(
    value: String, onValueChange: (String) -> Unit, label: String, enabled: Boolean,
    isError: Boolean, errorText: String, modifier: Modifier = Modifier.fillMaxWidth(),
    help: String? = null,
) {
    OutlinedTextField(
        value, onValueChange, label = { Text(label) }, enabled = enabled, isError = isError,
        textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.End),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        supportingText = { if (isError) Text(errorText) else if (help != null) Text(help) },
        modifier = modifier, singleLine = true,
    )
}
