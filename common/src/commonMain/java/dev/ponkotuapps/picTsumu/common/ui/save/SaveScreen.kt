package dev.ponkotuapps.picTsumu.common.ui.save

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.DEFAULT_PREVIEW_MAX_PIXELS
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.MAX_DISPLAY_IMAGE_EDGE
import dev.ponkotuapps.picTsumu.common.model.OutputFolderType
import dev.ponkotuapps.picTsumu.common.model.OutputName
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.SaveController
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.desktop_output_folder
import dev.ponkotuapps.picTsumu.common.resources.destination_available
import dev.ponkotuapps.picTsumu.common.resources.destination_checking
import dev.ponkotuapps.picTsumu.common.resources.destination_full
import dev.ponkotuapps.picTsumu.common.resources.destination_invalid
import dev.ponkotuapps.picTsumu.common.resources.destination_unknown
import dev.ponkotuapps.picTsumu.common.resources.output_dimensions
import dev.ponkotuapps.picTsumu.common.resources.output_dimensions_invalid
import dev.ponkotuapps.picTsumu.common.resources.output_dimensions_pending
import dev.ponkotuapps.picTsumu.common.resources.output_folder_not_selected
import dev.ponkotuapps.picTsumu.common.resources.pref_output_format
import dev.ponkotuapps.picTsumu.common.resources.process_log
import dev.ponkotuapps.picTsumu.common.resources.source_check_failed
import dev.ponkotuapps.picTsumu.common.resources.source_check_pending
import dev.ponkotuapps.picTsumu.common.resources.workspace_available
import dev.ponkotuapps.picTsumu.common.resources.workspace_checking
import dev.ponkotuapps.picTsumu.common.resources.workspace_full
import dev.ponkotuapps.picTsumu.common.resources.workspace_unknown
import dev.ponkotuapps.picTsumu.common.ui.formatStorageSpace
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceAction
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceSpinner
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceTab
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import dev.ponkotuapps.picTsumu.common.util.toCommaString
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import me.zhanghai.compose.preference.LocalPreferenceTheme
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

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
            requested = requested,
            loading = editorSnapshot.previewLoading,
            error = editorSnapshot.previewError,
            hasImage = editorSnapshot.previewImage != null,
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
        val showPreview = editorSnapshot.table.cells.isNotEmpty()
        PreferenceTab(
            scrollTag = "save-scroll",
            contentTag = "save-content",
            modifier = Modifier.weight(1f),
            contentTopPadding = if (showPreview) 0.dp else 16.dp,
            beforeContent = {
                if (showPreview) {
                    SavePreviewPanel(
                        requested = requested,
                        previewLoading = editorSnapshot.previewLoading,
                        previewError = editorSnapshot.previewError,
                        previewImage = editorSnapshot.previewImage,
                        previewProgress = editorSnapshot.previewProgress,
                        onImageTap = rememberPreviewCellEditor(
                            saveController.picTsumuController,
                            previewKey,
                        ),
                        previewHeight = (appHeight * PREVIEW_HEIGHT_FRACTION)
                            .coerceAtLeast(120.dp),
                    )
                }
            },
        ) {
            val output = editorSnapshot.table.output
            val canEditOutputMetadata = editorSnapshot.canEditOutputMetadata
            val nameResult = inspection.nameResult
            if (editorSnapshot.table.cells.isNotEmpty()) {
                SaveStatusInformation(
                    processLog = state.saveProgress.collectAsState().value.log,
                    sourceReadable = inspection.sourceReadable,
                    dimensions = inspection.dimensions,
                )
            }
            PreferenceSpinner(
                value = output.format,
                items = ProjectTable.OutputFormat.entries,
                onValueChange = { saveController.onOutputSettingsChange(output.copy(format = it)) },
                title = stringResource(Res.string.pref_output_format),
                enabled = (canEditOutputMetadata),
                itemTextProvider = { it.name },
            )
            OutputQualityField(
                output = output,
                enabled = canEditOutputMetadata,
                onConfirm = { format, value ->
                    // 確定時点の設定を基に更新し、他の項目を上書きしない。
                    val current = state.table.output
                    if (current.format == format && state.snapshot.value.canEditOutputMetadata) {
                        val updated = when (format) {
                            ProjectTable.OutputFormat.JPEG -> current.copy(jpegQuality = value)
                            ProjectTable.OutputFormat.WEBP -> current.copy(webpQuality = value)
                            ProjectTable.OutputFormat.PNG -> current.copy(pngCompressionLevel = value)
                        }
                        if (updated != current) saveController.onOutputSettingsChange(updated)
                    }
                },
            )
            Spacer(Modifier.height(12.dp))
            FileNameField(
                name = editorSnapshot.outputName,
                result = nameResult,
                enabled = canEditOutputMetadata,
                validate = { draft ->
                    runCatching {
                        val suffix = when (output.format) {
                            ProjectTable.OutputFormat.PNG -> ".png"
                            ProjectTable.OutputFormat.JPEG -> ".jpg"
                            ProjectTable.OutputFormat.WEBP -> ".webp"
                        }
                        OutputName.candidate(
                            draft,
                            Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()),
                            suffix,
                        ) { false }
                    }
                },
                onChange = saveController::onOutputNameChange,
            )
            Spacer(Modifier.height(12.dp))

            when (saveController.outputFolderType) {
                OutputFolderType.Android -> {
                    OutputFolderField(
                        folder = destinationDirectory.orEmpty(),
                        enabled = canEditOutputMetadata,
                        onChange = saveController::onOutputFolderChange,
                    )
                }

                OutputFolderType.Desktop -> {
                    PreferenceAction(
                        title = stringResource(Res.string.desktop_output_folder),
                        subtitle = destinationDirectory ?: stringResource(Res.string.output_folder_not_selected),
                        enabled = canEditOutputMetadata,
                        onClick = saveController::onChooseDesktopOutputDirectory,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.preferenceTextPadding()) {
                val appColors = appColors()
                val space = inspection.workSpace
                when {
                    space == null -> Text(stringResource(Res.string.workspace_checking))
                    space.isFailure -> Text(stringResource(Res.string.workspace_unknown))
                    else -> space.getOrNull()?.let { bytes ->
                        val amount = formatStorageSpace(bytes)
                        Text(stringResource(Res.string.workspace_available, amount))
                        if (bytes == 0L) {
                            Text(
                                stringResource(Res.string.workspace_full),
                                color = appColors.fgError,
                            )
                        }
                    }
                }
                if (destinationDirectory != null) {
                    DestinationSpaceIndicator(inspection.destinationSpace)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Align plain text with Preference's title without applying its vertical padding or row height. */
@Composable
private fun Modifier.preferenceTextPadding(): Modifier {
    val rowPadding = LocalPreferenceTheme.current.padding
    val direction = LocalLayoutDirection.current
    return padding(
        start = rowPadding.calculateStartPadding(direction),
        end = rowPadding.calculateEndPadding(direction),
    )
}

@Composable
private fun SaveStatusInformation(
    processLog: String,
    sourceReadable: Boolean?,
    dimensions: Result<Pair<Int, Int>>?,
) {
    val appColors = appColors()
    Column(Modifier.preferenceTextPadding()) {
        if (processLog.isNotBlank()) {
            Text(
                text = stringResource(Res.string.process_log),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(processLog)
        }
        when (sourceReadable) {
            null -> Text(stringResource(Res.string.source_check_pending))
            false -> Text(
                stringResource(Res.string.source_check_failed),
                color = appColors.fgError,
            )
            else -> Unit
        }
        when {
            dimensions == null -> Text(stringResource(Res.string.output_dimensions_pending))
            dimensions.isFailure -> Text(
                stringResource(
                    Res.string.output_dimensions_invalid,
                    dimensions.exceptionOrNull()?.message.orEmpty(),
                ),
                color = appColors.fgError,
            )
            else -> dimensions.getOrNull()?.let { (width, height) ->
                Text(
                    stringResource(
                        Res.string.output_dimensions,
                        width.toCommaString(),
                        height.toCommaString(),
                        (width.toLong() * height).toCommaString(),
                    ),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun DestinationSpaceIndicator(space: Result<Long>?) {
    val appColors = appColors()
    when {
        space == null -> Text(stringResource(Res.string.destination_checking))
        space.exceptionOrNull() is IllegalArgumentException -> Text(
            stringResource(Res.string.destination_invalid),
            color = appColors.fgError,
        )

        space.isFailure -> Text(stringResource(Res.string.destination_unknown))
        else -> space.getOrNull()?.let { bytes ->
            Text(
                stringResource(
                    Res.string.destination_available,
                    formatStorageSpace(bytes),
                ),
            )
            if (bytes == 0L) {
                Text(
                    stringResource(Res.string.destination_full),
                    color = appColors.fgError,
                )
            }
        }
    }
}
