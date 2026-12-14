package dev.ponkotuapps.picTsumu.common.ui.save

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.OutputFolderType
import dev.ponkotuapps.picTsumu.common.model.OutputName
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.SaveController
import dev.ponkotuapps.picTsumu.common.model.TableLayout
import dev.ponkotuapps.picTsumu.common.ui.EditorSnapshot
import dev.ponkotuapps.picTsumu.common.ui.LocalDispatcherProvider
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/** Asynchronous preflight results and the save action share the same remembered state. */
internal data class SaveInspection(
    val nameResult: Result<String>,
    val destinationNameReady: Boolean,
    val dimensions: Result<Pair<Int, Int>>?,
    val sourceReadable: Boolean?,
    val workSpace: Result<Long>?,
    val destinationSpace: Result<Long>?,
    val onSave: () -> Unit,
)

@Composable
private fun rememberDestinationName(
    editorSnapshot: EditorSnapshot,
    saveController: SaveController,
    desktopOutputDirectory: String?,
): Pair<Result<String>, Boolean> {
    val ioDispatcher = LocalDispatcherProvider.current.io
    val output = editorSnapshot.table.output
    val nameResultWithoutDestination = remember(editorSnapshot.outputName, output.format) {
        runCatching {
            val suffix = when (output.format) {
                ProjectTable.OutputFormat.PNG -> ".png"
                ProjectTable.OutputFormat.JPEG -> ".jpg"
                ProjectTable.OutputFormat.WEBP -> ".webp"
            }
            OutputName.candidate(
                editorSnapshot.outputName,
                Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()),
                suffix,
            ) { false }
        }
    }
    val destinationName = remember(
        editorSnapshot.outputName,
        output.format,
        desktopOutputDirectory,
        editorSnapshot.isBusy,
        saveController::onDestinationNameExists,
    ) { mutableStateOf<Result<String>?>(null) }
    LaunchedEffect(
        ioDispatcher,
        editorSnapshot.outputName,
        output.format,
        desktopOutputDirectory,
        editorSnapshot.isBusy,
        saveController::onDestinationNameExists,
    ) {
        if (!editorSnapshot.isBusy && desktopOutputDirectory != null &&
            saveController.outputFolderType == OutputFolderType.Desktop
        ) {
            val template = editorSnapshot.outputName
            val format = output.format
            val time = Clock.System.now()
                .toLocalDateTime(TimeZone.currentSystemDefault())
            destinationName.value = withContext(ioDispatcher) {
                runCatching {
                    val suffix = when (format) {
                        ProjectTable.OutputFormat.PNG -> ".png"
                        ProjectTable.OutputFormat.JPEG -> ".jpg"
                        ProjectTable.OutputFormat.WEBP -> ".webp"
                    }
                    OutputName.candidate(template, time, suffix) {
                        saveController.onDestinationNameExists(desktopOutputDirectory, it)
                    }
                }
            }
        }
    }
    val destinationNameRequired = desktopOutputDirectory != null &&
        saveController.outputFolderType == OutputFolderType.Desktop
    val nameResult = destinationName.value ?: nameResultWithoutDestination
    return nameResult to (!destinationNameRequired || destinationName.value != null)
}

@Composable
internal fun rememberOutputDimensions(
    layoutKey: ProjectTable,
    emptyRow: Long,
    emptyColumn: Long,
): Result<Pair<Int, Int>>? {
    val ioDispatcher = LocalDispatcherProvider.current.io
    val dimensionsState = remember(layoutKey, emptyRow, emptyColumn) { mutableStateOf<Result<Pair<Int, Int>>?>(null) }
    LaunchedEffect(layoutKey, emptyRow, emptyColumn, ioDispatcher) {
        if (layoutKey.cells.isNotEmpty()) {
            dimensionsState.value = withContext(ioDispatcher) {
                runCatching {
                    requireNotNull(
                        TableLayout.plan(
                            layoutKey,
                            "/output",
                            "/work",
                            LayoutOptions(emptyRow.toFloat(), emptyColumn.toFloat()),
                        ).outputSize(),
                    )
                }
            }
        }
    }
    val dimensions = dimensionsState.value
    return dimensions
}

private data class SaveSpaceChecks(
    val workSpaceState: MutableState<Result<Long>?>,
    val destinationSpaceState: MutableState<Result<Long>?>,
)

