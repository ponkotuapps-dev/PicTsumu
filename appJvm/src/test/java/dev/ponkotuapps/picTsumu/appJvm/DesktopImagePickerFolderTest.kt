package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.util.DispatcherProviderImpl
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.withContext
import java.nio.file.Files

class DesktopImagePickerFolderTest : FreeSpec({
    "画像選択先を記憶し、取消時は維持し、再起動しても復元する" {
        val root = Files.createTempDirectory("pictsumu-image-picker-")
        try {
            val dispatchers = DispatcherProviderImpl()
            val file = root.resolve("prefs.json")
            val store = JvmPrefStore(file, dispatchers)
            val preferences = AppPref(store)
            val picker = DesktopImagePickerFolder(preferences)
            val first = Files.createDirectory(root.resolve("旅行 photos"))
            val second = Files.createDirectory(root.resolve("別のフォルダ"))
            picker.initialDirectory() shouldBe null
            picker.rememberSelection(first.resolve("image.png"))
            picker.initialDirectory() shouldBe first.toFile()
            picker.rememberSelection(null)
            picker.initialDirectory() shouldBe first.toFile()
            picker.rememberSelection(second.resolve("image.jpg"))
            picker.initialDirectory() shouldBe second.toFile()
            preferences.desktopOutputFolder.value shouldBe null
            withContext(dispatchers.io) { store.updateDurably { } }
            val restored = AppPref(JvmPrefStore(file, dispatchers))
            val restoredPicker = DesktopImagePickerFolder(restored)
            restoredPicker.initialDirectory() shouldBe second.toFile()
            Files.delete(second)
            restoredPicker.initialDirectory() shouldBe null
            restored.desktopInputFolder.set("invalid\u0000path")
            restoredPicker.initialDirectory() shouldBe null
            restored.desktopInputFolder.set(file.toString())
            restoredPicker.initialDirectory() shouldBe null
            restored.desktopInputFolder.set("relative")
            restoredPicker.initialDirectory() shouldBe null
            withContext(dispatchers.io) { store.updateDurably { } }
        } finally {
            root.toFile().deleteRecursively()
        }
    }
})
