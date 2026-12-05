package dev.ponkotuapps.picTsumu.common.ui.save

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.file_name
import dev.ponkotuapps.picTsumu.common.resources.output_folder
import dev.ponkotuapps.picTsumu.common.resources.output_folder_invalid
import dev.ponkotuapps.picTsumu.common.resources.output_folder_root
import dev.ponkotuapps.picTsumu.common.resources.output_name_empty
import dev.ponkotuapps.picTsumu.common.resources.output_name_example
import dev.ponkotuapps.picTsumu.common.resources.output_name_invalid
import dev.ponkotuapps.picTsumu.common.resources.save
import dev.ponkotuapps.picTsumu.common.ui.dialog.editFileName
import dev.ponkotuapps.picTsumu.common.ui.dialog.editOutputFolder
import dev.ponkotuapps.picTsumu.common.ui.dialogRegistry
import dev.ponkotuapps.picTsumu.common.ui.dialogScope
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceAction
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferencePanel
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** 出力名と展開例を表示し、タップで編集ダイアログを開く。 */
@Composable
internal fun FileNameField(
    name: String,
    result: Result<String>,
    enabled: Boolean,
    validate: (String) -> Result<String>,
    onChange: (String) -> Unit,
) {
    val registry = dialogRegistry(metadataEnabled = enabled)
    val dialogScope = dialogScope()
    val displayName = name.ifEmpty { stringResource(Res.string.output_name_empty) }
    val detail = if (result.isSuccess) {
        stringResource(Res.string.output_name_example, result.getOrThrow())
    } else {
        stringResource(Res.string.output_name_invalid, result.exceptionOrNull()?.message.orEmpty())
    }
    val subtitle = rememberStatusSubtitle(displayName, detail, result.isFailure)
    PreferencePanel {
        PreferenceAction(
            title = stringResource(Res.string.file_name),
            subtitle = subtitle.text,
            subtitleRenderer = { Text(subtitle) },
            enabled = enabled,
            onClick = { dialogScope.launch { registry.editFileName(name, validate, enabled)?.let(onChange) } },
        )
    }
}

/** Android の Pictures 以下の保存先をダイアログで編集する。 */
@Composable
internal fun OutputFolderField(folder: String, enabled: Boolean, onChange: (String) -> Unit) {
    val registry = dialogRegistry(metadataEnabled = enabled)
    val dialogScope = dialogScope()
    val displayFolder = folder.ifEmpty { stringResource(Res.string.output_folder_root) }
    val invalid = !validAndroidOutputFolder(folder)
    val detail = if (invalid) stringResource(Res.string.output_folder_invalid) else null
    val subtitle = rememberStatusSubtitle(displayFolder, detail, invalid)
    PreferencePanel {
        PreferenceAction(
            title = stringResource(Res.string.output_folder),
            subtitle = subtitle.text,
            subtitleRenderer = { Text(subtitle) },
            enabled = enabled,
            onClick = { dialogScope.launch { registry.editOutputFolder(folder, enabled)?.let(onChange) } },
        )
    }
}

/** 値と検証結果を一つの字幕にまとめ、エラー行にだけテーマのerror色を適用する。 */
@Composable
private fun rememberStatusSubtitle(value: String, detail: String?, isError: Boolean): AnnotatedString {
    val errorColor = appColors().fgError
    return remember(value, detail, isError, errorColor) {
        buildAnnotatedString {
            append(value)
            if (detail != null) {
                append('\n')
                if (isError) {
                    withStyle(SpanStyle(color = errorColor)) { append(detail) }
                } else {
                    append(detail)
                }
            }
        }
    }
}
