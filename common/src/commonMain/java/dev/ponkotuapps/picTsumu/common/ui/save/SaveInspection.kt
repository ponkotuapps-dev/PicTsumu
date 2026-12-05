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
import dev.ponkotuapps.picTsumu.common.model.OutputName
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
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
    callbacks: SaveScreenCallbacks,
    desktopOutputDirectory: String?,
    showDesktopOutputFolder: Boolean,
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
        callbacks.onDestinationNameExists,
    ) { mutableStateOf<Result<String>?>(null) }
    LaunchedEffect(
        ioDispatcher,
        editorSnapshot.outputName,
        output.format,
        desktopOutputDirectory,
        editorSnapshot.isBusy,
        callbacks.onDestinationNameExists,
    ) {
        if (!editorSnapshot.isBusy && desktopOutputDirectory != null && showDesktopOutputFolder) {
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
                        callbacks.onDestinationNameExists(desktopOutputDirectory, it)
                    }
                }
            }
        }
    }
    val destinationNameRequired = desktopOutputDirectory != null && showDesktopOutputFolder
    val nameResult = destinationName.value ?: nameResultWithoutDestination
    return nameResult to (!destinationNameRequired || destinationName.value != null)
}

@Composable
private fun rememberOutputDimensions(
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
    callbacks: SaveScreenCallbacks,
): SaveSpaceChecks {
    val ioDispatcher = LocalDispatcherProvider.current.io
    val output = editorSnapshot.table.output
    val destinationSpaceState =
        remember(destinationDirectory, callbacks.onDestinationSpaceBytes) { mutableStateOf<Result<Long>?>(null) }
    LaunchedEffect(destinationDirectory, callbacks.onDestinationSpaceBytes, editorSnapshot.isBusy, ioDispatcher) {
        if (!editorSnapshot.isBusy && destinationDirectory != null) {
            destinationSpaceState.value = withContext(ioDispatcher) {
                runCatching { callbacks.onDestinationSpaceBytes(destinationDirectory).also { require(it >= 0) } }
            }
        }
    }
    val workSpaceState = remember(callbacks.onWorkSpaceBytes) { mutableStateOf<Result<Long>?>(null) }
    LaunchedEffect(
        ioDispatcher,
        callbacks.onWorkSpaceBytes,
        layoutKey,
        editorSnapshot.outputName,
        editorSnapshot.outputFolder,
        output,
        editorSnapshot.isBusy,
    ) {
        if (!editorSnapshot.isBusy) {
            workSpaceState.value = withContext(ioDispatcher) {
                runCatching { callbacks.onWorkSpaceBytes().also { require(it >= 0) } }
            }
        }
    }
    return SaveSpaceChecks(workSpaceState, destinationSpaceState)
}

@Composable
private fun rememberSourceCheck(
    sourceFiles: List<String>,
    callbacks: SaveScreenCallbacks,
): MutableState<Boolean?> {
    val ioDispatcher = LocalDispatcherProvider.current.io
    val sourceCheck =
        remember(sourceFiles, callbacks.onCheckSource) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(sourceFiles, callbacks.onCheckSource, ioDispatcher) {
        sourceCheck.value = withContext(ioDispatcher) {
            sourceFiles.all { runCatching { callbacks.onCheckSource(it) }.getOrDefault(false) }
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
    callbacks: SaveScreenCallbacks,
    desktopOutputDirectory: String?,
    showDesktopOutputFolder: Boolean,
    destinationDirectory: String?,
    destinationRequired: Boolean,
    previewEnabled: Boolean,
    requested: Boolean,
): SaveInspection {
    val ioDispatcher = LocalDispatcherProvider.current.io
    val editorSnapshot by editorState
    val (nameResult, destinationNameReady) = rememberDestinationName(
        editorSnapshot,
        callbacks,
        desktopOutputDirectory,
        showDesktopOutputFolder,
    )
    val dimensions = rememberOutputDimensions(layoutKey, emptyRow, emptyColumn)
    val (workSpaceState, destinationSpaceState) = rememberSaveSpaceChecks(
        editorSnapshot,
        layoutKey,
        destinationDirectory,
        callbacks,
    )
    val currentDestinationDirectory by rememberUpdatedState(destinationDirectory)
    val currentPreviewRequested by rememberUpdatedState(requested)
    val sourceFiles = remember(editorSnapshot.table.cells) {
        editorSnapshot.table.cells.map { it.imageFile }.distinct()
    }
    val sourceCheck = rememberSourceCheck(sourceFiles, callbacks)
    val sourceCheckScope = rememberCoroutineScope()
    val onSave: () -> Unit = {
        val tableSnapshot = editorSnapshot.table
        val nameSnapshot = editorSnapshot.outputName
        val folderSnapshot = editorSnapshot.outputFolder
        sourceCheck.value = null
        sourceCheckScope.launch {
            val (readable, space, destinationSpace) = withContext(ioDispatcher) {
                val sourcesOk = sourceFiles.all {
                    runCatching { callbacks.onCheckSource(it) }.getOrDefault(false)
                }
                val available = runCatching {
                    callbacks.onWorkSpaceBytes().also { require(it >= 0) }
                }
                val destination = when (destinationDirectory) {
                    null -> {
                        null
                    }
                    else -> {
                        runCatching {
                            callbacks.onDestinationSpaceBytes(destinationDirectory).also {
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
            val destinationReady = !destinationRequired || (
                destinationDirectory != null &&
                    currentDestinationDirectory == destinationDirectory &&
                    canSaveWithDestinationSpace(true, destinationSpace)
                )
            val folderReady = !showDesktopOutputFolder || destinationDirectory != null
            val current = state.snapshot.value
            val unchanged = current.table == tableSnapshot && current.outputName == nameSnapshot &&
                current.outputFolder == folderSnapshot && !current.isBusy
            val previewReady = canSaveWithPreview(
                previewEnabled,
                currentPreviewRequested,
                current.previewLoading,
                current.previewError,
                current.previewImage != null,
            )
            if (readable && canSaveWithWorkSpace(true, space) && destinationReady &&
                folderReady && unchanged && previewReady
            ) {
                callbacks.onSave()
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
