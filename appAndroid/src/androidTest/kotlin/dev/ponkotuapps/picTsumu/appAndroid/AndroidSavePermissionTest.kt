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
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.File

internal class AndroidSavePermissionTest : FreeSpec({
    "denial ends save and granting in settings does not resume it".config(enabledIf = {
        Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(
            InstrumentationRegistry.getInstrumentation().targetContext, Manifest.permission.POST_NOTIFICATIONS,
        ) != PackageManager.PERMISSION_GRANTED
    }) {
        if (Build.VERSION.SDK_INT >= 33) {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val context = instrumentation.targetContext
            val automation = instrumentation.uiAutomation
            automation.executeShellCommand(
                "pm clear-permission-flags ${context.packageName} android.permission.POST_NOTIFICATIONS " +
                    "user-set user-fixed"
            ).close()
            val root = File(context.cacheDir, "permission-test-${System.nanoTime()}")
            check(root.mkdir())
            MainActivity.projectDirectoryOverride = root
            AndroidSaveJob.dismiss()
            try {
                val source = File(root, "source.png")
                instrumentation.context.assets.open(
                    "input.png"
                ).use { input -> source.outputStream().use { input.copyTo(it) } }
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    //
                    fun await(predicate: (MainActivity) -> Boolean) {
                        val end = SystemClock.uptimeMillis() + 20_000
                        while (SystemClock.uptimeMillis() < end) {
                            var done = false
                            scenario.onActivity { done = predicate(it) }
                            if (done) return
                            SystemClock.sleep(25)
                        }
                        error("Timed out waiting for activity")
                    }
                    await { it.loadedUiState != null }
                    scenario.onActivity { it.viewModel.imageImportController.acceptPickedImage(Uri.fromFile(source)) }
                    await { it.loadedUiState?.table?.cells?.size == 1 && it.loadedUiState?.isBusy == false }
                    scenario.onActivity { activity ->
                        activity.viewModel.uiState.updateBusyReason(
                            dev.ponkotuapps.picTsumu.common.ui.BusyReason.PREVIEW
                        )
                        activity.viewModel.picTsumuController.saveController.onSave()
                        activity.viewModel.uiState.busyReason shouldBe
                            dev.ponkotuapps.picTsumu.common.ui.BusyReason.PREVIEW
                        AndroidSaveJob.permissionRequest.value shouldBe null
                        activity.viewModel.uiState.clearBusyReason(
                            dev.ponkotuapps.picTsumu.common.ui.BusyReason.PREVIEW
                        )
                    }
                    scenario.onActivity { it.viewModel.picTsumuController.saveController.onSave() }
                    val deadline = SystemClock.uptimeMillis() + 10_000
                    var clicked = false
                    while (!clicked && SystemClock.uptimeMillis() < deadline) {
                        val rootNode = automation.rootInActiveWindow
                        val buttons = rootNode?.findAccessibilityNodeInfosByViewId(
                            "com.android.permissioncontroller:id/permission_deny_button"
                        ).orEmpty()
                        clicked = buttons.any { it.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
                        if (!clicked) SystemClock.sleep(50)
                    }
                    check(clicked) { "Permission denial button not found" }
                    await { it.viewModel.activityState.value.permissionDenied }
                    AndroidSaveJob.state.value shouldBe SaveState.Idle
                    AndroidSaveJob.permissionRequest.value shouldBe null
                    automation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
                    SystemClock.sleep(500)
                    AndroidSaveJob.state.value shouldBe SaveState.Idle
                    automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                    await { !it.viewModel.activityState.value.permissionDenied }
                    scenario.onActivity { it.viewModel.picTsumuController.saveController.onSave() }
                    val saveDeadline = SystemClock.uptimeMillis() + 30_000
                    while (AndroidSaveJob.state.value is SaveState.Running &&
                        SystemClock.uptimeMillis() < saveDeadline
                        ) SystemClock.sleep(
                            20
                        )
                    val result = AndroidSaveJob.state.value
                    check(result is SaveState.Succeeded) { "Expected manual retry to save: $result" }
                    context.contentResolver.delete(result.output.uri, null, null)
                }
            } finally {
                AndroidSaveJob.dismiss()
                MainActivity.projectDirectoryOverride = null
                root.deleteRecursively()
                automation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
})
