package dev.ponkotuapps.picTsumu.appJvm

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.room.Room
import dev.ponkotuapps.picTsumu.common.model.MAX_THUMBNAIL_EDGE
import dev.ponkotuapps.picTsumu.common.model.MAX_THUMBNAIL_FILE_BYTES
import dev.ponkotuapps.picTsumu.common.AppVersion
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.db.TelemetryDatabase
import dev.ponkotuapps.picTsumu.common.db.buildFailureDatabase
import dev.ponkotuapps.picTsumu.common.db.buildTelemetryDatabase
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreFactory
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.pref.appPref
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.archive_exported
import dev.ponkotuapps.picTsumu.common.resources.choose_image
import dev.ponkotuapps.picTsumu.common.resources.choose_output_folder
import dev.ponkotuapps.picTsumu.common.resources.copy_saved_file
import dev.ponkotuapps.picTsumu.common.resources.copy_saved_file_path
import dev.ponkotuapps.picTsumu.common.resources.open_saved_image
import dev.ponkotuapps.picTsumu.common.resources.image_file_filter
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.Telemetry
import dev.ponkotuapps.picTsumu.common.stats.installUncaughtHandler
import dev.ponkotuapps.picTsumu.common.stats.postHogModule
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import dev.ponkotuapps.picTsumu.common.ui.settings.DesktopAppearanceSettings
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuApp
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.ProjectLoadStatus
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.dialog.ShutdownDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.SavedImageActionButton
import dev.ponkotuapps.picTsumu.common.ui.dialog.BatchDropDialogs
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.DispatcherProviderImpl
import dev.ponkotuapps.picTsumu.common.util.koin
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import dev.ponkotuapps.picTsumu.common.ui.theme.selectedAppColors
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.stringResource
import org.koin.core.context.startKoin
import org.koin.dsl.module
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter
import kotlin.system.exitProcess
import kotlin.math.roundToInt

private val lifecycleLog = LogTag("DesktopLifecycle")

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

internal fun loadThumbnail(imageFile: String): ImageBitmap? {
    val path = Path.of("$imageFile.thum")
    if (!Files.isRegularFile(path)) return null
    val size = Files.size(path)
    if (size !in 1..MAX_THUMBNAIL_FILE_BYTES) throw java.io.IOException("Invalid thumbnail size: $path")
    val bytes = Files.newInputStream(path).use { it.readNBytes(size.toInt() + 1) }
    if (bytes.size.toLong() != size) throw java.io.IOException("Thumbnail size changed: $path")
    val image = org.jetbrains.skia.Image.makeFromEncoded(bytes)
    if (image.width !in 1..MAX_THUMBNAIL_EDGE || image.height !in 1..MAX_THUMBNAIL_EDGE) {
        image.close()
        throw java.io.IOException("Invalid thumbnail dimensions: $path")
    }
    return image.toComposeImageBitmap()
}

internal fun desktopPrefModule(root: Path, printer: LogTag.Printer = JvmLogPrinter()) = module {
    single { PicTsumuUiState().apply { beginLoading() } }
    single<FailureDatabase> {
        lifecycleLog.i("Opening failure database")
        Files.createDirectories(root)
        buildFailureDatabase(
            Room.databaseBuilder<FailureDatabase>(
                root.resolve("failures.db").toAbsolutePath()
                    .toString(),
            ),
        ).also { lifecycleLog.i("Failure database initialized") }
    }
    single<PrefStoreFactory> { JvmPrefStoreFactory(root, get()) }
    single { AppPref(get<PrefStoreFactory>().prefStore(AppPref.STORE_NAME)) }
    single<LogTag.Printer> { printer }
    single<DispatcherProvider> { DispatcherProviderImpl() }
}

