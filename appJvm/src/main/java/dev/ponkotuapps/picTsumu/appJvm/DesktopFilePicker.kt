package dev.ponkotuapps.picTsumu.appJvm

import androidx.compose.ui.awt.ComposeWindow
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.choose_image
import dev.ponkotuapps.picTsumu.common.resources.choose_output_folder
import dev.ponkotuapps.picTsumu.common.resources.image_file_filter
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.resolve
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import java.lang.ref.WeakReference
import java.nio.file.Path
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

/** Owns the parent window and native file chooser operations for one controller. */
internal class DesktopFilePicker(
    private val controller: DesktopController,
    private val preferences: AppPref,
    private val dispatchers: DispatcherProvider,
) {
    private val imagePickerFolder = DesktopImagePickerFolder(preferences)
    private var refWindow: WeakReference<ComposeWindow>? = null

    fun attachWindow(window: ComposeWindow) {
        refWindow = WeakReference(window)
    }

    fun detachWindow(window: ComposeWindow) {
        if (refWindow?.get() === window) refWindow = null
    }

    fun chooseDestination() {
        val window = refWindow?.get() ?: return
        controller.chooseDestination {
            val chooser = JFileChooser(controller.picTsumuController.saveController.outputFolder.value).apply {
                dialogTitle = Res.string.choose_output_folder.resolve()
                fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            }
            when (chooser.showOpenDialog(window)) {
                JFileChooser.APPROVE_OPTION -> controller.picTsumuController.saveController.onOutputFolderChange(
                    chooser.selectedFile.toPath().toAbsolutePath().normalize().toString(),
                )

                JFileChooser.CANCEL_OPTION -> Unit
                else -> error("Output folder picker failed")
            }
        }
    }

    fun importArchive(onSelected: (Path) -> Unit) {
        val window = refWindow?.get() ?: return
        if (controller.beginImageSelection()) {
            controller.picTsumuController.dialogScope.launch(dispatchers.main) {
                try {
                    if (window.isDisplayable) {
                        val chooser = JFileChooser().apply {
                            fileFilter = FileNameExtensionFilter("ZIP", "zip")
                        }
                        val selected = when (chooser.showOpenDialog(window)) {
                            JFileChooser.APPROVE_OPTION -> chooser.selectedFile.toPath()
                            JFileChooser.CANCEL_OPTION -> null
                            else -> error("Archive picker failed")
                        }
                        if (selected != null) {
                            onSelected(selected)
                        }
                    }
                } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
                    // The platform entry point must recover from callback failures.
                    controller.pickerFailed(failure, destination = false)
                } finally {
                    controller.endImageSelection()
                }
            }
        }
    }

    fun chooseImage(x: Int, y: Int) {
        val window = refWindow?.get() ?: return
        if (controller.beginImageSelection()) {
            controller.picTsumuController.dialogScope.launch(dispatchers.main) {
                try {
                    if (window.isDisplayable) {
                        val chooser = JFileChooser(
                            imagePickerFolder.initialDirectory(),
                        ).apply {
                            dialogTitle = getString(Res.string.choose_image)
                            fileFilter = FileNameExtensionFilter(
                                getString(Res.string.image_file_filter),
                                "png",
                                "jpg",
                                "jpeg",
                                "webp",
                            )
                        }
                        val selected = when (chooser.showOpenDialog(window)) {
                            JFileChooser.APPROVE_OPTION -> chooser.selectedFile.toPath()
                            JFileChooser.CANCEL_OPTION -> null
                            else -> error("Image picker failed")
                        }
                        imagePickerFolder.rememberSelection(selected)
                        controller.endImageSelection()
                        if (selected != null) {
                            val tableController = controller.picTsumuController.tableController
                            (tableController as DesktopTableController).importImage(selected, x, y)
                        }
                    }
                } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
                    // The platform entry point must recover from callback failures.
                    controller.pickerFailed(failure, destination = false)
                } finally {
                    controller.endImageSelection()
                }
            }
        }
    }
}
