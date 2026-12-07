package dev.ponkotuapps.picTsumu.appJvm

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.room.Room
import dev.ponkotuapps.picTsumu.common.AppVersion
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.db.TelemetryDatabase
import dev.ponkotuapps.picTsumu.common.db.buildFailureDatabase
import dev.ponkotuapps.picTsumu.common.db.buildTelemetryDatabase
import dev.ponkotuapps.picTsumu.common.model.MAX_THUMBNAIL_EDGE
import dev.ponkotuapps.picTsumu.common.model.MAX_THUMBNAIL_FILE_BYTES
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreFactory
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.pref.appPref
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.installUncaughtHandler
import dev.ponkotuapps.picTsumu.common.stats.postHogModule
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuScreen
import dev.ponkotuapps.picTsumu.common.ui.ProjectLoadStatus
import dev.ponkotuapps.picTsumu.common.ui.dialog.ShutdownDialog
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import dev.ponkotuapps.picTsumu.common.ui.theme.selectedAppColors
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.checkIo
import dev.ponkotuapps.picTsumu.common.util.koin
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.runBlocking
import org.koin.core.context.startKoin
import org.koin.dsl.module
import java.awt.EventQueue
import java.nio.file.Files
import java.nio.file.Path
import java.util.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.math.roundToInt
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.milliseconds

private val log = LogTag("DesktopMain")

private val jvmLogPrinter = JvmLogPrinter()

private val systemLocale: Locale by lazy {
    Locale.getDefault() ?: Locale.ENGLISH
}

private val dataDirectory: Path by lazy {
    val windows = System.getProperty("os.name").startsWith("Windows")
    val base = when {
        windows -> System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
            ?: Path.of(System.getProperty("user.home"), "AppData", "Local").toString()

        else -> System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
            ?: Path.of(System.getProperty("user.home"), ".local", "share").toString()
    }
    Path.of(base, "PicTsumu").toAbsolutePath()
}

private val preferencesDirectory by lazy {
    dataDirectory.resolve("preferences")
}

private val telemetryDirectory by lazy {
    dataDirectory.resolve("telemetry")
}

private val windowPrefStore by lazy {
    try {
        koin.get<PrefStoreFactory>().prefStore(DesktopWindowPreferences.STORE_NAME)
    } catch (ex: Throwable) {
        log.e(ex, "Window preferences could not be loaded")
        telemetry.e(ex)
        PrefStoreMock()
    }
}

// DI初期化より前の段階も同じPrinterに直接出力する
private fun consoleLog(message: String) {
    jvmLogPrinter.log(LogTag.tag, log.category, LogTag.LogLv.Info, message = message)
}

