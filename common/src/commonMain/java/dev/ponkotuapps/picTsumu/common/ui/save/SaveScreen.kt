package dev.ponkotuapps.picTsumu.common.ui.save

import dev.ponkotuapps.picTsumu.common.ui.dialogRegistry
import dev.ponkotuapps.picTsumu.common.ui.dialogScope
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import dev.ponkotuapps.picTsumu.common.model.OutputName
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableLayout
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import dev.ponkotuapps.picTsumu.common.pref.AppPref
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
import dev.ponkotuapps.picTsumu.common.resources.output_layout
import dev.ponkotuapps.picTsumu.common.resources.pref_output_format
import dev.ponkotuapps.picTsumu.common.resources.preview_failed
import dev.ponkotuapps.picTsumu.common.resources.process_log
import dev.ponkotuapps.picTsumu.common.resources.save
import dev.ponkotuapps.picTsumu.common.resources.source_check_failed
import dev.ponkotuapps.picTsumu.common.resources.source_check_pending
import dev.ponkotuapps.picTsumu.common.resources.workspace_available
import dev.ponkotuapps.picTsumu.common.resources.workspace_checking
import dev.ponkotuapps.picTsumu.common.resources.workspace_full
import dev.ponkotuapps.picTsumu.common.resources.workspace_unknown
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.dialog.editOutputLayout
import dev.ponkotuapps.picTsumu.common.ui.dragVerticalScroll
import dev.ponkotuapps.picTsumu.common.ui.formatStorageSpace
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceAction
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferencePanel
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceSpinner
import dev.ponkotuapps.picTsumu.common.ui.renderProgressText
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

