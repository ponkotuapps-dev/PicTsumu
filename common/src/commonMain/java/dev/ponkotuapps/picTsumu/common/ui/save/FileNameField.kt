package dev.ponkotuapps.picTsumu.common.ui.save

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceAction
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferencePanel
import dev.ponkotuapps.picTsumu.common.ui.preference.preferenceEnabled
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import dev.ponkotuapps.picTsumu.common.resources.*
import dev.ponkotuapps.picTsumu.common.ui.dialog.FileNameDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.OutputFolderDialog
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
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
    var editing by rememberSaveable { mutableStateOf(false) }
    val displayName = name.ifEmpty { stringResource(Res.string.output_name_empty) }
    val detail = if (result.isSuccess) stringResource(Res.string.output_name_example, result.getOrThrow())
        else stringResource(Res.string.output_name_invalid, result.exceptionOrNull()?.message ?: "")
    val subtitle = rememberStatusSubtitle(displayName, detail, result.isFailure)
    PreferencePanel {
        PreferenceAction(
            title = stringResource(Res.string.file_name),
            subtitle = subtitle.text,
            subtitleRenderer = { Text(subtitle) },
            enabled = enabled.preferenceEnabled(), onClick = { editing = true },
        )
    }
    if (editing) FileNameDialog(name, validate, enabled, onDismiss = { editing = false }) {
        onChange(it)
        editing = false
    }
}

/** Android の Pictures 以下の保存先をダイアログで編集する。 */
@Composable
internal fun OutputFolderField(folder: String, enabled: Boolean, onChange: (String) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val displayFolder = folder.ifEmpty { stringResource(Res.string.output_folder_root) }
    val invalid = !validAndroidOutputFolder(folder)
    val detail = if (invalid) stringResource(Res.string.output_folder_invalid) else null
    val subtitle = rememberStatusSubtitle(displayFolder, detail, invalid)
    PreferencePanel {
        PreferenceAction(
            title = stringResource(Res.string.output_folder),
            subtitle = subtitle.text,
            subtitleRenderer = { Text(subtitle) },
            enabled = enabled.preferenceEnabled(), onClick = { editing = true },
        )
    }
    if (editing) OutputFolderDialog(folder, enabled, onDismiss = { editing = false }) {
        onChange(it)
        editing = false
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
                if (isError) withStyle(SpanStyle(color = errorColor)) { append(detail) }
                else append(detail)
            }
        }
    }
}