private fun rendererExecutable(): Path {
    val executable = if (System.getProperty("os.name")
            .startsWith("Windows")
    ) {
        "pictsumu-renderer-cli.exe"
    } else {
        "pictsumu-renderer-cli"
    }
    val local =
        dev.ponkotuapps.picTsumu.common.util.localRenderer(Class.forName("dev.ponkotuapps.picTsumu.appJvm.MainKt"))
    return rendererLocation(
        executable,
        System.getenv("PICTSUMU_ENGINE_CLI")?.takeIf { it.isNotBlank() } ?: local?.toString(),
        System.getProperty("compose.application.resources.dir"),
        Path.of(""),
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
    checkIo(size in 1..MAX_THUMBNAIL_FILE_BYTES) { "Invalid thumbnail size: $path" }
    val bytes = Files.newInputStream(path).use { it.readNBytes(size.toInt() + 1) }
    checkIo(bytes.size.toLong() == size) { "Thumbnail size changed: $path" }
    val image = org.jetbrains.skia.Image.makeFromEncoded(bytes)
    if (image.width !in 1..MAX_THUMBNAIL_EDGE || image.height !in 1..MAX_THUMBNAIL_EDGE) {
        image.close()
        throw java.io.IOException("Invalid thumbnail dimensions: $path")
    }
    return image.toComposeImageBitmap()
}

internal fun desktopPrefModule(root: Path, printer: LogTag.Printer) = module {
    single<FailureDatabase> {
        log.i("Opening failure database")
        Files.createDirectories(root)
        buildFailureDatabase(
            Room.databaseBuilder<FailureDatabase>(
                root.resolve("failures.db").toAbsolutePath()
                    .toString(),
            ),
            dispatchers = get(),
        ).also { log.i("Failure database initialized") }
    }
    single<PrefStoreFactory> { JvmPrefStoreFactory(root, get()) }
    single { AppPref(get<PrefStoreFactory>().prefStore(AppPref.STORE_NAME)) }
    single<LogTag.Printer> { printer }
    single<DispatcherProvider> { SwingDispatcherProvider() }
}

private fun setupKoin() {
    startKoin {
        modules(
            desktopPrefModule(
                root = preferencesDirectory,
                printer = jvmLogPrinter,
            ),
            postHogModule(
                directory = telemetryDirectory.toFile(),
                database = {
                    log.i("Opening telemetry database")
                    Files.createDirectories(telemetryDirectory)
                    buildTelemetryDatabase(
                        Room.databaseBuilder<TelemetryDatabase>(
                            telemetryDirectory.resolve("events.db")
                                .toString(),
                        ),
                    ).also { log.i("Telemetry database initialized") }
                },
                optOut = { !appPref.sendUsageStatistics.value },
            ),
        )
    }
}

/** 確定した論理座標を取得する。PlatformDefaultなどの未確定位置は記録しない。 */
private fun WindowState.desktopBounds(): DesktopWindowBounds? {
    if (!position.isSpecified || !size.isSpecified) return null
    val values = listOf(position.x.value, position.y.value, size.width.value, size.height.value)
    if (values.any { !it.isFinite() }) return null
    return DesktopWindowBounds(
        values[0].roundToInt(),
        values[1].roundToInt(),
        values[2].roundToInt(),
        values.last().roundToInt(),
    )
}

/** 言語変更時にウィンドウ・コントローラーを保持し、内部のComposeコンテンツを新しいロケールで再構成する。 */
@OptIn(FlowPreview::class)
@Composable
private fun LocalizedWindow(
    systemLocale: Locale,
    windowPreferences: DesktopWindowPreferences,
    closeApplication: AtomicReference<(() -> Unit)?>,
    onCloseRequest: () -> Unit,
    title: String = "PicTsumu",
    content: @Composable FrameWindowScope.() -> Unit,
) {
    val initial = remember { windowPreferences.geometry }
    val windowState = rememberWindowState(
        position = WindowPosition(initial.bounds.x.dp, initial.bounds.y.dp),
        size = DpSize(initial.bounds.width.dp, initial.bounds.height.dp),
        placement = if (initial.maximized) WindowPlacement.Maximized else WindowPlacement.Floating,
    )
    // ドラッグ中のイベントをすべてディスクへ書かず、位置・サイズ確定後に記録する。
    LaunchedEffect(windowState) {
        snapshotFlow {
            Triple(
                windowState.desktopBounds(),
                windowState.placement,
                windowState.isMinimized,
            )
        }.debounce(333.milliseconds).collect { (bounds, placement, isMinimized) ->
            try {
                windowPreferences.record(bounds, placement, isMinimized)
            } catch (ex: Throwable) {
                log.e(ex, "Window preferences could not be updated")
            }
        }
    }
    val requestClose = {
        try {
            windowPreferences.record(
                windowState.desktopBounds(),
                windowState.placement,
                windowState.isMinimized,
            )
        } catch (ex: Throwable) {
            log.e(ex, "Window preferences could not be updated")
        }
        onCloseRequest()
    }
    val latestClose = rememberUpdatedState(requestClose)
    Window(
        state = windowState,
        onCloseRequest = requestClose,
        title = title,
    ) {
        DisposableEffect(Unit) {
            log.i("Window composed")
            closeApplication.set { EventQueue.invokeLater { latestClose.value() } }
            onDispose {
                closeApplication.set(null)
                log.i("Window composition disposed")
            }
        }
        val language by appPref.language.state()
        var appliedLocale by remember { mutableStateOf(Locale.getDefault()) }
        LaunchedEffect(language) {
            val next = language.desktopLocale(systemLocale)
            Locale.setDefault(next)
            appliedLocale = next
        }
        key(appliedLocale) { content() }
    }
}

@Composable
private fun ApplicationScope.DesktopMainContent(
    controller: DesktopController,
    systemLocale: Locale,
    windowPreferences: DesktopWindowPreferences,
    closeApplication: AtomicReference<(() -> Unit)?>,
) {
    DisposableEffect(Unit) {
        log.i("Compose application composed")
        onDispose { log.i("Compose application composition disposed") }
    }
    LaunchedEffect(controller) { controller.load() }
    LocalizedWindow(
        systemLocale,
        windowPreferences,
        closeApplication,
        onCloseRequest = { controller.close(::exitApplication) },
    ) {
        DisposableEffect(window, controller) {
            controller.filePicker.attachWindow(window)
            onDispose { controller.filePicker.detachWindow(window) }
        }
        val loadStatus by controller.loadStatus.collectAsState()
        val colors = selectedAppColors(appPref)
        AppTheme(colors) {
            when (loadStatus) {
                LoadStatus.FAILED -> ProjectLoadStatus(failed = true)
                LoadStatus.LOADING -> ProjectLoadStatus(failed = false)
                LoadStatus.READY -> PicTsumuScreen(
                    picTsumuController = controller.picTsumuController,
                    colors = colors,
                    previewSizeLimit = remember(window) {
                        derivedStateOf {
                            window.graphicsConfiguration.device.displayMode.let {
                                IntSize(it.width, it.height)
                            }
                        }
                    },
                )
            }
            if (controller.shutdownState.collectAsState().value) {
                ShutdownDialog(colors)
            }
        }
    }
}

fun main(args: Array<String>) {
    if ("--version" in args) {
        println(AppVersion.versionName)
        return
    }
    val shutdown = DesktopShutdown(
        onFailure = { name, failure ->
            log.e(failure, "$name failed.")
        },
        onComplete = {
            consoleLog("Main cleanup completed")
        },
    )
    val closeApplication = AtomicReference<(() -> Unit)?>(null)
    val applicationReturned = CountDownLatch(1)
    try {
        LogTag.tag = "PicTsumu"
        consoleLog("appJvm start. version=${AppVersion.versionName}, pid=${ProcessHandle.current().pid()}")
        Runtime.getRuntime().addShutdownHook(
            thread(name = "pictsumu-shutdown", start = false) {
                consoleLog("JVM shutdown hook entered")
                try {
                    // 起動済みならウィンドウを閉じる通常経路に合流し、Compose の破棄も待つ。
                    closeApplication.get()?.let { request ->
                        request()
                        applicationReturned.await()
                    }
                } finally {
                    shutdown.close()
                }
            },
        )

        try {
            // AWT・Compose・DIを初期化する前でないとJava2Dが倍率をキャッシュしてしまう
            consoleLog("Startup: reading Desktop UI scale")
            startupDesktopUiScale(preferencesDirectory).java2dScale()?.let {
                System.setProperty("sun.java2d.uiScale", it)
                consoleLog("Startup: Desktop UI scale applied")
            }
            consoleLog("Startup: preparing application data directory")
            ensureDesktopDataRoot(dataDirectory)

            consoleLog("Startup: initializing Koin")
            val activeTelemetry = shutdown.acquire(
                "telemetry.close()",
                create = {
                    setupKoin()
                    log.i("Startup: loading locale preference")
                    Locale.setDefault(appPref.language.value.desktopLocale(systemLocale))
                    telemetry
                },
                cleanup = {
                    log.i("close UI telemetry…")
                    it.close()
                },
            )
            activeTelemetry.log("appJvm_launch.")

            log.i("Startup: constructing DesktopController")
            val controller = shutdown.acquire(
                "DesktopController.closeAndJoin()",
                create = {
                    DesktopController(
                        dataDirectory,
                        rendererExecutable(),
                        appPref,
                        koin.get<FailureDatabase>(),
                        dispatchers = koin.get(),
                    )
                },
                cleanup = {
                    log.i("await DesktopController shutdown…")
                    runBlocking { it.closeAndJoin() }
                },
            )
            log.i("Startup: DesktopController initialized")

            val windowPreferences = shutdown.acquire(
                "windowPreferences.flush()",
                create = {
                    DesktopWindowPreferences(store = windowPrefStore, workAreas = desktopWorkAreas())
                },
                cleanup = {
                    log.i("flush windowPreferences…")
                    it.flush()
                },
            )

            // EDT 上の未捕捉例外でも、終了フックが EDT の処理を待てるよう別スレッドから JVM 終了を要求する。
            installUncaughtHandler(
                terminate = {
                    thread(name = "pictsumu-fatal-exit") { exitProcess(1) }
                }
            )
            log.i("Startup: uncaught exception handler installed; starting Compose application")
            try {
                application(exitProcessOnExit = false) {
                    DesktopMainContent(
                        controller = controller,
                        systemLocale = systemLocale,
                        windowPreferences = windowPreferences,
                        closeApplication = closeApplication,
                    )
                }
                log.i("Compose application returned.")
            } finally {
                applicationReturned.countDown()
            }
        } finally {
            shutdown.close()
        }
        log.i("Requesting JVM exit (status=0)")
        exitProcess(0)
    } catch (ex: Throwable) {
        log.e(ex)
        runCatching { telemetry.e(ex) }
    }
}
