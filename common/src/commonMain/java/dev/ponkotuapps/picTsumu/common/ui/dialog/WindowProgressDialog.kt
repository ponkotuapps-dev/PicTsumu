package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import org.jetbrains.compose.resources.stringResource

/** ウィンドウ全体を覆うモーダル進捗表示。操作の完了まで背面への入力やタブ切替を禁止する。 */
@Composable
internal fun WindowProgressDialog(
    title: String,
    onCancel: () -> Unit = {},
    showCancel: Boolean = false,
    cancelEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
                .testTag("window-progress-overlay").safeDrawingPadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.widthIn(max = 500.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                content()
                if (showCancel) TextButton(onClick = onCancel, enabled = cancelEnabled) {
                    Text(stringResource(Res.string.cancel))
                }
            }
        }
    }
}
