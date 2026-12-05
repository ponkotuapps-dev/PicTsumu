@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.pref

import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.pref_theme
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

private enum class TestMode {
    FIRST, SECOND;
    override fun toString() = "display-$name"
}

internal class PrefItemEnumTest : FreeSpec({
    "enum は名前で保存し不明な値には既定値を使う" {
        val store = PrefStoreMock()
        val pref = store.enumPref("mode", TestMode.FIRST, Res.string.pref_theme)
        pref.value shouldBe TestMode.FIRST
        pref.set(TestMode.SECOND)
        store.all().value["mode"] shouldBe "SECOND"
        pref.value shouldBe TestMode.SECOND
        pref.flow.first() shouldBe TestMode.SECOND
        store.update { set("mode", "obsolete") }
        pref.value shouldBe TestMode.FIRST
        pref.flow.first() shouldBe TestMode.FIRST
    }

    "nullable enum は null をキーの削除として扱う" {
        val store = PrefStoreMock()
        val pref = store.nullableEnumPref<TestMode>("mode", titleId = Res.string.pref_theme)
        pref.value shouldBe null
        pref.set(TestMode.SECOND)
        pref.value shouldBe TestMode.SECOND
        pref.set(null)
        store.all().value.containsKey("mode") shouldBe false
        pref.flow.first() shouldBe null
        store.update { set("mode", "unknown") }
        pref.value shouldBe null
        store.nullableEnumPref("mode", TestMode.FIRST, Res.string.pref_theme).value shouldBe TestMode.FIRST
    }
})
