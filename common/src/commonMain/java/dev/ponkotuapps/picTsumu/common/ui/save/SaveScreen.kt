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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.DEFAULT_PREVIEW_MAX_PIXELS
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.MAX_DISPLAY_IMAGE_EDGE
import dev.ponkotuapps.picTsumu.common.model.OutputFolderType
import dev.ponkotuapps.picTsumu.common.model.SaveController
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.process_log
import dev.ponkotuapps.picTsumu.common.ui.dragVerticalScroll
import org.jetbrains.compose.resources.stringResource

private const val PREVIEW_HEIGHT_FRACTION = 0.5f

@Composable
internal fun SaveScreen(
    saveController: SaveController,
    previewSizeLimit: State<IntSize>,
    appHeight: Dp,
) {
    val state = saveController.picTsumuController.uiState
    val preferences = saveController.picTsumuController.preferences
    val editorState = state.snapshot.collectAsState()
    val editorSnapshot by editorState

    val emptyRow by preferences.emptyRowHeight.state()
    val emptyColumn by preferences.emptyColumnWidth.state()
    val options = LayoutOptions(
        emptyRowHeight = emptyRow.toFloat(),
        emptyColumnWidth = emptyColumn.toFloat(),
    )

    val maxPixels = preferences.previewMaxPixels.state().value
        .takeIf { it > 0 } ?: DEFAULT_PREVIEW_MAX_PIXELS

    val previewSizeLimitValue = previewSizeLimit.value
    val previewKey = PreviewRequestKey.create(
        editorSnapshot.table,
        previewSizeLimitValue.width.coerceIn(1, MAX_DISPLAY_IMAGE_EDGE),
        previewSizeLimitValue.height.coerceIn(1, MAX_DISPLAY_IMAGE_EDGE),
        options,
        maxPixels,
    )

    val destinationDirectory = saveController.outputFolder.collectAsState().value
    val requested = editorSnapshot.previewRequestKey == previewKey
    val inspection = rememberSaveInspection(
        state = state,
        editorState = editorState,
        emptyRow = emptyRow,
        emptyColumn = emptyColumn,
        saveController = saveController,
        destinationDirectory = destinationDirectory,
        requested = requested,
        layoutKey = previewKey.layout.copy(
            output = previewKey.layout.output.copy(
                format = editorSnapshot.table.output.format,
            ),
        ),
    )

    RequestSavePreview(
        state = state,
        previewKey = previewKey,
        options = options,
        maxPixels = maxPixels,
        saveController = saveController,
    )

    val canSave = when {
        editorSnapshot.isBusy -> false
        editorSnapshot.table.cells.isEmpty() -> false
        inspection.sourceReadable != true -> false
        !inspection.destinationNameReady -> false
        inspection.nameResult.isFailure -> false
        inspection.dimensions?.isSuccess != true -> false
        destinationDirectory == null -> false
        saveController.outputFolderType == OutputFolderType.Android &&
            !validAndroidOutputFolder(destinationDirectory) -> false

        !canSaveWithWorkSpace(true, inspection.workSpace) -> false
        !canSaveWithDestinationSpace(true, inspection.destinationSpace) -> false
        !canSaveWithPreview(
            requested,
            editorSnapshot.previewLoading,
            editorSnapshot.previewError,
            editorSnapshot.previewImage != null,
        ) -> false

        else -> true
    }
    Column(modifier = Modifier.fillMaxSize()) {
        SaveToolbar(
            editorState = editorState,
            preferences = preferences,
            saveController = saveController,
            emptyRow = emptyRow,
            emptyColumn = emptyColumn,
            canSave = canSave,
            onSave = inspection.onSave,
        )
        Column(
            modifier = Modifier.weight(1f)
                .fillMaxWidth()
                .dragVerticalScroll()
                .testTag("save-scroll"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val showPreview = editorSnapshot.table.cells.isNotEmpty()
            if (showPreview) {
                SavePreviewPanel(
                    requested = requested,
                    previewLoading = editorSnapshot.previewLoading,
                    previewError = editorSnapshot.previewError,
                    previewImage = editorSnapshot.previewImage,
                    previewProgress = editorSnapshot.previewProgress,
                    previewHeight = (appHeight * PREVIEW_HEIGHT_FRACTION)
                        .coerceAtLeast(120.dp),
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
                    saveController,
                    inspection.nameResult,
                    destinationDirectory,
                )
                val processLog = state.saveProgress.collectAsState().value.log
                if (processLog.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(Res.string.process_log),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(processLog)
                }
            }
        }
    }
}
