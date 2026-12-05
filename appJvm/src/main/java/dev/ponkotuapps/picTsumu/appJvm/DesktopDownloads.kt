package dev.ponkotuapps.picTsumu.appJvm

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

private const val DOWNLOADS_LOOKUP_TIMEOUT_SECONDS = 5L

/** OS が指定するダウンロード先を取得する。IO スレッドから呼ぶ。 */
internal fun desktopDownloadsDirectory(): Path {
    val home = Path.of(System.getProperty("user.home"))
    val windows = System.getProperty("os.name").startsWith("Windows")
    val command = if (windows) {
        listOf(
            "powershell.exe",
            "-NoProfile",
            "-NonInteractive",
            "-Command",
            "[Environment]::ExpandEnvironmentVariables((Get-ItemProperty -LiteralPath " +
                "'HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\User Shell " +
                "Folders').'{374DE290-123F-4565-9164-39C4925E467B}')"
        )
    } else {
        listOf("xdg-user-dir", "DOWNLOAD")
    }
    val detected = try {
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        if (!process.waitFor(DOWNLOADS_LOOKUP_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            null
        } else if (process.exitValue() == 0) {
            process.inputStream.bufferedReader().use {
                it.readText().trim()
            }.takeIf { it.isNotEmpty() }
        } else {
            null
        }
    } catch (_: java.io.IOException) { null }
    val path = detected?.let { Path.of(it) } ?: home.resolve("Downloads")
    require(Files.isDirectory(path)) { "Downloads directory does not exist: $path" }
    return path.toAbsolutePath().normalize()
}
