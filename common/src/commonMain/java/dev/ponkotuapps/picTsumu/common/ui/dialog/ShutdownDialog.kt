package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.AppTheme
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.waiting_for_processing
import org.jetbrains.compose.resources.stringResource

/** 終了処理が完了するまで他の画面操作を待機させる。 */
@Composable
fun ShutdownDialog(preferences: AppPref) {
    val theme by preferences.theme.flow.collectAsState(preferences.theme.value)
    val dark = when (theme) {
        AppTheme.System -> isSystemInDarkTheme()
        AppTheme.Light -> false
        AppTheme.Dark -> true
    }
    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        AlertDialog(
            onDismissRequest = {},
            text = { Text(stringResource(Res.string.waiting_for_processing)) },
            confirmButton = {},
        )
    }
}
