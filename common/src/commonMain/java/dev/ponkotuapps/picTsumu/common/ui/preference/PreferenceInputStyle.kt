package dev.ponkotuapps.picTsumu.common.ui.preference

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.michaelflisar.composedialogs.core.DialogButton
import com.michaelflisar.composedialogs.core.DialogDefaults
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.ok
import org.jetbrains.compose.resources.stringResource

/** 標準入力ダイアログでもアプリの翻訳済みOK・取消を使用する。 */
@Composable
internal fun preferenceInputButtons() = DialogDefaults.buttons(
    positive = DialogButton(stringResource(Res.string.ok)),
    negative = DialogButton(stringResource(Res.string.cancel)),
)

/** 入力ダイアログに設定名と説明を表示する。 */
@Composable
internal fun NumericInputTitle(title: String, description: String) {
    Column {
        Text(title)
        Text(description, style = MaterialTheme.typography.bodyMedium)
    }
}
