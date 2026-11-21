package dev.ponkotuapps.picTsumu.common.pref

import dev.ponkotuapps.picTsumu.common.util.koin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * 設定データを保存するストアのインタフェース
 * 実装は実行環境により異なる
 * 全削除の条件が異なる複数のストアが作成されることに注意
 */
interface PrefStore {
    /**
     * edit{ ... } の レシーバに使われる
     */
    interface PrefUpdater {
        /**
         * keyに対応する値を指定する。nullは設定値の削除として働く
         */
        fun set(key: String, value: String?)

        /**
         * keyに対応する値を削除する。
         */
        fun remove(key: String) = set(key, null)
    }

    /**
     * このストアの設定の内容を全てクリアする
     */
    fun clear()

    /**
     * このストアの設定をまとめて更新する。ブロックが失敗した場合は更新しない。
     * ブロック内から同じストアの update / clear を呼び出してはならない。
     */
    fun update(block: PrefUpdater.() -> Unit)

    /** Return only after persistence succeeds; call from a background dispatcher. */
    fun updateDurably(block: PrefUpdater.() -> Unit)

    /**
     * ストアの全キーを含むマップを監視可能なStateFlowを返す
     */
    fun all(): StateFlow<Map<String, String?>>

    /**
     * ストアの特定のキーの値を読むFlowを返す
     */
    fun get(key: String): Flow<String?> =
        all().map { it[key] }.distinctUntilChanged()
}

/**
 * 単体テスト用サンプル実装
 * どこにも保存しない
 */
class PrefStoreMock : PrefStore {
    private val map = MutableStateFlow<Map<String, String?>>(emptyMap())

    private fun updateImpl(
        block: (newMap: HashMap<String, String?>) -> Unit,
    ) = map.update { old ->
        HashMap(old).also { block(it) }
    }

    override fun update(
        block: PrefStore.PrefUpdater.() -> Unit,
    ) {
        updateImpl { newMap ->
            block.invoke(
                object : PrefStore.PrefUpdater {
                    override fun set(key: String, value: String?) {
                        if (value == null) newMap.remove(key) else newMap[key] = value
                    }
                },
            )
        }
    }

    override fun updateDurably(block: PrefStore.PrefUpdater.() -> Unit) = update(block)

    override fun clear() {
        updateImpl { it.clear() }
    }

    override fun all(): StateFlow<Map<String, String?>> =
        map.asStateFlow()
}

fun prefStore(storeName: String): PrefStore =
    koin.get<PrefStoreFactory>().prefStore(storeName)
