@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.pref.appPref
import dev.ponkotuapps.picTsumu.common.stats.PostHogTelemetry
import dev.ponkotuapps.picTsumu.common.stats.Telemetry
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.startSelection
import dev.ponkotuapps.picTsumu.common.util.koin
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

internal class MainActivityTest : FreeSpec({
    "Android の起動画面は共有 Compose UI を表示する" {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                fun containsCompose(view: View): Boolean = view is ComposeView ||
                    (view is ViewGroup && (0 until view.childCount).any { containsCompose(view.getChildAt(it)) })
                containsCompose(activity.window.decorView) shouldBe true
            }
        }
    }
    "画面再生成で共有編集状態と保存進捗を保持する" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "state-recreate-${System.nanoTime()}").apply { check(mkdir()) }
        MainActivity.projectDirectoryOverride = directory
        AndroidSaveJob.complete(SaveState.Idle)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val deadline = SystemClock.uptimeMillis() + 15_000
                var original: PicTsumuUiState? = null
                while (original == null && SystemClock.uptimeMillis() < deadline) {
                    scenario.onActivity { original = it.loadedUiState }
                    if (original == null) SystemClock.sleep(20)
                }
                checkNotNull(original)
                scenario.onActivity { it.loadedUiState!!.startSelection() }
                val instrumentation = InstrumentationRegistry.getInstrumentation()
                val windowDeadline = SystemClock.uptimeMillis() + 15_000
                var normalWindow: Int? = null
                while (normalWindow == null && SystemClock.uptimeMillis() < windowDeadline) {
                    instrumentation.waitForIdleSync()
                    val root = instrumentation.uiAutomation.rootInActiveWindow
                    if (root?.packageName?.toString() == context.packageName) normalWindow = root.windowId
                    if (normalWindow == null) SystemClock.sleep(25)
                }
                checkNotNull(normalWindow) { "Activity accessibility window did not become available" }
                AndroidSaveJob.complete(SaveState.Running)
                AndroidSaveJob.progress(3, 10)
                AndroidSaveJob.log("rotation-log")
                val busyDeadline = SystemClock.uptimeMillis() + 15_000
                var saving = false
                while (!saving && SystemClock.uptimeMillis() < busyDeadline) {
                    scenario.onActivity { saving = it.loadedUiState?.busyReason == BusyReason.SAVING }
                    if (!saving) SystemClock.sleep(20)
                }
                check(saving)
                fun hasLog(node: android.view.accessibility.AccessibilityNodeInfo?): Boolean =
                    node != null && (
                        node.text?.toString()?.contains("rotation-log") == true ||
                            (0 until node.childCount).any { hasLog(node.getChild(it)) }
                        )
                val overlayDeadline = SystemClock.uptimeMillis() + 15_000
                while (!hasLog(instrumentation.uiAutomation.rootInActiveWindow) &&
                    SystemClock.uptimeMillis() < overlayDeadline
                ) {
                    instrumentation.waitForIdleSync()
                    SystemClock.sleep(25)
                }
                val overlayRoot = instrumentation.uiAutomation.rootInActiveWindow
                check(hasLog(overlayRoot))
                overlayRoot.windowId shouldBe normalWindow
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                instrumentation.waitForIdleSync()
                scenario.onActivity {
                    it.loadedUiState!!.busyReason shouldBe BusyReason.SAVING
                    it.isFinishing shouldBe false
                }
                scenario.recreate()
                scenario.onActivity {
                    (it.loadedUiState === original) shouldBe true
                    it.loadedUiState!!.selecting shouldBe true
                    it.loadedUiState!!.busyReason shouldBe BusyReason.SAVING
                }
                val progress = koin.get<PicTsumuUiState>().saveProgress.value
                progress.row shouldBe 3L
                progress.total shouldBe 10L
                progress.log.contains("rotation-log") shouldBe true
            }
        } finally {
            AndroidSaveJob.complete(SaveState.Idle)
            MainActivity.projectDirectoryOverride = null
            directory.deleteRecursively()
        }
    }
    "画面再生成で元の Intent の履歴表示要求を再実行しない" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(
            instrumentation.targetContext.cacheDir,
            "intent-recreate-${System.nanoTime()}"
        ).apply { check(mkdir()) }
        MainActivity.projectDirectoryOverride = directory
        AndroidSaveJob.complete(SaveState.Idle)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val deadline = SystemClock.uptimeMillis() + 15_000
                var loaded = false
                while (!loaded && SystemClock.uptimeMillis() < deadline) {
                    scenario.onActivity { loaded = it.loadedUiState != null }
                    if (!loaded) SystemClock.sleep(20)
                }
                check(loaded)
                scenario.onActivity {
                    it.intent.putExtra(AndroidSaveService.EXTRA_FAILURE_HISTORY, true)
                    AndroidSaveJob.complete(SaveState.Failed("unrelated failure"))
                }
                scenario.recreate()
                instrumentation.waitForIdleSync()
                SystemClock.sleep(500)
                AndroidSaveJob.state.value shouldBe SaveState.Failed("unrelated failure")
            }
        } finally {
            AndroidSaveJob.complete(SaveState.Idle)
            MainActivity.projectDirectoryOverride = null
            directory.deleteRecursively()
        }
    }
    "ダイアログ操作の未捕捉例外をエラー表示へ渡しActivityと後続操作を維持する" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(
            instrumentation.targetContext.cacheDir,
            "dialog-error-ui-${System.nanoTime()}"
        ).apply { check(mkdir()) }
        val previous = appPref.sendUsageStatistics.value
        MainActivity.projectDirectoryOverride = directory
        AndroidSaveJob.complete(SaveState.Idle)
        try {
            // 合成例外を実環境のテレメトリへ送信しない。
            appPref.sendUsageStatistics.set(false)
            check((koin.get<Telemetry>() as PostHogTelemetry).optOut())
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun await(description: String, predicate: () -> Boolean) {
                    val deadline = SystemClock.uptimeMillis() + 15_000
                    while (SystemClock.uptimeMillis() < deadline) {
                        instrumentation.waitForIdleSync()
                        if (predicate()) return
                        SystemClock.sleep(25)
                    }
                    error("Timed out: $description")
                }
                await("project ready") {
                    var ready = false
                    scenario.onActivity { ready = it.loadedUiState != null }
                    ready
                }
                scenario.onActivity {
                    it.viewModel.picTsumuController.dialogScope.launch { error("synthetic dialog exception") }
                }
                await("dialog error state") {
                    var present = false
                    scenario.onActivity { present = it.viewModel.uiState.operationError == OperationError.DIALOG }
                    present
                }
                fun nodes(
                    node: android.view.accessibility.AccessibilityNodeInfo?
                ): List<android.view.accessibility.AccessibilityNodeInfo> =
                    if (node == null) {
                        emptyList()
                    } else {
                        listOf(node) + (0 until node.childCount).flatMap {
                            nodes(node.getChild(it))
                        }
                    }
                await("localized error dialog") {
                    nodes(instrumentation.uiAutomation.rootInActiveWindow).any {
                        it.text?.toString() in setOf("Could not complete the operation.", "操作を完了できませんでした。")
                    }
                }
                val continued = AtomicBoolean(false)
                scenario.onActivity {
                    it.isFinishing shouldBe false
                    it.viewModel.picTsumuController.dialogScope.launch { continued.set(true) }
                }
                await("next dialog operation") { continued.get() }
                scenario.onActivity { it.viewModel.uiState.operationError = null }
            }
        } finally {
            appPref.sendUsageStatistics.set(previous)
            AndroidSaveJob.complete(SaveState.Idle)
            MainActivity.projectDirectoryOverride = null
            directory.deleteRecursively()
        }
    }
})
