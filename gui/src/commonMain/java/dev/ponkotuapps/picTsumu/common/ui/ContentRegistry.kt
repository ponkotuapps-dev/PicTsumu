package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

/** ウィンドウの寿命に属する一時的なコンテンツ。永続化しない。 */
class ContentRegistry {
    class Entry internal constructor(
        internal val content: @Composable () -> Unit,
        internal val cancel: () -> Unit,
        internal val retainOnHostRecreate: Boolean,
    ) {
        // ダイアログの表示停止・再開をまたぐ、プロセス内だけのドラフト。
        internal val drafts = mutableMapOf<String, Any>()
    }

    private val entries = mutableStateListOf<Entry>()

    /** UIスレッドで登録する。 */
    fun add(content: @Composable () -> Unit): Entry =
        Entry(content, {}, false).also { entries.add(it) }

    /** UIスレッドで登録を解除する。 */
    fun remove(entry: Entry) {
        if (entries.remove(entry)) entry.cancel()
    }

    /** 所有者の終了時はすべての登録を破棄する。 */
    fun cancelAll() {
        entries.toList().forEach(::remove)
    }

    /** Activity の再生成で古い画面を参照する待機を解除する。 */
    fun cancelTransient() {
        entries.filterNot { it.retainOnHostRecreate }.forEach(::remove)
    }

    /** 登録順に表示し、他の登録の追加・削除でrememberの同一性を変えない。 */
    @Composable
    fun Compose() {
        entries.toList().forEach { entry ->
            key(entry) {
                CompositionLocalProvider(LocalDialogEntry provides entry) { entry.content() }
            }
        }
    }

    /** 結果確定と取消を一度だけ受け付け、呼び出し元の取消時にも解除する。 */
    suspend fun <T> await(
        retainOnHostRecreate: Boolean = false,
        content: @Composable ((T) -> Unit) -> Unit,
    ): T =
        withContext(Dispatchers.Main.immediate) {
            val result = CompletableDeferred<T>()
            // 子ダイアログにも所有者のスコープを継承し、親の待機終了とともに取消する。
            val children = CoroutineScope(currentCoroutineContext() + SupervisorJob(currentCoroutineContext()[Job]))
            val entry = Entry(
                content = {
                    CompositionLocalProvider(
                        LocalDialogScope provides children
                    ) { content { result.complete(it) } }
                },
                cancel = { result.cancel() },
                retainOnHostRecreate = retainOnHostRecreate,
            )
            entries.add(entry)
            try {
                result.await()
            } finally {
                children.cancel()
                withContext(NonCancellable) { remove(entry) }
            }
        }
}

private val LocalDialogEntry = staticCompositionLocalOf<ContentRegistry.Entry?> { null }
internal val LocalContentRegistry = staticCompositionLocalOf<ContentRegistry?> { null }
internal val LocalDialogEditingEnabled = staticCompositionLocalOf { true }
internal val LocalDialogMetadataEnabled = staticCompositionLocalOf { true }
internal val LocalDialogScope = staticCompositionLocalOf<CoroutineScope?> { null }

/** 単独で使用するUI部品・試験でも同じ待機APIを利用する。 */
@Composable
internal fun dialogRegistry(
    editingEnabled: Boolean = true,
    metadataEnabled: Boolean = true,
): ContentRegistry {
    val shared = LocalContentRegistry.current
    val local = remember { ContentRegistry() }
    if (shared == null) {
        CompositionLocalProvider(
            LocalDialogEditingEnabled provides editingEnabled,
            LocalDialogMetadataEnabled provides metadataEnabled,
        ) { local.Compose() }
    }
    return shared ?: local
}

@Composable
internal fun dialogScope(): CoroutineScope {
    return LocalDialogScope.current ?: rememberDialogScope()
}

/** 表示を一時停止しても同じドラフトオブジェクトを使う。永続化は行わない。 */
@Composable
@Suppress("UNCHECKED_CAST")
internal fun <T : Any> rememberDialogState(
    draftKey: String,
    vararg inputs: Any?,
    create: () -> T,
): T {
    val entry = LocalDialogEntry.current
    return remember(entry, draftKey, *inputs) {
        when (entry) {
            null -> create()
            else -> entry.drafts.getOrPut(draftKey, create) as T
        }
    }
}
