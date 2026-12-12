package dev.ponkotuapps.picTsumu.appJvm

import java.net.JarURLConnection
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** Keep the offline files available to the browser even after the application exits. */
internal fun extractEmbeddedHelp(
    destination: Path,
    index: java.net.URL = checkNotNull(AdvancedControllerJvm::class.java.getResource("/help/index.html")),
): Path {
    val root = destination.toAbsolutePath().normalize()
    Files.createDirectories(root)
    when (index.protocol) {
        "file" -> {
            val source = Path.of(index.toURI()).parent
            Files.walk(source).use { paths ->
                paths.filter(Files::isRegularFile).forEach { path ->
                    val target = root.resolve(source.relativize(path).toString())
                    Files.createDirectories(target.parent)
                    Files.copy(path, target, StandardCopyOption.REPLACE_EXISTING)
                }
            }
        }
        "jar" -> {
            val connection = index.openConnection() as JarURLConnection
            connection.useCaches = false
            connection.jarFile.use { jar ->
                val entries = jar.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory || !entry.name.startsWith("help/")) continue
                    val target = root.resolve(entry.name.removePrefix("help/")).normalize()
                    check(target.startsWith(root)) { "Invalid embedded help path" }
                    Files.createDirectories(target.parent)
                    jar.getInputStream(entry).use { input ->
                        Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING)
                    }
                }
            }
        }
        else -> error("Unsupported embedded help resource protocol: ${index.protocol}")
    }
    return root.resolve("index.html")
}
