package dev.ponkotuapps.picTsumu.common.pref

/**
 * PrefStore を作成するファクトリ
 */
interface PrefStoreFactory {
    /** 同じファクトリでは同名ストアを共有する。名前は空でない UTF-8 文字列で最大 180 バイト。 */
    fun prefStore(storeName: String): PrefStore
}
