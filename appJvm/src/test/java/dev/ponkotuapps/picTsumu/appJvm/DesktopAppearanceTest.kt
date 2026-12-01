package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.pref.AppLanguage
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.DesktopUiScale
import dev.ponkotuapps.picTsumu.common.util.DispatcherProviderImpl
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.util.Locale

class DesktopAppearanceTest : FreeSpec({
    "言語選択はシステムのロケールに戻せる" {
        AppLanguage.System.desktopLocale(Locale.FRANCE) shouldBe Locale.FRANCE
        AppLanguage.English.desktopLocale(Locale.JAPAN) shouldBe Locale.ENGLISH
        AppLanguage.Japanese.desktopLocale(Locale.US) shouldBe Locale.JAPANESE
    }
    "UI倍率はJVMで使用可能な整数倍率であり自動設定を尊重する" {
        DesktopUiScale.System.java2dScale() shouldBe null
        DesktopUiScale.Scale100.java2dScale() shouldBe "1"
        DesktopUiScale.Scale200.java2dScale() shouldBe "2"
        DesktopUiScale.Scale300.java2dScale() shouldBe "3"
    }
    "表示設定は再起動後も復元する" {
        val root = Files.createTempDirectory("pictsumu-appearance-")
        try {
            val file = root.resolve(JvmPrefStoreFactory.prefFileName(AppPref.STORE_NAME))
            startupDesktopUiScale(root) shouldBe DesktopUiScale.System
            val dispatchers = DispatcherProviderImpl()
            val store = JvmPrefStore(file, dispatchers)
            val pref = AppPref(store)
            pref.language.value shouldBe AppLanguage.System
            pref.desktopUiScale.value shouldBe DesktopUiScale.System
            pref.language.set(AppLanguage.Japanese)
            pref.desktopUiScale.set(DesktopUiScale.Scale200)
            withContext(dispatchers.io) { store.updateDurably { } }
            val reopened = AppPref(JvmPrefStore(file, dispatchers))
            reopened.language.value shouldBe AppLanguage.Japanese
            reopened.desktopUiScale.value shouldBe DesktopUiScale.Scale200
            startupDesktopUiScale(root) shouldBe DesktopUiScale.Scale200
            Files.writeString(file, """{"desktopUiScale":"Unknown"}""")
            startupDesktopUiScale(root) shouldBe DesktopUiScale.System
            Files.writeString(file, "broken JSON")
            startupDesktopUiScale(root) shouldBe DesktopUiScale.System
        } finally {
            root.toFile().deleteRecursively()
        }
    }
})
