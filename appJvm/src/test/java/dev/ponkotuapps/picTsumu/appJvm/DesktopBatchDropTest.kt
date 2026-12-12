@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.model.prepareDropPlacement
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

internal class DesktopBatchDropTest : FreeSpec({
    "連続追加・置換・不正入力・中断時の完成済み画像を検証する" {
        val root = Files.createTempDirectory("pictsumu-batch-drop-")
        val cli = Paths.get(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
        val fixture = Paths.get(System.getProperty("pictsumu.test.root"), "tests/fixtures/rgb8-adam7.png")
        val source = Files.copy(fixture, root.resolve("source.png"))
        val bad = Files.writeString(root.resolve("bad.png"), "not an image")
        val project = root.resolve("project")
        try {
            testDesktopRender(cli).use { renderer ->
                val repo = DesktopProjectRepository(project, renderer)
                val initial = Files.newInputStream(source).use { repo.importAt(it, 0, 0) }
                val plan = initial.prepareDropPlacement(0, 0, 4, 3)
                val old = Path.of(initial.cells.single().imageFile)
                shouldThrow<IOException> {
                    repo.importDropped(
                        listOf(source, bad, source, source),
                        plan,
                        DesktopImportControl()
                    )
                }
                repo.load() shouldBe initial
                Files.exists(old) shouldBe true
                Files.list(project.resolve("images")).use { it.count() } shouldBe 2L
                val early = DesktopImportControl().also { it.cancel() }
                shouldThrow<DesktopImportCancelledException> {
                    repo.importDropped(List(4) { source }, plan, early)
                }
                repo.load() shouldBe initial
                val control = DesktopImportControl()
                var files = 0
                var prepared = 0
                val partial = repo.importDropped(
                    List(4) { source },
                    plan,
                    control,
                    onFileStarted = { files++ },
                    onCopyFinished = { if (files == 2) control.cancel() },
                    onImagePrepared = { prepared++ },
                )
                files shouldBe 2
                prepared shouldBe 1
                partial.revision shouldBe initial.revision + 1
                partial.columns shouldBe 1
                partial.rows shouldBe 1
                partial.cells.single().imageFile.equals(old.toString()) shouldBe false
                repo.load() shouldBe partial
                Files.exists(old) shouldBe false
                Files.list(project.resolve("images")).use { it.count() } shouldBe 2L
                val result = repo.importDropped(
                    List(4) { source },
                    partial.prepareDropPlacement(0, 0, 4, 3),
                    DesktopImportControl(),
                    onImagePrepared = { prepared++ },
                )
                prepared shouldBe 5
                result.revision shouldBe partial.revision + 1
                result.columns shouldBe 3
                result.rows shouldBe 2
                result.cells.map { it.x to it.y } shouldBe listOf(0 to 0, 1 to 0, 2 to 0, 0 to 1)
                Files.exists(Path.of(partial.cells.single().imageFile)) shouldBe false
                Files.mismatch(source, fixture) shouldBe -1L
                repo.load() shouldBe result
                Files.list(project.resolve("images")).use { it.count() } shouldBe 8L
            }
        } finally { root.toFile().deleteRecursively() }
    }
})
