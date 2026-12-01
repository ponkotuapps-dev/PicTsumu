package dev.ponkotuapps.picTsumu.common.ui.save

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import com.michaelflisar.composedialogs.core.DialogButtonType
import com.michaelflisar.composedialogs.core.DialogEventType
import com.michaelflisar.composedialogs.dialogs.input.DialogInput
import com.michaelflisar.composedialogs.dialogs.input.DialogInputValidator
import com.michaelflisar.composedialogs.dialogs.input.rememberDialogInput
import com.michaelflisar.composedialogs.dialogs.input.rememberDialogInputValidator
import com.michaelflisar.composepreferences.core.composables.PreferenceItemSetup
import com.michaelflisar.composepreferences.core.composables.PreferenceItemSetupDefaults
import com.michaelflisar.composepreferences.screen.input.PreferenceInputText
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.*
import dev.ponkotuapps.picTsumu.common.ui.preference.NumericInputTitle
import dev.ponkotuapps.picTsumu.common.ui.preference.preferenceInputButtons
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferencePanel
import dev.ponkotuapps.picTsumu.common.ui.preference.preferenceEnabled
import org.jetbrains.compose.resources.stringResource

/** 保存品質を説明・現在値付きの設定行に表示し、タップで編集する。 */
@Composable
internal fun OutputQualityField(
    output: ProjectTable.OutputSettings,
    enabled: Boolean,
    onConfirm: (ProjectTable.OutputFormat, Int) -> Unit,
) {
    val format = output.format
    val value = when (format) {
        ProjectTable.OutputFormat.JPEG -> output.jpegQuality
        ProjectTable.OutputFormat.WEBP -> output.webpQuality
        ProjectTable.OutputFormat.PNG -> output.pngCompressionLevel ?: format.defaultEncodingValue
    }
    val title = stringResource(when (format) {
        ProjectTable.OutputFormat.JPEG -> Res.string.pref_jpeg_quality
        ProjectTable.OutputFormat.WEBP -> Res.string.pref_webp_quality
        ProjectTable.OutputFormat.PNG -> Res.string.pref_png_compression
    })
    val description = stringResource(when (format) {
        ProjectTable.OutputFormat.JPEG -> Res.string.pref_jpeg_quality_desc
        ProjectTable.OutputFormat.WEBP -> Res.string.pref_webp_quality_desc
        ProjectTable.OutputFormat.PNG -> Res.string.pref_png_compression_desc
    })
    val errorText = stringResource(Res.string.output_quality_invalid, format.encodingRange.first, format.encodingRange.last)
    fun parse(draft: String): Int? =
        (if (draft.isEmpty()) format.defaultEncodingValue else draft.toIntOrNull())
            ?.takeIf { it in format.encodingRange }
    PreferencePanel {
        key(format) {
            PreferenceInputText(
                value = value.toString(),
                onValueChange = { draft -> parse(draft)?.let { onConfirm(format, it) } },
                title = title, subtitle = description, enabled = enabled.preferenceEnabled(),
                itemSetup = PreferenceItemSetup(trailingContentSize = PreferenceItemSetupDefaults.numericContent()),
                dialog = { state ->
                    val draft = rememberDialogInput(value.toString())
                    val validator = rememberDialogInputValidator(validate = { text ->
                        if (parse(text) != null) DialogInputValidator.Result.Valid
                        else DialogInputValidator.Result.Error(errorText)
                    })
                    LaunchedEffect(enabled, draft.value) {
                        validator.check(draft.value)
                        state.enableButton(DialogButtonType.Positive, enabled && validator.isValid())
                    }
                    DialogInput(
                        state = state, value = draft, label = title,
                        title = { NumericInputTitle(title, description) },
                        enabled = enabled, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.End),
                        validator = validator, buttons = preferenceInputButtons(),
                    ) { event ->
                        if (event.type == DialogEventType.ButtonPositive && enabled) {
                            parse(draft.value)?.let { onConfirm(format, it) }
                        }
                    }
                },
            )
        }
    }
}
