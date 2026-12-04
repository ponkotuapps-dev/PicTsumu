package dev.ponkotuapps.picTsumu.appJvm

import androidx.compose.ui.window.WindowPlacement
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.util.DispatcherProviderImpl
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.withContext
import java.nio.file.Files

class DesktopWindowPreferencesTest : FreeSpec({
    val primary = DesktopWindowBounds(0, 30, 1920, 1010)
    val left = DesktopWindowBounds(-1280, 0, 1280, 720)
    val screens = listOf(primary, left)

    "既存画面の負座標も含めて元の位置とサイズを復元する" {
        val saved = DesktopWindowGeometry(DesktopWindowBounds(-1200, 40, 900, 650))
        restoreDesktopWindow(saved, screens) shouldBe saved
    }
    "画面をまたぐ場合は最も重なる画面内に全体を収める" {
        val saved = DesktopWindowGeometry(DesktopWindowBounds(-100, 900, 900, 600))
        restoreDesktopWindow(saved, screens).bounds shouldBe DesktopWindowBounds(0, 440, 900, 600)
    }
    "取り外したモニター上の位置は主画面中央に移す" {
        val saved = DesktopWindowGeometry(DesktopWindowBounds(-1200, 40, 900, 650), maximized = true)
        restoreDesktopWindow(saved, listOf(primary)) shouldBe DesktopWindowGeometry(
            DesktopWindowBounds(510, 210, 900, 650), maximized = true,
        )
    }
    "解像度や倍率変更で大き過ぎるウィンドウを作業領域以下にする" {
        val small = DesktopWindowBounds(15, 40, 640, 440)
        val saved = DesktopWindowGeometry(DesktopWindowBounds(-50, 0, Int.MAX_VALUE, Int.MAX_VALUE))
        restoreDesktopWindow(saved, listOf(small)).bounds shouldBe small
        restoreDesktopWindow(null, listOf(small)).bounds shouldBe small
    }
    "壊れた値や整数範囲外の値は安全な既定値に戻す" {
        val store = PrefStoreMock()
        store.update {
            set("x", "9999999999999")
            set("y", "10")
            set("width", "-1")
            set("height", "0")
            set("maximized", "true")
        }
        DesktopWindowPreferences(store, screens).geometry shouldBe restoreDesktopWindow(null, screens)
    }
    "移動とリサイズを設定に保存し、最小化・最大化で通常矩形を失わない" {
        val directory = Files.createTempDirectory("pictsumu-window-pref-")
        try {
            val dispatchers = DispatcherProviderImpl()
            val file = directory.resolve("prefs.json")
            val preferences = DesktopWindowPreferences(JvmPrefStore(file, dispatchers), screens)
            val moved = DesktopWindowBounds(-1100, 35, 900, 600)
            preferences.record(moved, WindowPlacement.Floating, false)
            preferences.record(DesktopWindowBounds(0, 0, 1, 1), WindowPlacement.Floating, true)
            preferences.record(primary, WindowPlacement.Maximized, false)
            preferences.geometry shouldBe DesktopWindowGeometry(moved, maximized = true)
            withContext(dispatchers.io) { preferences.flush() }
            val restored = DesktopWindowPreferences(JvmPrefStore(file, dispatchers), screens)
            restored.geometry shouldBe preferences.geometry
            val resized = DesktopWindowBounds(120, 60, 1024, 720)
            restored.record(resized, WindowPlacement.Floating, false)
            withContext(dispatchers.io) { restored.flush() }
            DesktopWindowPreferences(JvmPrefStore(file, dispatchers), screens).geometry shouldBe DesktopWindowGeometry(resized)
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
})
