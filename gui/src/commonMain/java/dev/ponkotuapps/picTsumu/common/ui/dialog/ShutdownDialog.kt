package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.waiting_for_processing
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColors
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import org.jetbrains.compose.resources.stringResource

/** 終了処理が完了するまで他の画面操作を待機させる。 */
@Composable
fun ShutdownDialog(colors: AppColors) {
    AppTheme(colors) {
        AlertDialog(
            onDismissRequest = {},
            text = { Text(stringResource(Res.string.waiting_for_processing)) },
            confirmButton = {},
        )
    }
}
