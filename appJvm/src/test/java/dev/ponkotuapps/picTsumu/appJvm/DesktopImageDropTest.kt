@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.draganddrop.DragAndDropTransferAction
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.io.File
import java.io.IOException

@OptIn(ExperimentalComposeUiApi::class)
internal class DesktopImageDropTest : FreeSpec({
    fun fileList(value: Any): Transferable = object : Transferable {
        override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor)
        override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.javaFileListFlavor
        override fun getTransferData(flavor: DataFlavor): Any = value
    }
    "accepts ordered file lists and rejects invalid transfer data" {
        val file = File("/tmp/selected image.png")
        droppedFiles({ fileList(listOf(file)) }) shouldBe DroppedFileResult.Accepted(listOf(file.toPath()))
        droppedFiles({ fileList(emptyList<File>()) }) shouldBe DroppedFileResult.Invalid
        droppedFiles({
            fileList(listOf(file, File("/tmp/second.png")))
        }) shouldBe DroppedFileResult.Accepted(listOf(file.toPath(), File("/tmp/second.png").toPath()))
        droppedFiles({ fileList(listOf("not a file")) }) shouldBe DroppedFileResult.Invalid
        droppedFiles({ StringSelection("/tmp/image.png") }) shouldBe DroppedFileResult.Invalid
    }
    "a failing data source is rejected" {
        val recorded = mutableListOf<Throwable>()
        val data = object : Transferable {
            override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor)
            override fun isDataFlavorSupported(flavor: DataFlavor) = true
            override fun getTransferData(flavor: DataFlavor): Any = throw IOException("failed transfer")
        }
        droppedFiles({
            data
        }) {
            recorded.add(it)
            error("telemetry failed")
        } shouldBe DroppedFileResult.TransferFailed
        recorded.size shouldBe 1
        recorded.single().message shouldBe "failed transfer"
        droppedFiles({
            throw IOException("transfer unavailable")
        }) { recorded.add(it) } shouldBe DroppedFileResult.TransferFailed
        recorded.last().message shouldBe "transfer unavailable"
    }
    "only copy actions may succeed, preserving the source" {
        isCopyDrop(DragAndDropTransferAction.Copy) shouldBe true
        isCopyDrop(DragAndDropTransferAction.Move) shouldBe false
        isCopyDrop(DragAndDropTransferAction.Link) shouldBe false
        isCopyDrop(null) shouldBe false
    }
})
