package dev.ponkotuapps.picTsumu.appJvm

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.room.Room
import dev.ponkotuapps.picTsumu.common.AppVersion
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.db.TelemetryDatabase
import dev.ponkotuapps.picTsumu.common.db.buildFailureDatabase
import dev.ponkotuapps.picTsumu.common.db.buildTelemetryDatabase
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreFactory
import dev.ponkotuapps.picTsumu.common.pref.appPref
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.archive_exported
import dev.ponkotuapps.picTsumu.common.resources.choose_image
import dev.ponkotuapps.picTsumu.common.resources.choose_output_folder
import dev.ponkotuapps.picTsumu.common.resources.image_file_filter
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.Telemetry
import dev.ponkotuapps.picTsumu.common.stats.installUncaughtHandler
import dev.ponkotuapps.picTsumu.common.stats.postHogModule
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuApp
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.ProjectLoadStatus
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.ShutdownDialog
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.DispatcherProviderImpl
import dev.ponkotuapps.picTsumu.common.util.koin
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.stringResource
import org.koin.core.context.startKoin
import org.koin.dsl.module
import java.nio.file.Files
import java.nio.file.Path
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter

private fun dataDirectory(): Path {
    val windows = System.getProperty("os.name").startsWith("Windows")
    val base = if (windows) System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
        ?: Path.of(System.getProperty("user.home"), "AppData", "Local").toString()
    else System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
        ?: Path.of(System.getProperty("user.home"), ".local", "share").toString()
    return Path.of(base, "PicTsumu").toAbsolutePath()
}

private fun availableWorkBytes(): Long = Files.getFileStore(dataDirectory()).usableSpace

private fun availableDestinationBytes(directory: String): Long {
    val path = Path.of(directory)
    require(Files.isDirectory(path) && Files.isWritable(path)) { "Output folder is not writable" }
    return Files.getFileStore(path).usableSpace
}

private fun destinationNameExists(directory: String, name: String): Boolean =
    Files.exists(Path.of(directory).resolve(name))

private fun rendererExecutable(): Path {
    val executable = if (System.getProperty("os.name")
            .startsWith("Windows")
    ) "pictsumu-renderer-cli.exe" else "pictsumu-renderer-cli"
    val local =
        dev.ponkotuapps.picTsumu.common.util.localRenderer(Class.forName("dev.ponkotuapps.picTsumu.appJvm.MainKt"))
    return rendererLocation(
        executable, System.getenv("PICTSUMU_ENGINE_CLI")?.takeIf { it.isNotBlank() } ?: local?.toString(),
        System.getProperty("compose.application.resources.dir"), Path.of(""),
    )
}

internal fun rendererLocation(
    executable: String,
    override: String?,
    resourcesDirectory: String?,
    workingDirectory: Path,
): Path =
    override?.takeIf { it.isNotBlank() }?.let(Path::of)
        ?: resourcesDirectory?.takeIf { it.isNotBlank() }?.let { Path.of(it).resolve(executable) }
        ?: defaultRendererExecutable(workingDirectory, executable)

internal fun defaultRendererExecutable(workingDirectory: Path, executable: String): Path {
    val current = workingDirectory.toAbsolutePath().normalize()
    return generateSequence(current) { it.parent }
        .map { it.resolve("renderer").resolve("target").resolve("debug").resolve(executable) }
        .firstOrNull { Files.isRegularFile(it) }
        ?: current.resolve("renderer").resolve("target").resolve("debug").resolve(executable)
}

private fun loadThumbnail(imageFile: String): ImageBitmap? {
    val path = Path.of("$imageFile.thum")
    if (!Files.isRegularFile(path)) return null
    if (Files.size(path) !in 1..8L * 1024 * 1024) throw java.io.IOException("Invalid thumbnail size: $path")
    val bytes = Files.newInputStream(path).use { it.readNBytes(8 * 1024 * 1024 + 1) }
    if (bytes.size > 8 * 1024 * 1024) throw java.io.IOException("Thumbnail too large: $path")
    val image = org.jetbrains.skia.Image.makeFromEncoded(bytes)
    if (image.width !in 1..256 || image.height !in 1..256) throw java.io.IOException("Invalid thumbnail dimensions: $path")
    return image.toComposeImageBitmap()
}

