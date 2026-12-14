package dev.ponkotuapps.picTsumu.cliJvm

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.versionOption
import com.github.ajalt.clikt.parameters.types.boolean
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.long
import com.github.ajalt.clikt.parsers.CommandLineParser
import com.github.ajalt.clikt.parsers.flatten
import dev.ponkotuapps.picTsumu.common.AppVersion
import dev.ponkotuapps.picTsumu.common.archive.ArchiveIO
import dev.ponkotuapps.picTsumu.common.archive.ArchiveManifest
import dev.ponkotuapps.picTsumu.common.model.DEFAULT_PREVIEW_MAX_PIXELS
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.MAX_PREVIEW_PIXELS
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableLayout
import dev.ponkotuapps.picTsumu.common.model.previewPlan
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.PostHogTelemetry
import dev.ponkotuapps.picTsumu.common.stats.installUncaughtHandler
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import dev.ponkotuapps.picTsumu.common.util.localRenderer
import dev.ponkotuapps.picTsumu.common.util.withCleanup
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import java.nio.file.Files
import java.nio.file.Path
import kotlin.system.exitProcess

private const val RENDER_STOP_TIMEOUT_SECONDS = 5L
private const val NANOS_PER_MILLISECOND = 1_000_000

private val log = LogTag("PicTsumuCli")

/**
 * CLI 引数定義
 **/
internal class RenderCommand : CliktCommand(name = "picTsumuCli") {
    // 利用統計を送らない
    val optOut by option("--optOut", help = "Disable usage statistics and error reporting for this invocation").flag()

    // 出力画像
    val outFile by argument(help = "Output image")

    // 出力画像の品質
    val quality by option("--quality", help = "JPEG or WebP quality").int()

    // 出力画像PNG圧縮レベル
    val compression by option("--pngCompression", help = "PNG compression 0–9").int()

    // 入力ディレクトリ
    val inDir by option("--inDir", help = "Exported directory")

    // 入力zipファイル
    val inZip by option("--inZip", help = "Exported ZIP")

    // renderer CLI 実行ファイル
    val renderer by option("--renderer", help = "Renderer executable")

    // Desktopと同じ縮小プレビューを出力するための物理画面寸法。
    val previewWidth by option("--previewWidth", help = "Preview maximum width").int()
    val previewHeight by option("--previewHeight", help = "Preview maximum height").int()
    val previewMaxPixels by option(
        "--previewMaxPixels",
        help = "Preview pixel limit (default: $DEFAULT_PREVIEW_MAX_PIXELS)"
    ).long()
    val profile by option("--profile", help = "Profile the render subprocess: callgrind or perf")
    val profileOut by option("--profileOut", help = "Profiler result file (must not already exist)")
    val timing by option("--timing", help = "Report renderer PID and elapsed time").flag()

    val verbose by option("-v", "--verbose", help = "verbose console log")
        .boolean().default(false)

    override fun run() = Unit
}

/** 展開済みフォルダーまたは ZIP をレンダリングする。 */
fun main(args: Array<String>) {
    val command = RenderCommand().versionOption(AppVersion.versionCode.toString())
    try {
        CommandLineParser.parse(command, args.toList()).invocation.flatten().use { it.toList() }
        // 結果は command に格納される
    } catch (ex: CliktError) {
        command.echoFormattedHelp(ex)
        if (ex.statusCode != 0) exitProcess(ex.statusCode)
        return
    }
    startKoin { modules(cliModule(optOut = { command.optOut })) }
    val uncaughtHandler = installUncaughtHandler()
    val status = try {
        runCli(command)
        telemetry.log("cli_render_succeeded")
        0
    } catch (ex: CliktError) {
        ex.statusCode
    } catch (@Suppress("TooGenericExceptionCaught") ex: Exception) {
        // At the CLI entry point, report any operation failure and return a failure exit code.
        telemetry.e(ex)
        System.err.print(ex.stackTraceToString())
        1
    } finally {
        (telemetry as? PostHogTelemetry)?.let {
            runCatching { it.close() }
            runCatching { runBlocking { it.sender.senderJob.join() } }
        }
        uncaughtHandler.close()
        stopKoin()
    }
    if (status != 0) exitProcess(status)
}

