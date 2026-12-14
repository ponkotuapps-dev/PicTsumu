package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlin.coroutines.CoroutineContext

private val log = LogTag("DialogScope")

/** 所有者のキャンセルを継承し、個々のダイアログ操作の失敗は他の操作へ伝播させない。 */
fun createDialogScope(
    parentContext: CoroutineContext,
    onFailure: (Throwable) -> Unit = {},
): CoroutineScope {
    val handler = CoroutineExceptionHandler { _, failure ->
        if (failure !is CancellationException) {
            log.e(failure, "Dialog operation failed")
            // 計測の失敗で操作エラーの通知や、他のコルーチンの動作を妨げない。
            runCatching { telemetry.e(failure) }
            runCatching { onFailure(failure) }.onFailure {
                log.e(it, "Could not publish dialog operation error")
            }
        }
    }
    return CoroutineScope(parentContext + SupervisorJob(parentContext[Job]) + handler)
}

/** 単独でComposeする部品でも所有者の寿命と同じ例外処理を使用する。 */
@Composable
internal fun rememberDialogScope(): CoroutineScope {
    val owner = rememberCoroutineScope()
    return remember(owner) { createDialogScope(owner.coroutineContext) }
}