@Composable
private fun rememberSaveSpaceChecks(
    editorSnapshot: EditorSnapshot,
    layoutKey: ProjectTable,
    destinationDirectory: String?,
    saveController: SaveController,
): SaveSpaceChecks {
    val ioDispatcher = LocalDispatcherProvider.current.io
    val output = editorSnapshot.table.output
    val destinationSpaceState =
        remember(destinationDirectory, saveController::onDestinationSpaceBytes) { mutableStateOf<Result<Long>?>(null) }
    LaunchedEffect(destinationDirectory, saveController::onDestinationSpaceBytes, editorSnapshot.isBusy, ioDispatcher) {
        if (!editorSnapshot.isBusy && destinationDirectory != null) {
            destinationSpaceState.value = withContext(ioDispatcher) {
                runCatching { saveController.onDestinationSpaceBytes(destinationDirectory).also { require(it >= 0) } }
            }
        }
    }
    val workSpaceState = remember(saveController::onWorkSpaceBytes) { mutableStateOf<Result<Long>?>(null) }
    LaunchedEffect(
        ioDispatcher,
        saveController::onWorkSpaceBytes,
        layoutKey,
        editorSnapshot.outputName,
        destinationDirectory,
        output,
        editorSnapshot.isBusy,
    ) {
        if (!editorSnapshot.isBusy) {
            workSpaceState.value = withContext(ioDispatcher) {
                runCatching { saveController.onWorkSpaceBytes().also { require(it >= 0) } }
            }
        }
    }
    return SaveSpaceChecks(workSpaceState, destinationSpaceState)
}

@Composable
private fun rememberSourceCheck(
    sourceFiles: List<String>,
    saveController: SaveController,
): MutableState<Boolean?> {
    val ioDispatcher = LocalDispatcherProvider.current.io
    val sourceCheck =
        remember(sourceFiles, saveController::onCheckSource) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(sourceFiles, saveController::onCheckSource, ioDispatcher) {
        sourceCheck.value = withContext(ioDispatcher) {
            sourceFiles.all { runCatching { saveController.onCheckSource(it) }.getOrDefault(false) }
        }
    }
    return sourceCheck
}

@Composable
internal fun rememberSaveInspection(
    state: PicTsumuUiState,
    editorState: State<EditorSnapshot>,
    layoutKey: ProjectTable,
    emptyRow: Long,
    emptyColumn: Long,
    saveController: SaveController,
    destinationDirectory: String?,
    requested: Boolean,
): SaveInspection {
    val ioDispatcher = LocalDispatcherProvider.current.io
    val editorSnapshot by editorState
    val (nameResult, destinationNameReady) = rememberDestinationName(
        editorSnapshot,
        saveController,
        destinationDirectory,
    )
    val dimensions = rememberOutputDimensions(layoutKey, emptyRow, emptyColumn)
    val (workSpaceState, destinationSpaceState) = rememberSaveSpaceChecks(
        editorSnapshot,
        layoutKey,
        destinationDirectory,
        saveController,
    )
    val currentDestinationDirectory by rememberUpdatedState(destinationDirectory)
    val currentPreviewRequested by rememberUpdatedState(requested)
    val sourceFiles = remember(editorSnapshot.table.cells) {
        editorSnapshot.table.cells.map { it.imageFile }.distinct()
    }
    val sourceCheck = rememberSourceCheck(sourceFiles, saveController)
    val sourceCheckScope = rememberCoroutineScope()
    val onSave: () -> Unit = {
        val tableSnapshot = editorSnapshot.table
        val nameSnapshot = editorSnapshot.outputName
        sourceCheck.value = null
        sourceCheckScope.launch {
            val (readable, space, destinationSpace) = withContext(ioDispatcher) {
                val sourcesOk = sourceFiles.all {
                    runCatching { saveController.onCheckSource(it) }.getOrDefault(false)
                }
                val available = runCatching {
                    saveController.onWorkSpaceBytes().also { require(it >= 0) }
                }
                val destination = when (destinationDirectory) {
                    null -> {
                        null
                    }
                    else -> {
                        runCatching {
                            saveController.onDestinationSpaceBytes(destinationDirectory).also {
                                require(it >= 0)
                            }
                        }
                    }
                }
                Triple(sourcesOk, available, destination)
            }
            sourceCheck.value = readable
            workSpaceState.value = space
            if (destinationSpace != null) destinationSpaceState.value = destinationSpace
            val destinationReady = destinationDirectory != null &&
                currentDestinationDirectory == destinationDirectory &&
                saveController.outputFolder.value == destinationDirectory &&
                canSaveWithDestinationSpace(true, destinationSpace)
            val current = state.snapshot.value
            val unchanged = current.table == tableSnapshot && current.outputName == nameSnapshot &&
                !current.isBusy
            val previewReady = canSaveWithPreview(
                currentPreviewRequested,
                current.previewLoading,
                current.previewError,
                current.previewImage != null,
            )
            if (readable && canSaveWithWorkSpace(true, space) && destinationReady &&
                unchanged && previewReady
            ) {
                saveController.onSave()
            }
        }
    }
    return SaveInspection(
        nameResult,
        destinationNameReady,
        dimensions,
        sourceCheck.value,
        workSpaceState.value,
        destinationSpaceState.value,
        onSave,
    )
}
