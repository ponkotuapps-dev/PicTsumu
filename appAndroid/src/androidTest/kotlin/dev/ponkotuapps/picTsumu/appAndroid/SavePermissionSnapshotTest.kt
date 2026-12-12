@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.SaveJobRequest
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import io.kotest.runner.junit4.FreeSpec
import java.io.File

internal class SavePermissionSnapshotTest : FreeSpec({
    "権限待ち中に画面を終了すると保留中の要求を破棄する" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "permission-finish-${System.nanoTime()}")
        check(directory.mkdir())
        MainActivity.projectDirectoryOverride = directory
        AndroidSaveJob.dismiss()
        try {
            val cells = mutableListOf(ProjectTable.Cell(0, 0, File(directory, "input.png").absolutePath))
            val table = ProjectTable(0, 1, 1, cells, emptyList())
            check(AndroidSaveJob.beginPermissionRequest(SaveJobRequest(table, LayoutOptions(), "")))
            cells.clear()
            check(AndroidSaveJob.permissionRequest.value?.table?.cells?.size == 1)
            lateinit var state: dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity {
                    state = it.viewModel.uiState
                    state.updateBusyReason(BusyReason.SAVE_PERMISSION)
                    it.finish()
                }
            }
            check(AndroidSaveJob.permissionRequest.value == null)
            check(state.busyReason != BusyReason.SAVE_PERMISSION)
        } finally {
            AndroidSaveJob.takePermissionRequest()
            MainActivity.projectDirectoryOverride = null
            directory.deleteRecursively()
        }
    }
    "権限待ちの再生成後も保存要求を保持し編集を禁じる".config(enabledIf = {
        Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(
            InstrumentationRegistry.getInstrumentation().targetContext, Manifest.permission.POST_NOTIFICATIONS,
        ) != PackageManager.PERMISSION_GRANTED
    }) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val automation = instrumentation.uiAutomation
        automation.executeShellCommand(
            "pm clear-permission-flags ${context.packageName} android.permission.POST_NOTIFICATIONS user-set user-fixed"
        ).close()
        val directory = File(context.cacheDir, "permission-snapshot-${System.nanoTime()}")
        check(directory.mkdir())
        MainActivity.projectDirectoryOverride = directory
        AndroidSaveJob.dismiss()
        try {
            val source = File(directory, "input.png")
            instrumentation.context.assets.open(
                "input.png"
            ).use { input -> source.outputStream().use { input.copyTo(it) } }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun await(predicate: (MainActivity) -> Boolean) {
                    val deadline = SystemClock.uptimeMillis() + 20_000
                    while (SystemClock.uptimeMillis() < deadline) {
                        var done = false
                        scenario.onActivity { done = predicate(it) }
                        if (done) return
                        SystemClock.sleep(50)
                    }
                    error("Timed out waiting for activity")
                }
                await { it.loadedUiState != null }
                scenario.onActivity { it.viewModel.imageImportController.acceptPickedImage(Uri.fromFile(source)) }
                await { it.loadedUiState?.table?.cells?.size == 1 && it.loadedUiState?.isBusy == false }
                val name = "snapshot-${System.nanoTime()}"
                scenario.onActivity {
                    it.viewModel.picTsumuController.saveController.onOutputNameChange(name)
                    it.viewModel.picTsumuController.saveController.onSave()
                }
                await { it.loadedUiState?.isBusy == true }
                clickSavePermissionExplanation(automation, proceed = true)
                await { AndroidSaveJob.permissionRequest.value != null }
                val pending = requireNotNull(AndroidSaveJob.permissionRequest.value)
                check(pending.table.output.nameTemplate == name)
                scenario.onActivity { activity ->
                    activity.viewModel.picTsumuController.saveController.onSave()
                    activity.viewModel.picTsumuController.saveController.onOutputNameChange("changed")
                    check(activity.loadedUiState!!.outputName == name)
                }
                check(AndroidSaveJob.permissionRequest.value == pending)
                lateinit var previous: MainActivity
                scenario.onActivity {
                    previous = it
                    it.recreate()
                }
                SystemClock.sleep(500)
                val deadline = SystemClock.uptimeMillis() + 15_000
                var clicked = false
                while (!clicked && SystemClock.uptimeMillis() < deadline) {
                    val nodes = automation.rootInActiveWindow?.findAccessibilityNodeInfosByViewId(
                        "com.android.permissioncontroller:id/permission_allow_button",
                    ).orEmpty()
                    clicked = nodes.any { it.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
                    if (!clicked) SystemClock.sleep(50)
                }
                check(clicked) { "Permission allow button not found" }
                await { it !== previous }
                val saveDeadline = SystemClock.uptimeMillis() + 30_000
                var result = AndroidSaveJob.state.value
                while (SystemClock.uptimeMillis() < saveDeadline && result !is SaveState.Succeeded &&
                    result !is SaveState.Failed
                ) {
                    SystemClock.sleep(50)
                    result = AndroidSaveJob.state.value
                }
                check(result is SaveState.Succeeded) { "Expected saved snapshot, got $result" }
                check(AndroidSaveJob.permissionRequest.value == null)
                try {
                    check(result.output.displayName.startsWith(name))
                } finally { context.contentResolver.delete(result.output.uri, null, null) }
            }
        } finally {
            AndroidSaveJob.dismiss()
            MainActivity.projectDirectoryOverride = null
            directory.deleteRecursively()
            if (Build.VERSION.SDK_INT >= 33) {
                automation.grantRuntimePermission(
                    context.packageName,
                    Manifest.permission.POST_NOTIFICATIONS
                )
            }
        }
    }
})