@Composable
internal fun SaveScreen(
    state: PicTsumuUiState,
    preferences: AppPref?,
    previewScreenSize: IntSize,
    canEditOutputName: Boolean,
    onOutputNameChange: (String) -> Unit,
    onOutputFolderChange: (String) -> Unit,
    onOutputSettingsChange: (ProjectTable.OutputSettings) -> Unit,
    onSave: () -> Unit,
    onPreview: (Int, Int) -> Unit,
    previewImage: ImageBitmap?,
    previewLoading: Boolean,
    previewError: String?,
    processLog: String?,
    onCheckSource: (String) -> Boolean,
    onWorkSpaceBytes: () -> Long,
    desktopOutputDirectory: String?,
    onChooseDesktopOutputDirectory: () -> Unit,
    onDestinationSpaceBytes: (String) -> Long,
    onDestinationNameExists: (String, String) -> Boolean,
    showDesktopOutputFolder: Boolean,
    showAndroidOutputFolder: Boolean,
    previewEnabled: Boolean,
    appHeight: Dp,
) {
    val editorSnapshot by state.snapshot.collectAsState()
    val emptyRow by (preferences?.emptyRowHeight?.flow
        ?: kotlinx.coroutines.flow.flowOf(0L)).collectAsState(preferences?.emptyRowHeight?.value ?: 0L)
    val emptyColumn by (preferences?.emptyColumnWidth?.flow ?: kotlinx.coroutines.flow.flowOf(0L)).collectAsState(
        preferences?.emptyColumnWidth?.value ?: 0L,
    )
    val currentPreview by rememberUpdatedState(onPreview)
    val previewHeight = (appHeight * 0.5f).coerceAtLeast(120.dp)
    val options = LayoutOptions(emptyRow.toFloat(), emptyColumn.toFloat())
    val configuredMaxPixels by (preferences?.previewMaxPixels?.flow ?: kotlinx.coroutines.flow.flowOf(
        DEFAULT_PREVIEW_MAX_PIXELS,
    ))
        .collectAsState(preferences?.previewMaxPixels?.value ?: DEFAULT_PREVIEW_MAX_PIXELS)
    val maxPixels = configuredMaxPixels.takeIf { it > 0 } ?: DEFAULT_PREVIEW_MAX_PIXELS
    // ウィンドウの表示領域ではなく、ディスプレイの画素寸法を上限に使う。
    val previewKey = PreviewRequestKey.create(
        editorSnapshot.table,
        previewScreenSize.width.coerceIn(1, MAX_DISPLAY_IMAGE_EDGE),
        previewScreenSize.height.coerceIn(1, MAX_DISPLAY_IMAGE_EDGE),
        options,
        maxPixels,
    )
    val output = editorSnapshot.table.output
    // 最終出力の寸法検査だけは選択された保存形式の上限を適用する。
    val layoutKey = previewKey.layout.copy(output = previewKey.layout.output.copy(format = output.format))
    val canEditOutputMetadata = editorSnapshot.canEditOutputMetadata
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
        onDestinationNameExists,
    ) { mutableStateOf<Result<String>?>(null) }
    LaunchedEffect(
        editorSnapshot.outputName,
        output.format,
        desktopOutputDirectory,
        editorSnapshot.isBusy,
        onDestinationNameExists,
    ) {
        if (!editorSnapshot.isBusy && desktopOutputDirectory != null && showDesktopOutputFolder) {
            val template = editorSnapshot.outputName
            val format = output.format
            val directory = desktopOutputDirectory
            val time = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
            destinationName.value = withContext(Dispatchers.IO) {
                runCatching {
                    val suffix = when (format) {
                        ProjectTable.OutputFormat.PNG -> ".png"
                        ProjectTable.OutputFormat.JPEG -> ".jpg"
                        ProjectTable.OutputFormat.WEBP -> ".webp"
                    }
                    OutputName.candidate(template, time, suffix) { onDestinationNameExists(directory, it) }
                }
            }
        }
    }
    val destinationNameRequired = desktopOutputDirectory != null && showDesktopOutputFolder
    val nameResult = destinationName.value ?: nameResultWithoutDestination
    val dimensionsState = remember(layoutKey, emptyRow, emptyColumn) { mutableStateOf<Result<Pair<Int, Int>>?>(null) }
    LaunchedEffect(layoutKey, emptyRow, emptyColumn) {
        if (layoutKey.cells.isNotEmpty()) {
            dimensionsState.value = withContext(Dispatchers.IO) {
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
    val destinationDirectory =
        if (showDesktopOutputFolder) desktopOutputDirectory else if (showAndroidOutputFolder) editorSnapshot.outputFolder else null
    val destinationRequired = showDesktopOutputFolder || showAndroidOutputFolder
    val currentDestinationDirectory by rememberUpdatedState(destinationDirectory)
    val destinationSpaceState =
        remember(destinationDirectory, onDestinationSpaceBytes) { mutableStateOf<Result<Long>?>(null) }
    LaunchedEffect(destinationDirectory, onDestinationSpaceBytes, editorSnapshot.isBusy) {
        if (!editorSnapshot.isBusy && destinationDirectory != null) {
            destinationSpaceState.value = withContext(Dispatchers.IO) {
                runCatching { onDestinationSpaceBytes(destinationDirectory).also { require(it >= 0) } }
            }
        }
    }
    val workSpaceState = remember(onWorkSpaceBytes) { mutableStateOf<Result<Long>?>(null) }
    LaunchedEffect(
        onWorkSpaceBytes,
        layoutKey,
        editorSnapshot.outputName,
        editorSnapshot.outputFolder,
        output,
        editorSnapshot.isBusy,
    ) {
        if (!editorSnapshot.isBusy) workSpaceState.value = withContext(Dispatchers.IO) {
            runCatching { onWorkSpaceBytes().also { require(it >= 0) } }
        }
    }
    val sourceFiles =
        remember(editorSnapshot.table.cells) { editorSnapshot.table.cells.map { it.imageFile }.distinct() }
    val sourceCheck =
        remember(sourceFiles, onCheckSource) { mutableStateOf<Boolean?>(null) }
    val sourceCheckScope = rememberCoroutineScope()
    LaunchedEffect(sourceFiles, onCheckSource) {
        sourceCheck.value = withContext(Dispatchers.IO) {
            sourceFiles.all { runCatching { onCheckSource(it) }.getOrDefault(false) }
        }
    }
    val registry = dialogRegistry(!editorSnapshot.isBusy)
    val dialogScope = dialogScope()
    val requested = editorSnapshot.previewRequestKey == previewKey
    val currentPreviewRequested by rememberUpdatedState(requested)
    LaunchedEffect(previewKey, previewEnabled) {
        if (previewEnabled && layoutKey.cells.isNotEmpty() && previewKey.width > 0 && previewKey.height > 0) {
            val current = state.snapshot.first { !it.isBusy }
            if (PreviewRequestKey.create(
                    current.table,
                    previewKey.width,
                    previewKey.height,
                    options,
                    maxPixels,
                ) == previewKey &&
                !(current.previewRequestKey == previewKey && current.previewImage != null && current.previewError == null)
            ) {
                currentPreview(previewKey.width, previewKey.height)
            }
        }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        val appColors = appColors()
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(appColors.bgToolbarNormal)
                .heightIn(min = 48.dp)
                .testTag("save-toolbar")
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(
                space = 8.dp,
                alignment = Alignment.CenterHorizontally,
            ),
            verticalArrangement = Arrangement.Center,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = {
                    dialogScope.launch {
                        registry.editOutputLayout(output, !editorSnapshot.isBusy,
                            preferences?.let { emptyColumn }, preferences?.let { emptyRow })?.let { (updated, width, height) ->
                            if (width != emptyColumn || height != emptyRow) preferences?.setEmptyCellMinimums(width, height)
                            if (updated != output) onOutputSettingsChange(updated)
                        }
                    }
                },
                enabled = !editorSnapshot.isBusy,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = appColors.fgMain,
                    disabledContentColor = appColors.fgMain.copy(alpha = 0.38f),
                ),
            ) {
                Text(stringResource(Res.string.output_layout))
            }
            Button(
                onClick = {
                    val tableSnapshot = editorSnapshot.table
                    val nameSnapshot = editorSnapshot.outputName
                    val folderSnapshot = editorSnapshot.outputFolder
                    val destinationSnapshot = destinationDirectory
                    sourceCheck.value = null
                    sourceCheckScope.launch {
                        val (readable, space, destinationSpace) = withContext(Dispatchers.IO) {
                            val sourcesOk = sourceFiles.all {
                                runCatching { onCheckSource(it) }.getOrDefault(false)
                            }
                            val available =
                                runCatching { onWorkSpaceBytes().also { require(it >= 0) } }
                            val destination = if (destinationSnapshot != null) {
                                runCatching { onDestinationSpaceBytes(destinationSnapshot).also { require(it >= 0) } }
                            } else null
                            Triple(sourcesOk, available, destination)
                        }
                        sourceCheck.value = readable
                        workSpaceState.value = space
                        if (destinationSpace != null) destinationSpaceState.value = destinationSpace
                        if (readable && canSaveWithWorkSpace(true, space) &&
                            (!destinationRequired || (destinationSnapshot != null && currentDestinationDirectory == destinationSnapshot &&
                                canSaveWithDestinationSpace(true, destinationSpace))) &&
                            (!showDesktopOutputFolder || destinationSnapshot != null) && state.table == tableSnapshot && state.outputName == nameSnapshot &&
                            state.outputFolder == folderSnapshot && !state.isBusy &&
                            canSaveWithPreview(
                                previewEnabled,
                                currentPreviewRequested,
                                state.previewLoading,
                                state.previewError,
                                state.previewImage != null,
                            )
                        ) onSave()
                    }
                },
                modifier = Modifier.testTag("save-output"),
                enabled = !editorSnapshot.isBusy && editorSnapshot.table.cells.isNotEmpty() &&
                    sourceCheck.value == true && canSaveWithWorkSpace(true, workSpaceState.value) &&
                    (!showDesktopOutputFolder || desktopOutputDirectory != null) &&
                    (!destinationRequired || (destinationDirectory != null && canSaveWithDestinationSpace(
                        true,
                        destinationSpaceState.value,
                    ))) &&
                    (!destinationNameRequired || destinationName.value != null) && nameResult.isSuccess && dimensions?.isSuccess == true &&
                    (!showAndroidOutputFolder || validAndroidOutputFolder(editorSnapshot.outputFolder)) &&
                    canSaveWithPreview(
                        previewEnabled,
                        requested,
                        previewLoading,
                        previewError,
                        previewImage != null,
                    ),
            ) { Text(stringResource(Res.string.save)) }
        }
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().dragVerticalScroll().testTag("save-scroll"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val showPreview = previewEnabled && editorSnapshot.table.cells.isNotEmpty()
            if (showPreview) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 16.dp)
                        .height(previewHeight)
                        .border(1.dp, appColors.fgBorder),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        !requested || previewLoading -> Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator()
                            editorSnapshot.previewProgress?.let { Text(renderProgressText(it)) }
                        }

                        previewError != null -> Text(
                            stringResource(Res.string.preview_failed, previewError),
                            modifier = Modifier.padding(16.dp),
                            color = appColors.fgError,
                        )

                        previewImage != null -> PreviewViewport(previewImage)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            // プレビューとスクロール領域は全幅のまま、設定・情報だけを狭い中央カラムにする。
            Column(
                Modifier.widthIn(max = 500.dp).fillMaxWidth().testTag("save-content")
                    .padding(start = 16.dp, end = 16.dp, top = if (showPreview) 0.dp else 16.dp, bottom = 16.dp),
            ) {
                if (editorSnapshot.table.cells.isNotEmpty()) {
                    if (sourceCheck.value == null) Text(stringResource(Res.string.source_check_pending))
                    if (sourceCheck.value == false) Text(
                        stringResource(Res.string.source_check_failed),
                        color = appColors.fgError,
                    )
                    when {
                        dimensions == null -> Text(stringResource(Res.string.output_dimensions_pending))
                        dimensions.isFailure -> Text(
                            stringResource(
                                Res.string.output_dimensions_invalid,
                                dimensions.exceptionOrNull()?.message ?: "",
                            ),
                            color = appColors.fgError,
                        )

                        else -> dimensions.getOrNull()?.let { (width, height) ->
                            Text(
                                stringResource(
                                    Res.string.output_dimensions,
                                    width.toString(),
                                    height.toString(),
                                    (width.toLong() * height).toString(),
                                ),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                val space = workSpaceState.value
                when {
                    space == null -> Text(stringResource(Res.string.workspace_checking))
                    space.isFailure -> Text(stringResource(Res.string.workspace_unknown))
                    else -> space.getOrNull()?.let { bytes ->
                        val amount = formatStorageSpace(bytes)
                        Text(stringResource(Res.string.workspace_available, amount))
                        if (bytes == 0L) Text(
                            stringResource(Res.string.workspace_full),
                            color = appColors.fgError,
                        )
                    }
                }
                if (destinationDirectory != null) {
                    DestinationSpaceIndicator(destinationSpaceState.value)
                }
                Spacer(Modifier.height(8.dp))
                if (showAndroidOutputFolder) {
                    OutputFolderField(
                        folder = editorSnapshot.outputFolder,
                        enabled = canEditOutputName && canEditOutputMetadata,
                        onChange = onOutputFolderChange,
                    )
                    Spacer(Modifier.height(12.dp))
                }
                if (showDesktopOutputFolder) {
                    PreferencePanel {
                        PreferenceAction(
                            title = stringResource(Res.string.desktop_output_folder),
                            subtitle = desktopOutputDirectory ?: stringResource(Res.string.output_folder_not_selected),
                            enabled = canEditOutputMetadata, onClick = onChooseDesktopOutputDirectory,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
                FileNameField(
                    name = editorSnapshot.outputName,
                    result = nameResult,
                    enabled = canEditOutputName && canEditOutputMetadata,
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
                    onChange = onOutputNameChange,
                )
                Spacer(Modifier.height(12.dp))
                PreferencePanel {
                    PreferenceSpinner(
                        value = output.format, items = ProjectTable.OutputFormat.entries,
                        onValueChange = { onOutputSettingsChange(output.copy(format = it)) },
                        title = stringResource(Res.string.pref_output_format),
                        enabled = (canEditOutputMetadata),
                        itemTextProvider = { it.name },
                    )
                }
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
                            if (updated != current) onOutputSettingsChange(updated)
                        }
                    },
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
            if (bytes == 0L) Text(
                stringResource(Res.string.destination_full),
                color = appColors.fgError,
            )
        }
    }
}