internal fun desktopPrefModule(root: Path) = module {
    single { PicTsumuUiState().apply { beginLoading() } }
    single<FailureDatabase> {
        Files.createDirectories(root)
        buildFailureDatabase(
            Room.databaseBuilder<FailureDatabase>(
                root.resolve("failures.db").toAbsolutePath()
                    .toString(),
            ),
        )
    }
    single<PrefStoreFactory> { JvmPrefStoreFactory(root, get()) }
    single { AppPref(get<PrefStoreFactory>().prefStore(AppPref.STORE_NAME)) }
    single<LogTag.Printer> { JvmLogPrinter() }
    single<DispatcherProvider> { DispatcherProviderImpl() }
}

fun main(args: Array<String>) {
    if ("--version" in args) {
        println(AppVersion.versionName)
        return
    }
    ensureDesktopDataRoot(dataDirectory())
    val telemetryDirectory = dataDirectory().resolve("telemetry")
    startKoin {
        modules(
            desktopPrefModule(dataDirectory().resolve("preferences")),
            postHogModule(
                directory = telemetryDirectory.toFile(),
                database = {
                    Files.createDirectories(telemetryDirectory)
                    buildTelemetryDatabase(
                        Room.databaseBuilder<TelemetryDatabase>(
                            telemetryDirectory.resolve("events.db")
                                .toString(),
                        ),
                    )
                },
                optOut = { !appPref.sendUsageStatistics.value },
            ),
        )
    }
    // Start the sender and restore a saved uncaught exception even if no new event is logged.
    runCatching { koin.get<Telemetry>() }
    installUncaughtHandler()
    try {
        application {
            val controller = remember {
                DesktopController(
                    dataDirectory(),
                    rendererExecutable(),
                    appPref,
                    koin.get<FailureDatabase>(),
                    uiState = koin.get(),
                )
            }
            LaunchedEffect(controller) { controller.load() }
            Window(onCloseRequest = { controller.close(::exitApplication) }, title = "PicTsumu") {
                val outputDirectoryName by appPref.desktopOutputFolder.flow.collectAsState(appPref.desktopOutputFolder.value)
                val outputDirectory =
                    remember(outputDirectoryName) { outputDirectoryName?.let { runCatching { Path.of(it) }.getOrNull() } }
                val chooseImage = stringResource(Res.string.choose_image)
                val imageFileFilter = stringResource(Res.string.image_file_filter)
                val chooseOutputFolder = stringResource(Res.string.choose_output_folder)
                val saveProgress by controller.uiState.saveProgress.collectAsState()
                val saveState by controller.uiState.saveState.collectAsState()
                val editorSnapshot by controller.uiState.snapshot.collectAsState()
                val archiveState by controller.uiState.archive.collectAsState()
                val state =
                    controller.uiState.takeIf { editorSnapshot.loadStatus == dev.ponkotuapps.picTsumu.common.ui.LoadStatus.READY }
                when {
                    editorSnapshot.loadStatus == dev.ponkotuapps.picTsumu.common.ui.LoadStatus.FAILED -> ProjectLoadStatus(
                        failed = true,
                    )

                    state == null -> ProjectLoadStatus(failed = false)
                    else -> PicTsumuApp(
                        state = state,
                        preferences = appPref,
                        loadOssInfo = {
                            listOf("gradle-dependencies.json", "rust-dependencies.json", "native-dependencies.json").map { name ->
                                requireNotNull(Thread.currentThread().contextClassLoader.getResourceAsStream(name)).bufferedReader(Charsets.UTF_8).use { it.readText() }
                            }
                        },
                        onChooseImage = { x, y ->
                            if (controller.beginImageSelection()) {
                                SwingUtilities.invokeLater {
                                    try {
                                        if (window.isDisplayable) {
                                            val chooser = JFileChooser().apply {
                                                dialogTitle = chooseImage
                                                fileFilter = FileNameExtensionFilter(
                                                    imageFileFilter,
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
                                            controller.endImageSelection()
                                            if (selected != null) controller.importImage(selected, x, y)
                                        }
                                    } catch (failure: Exception) {
                                        controller.pickerFailed(failure, destination = false)
                                    } finally {
                                        controller.endImageSelection()
                                    }
                                }
                            }
                        },
                        onExportArchive = { controller.exportArchive(::desktopDownloadsDirectory) },
                        onChooseArchive = {
                            if (controller.beginImageSelection()) {
                                SwingUtilities.invokeLater {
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
                                            if (selected != null) controller.prepareArchive(selected, fromPicker = true)
                                        }
                                    } catch (failure: Exception) {
                                        controller.pickerFailed(failure, destination = false)
                                    } finally {
                                        controller.endImageSelection()
                                    }
                                }
                            }
                        },
                        archiveConfirmationPending = archiveState.pending != null,
                        onConfirmArchive = controller::confirmArchive,
                        onDismissArchive = controller::dismissArchive,
                        archiveMessage = archiveState.message?.let { stringResource(Res.string.archive_exported, it) },
                        onDismissArchiveMessage = { controller.uiState.archive.update { it.copy(message = null) } },
                        onImageDropTarget = { x, y, color ->
                            rememberImageDropTarget(
                                x,
                                y,
                                color,
                                controller::importImage,
                                controller::rejectDrop,
                            )
                        },
                        canChooseImage = !editorSnapshot.isBusy,
                        onRemoveImage = controller::removeImage,
                        onRemoveSelectedImages = controller::removeSelectedImages,
                        onResetTable = controller::resetTable,
                        onCellSettings = controller::updateCellSettings,
                        onResetCellSettings = controller::resetCellSettings,
                        onPatchCellSettings = controller::patchCellSettings,
                        onUpdateCellDefaults = controller::updateCellDefaults,
                        onEditGrid = controller::editGrid,
                        onMoveCells = controller::moveCells,
                        onMergeCells = controller::mergeCells,
                        onUnmergeCell = controller::unmergeCell,
                        onLoadThumbnail = ::loadThumbnail,
                        onCheckSource = {
                            Path.of(it).let { source -> Files.isRegularFile(source) && Files.isReadable(source) }
                        },
                        onWorkSpaceBytes = ::availableWorkBytes,
                        temporaryWorkBytes = editorSnapshot.temporaryWorkBytes,
                        onRefreshTemporaryWork = { controller.inspectTemporaryWork(false) },
                        onClearTemporaryWork = { controller.inspectTemporaryWork(true) },
                        desktopOutputDirectory = outputDirectory?.toString(),
                        onDestinationSpaceBytes = ::availableDestinationBytes,
                        onDestinationNameExists = ::destinationNameExists,
                        onChooseDesktopOutputDirectory = {
                            controller.chooseDestination {
                                val chooser = JFileChooser(outputDirectory?.toFile()).apply {
                                    dialogTitle = chooseOutputFolder
                                    fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                                }
                                when (chooser.showOpenDialog(window)) {
                                    JFileChooser.APPROVE_OPTION -> appPref.desktopOutputFolder.set(
                                        chooser.selectedFile.toPath()
                                            .toAbsolutePath().normalize().toString(),
                                    )

                                    JFileChooser.CANCEL_OPTION -> Unit
                                    else -> error("Output folder picker failed")
                                }
                            }
                        },
                        onPreview = controller::preview,
                        previewImage = editorSnapshot.previewImage,
                        previewLoading = editorSnapshot.previewLoading,
                        previewError = editorSnapshot.previewError,
                        onOutputNameChange = controller::editOutputName,
                        onOutputSettingsChange = controller::editOutputSettings,
                        failureDatabase = koin.get<FailureDatabase>(),
                        failureHistoryAvailable = saveState is SaveState.Failed,
                        saveMessage = controller.saveMessage,
                        onDismissSaveMessage = controller::dismissSaveMessage,
                        onOpenSavedImage = if (controller.savedImage != null) controller::openSavedImage else null,
                        onShareSavedImage = if (controller.savedImage != null) controller::copySavedImage else null,
                        savedImageShareByClipboard = true,
                        onSave = { outputDirectory?.let(controller::save) },
                        saving = saveState is SaveState.Running,
                        onCancel = if (saveState is SaveState.Running) controller::cancel else null,
                        importCopiedBytes = controller.importCopiedBytes,
                        importGeneratingThumbnail = controller.importGeneratingThumbnail,
                        importThumbnailProgress = controller.importThumbnailProgress,
                        onCancelImport = if (controller.importCopiedBytes != null && !controller.importCancelling) controller::cancelImport else null,
                        progress = if (saveState is SaveState.Running) saveProgress.row to saveProgress.total else null,
                        processLog = saveProgress.log,
                        errorMessage = controller.error,
                        onDismissError = controller::dismissError,
                    )
                }
                if (controller.shutdownInProgress) {
                    ShutdownDialog(appPref)
                }
            }
        }
    } finally {
        runBlocking { koin.get<PicTsumuUiState>().closeQueue() }
        runCatching { telemetry.close() }
    }
}