/** コマンドを実行し、一時ファイルと子プロセスを終了時に回収する。 */
internal fun runCli(command: RenderCommand) {
    val inDir = command.inDir
    val inZip = command.inZip
    val quality = command.quality
    val compression = command.compression
    val renderer = command.renderer
    val outFile = command.outFile
    require((inDir == null) != (inZip == null)) {
        "Specify exactly one of -inDir and -inZip"
    }
    val output = Path.of(outFile).toAbsolutePath().normalize()
    val format = validateOutputFormat(output, quality, compression)
    val previewWidth = command.previewWidth
    val previewHeight = command.previewHeight
    val preview = previewWidth != null || previewHeight != null || command.previewMaxPixels != null
    val maxPixels = command.previewMaxPixels ?: DEFAULT_PREVIEW_MAX_PIXELS
    if (preview) validatePreviewOptions(previewWidth, previewHeight, maxPixels, format, quality, compression)
    val outputParent = requireNotNull(output.parent)
    require(Files.isDirectory(outputParent)) {
        "Output directory does not exist"
    }
    val inputDir = inDir?.let { Path.of(it).toRealPath() }
    if (inputDir != null) {
        val realOutput = outputParent.toRealPath().resolve(output.fileName)
        require(!realOutput.startsWith(inputDir)) { "Output cannot be inside the input directory" }
    }
    val profile = RendererProfile.fromOptions(
        command.profile,
        command.profileOut,
        output,
        inputDir,
        inZip?.let { Path.of(it) }
    )
    val scratch = Files.createTempDirectory(outputParent, ".pictsumu-cli-")
    withCleanup(block = {
        val data = inputDir ?: scratch.resolve("input").also {
            Files.createDirectory(it)
            ArchiveIO.extract(Path.of(requireNotNull(inZip)).toFile(), it.toFile())
        }
        val manifest = ArchiveIO.readDirectory(data.toFile())
        val executable = renderer?.takeIf { it.isNotBlank() }
            ?: (System.getenv("PICTSUMU_ENGINE_CLI")?.takeIf { it.isNotBlank() })
            ?: System.getProperty("pictsumu.renderer")?.takeIf { it.isNotBlank() }
            ?: (localRenderer(RenderCommand::class.java)?.toString())
            ?: (
                "renderer/target/debug/" + when {
                    System.getProperty("os.name").startsWith("Windows") -> "pictsumu-renderer-cli.exe"
                    else -> "pictsumu-renderer-cli"
                }
                )
        val missingSizes = readMissingSourceSizes(manifest, data, scratch, executable)
        val outputSettings = ProjectTable.OutputSettings(
            format = format,
            jpegQuality = if (format == ProjectTable.OutputFormat.JPEG) quality ?: 92 else 92,
            webpQuality = if (format == ProjectTable.OutputFormat.WEBP) quality ?: 85 else 85,
            pngCompressionLevel = compression,
        )
        val table = manifest.toTable(outputSettings) {
            data.resolve("images").resolve(it).toAbsolutePath().toString()
        }.let {
            it.copy(
                cells = it.cells.zip(manifest.cells).map { (cell, source) ->
                    when (cell.sourceSize) {
                        null -> cell.copy(sourceSize = missingSizes.getValue(source.image))
                        else -> cell
                    }
                },
            )
        }
        table.validate()
        val options = LayoutOptions(
            emptyRowHeight = manifest.settings.emptyRowHeight.toFloat(),
            emptyColumnWidth = manifest.settings.emptyColumnWidth.toFloat(),
        )
        val request = if (preview) {
            TableLayout.previewPlan(
                table,
                output.toString(),
                scratch.toString(),
                requireNotNull(previewWidth),
                requireNotNull(previewHeight),
                options,
                maxPixels,
            )
        } else {
            TableLayout.plan(table, output.toString(), scratch.toString(), options)
        }
        val requestPath = scratch.resolve("request.json")
        Files.writeString(requestPath, request.toJson())
        runRenderer(executable, "render", requestPath, profile, command.timing || profile != null) {
            if (command.verbose) log.i(it)
        }
    }, cleanup = {
        if (!scratch.toFile().deleteRecursively()) {
            throw java.io.IOException("Cannot remove CLI temporary directory: $scratch")
        }
    })
}