/** 確定した論理座標を取得する。PlatformDefaultなどの未確定位置は記録しない。 */
private fun WindowState.desktopBounds(): DesktopWindowBounds? {
    if (!position.isSpecified || !size.isSpecified) return null
    val values = listOf(position.x.value, position.y.value, size.width.value, size.height.value)
    if (values.any { !it.isFinite() }) return null
    return DesktopWindowBounds(values[0].roundToInt(), values[1].roundToInt(), values[2].roundToInt(), values[3].roundToInt())
}

/** 言語変更時にウィンドウ・コントローラーを保持し、内部のComposeコンテンツを新しいロケールで再構成する。 */
@OptIn(FlowPreview::class)
@Composable
private fun ApplicationScope.LocalizedWindow(
    systemLocale: Locale,
    windowPreferences: DesktopWindowPreferences,
    onCloseRequest: () -> Unit,
    title: String,
    content: @Composable FrameWindowScope.() -> Unit,
) {
    val initial = remember { windowPreferences.geometry }
    val windowState = rememberWindowState(
        position = WindowPosition(initial.bounds.x.dp, initial.bounds.y.dp),
        size = DpSize(initial.bounds.width.dp, initial.bounds.height.dp),
        placement = if (initial.maximized) WindowPlacement.Maximized else WindowPlacement.Floating,
    )
    fun recordWindow() {
        runCatching { windowPreferences.record(windowState.desktopBounds(), windowState.placement, windowState.isMinimized) }
            .onFailure { lifecycleLog.e(it, "Window preferences could not be updated") }
    }
    LaunchedEffect(windowState) {
        // ドラッグ中のイベントをすべてディスクへ書かず、位置・サイズ確定後に記録する。
        snapshotFlow { Triple(windowState.desktopBounds(), windowState.placement, windowState.isMinimized) }
            .debounce(250)
            .collect { (bounds, placement, minimized) ->
                runCatching { windowPreferences.record(bounds, placement, minimized) }
                    .onFailure { lifecycleLog.e(it, "Window preferences could not be updated") }
            }
    }
    Window(
        state = windowState,
        onCloseRequest = {
            recordWindow()
            onCloseRequest()
        },
        title = title,
    ) {
        DisposableEffect(Unit) {
            lifecycleLog.i("Window composed")
            onDispose { lifecycleLog.i("Window composition disposed") }
        }
        val language by appPref.language.flow.collectAsState(appPref.language.value)
        var appliedLocale by remember { mutableStateOf(Locale.getDefault()) }
        LaunchedEffect(language) {
            val next = language.desktopLocale(systemLocale)
            Locale.setDefault(next)
            appliedLocale = next
        }
        key(appliedLocale) { content() }
    }
}

