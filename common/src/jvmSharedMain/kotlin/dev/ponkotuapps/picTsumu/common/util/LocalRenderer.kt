package dev.ponkotuapps.picTsumu.common.util

import java.nio.file.Files
import java.nio.file.Path

/** 実行中の JAR の隣にある、この JVM に対応するローカル renderer を探す。 */
fun localRenderer(anchor: Class<*>): Path? {
    val os = when {
        System.getProperty("os.name").startsWith("Linux", ignoreCase = true) -> "linux"
        System.getProperty("os.name").startsWith("Windows", ignoreCase = true) -> "windows"
        else -> null
    }
    val arch = when (System.getProperty("os.arch").lowercase()) {
        "amd64", "x86_64" -> "x64"
        "aarch64", "arm64" -> "arm64"
        else -> null
    }
    if (os == null || arch == null) return null
    val jar = runCatching { Path.of(anchor.protectionDomain.codeSource.location.toURI()) }.getOrNull()
    val executable = "pictsumu-renderer-$os-$arch" + if (os == "windows") ".exe" else ""
    return jar?.takeIf { Files.isRegularFile(it) }?.parent?.resolve(executable)?.takeIf { Files.isRegularFile(it) }
}
