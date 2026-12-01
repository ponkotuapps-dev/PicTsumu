package dev.ponkotuapps.picTsumu.common.ui.save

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
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.DEFAULT_PREVIEW_MAX_PIXELS
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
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
import dev.ponkotuapps.picTsumu.common.resources.pref_jpeg_quality
import dev.ponkotuapps.picTsumu.common.resources.pref_jpeg_quality_desc
import dev.ponkotuapps.picTsumu.common.resources.pref_output_format
import dev.ponkotuapps.picTsumu.common.resources.pref_png_compression
import dev.ponkotuapps.picTsumu.common.resources.pref_png_compression_desc
import dev.ponkotuapps.picTsumu.common.resources.pref_webp_quality
import dev.ponkotuapps.picTsumu.common.resources.pref_webp_quality_desc
import dev.ponkotuapps.picTsumu.common.resources.preview_failed
import dev.ponkotuapps.picTsumu.common.resources.process_log
import dev.ponkotuapps.picTsumu.common.resources.save
import dev.ponkotuapps.picTsumu.common.resources.source_check_failed
import dev.ponkotuapps.picTsumu.common.resources.source_check_pending
import dev.ponkotuapps.picTsumu.common.resources.table
import dev.ponkotuapps.picTsumu.common.resources.workspace_available
import dev.ponkotuapps.picTsumu.common.resources.workspace_checking
import dev.ponkotuapps.picTsumu.common.resources.workspace_full
import dev.ponkotuapps.picTsumu.common.resources.workspace_unknown
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.dragVerticalScroll
import dev.ponkotuapps.picTsumu.common.ui.formatStorageSpace
import dev.ponkotuapps.picTsumu.common.ui.renderProgressText
import dev.ponkotuapps.picTsumu.common.ui.dialog.OutputLayoutDialog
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
    onOutputNameChange: ((String) -> Unit)?,
    onOutputFolderChange: ((String) -> Unit)?,
    onOutputSettingsChange: ((ProjectTable.OutputSettings) -> Unit)?,
    onSave: (() -> Unit)?,
    onPreview: ((Int, Int) -> Unit)?,
    previewImage: ImageBitmap?,
    previewLoading: Boolean,
    previewError: String?,
    processLog: String?,
    onCheckSource: ((String) -> Boolean)?,
    onWorkSpaceBytes: (() -> Long)?,
    desktopOutputDirectory: String?,
    onChooseDesktopOutputDirectory: (() -> Unit)?,
    onDestinationSpaceBytes: ((String) -> Long)?,
    onDestinationNameExists: ((String, String) -> Boolean)?,
) {
    val editorSnapshot by state.snapshot.collectAsState()
    val emptyRow by (preferences?.emptyRowHeight?.flow ?: kotlinx.coroutines.flow.flowOf(0L)).collectAsState(preferences?.emptyRowHeight?.value ?: 0L)
    val emptyColumn by (preferences?.emptyColumnWidth?.flow ?: kotlinx.coroutines.flow.flowOf(0L)).collectAsState(preferences?.emptyColumnWidth?.value ?: 0L)
    val currentPreview by rememberUpdatedState(onPreview)
    val density = LocalDensity.current
    val windowHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val previewHeight = (windowHeight * .3f).coerceIn(120.dp, 240.dp)
    val options = LayoutOptions(emptyRow.toFloat(), emptyColumn.toFloat())
    val configuredMaxPixels by (preferences?.previewMaxPixels?.flow ?: kotlinx.coroutines.flow.flowOf(
        DEFAULT_PREVIEW_MAX_PIXELS,
    ))
        .collectAsState(preferences?.previewMaxPixels?.value ?: DEFAULT_PREVIEW_MAX_PIXELS)
    val maxPixels = configuredMaxPixels.takeIf { it > 0 } ?: DEFAULT_PREVIEW_MAX_PIXELS
    // ウィンドウの表示領域ではなく、ディスプレイの画素寸法を上限に使う。
    val previewKey = PreviewRequestKey.create(
        editorSnapshot.table,
        previewScreenSize.width.coerceIn(1, 16_383), previewScreenSize.height.coerceIn(1, 16_383), options, maxPixels,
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
        if (!editorSnapshot.isBusy && desktopOutputDirectory != null && onDestinationNameExists != null) {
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
    val destinationNameRequired = desktopOutputDirectory != null && onDestinationNameExists != null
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
        if (onChooseDesktopOutputDirectory != null) desktopOutputDirectory else if (onOutputFolderChange != null) editorSnapshot.outputFolder else null
    val currentDestinationDirectory by rememberUpdatedState(destinationDirectory)
    val destinationSpaceState =
        remember(destinationDirectory, onDestinationSpaceBytes) { mutableStateOf<Result<Long>?>(null) }
    LaunchedEffect(destinationDirectory, onDestinationSpaceBytes, editorSnapshot.isBusy) {
        if (!editorSnapshot.isBusy && destinationDirectory != null && onDestinationSpaceBytes != null) {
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
        if (!editorSnapshot.isBusy && onWorkSpaceBytes != null) workSpaceState.value = withContext(Dispatchers.IO) {
            runCatching { onWorkSpaceBytes().also { require(it >= 0) } }
        }
    }
    val sourceFiles =
        remember(editorSnapshot.table.cells) { editorSnapshot.table.cells.map { it.imageFile }.distinct() }
    val sourceCheck =
        remember(sourceFiles, onCheckSource) { mutableStateOf<Boolean?>(if (onCheckSource == null) true else null) }
    val sourceCheckScope = rememberCoroutineScope()
    LaunchedEffect(sourceFiles, onCheckSource) {
        if (onCheckSource != null) sourceCheck.value = withContext(Dispatchers.IO) {
            sourceFiles.all { runCatching { onCheckSource(it) }.getOrDefault(false) }
        }
    }
    var editingLayout by remember { mutableStateOf<ProjectTable.OutputSettings?>(null) }
    editingLayout?.let { snapshot ->
        OutputLayoutDialog(
            snapshot, enabled = !editorSnapshot.isBusy, onDismiss = { editingLayout = null },
            emptyColumnWidth = preferences?.let { emptyColumn },
            emptyRowHeight = preferences?.let { emptyRow },
            onConfirm = { updated, width, height ->
                editingLayout = null
                if (width != emptyColumn || height != emptyRow) preferences?.setEmptyCellMinimums(width, height)
                if (updated != snapshot) onOutputSettingsChange?.invoke(updated)
            },
        )
    }
    val defaultQuality = output.format.defaultEncodingValue
    val quality = when (output.format) {
        ProjectTable.OutputFormat.JPEG -> output.jpegQuality
        ProjectTable.OutputFormat.WEBP -> output.webpQuality
        ProjectTable.OutputFormat.PNG -> output.pngCompressionLevel ?: defaultQuality
    }
    var qualityDraft by remember(output.format) { mutableStateOf(quality.toString()) }
    fun encodingValue(text: String): Int? = if (text.isEmpty()) defaultQuality else text.toIntOrNull()
    // 空欄は既定値に対応する。保存された既定値の反映で入力欄を強制的に埋め戻さない。
    LaunchedEffect(output.format, quality) {
        if (encodingValue(qualityDraft) != quality) qualityDraft = quality.toString()
    }
    val qualityNumber = encodingValue(qualityDraft)
    val qualityValid = qualityNumber != null && qualityNumber in output.format.encodingRange
    val requested = editorSnapshot.previewRequestKey == previewKey
    val currentPreviewRequested by rememberUpdatedState(requested)
    LaunchedEffect(previewKey, onPreview != null) {
        if (currentPreview != null && layoutKey.cells.isNotEmpty() && previewKey.width > 0 && previewKey.height > 0) {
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
                currentPreview?.invoke(previewKey.width, previewKey.height)
            }
        }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().background(Color.Gray.copy(alpha = 0.3f)).heightIn(min = 48.dp)
                .testTag("save-toolbar").padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.Center,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = { editingLayout = output },
                enabled = onOutputSettingsChange != null && !editorSnapshot.isBusy,
            ) {
                Text(stringResource(Res.string.output_layout))
            }
            Button(
                onClick = {
                    if (onCheckSource == null && onWorkSpaceBytes == null && onDestinationSpaceBytes == null) onSave?.invoke()
                    else {
                        val tableSnapshot = editorSnapshot.table
                        val nameSnapshot = editorSnapshot.outputName
                        val folderSnapshot = editorSnapshot.outputFolder
                        val qualitySnapshot = qualityDraft
                        val destinationSnapshot = destinationDirectory
                        sourceCheck.value = null
                        sourceCheckScope.launch {
                            val (readable, space, destinationSpace) = withContext(Dispatchers.IO) {
                                val sourcesOk = onCheckSource == null || sourceFiles.all {
                                    runCatching { onCheckSource(it) }.getOrDefault(false)
                                }
                                val available =
                                    onWorkSpaceBytes?.let { check -> runCatching { check().also { require(it >= 0) } } }
                                val destination = if (destinationSnapshot != null && onDestinationSpaceBytes != null) {
                                    runCatching { onDestinationSpaceBytes(destinationSnapshot).also { require(it >= 0) } }
                                } else null
                                Triple(sourcesOk, available, destination)
                            }
                            sourceCheck.value = readable
                            if (space != null) workSpaceState.value = space
                            if (destinationSpace != null) destinationSpaceState.value = destinationSpace
                            if (readable && canSaveWithWorkSpace(onWorkSpaceBytes != null, space) &&
                                (onDestinationSpaceBytes == null || (destinationSnapshot != null && currentDestinationDirectory == destinationSnapshot &&
                                    canSaveWithDestinationSpace(true, destinationSpace))) &&
                                (onChooseDesktopOutputDirectory == null || destinationSnapshot != null) && state.table == tableSnapshot && state.outputName == nameSnapshot &&
                                state.outputFolder == folderSnapshot && qualityDraft == qualitySnapshot && !state.isBusy &&
                                canSaveWithPreview(
                                    onPreview != null,
                                    currentPreviewRequested,
                                    state.previewLoading,
                                    state.previewError,
                                    state.previewImage != null,
                                )
                            ) onSave?.invoke()
                        }
                    }
                },
                modifier = Modifier.testTag("save-output"),
                enabled = onSave != null && !editorSnapshot.isBusy && qualityValid && editorSnapshot.table.cells.isNotEmpty() &&
                    sourceCheck.value == true && canSaveWithWorkSpace(onWorkSpaceBytes != null, workSpaceState.value) &&
                    (onChooseDesktopOutputDirectory == null || desktopOutputDirectory != null) &&
                    (onDestinationSpaceBytes == null || (destinationDirectory != null && canSaveWithDestinationSpace(
                        true,
                        destinationSpaceState.value,
                    ))) &&
                    (!destinationNameRequired || destinationName.value != null) && nameResult.isSuccess && dimensions?.isSuccess == true &&
                    (onOutputFolderChange == null || validAndroidOutputFolder(editorSnapshot.outputFolder)) &&
                    canSaveWithPreview(onPreview != null,
                        requested,
                        previewLoading,
                        previewError,
                        previewImage != null
                    ),
            ) { Text(stringResource(Res.string.save)) }
        }
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().dragVerticalScroll().testTag("save-scroll").padding(16.dp),
        ) {
            if (onPreview != null && editorSnapshot.table.cells.isNotEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(previewHeight)
                        .border(1.dp, MaterialTheme.colorScheme.outline),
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
                            color = MaterialTheme.colorScheme.error,
                        )

                        previewImage != null -> PreviewViewport(previewImage)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            if (editorSnapshot.table.cells.isNotEmpty()) {
                if (sourceCheck.value == null) Text(stringResource(Res.string.source_check_pending))
                if (sourceCheck.value == false) Text(
                    stringResource(Res.string.source_check_failed),
                    color = MaterialTheme.colorScheme.error,
                )
                when {
                    dimensions == null -> Text(stringResource(Res.string.output_dimensions_pending))
                    dimensions.isFailure -> Text(
                        stringResource(
                            Res.string.output_dimensions_invalid,
                            dimensions.exceptionOrNull()?.message ?: "",
                        ),
                        color = MaterialTheme.colorScheme.error,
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
            if (onWorkSpaceBytes != null) {
                val space = workSpaceState.value
                when {
                    space == null -> Text(stringResource(Res.string.workspace_checking))
                    space.isFailure -> Text(stringResource(Res.string.workspace_unknown))
                    else -> space.getOrNull()?.let { bytes ->
                        val amount = formatStorageSpace(bytes)
                        Text(stringResource(Res.string.workspace_available, amount))
                        if (bytes == 0L) Text(
                            stringResource(Res.string.workspace_full),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            if (onDestinationSpaceBytes != null && destinationDirectory != null) {
                DestinationSpaceIndicator(destinationSpaceState.value)
            }
            if (onWorkSpaceBytes != null || (onDestinationSpaceBytes != null && destinationDirectory != null)) {
                Spacer(Modifier.height(8.dp))
            }
            if (onOutputFolderChange != null) {
                OutputFolderField(
                    folder = editorSnapshot.outputFolder,
                    enabled = canEditOutputName && canEditOutputMetadata,
                    onChange = onOutputFolderChange,
                )
                Spacer(Modifier.height(12.dp))
            }
            if (onChooseDesktopOutputDirectory != null) {
                OutlinedCard(
                    onClick = onChooseDesktopOutputDirectory,
                    enabled = canEditOutputMetadata,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            stringResource(Res.string.desktop_output_folder),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Text(
                            desktopOutputDirectory ?: stringResource(Res.string.output_folder_not_selected),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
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
                onChange = onOutputNameChange ?: state::updateOutputName,
            )
            Spacer(Modifier.height(12.dp))
            Text(stringResource(Res.string.pref_output_format), style = MaterialTheme.typography.titleMedium)
            FlowRow {
                ProjectTable.OutputFormat.entries.forEach { format ->
                    FilterChip(
                        selected = output.format == format,
                        onClick = { onOutputSettingsChange?.invoke(output.copy(format = format)) },
                        enabled = onOutputSettingsChange != null && canEditOutputMetadata,
                        label = { Text(format.name) },
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
            }
            val qualityTitle = when (output.format) {
                ProjectTable.OutputFormat.JPEG -> Res.string.pref_jpeg_quality
                ProjectTable.OutputFormat.WEBP -> Res.string.pref_webp_quality
                ProjectTable.OutputFormat.PNG -> Res.string.pref_png_compression
            }
            val qualityHelp = when (output.format) {
                ProjectTable.OutputFormat.JPEG -> Res.string.pref_jpeg_quality_desc
                ProjectTable.OutputFormat.WEBP -> Res.string.pref_webp_quality_desc
                ProjectTable.OutputFormat.PNG -> Res.string.pref_png_compression_desc
            }
            OutlinedTextField(
                value = qualityDraft,
                onValueChange = { input ->
                    if (input.length <= 3) {
                        qualityDraft = input
                        val number = encodingValue(input)?.takeIf { it in output.format.encodingRange }
                        val next = number?.let {
                            when (output.format) {
                                ProjectTable.OutputFormat.JPEG -> output.copy(jpegQuality = it)
                                ProjectTable.OutputFormat.WEBP -> output.copy(webpQuality = it)
                                ProjectTable.OutputFormat.PNG -> output.copy(pngCompressionLevel = it)
                            }
                        }
                        if (next != null) onOutputSettingsChange?.invoke(next)
                    }
                },
                label = { Text(stringResource(qualityTitle)) },
                supportingText = { Text(stringResource(qualityHelp)) },
                isError = !qualityValid,
                enabled = onOutputSettingsChange != null && canEditOutputMetadata,
                singleLine = true,
            )
            if (!processLog.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(stringResource(Res.string.process_log), style = MaterialTheme.typography.titleMedium)
                Text(processLog)
            }
        }

    }
}

@Composable
private fun DestinationSpaceIndicator(space: Result<Long>?) {
    when {
        space == null -> Text(stringResource(Res.string.destination_checking))
        space.exceptionOrNull() is IllegalArgumentException -> Text(
            stringResource(Res.string.destination_invalid),
            color = MaterialTheme.colorScheme.error,
        )

        space.isFailure -> Text(stringResource(Res.string.destination_unknown))
        else -> space.getOrNull()?.let { bytes ->
            Text(stringResource(Res.string.destination_available, formatStorageSpace(bytes)))
            if (bytes == 0L) Text(stringResource(Res.string.destination_full), color = MaterialTheme.colorScheme.error)
        }
    }
}
