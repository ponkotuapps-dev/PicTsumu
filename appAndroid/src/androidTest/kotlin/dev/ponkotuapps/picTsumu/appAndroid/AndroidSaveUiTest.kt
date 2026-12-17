@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.SavedOutput
import io.kotest.matchers.shouldBe
import java.io.File

internal class AndroidSaveUiTest : AppUiSpec({
    "保存画像を開けない場合はエラーを閉じて再試行できる" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.cacheDir, "save-open-failure-${System.nanoTime()}")
        check(directory.mkdir())
        MainActivity.projectDirectoryOverride = directory
        AndroidSaveJob.dismiss()
        val saved = SaveState.Succeeded(SavedOutput("invalid://test/image", "test.png", "Pictures"))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitProject(scenario)
                scenario.onActivity { AndroidSaveJob.complete(saved) }
                repeat(2) {
                    clickApp("Open", "開く")
                    awaitNode(hasText("Unsupported output URI", substring = true)).assertIsDisplayed()
                    AndroidSaveJob.state.value shouldBe saved
                    clickApp("Close", "閉じる")
                    awaitNode(label("Open", "開く")).assertIsDisplayed()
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
                fun await(predicate: () -> Boolean) = compose.waitUntil(25_000, predicate)
                fun nodes(node: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> =
                    if (node == null) {
                        emptyList()
                    } else {
                        listOf(node) + (0 until node.childCount).flatMap {
                            nodes(node.getChild(it))
                        }
                    }
                awaitProject(scenario)
                clickApp("Save", "保存")
                await {
                    var ready = false
                    scenario.onActivity {
                        ready = it.viewModel.uiState.previewImage != null && !it.viewModel.uiState.previewLoading &&
                            it.loadedUiState?.isBusy == false
                    }
                    ready
                }
                awaitNode(hasTestTag("save-output") and isEnabled()).performClick()
                await {
                    AndroidSaveJob.state.value is SaveState.Succeeded ||
                        AndroidSaveJob.state.value is SaveState.Failed
                }
                val result = AndroidSaveJob.state.value
                check(result is SaveState.Succeeded) { "Expected successful save, got $result" }
                try {
                    check(result.output.displayName.startsWith(name))
                    context.contentResolver.openInputStream(result.output.uri)!!.use { check(it.read() >= 0) }
                    awaitNode(label("Open", "開く")).assertIsDisplayed()
                    awaitNode(label("Share", "共有")).assertIsDisplayed()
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
                        clickApp(*label.toTypedArray())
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
                    awaitNode(label("Share", "共有")).assertIsDisplayed()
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
