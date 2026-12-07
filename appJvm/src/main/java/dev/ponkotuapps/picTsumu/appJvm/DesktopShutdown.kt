package dev.ponkotuapps.picTsumu.appJvm

/** JVM shutdown hook と通常終了で、初期化済み資源を取得の逆順に一度だけ閉じる。 */
internal class DesktopShutdown(
    private val onFailure: (String, Throwable) -> Unit,
    private val onComplete: () -> Unit,
) : AutoCloseable {
    private val actions = ArrayDeque<Pair<String, () -> Unit>>()
    private var closed = false

    /** 初期化と登録を排他的に行い、終了処理との間に未登録の資源を作らない。 */
    @Synchronized
    fun <T> acquire(name: String, create: () -> T, cleanup: (T) -> Unit): T {
        check(!closed) { "Desktop shutdown already started" }
        val value = create()
        actions.addFirst(name to { cleanup(value) })
        return value
    }

    /** 後から到達した呼出しも、先行する終了処理の完了まで待つ。 */
    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        while (actions.isNotEmpty()) {
            val (name, cleanup) = actions.removeFirst()
            runCatching { cleanup() }.onFailure { onFailure(name, it) }
        }
        onComplete()
    }
}
