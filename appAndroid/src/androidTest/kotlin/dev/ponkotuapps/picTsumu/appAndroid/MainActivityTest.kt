package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.common.ui.SaveState

import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.test.core.app.ActivityScenario
import io.kotest.runner.junit4.FreeSpec
import io.kotest.matchers.shouldBe
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.util.koin
import java.io.File

class MainActivityTest : FreeSpec({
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
        val directory = File(instrumentation.targetContext.cacheDir, "intent-recreate-${System.nanoTime()}").apply { check(mkdir()) }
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
})
