package dev.ponkotuapps.picTsumu.appJvm

import androidx.compose.foundation.border
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferAction
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.io.File
import java.nio.file.Path

/** セルへのファイルドロップを受け付けられなかった理由。 */
internal enum class DropFailure { COPY_REQUIRED, FILES_REQUIRED, TRANSFER_FAILED }

/** 転送データを取得した結果。 */
internal sealed interface DroppedFileResult {
    data class Accepted(val paths: List<Path>) : DroppedFileResult
    data object Invalid : DroppedFileResult
    data object TransferFailed : DroppedFileResult
}

/** Accept a bounded ordered file list; never tell the source that its file was moved. */
internal fun droppedFiles(
    data: () -> Transferable,
    report: (Throwable) -> Unit = ::reportDropFailure
): DroppedFileResult = try {
    val transferable = data()
    val paths = if (!transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
        null
    } else {
        val files = transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>
        if (files != null && files.size in 1..ProjectTable.MAX_IMAGE_COUNT && files.all { it is File }) {
            files.map {
                (it as File)
                    .toPath()
            }
        } else {
            null
        }
    }
    if (paths == null) DroppedFileResult.Invalid else DroppedFileResult.Accepted(paths)
} catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
    // Transferable is supplied by another application and may throw arbitrary exceptions.
    runCatching { report(failure) }
    DroppedFileResult.TransferFailed
}

/** 転送元が例外を返した場合に記録し、計測失敗は無視する。 */
private fun reportDropFailure(failure: Throwable) {
    LogTag("DesktopImageDrop").e(failure)
    runCatching { telemetry.e(failure) }
}

/** ファイルを移動せずコピーする操作かを判定する。 */
@OptIn(ExperimentalComposeUiApi::class)
internal fun isCopyDrop(action: DragAndDropTransferAction?): Boolean = action == DragAndDropTransferAction.Copy

/** 指定セルのドロップ先を作り、コピー可能なファイルのホバーを枠で示す。
 * @param x ドロップ先の列。
 * @param y ドロップ先の行。
 * @param color ホバー時の枠色。
 * @param onDrop 受け付けたファイルとセル位置を渡す処理。
 * @param onRejected ドロップを拒否した理由を渡す処理。
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun rememberImageDropTarget(
    x: Int,
    y: Int,
    color: Color,
    onDrop: (List<Path>, Int, Int) -> Unit,
    onRejected: (DropFailure) -> Unit
): Modifier {
    val callback by rememberUpdatedState(onDrop)
    val reject by rememberUpdatedState(onRejected)
    var hovering by remember(x, y) { mutableStateOf(false) }
    val target = remember(x, y) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { hovering = isCopyDrop(event.action) }
            override fun onChanged(event: DragAndDropEvent) { hovering = isCopyDrop(event.action) }
            override fun onExited(event: DragAndDropEvent) { hovering = false }
            override fun onEnded(event: DragAndDropEvent) { hovering = false }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                hovering = false
                if (!isCopyDrop(event.action)) {
                    reject(DropFailure.COPY_REQUIRED)
                    return false
                }
                return when (val result = droppedFiles({ event.awtTransferable })) {
                    is DroppedFileResult.Accepted -> {
                        callback(result.paths, x, y)
                        true
                    }
                    DroppedFileResult.Invalid -> {
                        reject(DropFailure.FILES_REQUIRED)
                        false
                    }
                    DroppedFileResult.TransferFailed -> {
                        reject(DropFailure.TRANSFER_FAILED)
                        false
                    }
                }
            }
        }
    }
    val highlight = if (hovering) Modifier.border(2.dp, color) else Modifier
    return highlight.dragAndDropTarget(
        shouldStartDragAndDrop = { event ->
            runCatching {
                event.awtTransferable.isDataFlavorSupported(
                    DataFlavor.javaFileListFlavor
                )
            }.onFailure(::reportDropFailure).getOrDefault(false)
        },
        target = target,
    )
}
