@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.os.SystemClock
import android.system.Os
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import io.kotest.runner.junit4.FreeSpec
import kotlinx.coroutines.flow.update
import java.io.File
import java.nio.file.Files

internal class TemporaryWorkUiTest : FreeSpec({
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
                fun nodes(node: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> = if (node == null) {
                    emptyList()
                } else {
                    listOf(node) + (0 until node.childCount).flatMap { nodes(node.getChild(it)) }
                }
                fun await(predicate: () -> Boolean) {
                    val deadline = SystemClock.uptimeMillis() + 15_000
                    while (SystemClock.uptimeMillis() < deadline) {
                        instrumentation.waitForIdleSync()
                        if (predicate()) return
                        SystemClock.sleep(50)
                    }
                    error("Timed out: " + nodes(instrumentation.uiAutomation.rootInActiveWindow).mapNotNull { it.text })
                }
                await {
                    var loaded = false
                    scenario.onActivity { loaded = it.loadedUiState != null }
                    loaded
                }
                scenario.onActivity {
                    it.viewModel.uiState.operationError = OperationError.REMOVE
                    it.viewModel.uiState.addCleanupWarning("/test/cleanup" to "cleanup-test")
                    it.viewModel.uiState.addCleanupWarning("/test/second" to "second-cleanup-test")
                }
                fun closeWarning() {
                    await {
                        var button = nodes(instrumentation.uiAutomation.rootInActiveWindow)
                            .firstOrNull { it.text?.toString() in setOf("Close", "閉じる") && it.isVisibleToUser }
                        while (button != null && !button.isClickable) button = button.parent
                        button?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                    }
                }
                await {
                    nodes(instrumentation.uiAutomation.rootInActiveWindow).any {
                        it.text?.contains("/test/cleanup") == true && it.text?.contains("cleanup-test") == true
                    }
                }
                closeWarning()
                await {
                    nodes(instrumentation.uiAutomation.rootInActiveWindow).any {
                        it.text?.contains("/test/second") == true && it.text?.contains("second-cleanup-test") == true
                    }
                }
                closeWarning()
                await {
                    var remaining = false
                    scenario.onActivity {
                        remaining = it.viewModel.uiState.cleanupWarning == null &&
                            it.viewModel.uiState.operationError == OperationError.REMOVE
                    }
                    remaining && nodes(instrumentation.uiAutomation.rootInActiveWindow).any {
                        it.text?.toString() in setOf("Could not remove the image", "画像を削除できませんでした")
                    }
                }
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
                fun nodes(node: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> = if (node == null) {
                    emptyList()
                } else {
                    listOf(node) + (0 until node.childCount).flatMap { nodes(node.getChild(it)) }
                }
                fun await(label: String, predicate: () -> Boolean) {
                    val deadline = SystemClock.uptimeMillis() + 15_000
                    while (SystemClock.uptimeMillis() < deadline) {
                        instrumentation.waitForIdleSync()
                        if (predicate()) return
                        SystemClock.sleep(50)
                    }
                    error(
                        "Timed out $label: " + nodes(instrumentation.uiAutomation.rootInActiveWindow).mapNotNull {
                            it.text
                        }
                    )
                }
                await("loaded") {
                    var loaded = false
                    scenario.onActivity { loaded = it.loadedUiState != null }
                    loaded
                }
                scenario.onActivity { activity ->
                    activity.viewModel.activityState.update {
                        it.copy(activityError = (1..100).joinToString("\n") { line -> "error detail $line" })
                    }
                }
                await("scroll forward") {
                    nodes(instrumentation.uiAutomation.rootInActiveWindow).any {
                        it.isScrollable && it.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                    }
                }
                var reachedEnd = false
                repeat(100) {
                    if (!reachedEnd) {
                        instrumentation.waitForIdleSync()
                        val scroll = nodes(
                            instrumentation.uiAutomation.rootInActiveWindow
                        ).firstOrNull { it.isScrollable }
                        checkNotNull(scroll) { "Error detail lost its scroll node" }
                        reachedEnd = !scroll.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                        // アクセシビリティのスクロールは非同期。前の操作が反映されるまで待つ。
                        if (!reachedEnd) SystemClock.sleep(100)
                    }
                }
                check(reachedEnd) { "Could not reach the end of the error detail" }
                await("scroll backward") {
                    nodes(instrumentation.uiAutomation.rootInActiveWindow).any {
                        it.isScrollable && it.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
                    }
                }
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
                val deadline = SystemClock.uptimeMillis() + 15_000
                fun dump(
                    node: AccessibilityNodeInfo?
                ): String = if (node == null) {
                    ""
                } else {
                    "${node.text}|${node.contentDescription};" + (0 until node.childCount).joinToString("") {
                        dump(node.getChild(it))
                    }
                }
                var loaded = false
                var warned = false
                while ((!loaded || !warned) && SystemClock.uptimeMillis() < deadline) {
                    instrumentation.waitForIdleSync()
                    scenario.onActivity { loaded = it.loadedUiState != null }
                    warned = dump(instrumentation.uiAutomation.rootInActiveWindow)
                        .contains("Cannot list image directory")
                    if (!loaded || !warned) SystemClock.sleep(50)
                }
                check(loaded && warned) {
                    "loaded=$loaded warned=$warned nodes=${dump(instrumentation.uiAutomation.rootInActiveWindow)}"
                }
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
                fun nodes(node: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> = if (node == null) {
                    emptyList()
                } else {
                    listOf(node) + (0 until node.childCount).flatMap { nodes(node.getChild(it)) }
                }
                fun await(what: String, predicate: () -> Boolean) {
                    val end = SystemClock.uptimeMillis() + 15_000
                    while (SystemClock.uptimeMillis() < end) {
                        instrumentation.waitForIdleSync()
                        if (predicate()) return
                        SystemClock.sleep(50)
                    }
                    error(
                        "Timed out waiting for $what: " + nodes(instrumentation.uiAutomation.rootInActiveWindow)
                            .mapNotNull {
                                it.text ?: it.contentDescription
                            }
                    )
                }
                fun click(vararg labels: String) {
                    await(labels.joinToString()) {
                        val all = nodes(instrumentation.uiAutomation.rootInActiveWindow)
                        var node = all.firstOrNull {
                            (it.text?.toString() in labels || it.contentDescription?.toString() in labels) &&
                                it.isVisibleToUser
                        }
                        while (node != null && !node.isClickable) node = node.parent
                        if (node != null) {
                            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        } else {
                            all.firstOrNull { it.isScrollable }?.performAction(
                                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                            )
                            false
                        }
                    }
                }
                await("project") {
                    var loaded = false
                    scenario.onActivity { loaded = it.loadedUiState != null }
                    loaded
                }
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
                click("Settings", "設定")
                await("size check") {
                    val all = nodes(instrumentation.uiAutomation.rootInActiveWindow)
                    if (all.any {
                            it.text?.toString()?.startsWith("Temporary work:") == true || it.text?.toString()
                                ?.startsWith("一時作業データ:") == true
                        }
                    ) {
                        true
                    } else {
                        all.firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                        false
                    }
                }
                AndroidSaveJob.complete(SaveState.Running)
                await("active save") {
                    var busy = false
                    scenario.onActivity { busy = it.loadedUiState?.isBusy == true }
                    busy
                }
                check(temp.isDirectory)
                AndroidSaveJob.complete(SaveState.Idle)
                await("save ended") {
                    var idle = false
                    scenario.onActivity { idle = it.loadedUiState?.isBusy == false }
                    idle
                }
                click("Remove temporary data", "一時データを削除")
                await("confirmation open") {
                    nodes(
                        instrumentation.uiAutomation.rootInActiveWindow
                    ).any { it.text?.toString() in listOf("Cancel", "キャンセル") }
                }
                click("Cancel", "キャンセル")
                await("confirmation closed") {
                    nodes(
                        instrumentation.uiAutomation.rootInActiveWindow
                    ).none { it.text?.toString() in listOf("Cancel", "キャンセル") }
                }
                check(temp.isDirectory && importTemp.isFile && thumbnailRequest.isFile && outside.readText() == "keep")
                click("Remove temporary data", "一時データを削除")
                await("confirmation reopened") {
                    nodes(
                        instrumentation.uiAutomation.rootInActiveWindow
                    ).any { it.text?.toString() in listOf("Cancel", "キャンセル") }
                }
                click("Remove temporary data", "一時データを削除")
                await("cleanup") { !temp.exists() }
                await("import cleanup") { !importTemp.exists() && !thumbnailRequest.exists() && !abandoned.exists() }
                check(
                    unknownStore.isDirectory && unknown.readText() == "keep" && outside.readText() == "keep" &&
                        File(unrelated, "keep").readText() == "unknown"
                )
                await("size refresh") {
                    val texts = nodes(
                        instrumentation.uiAutomation.rootInActiveWindow
                    ).mapNotNull { it.text?.toString() }
                    texts.any { it.startsWith("Temporary work:") || it.startsWith("一時作業データ:") }
                }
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
