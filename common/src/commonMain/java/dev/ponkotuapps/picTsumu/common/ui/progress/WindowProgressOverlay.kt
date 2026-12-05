package dev.ponkotuapps.picTsumu.common.ui.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import org.jetbrains.compose.resources.stringResource

/** 背面のComposeツリーを維持したまま、入力・フォーカス・読み上げから隔離する。 */
internal fun Modifier.blockedByWindowProgress(active: Boolean): Modifier =
    if (!active) {
        this
    } else {
        this
            .focusProperties { canFocus = false }
            .onPreviewKeyEvent { true }
            .clearAndSetSemantics { hideFromAccessibility() }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                }
            }
    }

/** 同一ウィンドウ内を覆う進捗表示。背景操作を遮断し、必要な中止操作を許す。 */
@Composable
internal fun WindowProgressOverlay(
    title: String,
    onCancel: () -> Unit = {},
    showCancel: Boolean = false,
    cancelEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val overlayFocus = remember { FocusRequester() }
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(showCancel, cancelEnabled) {
        focusManager.clearFocus(force = true)
        if (showCancel && cancelEnabled) {
            cancelFocus.requestFocus()
        } else {
            overlayFocus.requestFocus()
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(appColors().bgMain.copy(alpha = 0.92f))
            .testTag("window-progress-overlay")
            .semantics { paneTitle = title }
            // 最前面でヒットテストし、進捗内のスクロールや中止ボタンには先に操作を渡す。
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Final)
                    }
                }
            }
            .onPreviewKeyEvent {
                when (it.key) {
                    Key.Tab, Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight -> true
                    else -> false
                }
            }
            .focusRequester(overlayFocus)
            .focusable()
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
            if (showCancel) {
                TextButton(
                    onClick = onCancel,
                    enabled = cancelEnabled,
                    modifier = Modifier.focusRequester(cancelFocus),
                ) {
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

/** Androidの戻る操作にも共通の進捗判定を使用する。 */
fun isWindowProgressActive(saving: Boolean, importCopiedBytes: Long?, busyReason: BusyReason): Boolean =
    windowProgressKind(saving, importCopiedBytes, busyReason) != null
