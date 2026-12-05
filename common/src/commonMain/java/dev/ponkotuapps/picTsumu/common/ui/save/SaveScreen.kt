package dev.ponkotuapps.picTsumu.common.ui.save

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.DEFAULT_PREVIEW_MAX_PIXELS
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.MAX_DISPLAY_IMAGE_EDGE
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.process_log
import dev.ponkotuapps.picTsumu.common.ui.AppInteractionState
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.dragVerticalScroll
import org.jetbrains.compose.resources.stringResource

private const val PREVIEW_HEIGHT_FRACTION = 0.5f

@Composable
internal fun SaveScreen(
    state: PicTsumuUiState,
    interactionState: State<AppInteractionState>,
    preferences: AppPref,
    callbacks: SaveScreenCallbacks,
    previewScreenSize: IntSize,
    previewImage: ImageBitmap?,
    previewLoading: Boolean,
    previewError: String?,
    processLog: String?,
    showDesktopOutputFolder: Boolean,
    showAndroidOutputFolder: Boolean,
    appHeight: Dp,
    desktopOutputFolderState: State<String?>,
) {
    val canEditOutputName = interactionState.value.canEditOutputName
    val desktopOutputDirectory by desktopOutputFolderState
    val previewEnabled = interactionState.value.previewEnabled

    val editorState = state.snapshot.collectAsState()
    val editorSnapshot by editorState
    val emptyRow by preferences.emptyRowHeight.state()
    val emptyColumn by preferences.emptyColumnWidth.state()
    val previewHeight = (appHeight * PREVIEW_HEIGHT_FRACTION).coerceAtLeast(120.dp)
    val options = LayoutOptions(emptyRow.toFloat(), emptyColumn.toFloat())
    val configuredMaxPixels by preferences.previewMaxPixels.state()
    val maxPixels = configuredMaxPixels.takeIf { it > 0 } ?: DEFAULT_PREVIEW_MAX_PIXELS
    val previewKey = PreviewRequestKey.create(
        editorSnapshot.table,
        previewScreenSize.width.coerceIn(1, MAX_DISPLAY_IMAGE_EDGE),
        previewScreenSize.height.coerceIn(1, MAX_DISPLAY_IMAGE_EDGE),
        options,
        maxPixels,
    )
    val output = editorSnapshot.table.output
    val layoutKey = previewKey.layout.copy(output = previewKey.layout.output.copy(format = output.format))
    val destinationDirectory = when {
        showDesktopOutputFolder -> desktopOutputDirectory
        showAndroidOutputFolder -> editorSnapshot.outputFolder
        else -> null
    }
    val destinationRequired = showDesktopOutputFolder || showAndroidOutputFolder
    val requested = editorSnapshot.previewRequestKey == previewKey
    val inspection = rememberSaveInspection(
        state,
        editorState,
        layoutKey,
        emptyRow,
        emptyColumn,
        callbacks,
        desktopOutputDirectory,
        showDesktopOutputFolder,
        destinationDirectory,
        destinationRequired,
        previewEnabled,
        requested,
    )
    RequestSavePreview(state, previewKey, options, maxPixels, previewEnabled, callbacks)
    val canSave = !editorSnapshot.isBusy && editorSnapshot.table.cells.isNotEmpty() &&
        inspection.sourceReadable == true && canSaveWithWorkSpace(true, inspection.workSpace) &&
        (!showDesktopOutputFolder || desktopOutputDirectory != null) &&
        (
            !destinationRequired || (
                destinationDirectory != null && canSaveWithDestinationSpace(
                    true,
                    inspection.destinationSpace,
                )
                )
            ) &&
        inspection.destinationNameReady && inspection.nameResult.isSuccess &&
        inspection.dimensions?.isSuccess == true &&
        (!showAndroidOutputFolder || validAndroidOutputFolder(editorSnapshot.outputFolder)) &&
        canSaveWithPreview(
            previewEnabled,
            requested,
            previewLoading,
            previewError,
            previewImage != null,
        )
    Column(modifier = Modifier.fillMaxSize()) {
        SaveToolbar(editorState, preferences, callbacks, emptyRow, emptyColumn, canSave, inspection.onSave)
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().dragVerticalScroll().testTag("save-scroll"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val showPreview = previewEnabled && editorSnapshot.table.cells.isNotEmpty()
            if (showPreview) {
                SavePreviewPanel(
                    requested,
                    previewLoading,
                    previewError,
                    previewImage,
                    editorSnapshot.previewProgress,
                    previewHeight,
                )
            }
            Column(
                Modifier.widthIn(max = 500.dp).fillMaxWidth().testTag("save-content")
                    .padding(start = 16.dp, end = 16.dp, top = if (showPreview) 0.dp else 16.dp, bottom = 16.dp),
            ) {
                SaveOutputInformation(editorSnapshot.table.cells.isNotEmpty(), inspection, destinationDirectory)
                SaveOutputSettings(
                    state,
                    editorSnapshot,
                    callbacks,
                    inspection.nameResult,
                    canEditOutputName,
                    desktopOutputDirectory,
                    showDesktopOutputFolder,
                    showAndroidOutputFolder,
                )
                if (!processLog.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(Res.string.process_log), style = MaterialTheme.typography.titleMedium)
                    Text(processLog)
                }
            }
        }
    }
}
