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

/** 既存の文字列ドラフトと検証を使い、数値に適した入力欄を共通化する。 */
@Composable
internal fun PreferenceNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    enabled: Boolean,
    isError: Boolean,
    errorText: String,
    @Suppress("ModifierParameter")
    modifier: Modifier = Modifier.fillMaxWidth(),
    help: String? = null,
    keyboardType: KeyboardType = KeyboardType.Number,
) = OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(label) },
    enabled = enabled,
    isError = isError,
    textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.End),
    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
    supportingText = {
        when {
            isError -> Text(errorText)
            help != null -> Text(help)
        }
    },
    modifier = modifier,
    singleLine = true,
)
