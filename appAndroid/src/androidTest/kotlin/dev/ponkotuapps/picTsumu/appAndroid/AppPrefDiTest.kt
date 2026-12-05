@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreFactory
import dev.ponkotuapps.picTsumu.common.pref.appPref
import dev.ponkotuapps.picTsumu.common.util.koin
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec

internal class AppPrefDiTest : FreeSpec({
    "起動時にアプリ用ストアを使う AppPref を供給する" {
        val preferences = koin.get<AppPref>()
        (appPref === preferences) shouldBe true
        (koin.get<AppPref>() === preferences) shouldBe true
        val store = koin.get<PrefStoreFactory>().prefStore(AppPref.STORE_NAME)
        (preferences.theme.store === store) shouldBe true
    }
})
