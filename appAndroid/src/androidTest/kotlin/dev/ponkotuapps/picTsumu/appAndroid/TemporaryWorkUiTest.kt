@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.os.SystemClock
import android.system.Os
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.update

internal class TemporaryWorkUiTest : AppUiSpec({
    beforeEach {
        org.koin.core.context.GlobalContext.get().get<dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState>().apply {
            cleanupWarning = null
            operationError = null
            temporaryWorkError = null
        }
    }
    afterEach {
        org.koin.core.context.GlobalContext.get().get<dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState>().apply {
            cleanupWarning = null
            operationError = null
            temporaryWorkError = null
        }
    }
    "複数の回収警告と操作エラーを順に表示する" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val project = File(instrumentation.targetContext.cacheDir, "multiple-errors-${System.nanoTime()}").apply {
            check(mkdir())
        }
        MainActivity.projectDirectoryOverride = project
        AndroidSaveJob.complete(SaveState.Idle)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitProject(scenario)
                scenario.onActivity {
                    it.viewModel.uiState.operationError = OperationError.REMOVE
                    it.viewModel.uiState.addCleanupWarning("/test/cleanup" to "cleanup-test")
                    it.viewModel.uiState.addCleanupWarning("/test/second" to "second-cleanup-test")
                }
                awaitNode(hasText("/test/cleanup", substring = true) and hasText("cleanup-test", substring = true))
                    .assertIsDisplayed()
                clickApp("Close", "閉じる")
                awaitNode(
                    hasText("/test/second", substring = true) and hasText("second-cleanup-test", substring = true)
                )
                    .assertIsDisplayed()
                clickApp("Close", "閉じる")
                compose.waitUntil(15_000) {
                    var remaining = false
                    scenario.onActivity {
                        remaining = it.viewModel.uiState.cleanupWarning == null &&
                            it.viewModel.uiState.operationError == OperationError.REMOVE
                    }
                    remaining
                }
                awaitNode(label("Could not remove the image", "画像を削除できませんでした")).assertIsDisplayed()
            }
        } finally {
            AndroidSaveJob.complete(SaveState.Idle)
            MainActivity.projectDirectoryOverride = null
            project.deleteRecursively()
        }
    }
    "長いエラー詳細はスクロールできる" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val project = File(
            instrumentation.targetContext.cacheDir,
            "long-error-${System.nanoTime()}"
        ).apply { check(mkdir()) }
        MainActivity.projectDirectoryOverride = project
        AndroidSaveJob.complete(SaveState.Idle)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitProject(scenario)
                scenario.onActivity { activity ->
                    activity.viewModel.activityState.update {
                        it.copy(activityError = (1..100).joinToString("\n") { line -> "error detail $line" })
                    }
                }
                val detail = awaitNode(hasText("error detail 100", substring = true) and hasScrollAction())
                fun range() = detail.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
                val distance = range().maxValue()
                check(distance > 0f)
                detail.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, distance) }
                compose.waitUntil(10_000) { range().value() == range().maxValue() }
                detail.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -distance) }
                compose.waitUntil(10_000) { range().value() == 0f }
            }
        } finally {
            AndroidSaveJob.complete(SaveState.Idle)
            MainActivity.projectDirectoryOverride = null
            project.deleteRecursively()
        }
    }

    "起動時の回収失敗は表を開いて警告する" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val project = File(instrumentation.targetContext.cacheDir, "recovery-error-${System.nanoTime()}").apply {
            check(mkdir())
        }
        val images = File(project, "images").apply { check(mkdir()) }
        Os.chmod(images.absolutePath, 0)
        MainActivity.projectDirectoryOverride = project
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitProject(scenario)
                awaitNode(hasText("Cannot list image directory", substring = true)).assertIsDisplayed()
            }
        } finally {
            Os.chmod(images.absolutePath, 448)
            MainActivity.projectDirectoryOverride = null
            project.deleteRecursively()
        }
    }
    "起動時にサムネイル中間画素を回収し不明な領域を保持する" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val project = File(
            instrumentation.targetContext.cacheDir,
            "recovery-ui-${System.nanoTime()}"
        ).apply { check(mkdir()) }
        val images = File(project, "images").apply { check(mkdir()) }
        val abandoned = File(images, ".pictsumu-render-1-2-3.tmp").apply { check(mkdir()) }
        File(abandoned, "owner.lock").writeText("PicTsumu render stores v1\n")
        File(abandoned, "0.rgba").writeText("pixels")
        val unknown = File(images, ".pictsumu-render-1-2-4.tmp").apply { check(mkdir()) }
        File(unknown, "owner.lock").writeText("unknown")
        MainActivity.projectDirectoryOverride = project
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val end = SystemClock.uptimeMillis() + 15_000
                var loaded = false
                while (!loaded && SystemClock.uptimeMillis() < end) {
                    instrumentation.waitForIdleSync()
                    scenario.onActivity { loaded = it.loadedUiState != null }
                    if (!loaded) SystemClock.sleep(50)
                }
                check(loaded && !abandoned.exists() && unknown.isDirectory)
            }
        } finally {
            MainActivity.projectDirectoryOverride = null
            project.deleteRecursively()
        }
    }
    "設定画面で作業領域を確認し取消と削除を行う" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val project = File(context.cacheDir, "temp-ui-project-${System.nanoTime()}").apply { check(mkdir()) }
        val temp = File(context.cacheDir, "preview-${System.nanoTime()}")
        val unrelated = File(context.cacheDir, "unrelated-${System.nanoTime()}")
        val outside = File(project, "outside").apply { writeText("keep") }
        MainActivity.projectDirectoryOverride = project
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitProject(scenario)
                check(temp.mkdir() && unrelated.mkdir())
                File(temp, "preview.webp").writeText("1234567")
                File(unrelated, "keep").writeText("unknown")
                runCatching { Files.createSymbolicLink(File(temp, "link").toPath(), outside.toPath()) }
                val images = File(project, "images").apply { check(mkdir()) }
                val importTemp = File(images, ".import-interrupted.tmp").apply { writeText("partial") }
                val abandoned = File(images, ".pictsumu-render-1-2-3.tmp").apply { check(mkdir()) }
                File(abandoned, "owner.lock").writeText("PicTsumu render stores v1\n")
                File(abandoned, "0.rgba").writeText("pixels")
                val unknownStore = File(images, ".pictsumu-render-1-2-4.tmp").apply { check(mkdir()) }
                File(unknownStore, "owner.lock").writeText("unrecognized")
                val thumbnailWork = File(project, "thumbnail-work").apply { check(mkdir()) }
                val thumbnailRequest = File(thumbnailWork, "thumbnail-request-123.json").apply { writeText("request") }
                val unknown = File(thumbnailWork, "unknown.json").apply { writeText("keep") }
                check(androidTemporaryWorkBytes(context.cacheDir, project) >= 21)
                clickApp("Settings", "設定")
                val size = label("Temporary work:", "一時作業データ:", substring = true)
                awaitNode(size).performScrollTo().assertIsDisplayed()
                AndroidSaveJob.complete(SaveState.Running)
                compose.waitUntil(15_000) {
                    var busy = false
                    scenario.onActivity { busy = it.loadedUiState?.isBusy == true }
                    busy
                }
                check(temp.isDirectory)
                AndroidSaveJob.complete(SaveState.Idle)
                compose.waitUntil(15_000) {
                    var idle = false
                    scenario.onActivity { idle = it.loadedUiState?.isBusy == false }
                    idle
                }
                val remove = label("Remove temporary data", "一時データを削除") and hasClickAction()
                compose.onNode(remove).performScrollTo().performClick()
                clickApp("Cancel", "キャンセル")
                compose.onNode(isDialog()).assertDoesNotExist()
                check(temp.isDirectory && importTemp.isFile && thumbnailRequest.isFile && outside.readText() == "keep")
                compose.onNode(remove).performScrollTo().performClick()
                awaitNode(label("Cancel", "キャンセル")).assertIsDisplayed()
                awaitNode(remove and hasAnyAncestor(isDialog())).performClick()
                compose.waitUntil(15_000) {
                    !temp.exists() && !importTemp.exists() && !thumbnailRequest.exists() && !abandoned.exists()
                }
                check(
                    unknownStore.isDirectory && unknown.readText() == "keep" && outside.readText() == "keep" &&
                        File(unrelated, "keep").readText() == "unknown"
                )
                awaitNode(size).performScrollTo().assertIsDisplayed()
            }
        } finally {
            AndroidSaveJob.complete(SaveState.Idle)
            MainActivity.projectDirectoryOverride = null
            temp.deleteRecursively()
            unrelated.deleteRecursively()
            project.deleteRecursively()
        }
    }
})
