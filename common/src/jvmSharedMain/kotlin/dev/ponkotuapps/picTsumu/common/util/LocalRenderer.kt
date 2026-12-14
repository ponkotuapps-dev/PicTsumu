package dev.ponkotuapps.picTsumu.common.util

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/** 実行中の JAR の隣にある、この JVM に対応するローカル renderer を探す。 */
fun localRenderer(anchor: Class<*>): Path? {
    val osName = System.getProperty("os.name") ?: "?"
    val os = when {
        osName.startsWith("Linux", ignoreCase = true) -> "linux"
        osName.startsWith("Windows", ignoreCase = true) -> "windows"
        else -> null
    }
    val osArch = System.getProperty("os.arch") ?: "?"
    val arch = when (osArch.lowercase()) {
        "amd64", "x86_64" -> "x64"
        "aarch64", "arm64" -> "arm64"
        else -> null
    }
    if (os == null || arch == null) return null
    val jar = runCatching {
        anchor.protectionDomain?.codeSource?.location?.toURI()
            ?.let { Paths.get(it) }
            ?.takeIf { Files.isRegularFile(it) }
    }.getOrNull()
    val executable = "pictsumu-renderer-$os-$arch" + if (os == "windows") ".exe" else ""
    return jar?.parent?.resolve(
        executable,
    )?.takeIf { Files.isRegularFile(it) }
}