/** Resolve the output format and reject incompatible compression settings. */
private fun validateOutputFormat(output: Path, quality: Int?, compression: Int?): ProjectTable.OutputFormat {
    val format = when (
        output.fileName.toString().substringAfterLast('.', "").lowercase()
    ) {
        "png" -> ProjectTable.OutputFormat.PNG
        "jpg", "jpeg" -> ProjectTable.OutputFormat.JPEG
        "webp" -> ProjectTable.OutputFormat.WEBP
        else -> error("Cannot determine output format from $output")
    }
    require(quality == null || format != ProjectTable.OutputFormat.PNG) {
        "--quality is only for JPEG or WebP"
    }
    require(compression == null || format == ProjectTable.OutputFormat.PNG) {
        "--pngCompression is only for PNG"
    }
    return format
}

/** Validate the CLI preview contract before allocating working storage. */
private fun validatePreviewOptions(
    previewWidth: Int?,
    previewHeight: Int?,
    maxPixels: Long,
    format: ProjectTable.OutputFormat,
    quality: Int?,
    compression: Int?,
) {
    require(
        previewWidth != null && previewHeight != null &&
            previewWidth > 0 && previewHeight > 0 && maxPixels in 1L..MAX_PREVIEW_PIXELS
    ) {
        "Preview requires positive --previewWidth and --previewHeight and a pixel limit in 1..$MAX_PREVIEW_PIXELS"
    }
    require(format == ProjectTable.OutputFormat.WEBP && quality == null && compression == null) {
        "Preview requires WebP output; its quality is fixed at 90"
    }
}

/** Read source dimensions only for older manifests that do not contain them. */
private fun readMissingSourceSizes(
    manifest: ArchiveManifest,
    data: Path,
    scratch: Path,
    executable: String,
): Map<String, ProjectTable.SourceSize> {
    val missingSizes = mutableMapOf<String, ProjectTable.SourceSize>()
    for (cell in manifest.cells.filter { it.sourceSize == null }.distinctBy { it.image }) {
        val thumbnail = scratch.resolve("thumbnail-${cell.image}.webp")
        val thumbnailRequest = scratch.resolve("thumbnail-${cell.image}.json")
        val spec = buildJsonObject {
            put("inFile", data.resolve("images").resolve(cell.image).toAbsolutePath().toString())
            put("outFile", thumbnail.toString())
            put("maxWidth", 1)
            put("maxHeight", 1)
        }
        Files.writeString(thumbnailRequest, spec.toString())
        var result: ProjectTable.SourceSize? = null
        runRenderer(executable, "thumbnail", thumbnailRequest) { line ->
            if (line.startsWith("RESULT ")) {
                val json = Json.parseToJsonElement(line.removePrefix("RESULT ")).jsonObject
                result = ProjectTable.SourceSize(
                    json.getValue("sourceWidth").jsonPrimitive.long,
                    json.getValue("sourceHeight").jsonPrimitive.long,
                )
            }
        }
        missingSizes[cell.image] = requireNotNull(result) { "Thumbnail result is missing" }
    }
    return missingSizes
}

/** renderer の各行を転送し、異常時もプロセスとプロファイラーの子を回収する。 */
private fun runRenderer(
    executable: String,
    command: String,
    request: Path,
    profile: RendererProfile? = null,
    timing: Boolean = false,
    onLine: (String) -> Unit,
) {
    val args = listOf(executable, command, request.toString())
    val started = System.nanoTime()
    val process = ProcessBuilder(profile?.wrap(args) ?: args).redirectErrorStream(true).start()
    if (timing) System.err.println("RENDERER_PID ${process.pid()}")
    try {
        process.inputStream.bufferedReader().useLines { lines ->
            lines.forEach { line ->
                println(line)
                onLine(line)
            }
        }
        check(process.waitFor() == 0) { "Renderer failed with exit code ${process.exitValue()}" }
    } finally {
        if (process.isAlive) {
            val descendants = process.descendants().use { it.toList() }
            descendants.forEach { it.destroy() }
            process.destroy()
            if (!process.waitFor(RENDER_STOP_TIMEOUT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)) {
                descendants.filter { it.isAlive }.forEach { it.destroyForcibly() }
                process.destroyForcibly()
                process.waitFor()
            }
            descendants.filter { it.isAlive }.forEach {
                it.destroyForcibly()
                it.onExit().get(RENDER_STOP_TIMEOUT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)
            }
        }
        if (timing) System.err.println("RENDERER_TIME_MS ${(System.nanoTime() - started) / NANOS_PER_MILLISECOND}")
    }
}
