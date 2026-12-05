@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.SavedOutput
import dev.ponkotuapps.picTsumu.common.ui.Screen
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.File

internal class AndroidSaveUiTest : FreeSpec({
    "保存画像を開けない場合はエラーを閉じて再試行できる" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.cacheDir, "save-open-failure-${System.nanoTime()}")
        check(directory.mkdir())
        MainActivity.projectDirectoryOverride = directory
        AndroidSaveJob.dismiss()
        val saved = SaveState.Succeeded(SavedOutput("invalid://test/image", "test.png", "Pictures"))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun nodes(
                    node: AccessibilityNodeInfo?
                ): List<AccessibilityNodeInfo> = if (node == null) {
                    emptyList()
                } else {
                    listOf(node) + (0 until node.childCount).flatMap { nodes(node.getChild(it)) }
                }
                fun await(label: String, condition: () -> Boolean) {
                    val deadline = SystemClock.uptimeMillis() + 15_000
                    while (SystemClock.uptimeMillis() < deadline) {
                        instrumentation.waitForIdleSync()
                        if (condition()) return
                        SystemClock.sleep(100)
                    }
                    error(
                        "Timed out $label: " + nodes(instrumentation.uiAutomation.rootInActiveWindow).mapNotNull {
                            it.text
                        }
                    )
                }
                fun click(vararg labels: String): Boolean {
                    var node = nodes(instrumentation.uiAutomation.rootInActiveWindow)
                        .firstOrNull { it.isVisibleToUser && it.text?.toString() in labels }
                    while (node != null && !node.isClickable) node = node.parent
                    return node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                }
                await("loaded") {
                    var loaded = false
                    scenario.onActivity { loaded = it.loadedUiState != null }
                    loaded
                }
                scenario.onActivity { AndroidSaveJob.complete(saved) }
                repeat(2) {
                    await("open action") { click("Open", "開く") }
                    await("open error") {
                        nodes(instrumentation.uiAutomation.rootInActiveWindow).any { node ->
                            node.text?.toString()?.contains("Unsupported output URI") == true
                        }
                    }
                    AndroidSaveJob.state.value shouldBe saved
                    await("close error") { click("Close", "閉じる") }
                    await("saved result restored") {
                        nodes(instrumentation.uiAutomation.rootInActiveWindow).any { node ->
                            node.isVisibleToUser && node.text?.toString() in setOf("Open", "開く")
                        }
                    }
                }
            }
        } finally {
            AndroidSaveJob.dismiss()
            MainActivity.projectDirectoryOverride = null
            directory.deleteRecursively()
        }
    }

    "保存画面の容量確認を通過して画像を保存する" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
        val directory = File(context.cacheDir, "save-ui-${System.nanoTime()}")
        check(directory.mkdir())
        MainActivity.projectDirectoryOverride = directory
        AndroidSaveJob.dismiss()
        try {
            val source = File(directory, "image.png")
            instrumentation.context.assets.open(
                "input.png"
            ).use { input -> source.outputStream().use { input.copyTo(it) } }
            val name = "ui-capacity-${System.nanoTime()}"
            AndroidProjectStore(File(directory, "project.json")).save(
                ProjectTable(
                    1,
                    1,
                    1,
                    listOf(ProjectTable.Cell(0, 0, source.absolutePath, sourceSize = ProjectTable.SourceSize(2, 2))),
                    emptyList(),
                    output = ProjectTable.OutputSettings(nameTemplate = name),
                )
            )
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun await(predicate: () -> Boolean) {
                    val deadline = SystemClock.uptimeMillis() + 25_000
                    while (SystemClock.uptimeMillis() < deadline) {
                        instrumentation.waitForIdleSync()
                        if (predicate()) return
                        SystemClock.sleep(100)
                    }
                    error("Timed out waiting for save UI")
                }
                fun nodes(node: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> =
                    if (node == null) {
                        emptyList()
                    } else {
                        listOf(node) + (0 until node.childCount).flatMap {
                            nodes(node.getChild(it))
                        }
                    }
                await {
                    var opened = false
                    scenario.onActivity { activity ->
                        activity.loadedUiState?.let {
                            it.select(Screen.Save)
                            opened = true
                        }
                    }
                    opened
                }
                await {
                    var ready = false
                    scenario.onActivity {
                        ready = it.viewModel.uiState.previewImage != null && !it.viewModel.uiState.previewLoading &&
                            it.loadedUiState?.isBusy == false
                    }
                    ready
                }
                var bounds: Rect? = null
                await {
                    bounds = nodes(instrumentation.uiAutomation.rootInActiveWindow)
                        .filter { it.text?.toString() in setOf("Save", "保存") && it.isEnabled }
                        .map { Rect().also(it::getBoundsInScreen) }.maxByOrNull { it.centerY() }
                    bounds != null && requireNotNull(bounds).centerY() > 300
                }
                val button = requireNotNull(bounds)
                val down = SystemClock.uptimeMillis()
                fun touch(action: Int) {
                    val event = MotionEvent.obtain(
                        down,
                        SystemClock.uptimeMillis(),
                        action,
                        button.exactCenterX(),
                        button.exactCenterY(),
                        0
                    )
                    try { instrumentation.sendPointerSync(event) } finally { event.recycle() }
                }
                touch(MotionEvent.ACTION_DOWN)
                SystemClock.sleep(40)
                touch(MotionEvent.ACTION_UP)
                await {
                    AndroidSaveJob.state.value is SaveState.Succeeded ||
                        AndroidSaveJob.state.value is SaveState.Failed
                }
                val result = AndroidSaveJob.state.value
                check(result is SaveState.Succeeded) { "Expected successful save, got $result" }
                try {
                    check(result.output.displayName.startsWith(name))
                    context.contentResolver.openInputStream(result.output.uri)!!.use { check(it.read() >= 0) }
                    await {
                        val labels = nodes(
                            instrumentation.uiAutomation.rootInActiveWindow
                        ).mapNotNull { it.text?.toString() }.toSet()
                        labels.any { it == "Open" || it == "開く" } && labels.any { it == "Share" || it == "共有" }
                    }
                    val receiverUid = context.packageManager.getApplicationInfo(
                        instrumentation.context.packageName,
                        0
                    ).uid
                    check(receiverUid != context.applicationInfo.uid)
                    check(
                        context.checkUriPermission(
                            result.output.uri, -1, receiverUid,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        ) != PackageManager.PERMISSION_GRANTED
                    )
                    fun clickLabel(vararg labels: String): Boolean {
                        var node = nodes(instrumentation.uiAutomation.rootInActiveWindow).firstOrNull { node ->
                            labels.any { label ->
                                node.text?.toString()?.equals(label, ignoreCase = true) == true ||
                                    node.contentDescription?.toString()?.equals(label, ignoreCase = true) == true
                            }
                        }
                        while (node != null && !node.isClickable) node = node.parent
                        return node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                    }
                    fun clickOnce(): Boolean {
                        val once = nodes(instrumentation.uiAutomation.rootInActiveWindow).firstOrNull {
                            it.viewIdResourceName?.substringAfterLast('/') == "button_once" && it.isEnabled
                        }
                        return once?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true ||
                            clickLabel("Just once", "今回のみ", "一度だけ", "Only once", "1 回のみ", "1回のみ")
                    }
                    fun logcat(): String = ParcelFileDescriptor.AutoCloseInputStream(
                        instrumentation.uiAutomation.executeShellCommand("logcat -d -s PicTsumuTestReceiver:I *:S")
                    ).bufferedReader().use { it.readText() }
                    fun dispatch(label: Set<String>, action: String) {
                        await { clickLabel(*label.toTypedArray()) }
                        try {
                            await {
                                val texts = nodes(
                                    instrumentation.uiAutomation.rootInActiveWindow
                                ).mapNotNull { it.text?.toString() }
                                (
                                    texts.any {
                                        it.contains(instrumentation.context.packageName) &&
                                            (it.contains("Open with", ignoreCase = true) || it.contains("で開く"))
                                    } && clickOnce()
                                    ) ||
                                    clickLabel("PicTsumu test receiver", instrumentation.context.packageName)
                            }
                        } catch (e: IllegalStateException) {
                            throw IllegalStateException(
                                "Receiver not found: " + nodes(instrumentation.uiAutomation.rootInActiveWindow)
                                    .mapNotNull { it.text?.toString() },
                                e,
                            )
                        }
                        // Some Android versions show an extra confirmation after selecting a handler.
                        try {
                            await {
                                clickOnce()
                                logcat().contains("READ_OK action=$action uri=${result.output.uri} uid=$receiverUid")
                            }
                        } catch (e: IllegalStateException) {
                            throw IllegalStateException(
                                "Receiver did not read $action: " +
                                    nodes(instrumentation.uiAutomation.rootInActiveWindow).map {
                                        listOf(it.text, it.contentDescription, it.viewIdResourceName, it.isEnabled)
                                    } + " receiverLog=" + logcat(),
                                e,
                            )
                        }
                    }
                    dispatch(setOf("Open", "開く"), Intent.ACTION_VIEW)
                    scenario.onActivity { AndroidSaveJob.complete(result) }
                    await {
                        nodes(
                            instrumentation.uiAutomation.rootInActiveWindow
                        ).any { it.text?.toString() in setOf("Share", "共有") }
                    }
                    dispatch(setOf("Share", "共有"), Intent.ACTION_SEND)
                } finally { context.contentResolver.delete(result.output.uri, null, null) }
            }
        } finally {
            AndroidSaveJob.dismiss()
            MainActivity.projectDirectoryOverride = null
            directory.deleteRecursively()
        }
    }
})
