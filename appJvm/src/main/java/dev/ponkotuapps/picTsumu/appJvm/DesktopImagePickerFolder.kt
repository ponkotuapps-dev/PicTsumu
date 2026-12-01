package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.pref.AppPref
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/** Remembers the source directory of the last approved Desktop image selection. */
internal class DesktopImagePickerFolder(private val preferences: AppPref) {
    /** Returns null to use the system default when the stored folder is absent or inaccessible. */
    fun initialDirectory(): File? = preferences.desktopInputFolder.value?.let { stored ->
        runCatching {
            Path.of(stored).takeIf { it.isAbsolute && Files.isDirectory(it) && Files.isReadable(it) }?.toFile()
        }.getOrNull()
    }

    /** Cancelling the dialog does not change the stored source directory. */
    fun rememberSelection(selected: Path?) {
        val parent = selected?.toAbsolutePath()?.normalize()?.parent ?: return
        preferences.desktopInputFolder.set(parent.toString())
    }
}