fun main(args: Array<String>) {
    if ("--version" in args) {
        println(AppVersion.versionName)
        return
    }
    // DI初期化より前の段階も同じPrinterに直接出力する。
    val console = JvmLogPrinter()
    LogTag.tag = "PicTsumu"
    fun boot(message: String) {
        console.log(LogTag.tag, lifecycleLog.category, LogTag.LogLv.Info, message = message)
    }
    boot("Desktop startup: pid=${ProcessHandle.current().pid()}, version=${AppVersion.versionName}")
    Runtime.getRuntime().addShutdownHook(Thread({
        boot("JVM shutdown hook entered")
    }, "pictsumu-shutdown-log"))

    // AWT・Compose・DIを初期化する前でないとJava2Dが倍率をキャッシュする。
    boot("Startup: reading Desktop UI scale")
    val root = dataDirectory()
    val preferencesDirectory = root.resolve("preferences")
    startupDesktopUiScale(preferencesDirectory).java2dScale()?.let { System.setProperty("sun.java2d.uiScale", it) }
    boot("Startup: Desktop UI scale applied")
    val systemLocale = Locale.getDefault()
    boot("Startup: preparing application data directory")
    ensureDesktopDataRoot(root)
    boot("Startup: data directory ready; initializing Koin")
    val telemetryDirectory = root.resolve("telemetry")
    startKoin {
        modules(
            desktopPrefModule(preferencesDirectory, console),
            postHogModule(
                directory = telemetryDirectory.toFile(),
                database = {
                    lifecycleLog.i("Opening telemetry database")
                    Files.createDirectories(telemetryDirectory)
                    buildTelemetryDatabase(
                        Room.databaseBuilder<TelemetryDatabase>(
                            telemetryDirectory.resolve("events.db")
                                .toString(),
                        ),
                    ).also { lifecycleLog.i("Telemetry database initialized") }
                },
                optOut = { !appPref.sendUsageStatistics.value },
            ),
        )
    }
    lifecycleLog.i("Startup: Koin initialized; loading locale preference")
    Locale.setDefault(appPref.language.value.desktopLocale(systemLocale))
    val windowStore = runCatching { koin.get<PrefStoreFactory>().prefStore(DesktopWindowPreferences.STORE_NAME) }
        .onFailure { lifecycleLog.e(it, "Window preferences could not be loaded") }
        .getOrElse { PrefStoreMock() }
    val windowPreferences = DesktopWindowPreferences(windowStore, desktopWorkAreas())
    lifecycleLog.i("Startup: locale applied; initializing telemetry")
    // Start the sender and restore a saved uncaught exception even if no new event is logged.
    runCatching { koin.get<Telemetry>() }
        .onSuccess { lifecycleLog.i("Startup: telemetry initialized") }
        .onFailure { lifecycleLog.e(it, "Startup: telemetry initialization failed") }
    installUncaughtHandler()
    lifecycleLog.i("Startup: uncaught exception handler installed; starting Compose application")
    try {
        // Composeの既定のexitProcess(0)ではfinallyに到達しない。
        // 共有キューとTelemetryを閉じてから、main自身が正常終了を要求する。
        application(exitProcessOnExit = false) {
            DisposableEffect(Unit) {
                lifecycleLog.i("Compose application composed")
                onDispose { lifecycleLog.i("Compose application composition disposed") }
            }
            val controller = remember {
                lifecycleLog.i("Startup: constructing DesktopController")
                DesktopController(
                    dataDirectory(),
                    rendererExecutable(),
                    appPref,
                    koin.get<FailureDatabase>(),
                    uiState = koin.get(),
                ).also { lifecycleLog.i("Startup: DesktopController initialized") }
            }
            LaunchedEffect(controller) { controller.load() }
            LocalizedWindow(systemLocale, windowPreferences, onCloseRequest = { controller.close(::exitApplication) }, title = "PicTsumu") {
                val outputDirectoryName by appPref.desktopOutputFolder.flow.collectAsState(appPref.desktopOutputFolder.value)
                val outputDirectory =
                    remember(outputDirectoryName) { outputDirectoryName?.let { runCatching { Path.of(it) }.getOrNull() } }
                val imagePickerFolder = remember { DesktopImagePickerFolder(appPref) }
                val chooseImage = stringResource(Res.string.choose_image)
                val imageFileFilter = stringResource(Res.string.image_file_filter)
                val chooseOutputFolder = stringResource(Res.string.choose_output_folder)
                val saveProgress by controller.uiState.saveProgress.collectAsState()
                val saveState by controller.uiState.saveState.collectAsState()
                val editorSnapshot by controller.uiState.snapshot.collectAsState()
                val archiveState by controller.uiState.archive.collectAsState()
                val state =
                    controller.uiState.takeIf { editorSnapshot.loadStatus == dev.ponkotuapps.picTsumu.common.ui.LoadStatus.READY }
                val colors = selectedAppColors(appPref)
                when {
                    editorSnapshot.loadStatus == dev.ponkotuapps.picTsumu.common.ui.LoadStatus.FAILED -> AppTheme(colors) {
                        ProjectLoadStatus(failed = true)
                    }

                    state == null -> AppTheme(colors) { ProjectLoadStatus(failed = false) }
                    else -> PicTsumuApp(
                        state = state,
                        preferences = appPref,
                        colors = colors,
                        previewScreenSize = window.graphicsConfiguration.device.displayMode.let { IntSize(it.width, it.height) },
                        appearanceSettings = { enabled -> DesktopAppearanceSettings(appPref, enabled) },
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
                                            val chooser = JFileChooser(imagePickerFolder.initialDirectory()).apply {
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
                                            imagePickerFolder.rememberSelection(selected)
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
                        platformDialogs = {
                            val pendingDrop = controller.pendingDrop
                            BatchDropDialogs(
                                imageCount = pendingDrop?.takeIf { it.plan == null }?.paths?.size,
                                overwrittenCount = pendingDrop?.plan?.overwrittenCount,
                                confirmUnmerge = pendingDrop?.requiresUnmergeConfirmation == true,
                                onColumns = controller::chooseDropColumns,
                                onConfirmUnmerge = controller::confirmDropUnmerge,
                                onConfirm = controller::confirmDropReplacement,
                                onDismiss = controller::dismissDrop,
                            )
                        },
                        onImageDropTarget = { x, y, color ->
                            rememberImageDropTarget(
                                x,
                                y,
                                color,
                                controller::requestDrop,
                                controller::rejectDrop,
                            )
                        },
                        canChooseImage = !editorSnapshot.isBusy && controller.pendingDrop == null,
                        onRemoveImage = controller::removeImage,
                        onRemoveSelectedImages = controller::removeSelectedImages,
                        onResetTable = controller::resetTable,
                        onCellSettings = controller::updateCellSettings,
                        onResetCellSettings = controller::resetCellSettings,
                        onPatchCellSettings = controller::patchCellSettings,
                        onUpdateCellDefaults = controller::updateCellDefaults,
                        onEditGrid = controller::editGrid,
                        onMoveCells = controller::moveCells,
                        onSwapImages = controller::swapImages,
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
                        showDesktopOutputFolder = true,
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
                        savedImageMessage = controller.savedImageMessage,
                        savedImageActionMessage = controller.savedImageActionMessage,
                        onDismissSavedImage = controller::dismissSavedImage,
                        savedImageActions = {
                            if (controller.savedImage != null) {
                                SavedImageActionButton(stringResource(Res.string.open_saved_image), controller::openSavedImage)
                                SavedImageActionButton(stringResource(Res.string.copy_saved_file), controller::copySavedImage)
                                SavedImageActionButton(stringResource(Res.string.copy_saved_file_path), controller::copySavedImagePath)
                            }
                        },
                        onSave = { outputDirectory?.let(controller::save) },
                        saving = saveState is SaveState.Running,
                        onCancel = controller::cancel,
                        cancelEnabled = saveState is SaveState.Running,
                        importCopiedBytes = controller.importCopiedBytes,
                        importGeneratingThumbnail = controller.importGeneratingThumbnail,
                        importThumbnailProgress = controller.importThumbnailProgress,
                        onCancelImport = controller::cancelImport,
                        importCancelEnabled = controller.importCopiedBytes != null && !controller.importCancelling,
                        progress = if (saveState is SaveState.Running) saveProgress.row to saveProgress.total else null,
                        processLog = saveProgress.log,
                        errorMessage = controller.error,
                        onDismissError = controller::dismissError,
                    )
                }
                if (controller.shutdownInProgress) {
                    ShutdownDialog(colors)
                }
            }
        }
    } finally {
        lifecycleLog.i("Compose application returned: saving window geometry and closing UI queue")
        runCatching { windowPreferences.flush() }.onFailure { lifecycleLog.e(it, "Window preferences could not be saved") }
        runBlocking { koin.get<PicTsumuUiState>().closeQueue() }
        lifecycleLog.i("UI queue closed: closing telemetry")
        runCatching { telemetry.close() }.onFailure { lifecycleLog.e(it, "Telemetry close failed") }
        lifecycleLog.i("Main cleanup completed")
    }
    lifecycleLog.i("Requesting JVM exit (status=0)")
    exitProcess(0)
}
