@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.File
import java.nio.file.Files

internal class InterruptedImportRecoveryTest : FreeSpec({
    "startup recovers only unreferenced app-managed images after project validation" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "recovery-test-${System.nanoTime()}")
        val images = File(root, "images").apply { check(mkdirs()) }
        val retained = File(images, "20261116-123456-1").apply { writeText("retained") }
        val retainedThumb = File("${retained.path}.thum").apply { writeText("thumbnail") }
        val orphan = File(images, "20261116-123456-2").apply { writeText("orphan") }
        val orphanThumb = File("${orphan.path}.thum").apply { writeText("thumbnail") }
        val partial = File(images, ".import-123.tmp").apply { writeText("partial") }
        val unknown = File(images, "do-not-delete").apply { writeText("unknown") }
        val requests = File(root, "thumbnail-work").apply { check(mkdirs()) }
        val request = File(requests, "thumbnail-request-123.json").apply { writeText("partial request") }
        val unknownRequest = File(requests, "thumbnail-request-user.json").apply { writeText("keep") }
        val outside = File(root, "outside").apply { writeText("outside") }
        fun interruptedWork(prefix: String): File {
            val directory = File.createTempFile(prefix, "", context.cacheDir)
            check(directory.delete() && directory.mkdir())
            File(directory, "nested").apply { check(mkdir()) }.resolve("partial").writeText("unfinished")
            return directory
        }
        val saveWork = interruptedWork("save-")
        val previewWork = interruptedWork("preview-")
        Files.createSymbolicLink(File(saveWork, "external-link").toPath(), outside.toPath())
        val workLink = File(context.cacheDir, "save-${System.nanoTime()}")
        Files.createSymbolicLink(workLink.toPath(), root.toPath())
        val unknownWork = File(context.cacheDir, "save-custom-${System.nanoTime()}").apply { check(mkdir()) }
        val link = File(images, "20261116-123456-3")
        Files.createSymbolicLink(link.toPath(), outside.toPath())
        val table = ProjectTable(
            0,
            1,
            1,
            listOf(
                ProjectTable.Cell(
                    0,
                    0,
                    retained.absolutePath,
                    sourceSize = ProjectTable.SourceSize(1, 1)
                )
            ),
            emptyList()
        )
        AndroidProjectStore(File(root, "project.json")).save(table)
        MainActivity.projectDirectoryOverride = root
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val deadline = SystemClock.uptimeMillis() + 15_000
                var loaded = false
                while (!loaded && SystemClock.uptimeMillis() < deadline) {
                    scenario.onActivity { loaded = it.loadedUiState != null }
                    if (!loaded) SystemClock.sleep(20)
                }
                check(loaded) { "project did not load" }
                retained.exists() shouldBe true
                retainedThumb.exists() shouldBe true
                orphan.exists() shouldBe false
                orphanThumb.exists() shouldBe false
                partial.exists() shouldBe false
                unknown.exists() shouldBe true
                request.exists() shouldBe false
                unknownRequest.readText() shouldBe "keep"
                outside.readText() shouldBe "outside"
                Files.isSymbolicLink(link.toPath()) shouldBe true
                saveWork.exists() shouldBe false
                previewWork.exists() shouldBe false
                Files.isSymbolicLink(workLink.toPath()) shouldBe true
                unknownWork.isDirectory shouldBe true
            }
        } finally {
            MainActivity.projectDirectoryOverride = null
            saveWork.deleteRecursively()
            previewWork.deleteRecursively()
            Files.deleteIfExists(workLink.toPath())
            unknownWork.deleteRecursively()
            root.deleteRecursively()
        }
    }

    "startup does not remove anything when the project is invalid" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "invalid-recovery-${System.nanoTime()}")
        val images = File(root, "images").apply { check(mkdirs()) }
        val image = File(images, "20261116-123456-1").apply { writeText("keep") }
        val partial = File(images, ".import-123.tmp").apply { writeText("unfinished") }
        val requests = File(root, "thumbnail-work").apply { check(mkdirs()) }
        val request = File(requests, "thumbnail-request-123.json").apply { writeText("keep") }
        val outside = File(root, "outside").apply { writeText("outside") }
        val link = File(images, ".import-link.tmp")
        Files.createSymbolicLink(link.toPath(), outside.toPath())
        File(root, "project.json").writeText("invalid project")
        MainActivity.projectDirectoryOverride = root
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val deadline = SystemClock.uptimeMillis() + 15_000
                var failed = false
                while (!failed && SystemClock.uptimeMillis() < deadline) {
                    scenario.onActivity {
                        failed = (it.viewModel.picTsumuController.operationController as AndroidOperationController)
                            .presentation.loadStatus.value == LoadStatus.FAILED
                    }
                    if (!failed) SystemClock.sleep(20)
                }
                check(failed) { "invalid project did not fail" }
                image.readText() shouldBe "keep"
                partial.readText() shouldBe "unfinished"
                request.readText() shouldBe "keep"
                Files.isSymbolicLink(link.toPath()) shouldBe true
                outside.readText() shouldBe "outside"
            }
        } finally {
            MainActivity.projectDirectoryOverride = null
            root.deleteRecursively()
        }
    }

    "startup does not treat missing project metadata as proof that images are unused" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "missing-project-recovery-${System.nanoTime()}")
        val images = File(root, "images").apply { check(mkdirs()) }
        val image = File(images, "20261116-123456-1").apply { writeText("keep") }
        val partial = File(images, ".import-123.tmp").apply { writeText("unfinished") }
        val outside = File(root, "outside").apply { writeText("outside") }
        val link = File(images, ".import-link.tmp")
        Files.createSymbolicLink(link.toPath(), outside.toPath())
        val previewWork = File.createTempFile("preview-", "", context.cacheDir)
        check(previewWork.delete() && previewWork.mkdir())
        MainActivity.projectDirectoryOverride = root
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val deadline = SystemClock.uptimeMillis() + 15_000
                var loaded = false
                while (!loaded && SystemClock.uptimeMillis() < deadline) {
                    scenario.onActivity { loaded = it.loadedUiState != null }
                    if (!loaded) SystemClock.sleep(20)
                }
                check(loaded) { "empty project did not load" }
                image.readText() shouldBe "keep"
                partial.exists() shouldBe false
                Files.isSymbolicLink(link.toPath()) shouldBe true
                outside.readText() shouldBe "outside"
                previewWork.exists() shouldBe false
            }
        } finally {
            MainActivity.projectDirectoryOverride = null
            previewWork.deleteRecursively()
            root.deleteRecursively()
        }
    }

    "recovery waits while a save can still own an image" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "busy-recovery-${System.nanoTime()}")
        val images = File(root, "images").apply { check(mkdirs()) }
        val image = File(images, "20261116-123456-1").apply { writeText("in use") }
        val saveWork = File.createTempFile("save-", "", context.cacheDir)
        check(saveWork.delete() && saveWork.mkdir())
        File(saveWork, "in-use").writeText("in use")
        AndroidProjectStore(File(root, "project.json")).save(ProjectTable(0, 1, 1, emptyList(), emptyList()))
        MainActivity.projectDirectoryOverride = root
        // This fixture deliberately switches projects while simulating an active
        // save; only set the save state so the new test project's load can run.
        dev.ponkotuapps.picTsumu.common.util.koin.get<dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState>()
            .setSaveState(
                SaveState.Running
            )
        try {
            fun loadActivity() {
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    val deadline = SystemClock.uptimeMillis() + 15_000
                    var loaded = false
                    while (!loaded && SystemClock.uptimeMillis() < deadline) {
                        scenario.onActivity { loaded = it.loadedUiState != null }
                        if (!loaded) SystemClock.sleep(20)
                    }
                    check(loaded) { "project did not load" }
                }
            }
            loadActivity()
            image.readText() shouldBe "in use"
            File(saveWork, "in-use").readText() shouldBe "in use"
            AndroidSaveJob.complete(SaveState.Idle)
            loadActivity()
            // Activity の再作成は同一プロセスの再ロードではない。
            image.exists() shouldBe true
            saveWork.exists() shouldBe true
        } finally {
            AndroidSaveJob.complete(SaveState.Idle)
            MainActivity.projectDirectoryOverride = null
            saveWork.deleteRecursively()
            root.deleteRecursively()
        }
    }
})
