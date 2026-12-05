@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreFactory
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import org.koin.dsl.koinApplication
import java.nio.file.Files

internal class AppPrefDiTest : FreeSpec({
    "AppPref is a singleton backed by the application preference store" {
        val root = Files.createTempDirectory("pictsumu-app-pref-di-")
        val app = koinApplication { modules(desktopPrefModule(root, JvmLogPrinter())) }
        try {
            val preferences = app.koin.get<AppPref>()
            (app.koin.get<AppPref>() === preferences) shouldBe true
            val store = app.koin.get<PrefStoreFactory>().prefStore(AppPref.STORE_NAME)
            (preferences.theme.store === store) shouldBe true
            AppPref(store).theme.value shouldBe preferences.theme.value
        } finally {
            app.close()
            root.toFile().deleteRecursively()
        }
    }
})
