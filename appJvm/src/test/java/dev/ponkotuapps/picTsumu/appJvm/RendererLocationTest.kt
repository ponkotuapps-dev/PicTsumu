@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import java.nio.file.Path

internal class RendererLocationTest : FreeSpec({
    "finds the renderer when Gradle runs from the app module" {
        val root = Files.createTempDirectory("pictsumu-renderer-location-")
        try {
            val module = Files.createDirectory(root.resolve("appJvm"))
            val target = Files.createDirectories(root.resolve("renderer/target/debug"))
            val executable = Files.createFile(target.resolve("pictsumu-renderer-cli"))
            defaultRendererExecutable(module, "pictsumu-renderer-cli") shouldBe executable
        } finally { root.toFile().deleteRecursively() }
    }
    "uses the packaged renderer independently of the working directory" {
        val resourceDir = Path.of("/some/application/resources")
        rendererLocation("pictsumu-renderer-cli", null, resourceDir.toString(), Path.of("/elsewhere")) shouldBe
            resourceDir.resolve("pictsumu-renderer-cli")
        rendererLocation(
            "pictsumu-renderer-cli.exe", "custom.exe", resourceDir.toString(),
            Path.of("/elsewhere")
        ) shouldBe
            Path.of("custom.exe")
    }
})
