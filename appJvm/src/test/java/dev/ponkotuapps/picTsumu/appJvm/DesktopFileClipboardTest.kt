@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.IOException
import java.nio.file.Files

internal class DesktopFileClipboardTest : FreeSpec({
    "保存画像をファイルリストとしてクリップボードに渡す" {
        val directory = Files.createTempDirectory("pictsumu-clipboard-")
        try {
            val path = Files.writeString(directory.resolve("画像 name.webp"), "fixture")
            val clipboard = Clipboard("test")
            copySavedFile(path, clipboard)
            val value = clipboard.getContents(null)
            value.isDataFlavorSupported(DataFlavor.javaFileListFlavor) shouldBe true
            value.getTransferData(DataFlavor.javaFileListFlavor) shouldBe listOf(path.toFile())
            shouldThrow<UnsupportedFlavorException> { value.getTransferData(DataFlavor.stringFlavor) }
            Files.readString(path) shouldBe "fixture"
            shouldThrow<IOException> { copySavedFile(directory.resolve("missing"), clipboard) }
            value.getTransferData(DataFlavor.javaFileListFlavor) shouldBe listOf(path.toFile())
        } finally { directory.toFile().deleteRecursively() }
    }
    "保存画像の絶対パスをファイルではなくテキストとしてコピーする" {
        val directory = Files.createTempDirectory("pictsumu-clipboard-path-")
        try {
            val path = Files.writeString(directory.resolve("画像 name.webp"), "fixture")
            val clipboard = Clipboard("test")
            copySavedFile(path, clipboard)
            copySavedFilePath(directory.resolve(".").resolve(path.fileName), clipboard)
            val value = clipboard.getContents(null)
            value.isDataFlavorSupported(DataFlavor.stringFlavor) shouldBe true
            value.isDataFlavorSupported(DataFlavor.javaFileListFlavor) shouldBe false
            value.getTransferData(DataFlavor.stringFlavor) shouldBe path.toAbsolutePath().normalize().toString()
            Files.readString(path) shouldBe "fixture"
        } finally { directory.toFile().deleteRecursively() }
    }
})
