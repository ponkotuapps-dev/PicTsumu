@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.kotest.runner.junit4.FreeSpec
import java.io.File

internal class ImagePermissionRequestUiTest : FreeSpec({
    "利用者が画像権限を拒否しても選択を継続できる".config(
        enabled = Build.VERSION.SDK_INT >= 33 && !InstrumentationRegistry.getInstrumentation()
            .targetContext.hasFullImageAccess() &&
            InstrumentationRegistry.getArguments().getString("permissionDialog") == "true"
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val directory = File(context.cacheDir, "image-permission-${System.nanoTime()}").apply { check(mkdir()) }
        MainActivity.projectDirectoryOverride = directory
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun nodes(node: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> = if (node == null) {
                    emptyList()
                } else {
                    listOf(node) + (0 until node.childCount).flatMap { nodes(node.getChild(it)) }
                }
                fun all() = nodes(instrumentation.uiAutomation.rootInActiveWindow)
                fun await(label: String, predicate: () -> Boolean) {
                    val deadline = SystemClock.uptimeMillis() + 15_000
                    while (SystemClock.uptimeMillis() < deadline) {
                        instrumentation.waitForIdleSync()
                        if (predicate()) return
                        SystemClock.sleep(70)
                    }
                    error("Timed out $label: " + all().mapNotNull { it.text ?: it.contentDescription })
                }
                fun click(vararg labels: String) {
                    await(labels.joinToString()) {
                        var node = all().firstOrNull {
                            it.isVisibleToUser && (
                                it.text?.toString() in labels ||
                                    it.contentDescription?.toString() in labels
                                )
                        }
                        while (node != null && !node.isClickable) node = node.parent
                        if (node != null) {
                            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        } else {
                            all().firstOrNull { it.isScrollable }?.performAction(
                                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                            )
                            false
                        }
                    }
                }
                await(
                    "project"
                ) {
                    var loaded = false
                    scenario.onActivity { loaded = it.loadedUiState != null }
                    loaded
                }
                click("Settings", "設定")
                click("Request access to all images", "すべての画像へのアクセスを要求")
                click("Don't allow", "Don’t allow", "許可しない")
                await("photo picker remains available") {
                    all().any {
                        it.text?.toString()?.contains("You can still use the system photo picker") == true ||
                            it.text?.toString()?.contains("フォトピッカーは利用できます") == true
                    }
                }
                check(!context.hasFullImageAccess())
                scenario.onActivity { check(it.loadedUiState?.table?.cells?.isEmpty() == true) }
            }
        } finally {
            MainActivity.projectDirectoryOverride = null
            directory.deleteRecursively()
        }
    }
})
