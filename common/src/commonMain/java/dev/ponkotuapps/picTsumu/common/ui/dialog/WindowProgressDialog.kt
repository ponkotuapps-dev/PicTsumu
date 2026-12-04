package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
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
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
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
            modifier = Modifier
                .fillMaxSize()
                .background(
                    appColors().bgMain.copy(alpha = 0.92f),
                )
                .testTag("window-progress-overlay")
                .safeDrawingPadding(),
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

/** 全画面進捗は同時に一つだけ表示する。ナビゲーションの無効化にも同じ判定を使う。 */
internal enum class WindowProgressKind {
    SAVE,
    IMAGE_IMPORT,
    ARCHIVE_IMPORT,
    ARCHIVE_EXPORT,
}

/** 受付直後のbusyと進捗通知を統合し、従来の優先順で表示対象を決める。 */
internal fun windowProgressKind(
    saving: Boolean,
    importCopiedBytes: Long?,
    busyReason: BusyReason,
): WindowProgressKind? = when {
    saving || busyReason == BusyReason.SAVING -> WindowProgressKind.SAVE
    importCopiedBytes != null || busyReason == BusyReason.IMPORTING_IMAGE -> WindowProgressKind.IMAGE_IMPORT
    busyReason == BusyReason.IMPORTING_ARCHIVE -> WindowProgressKind.ARCHIVE_IMPORT
    busyReason == BusyReason.EXPORTING_ARCHIVE -> WindowProgressKind.ARCHIVE_EXPORT
    else -> null
}
