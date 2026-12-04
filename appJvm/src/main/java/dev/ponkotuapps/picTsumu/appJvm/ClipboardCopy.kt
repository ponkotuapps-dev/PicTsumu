package dev.ponkotuapps.picTsumu.appJvm

import java.awt.Toolkit
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** Offer the saved file itself, so another desktop app can paste or attach it. */
internal fun copySavedFile(path: Path, clipboard: Clipboard = Toolkit.getDefaultToolkit().systemClipboard) {
    val file = path.toAbsolutePath().normalize()
    if (!Files.isRegularFile(file)) throw IOException("Saved image is unavailable")
    clipboard.setContents(
        object : Transferable {
            override fun getTransferDataFlavors(): Array<DataFlavor> =
                arrayOf(DataFlavor.javaFileListFlavor)

            override fun isDataFlavorSupported(flavor: DataFlavor): Boolean =
                flavor == DataFlavor.javaFileListFlavor

            override fun getTransferData(flavor: DataFlavor): Any = when {
                !isDataFlavorSupported(flavor) -> throw UnsupportedFlavorException(flavor)
                else -> listOf(file.toFile())
            }
        },
        null,
    )
}


/** 保存先の絶対ファイルパスだけをプレーンテキストとしてコピーする。 */
internal fun copySavedFilePath(path: Path, clipboard: Clipboard = Toolkit.getDefaultToolkit().systemClipboard) {
    clipboard.setContents(StringSelection(path.toAbsolutePath().normalize().toString()), null)
}
