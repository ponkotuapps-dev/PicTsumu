@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.ui.Screen
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.File

internal class OutputLayoutUiTest : FreeSpec({
    "output layout validates input and persists the edited frame" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.cacheDir, "output-layout-ui-${System.nanoTime()}")
        check(directory.mkdir())
        MainActivity.projectDirectoryOverride = directory
        try {
            val source = File(directory, "image.png")
            instrumentation.context.assets.open(
                "input.png"
            ).use { input -> source.outputStream().use { input.copyTo(it) } }
            val store = AndroidProjectStore(File(directory, "project.json"))
            store.save(
                ProjectTable(
                    1,
                    1,
                    1,
                    listOf(
                        ProjectTable.Cell(
                            0,
                            0,
                            source.absolutePath,
                            sourceSize = ProjectTable.SourceSize(2, 2)
                        )
                    ),
                    emptyList()
                )
            )
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun nodes(node: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> =
                    if (node == null) {
                        emptyList()
                    } else {
                        listOf(node) + (0 until node.childCount).flatMap {
                            nodes(node.getChild(it))
                        }
                    }
                fun allNodes() = nodes(instrumentation.uiAutomation.rootInActiveWindow)
                fun waitFor(description: String, predicate: () -> Boolean) {
                    val deadline = SystemClock.uptimeMillis() + 20_000
                    while (SystemClock.uptimeMillis() < deadline) {
                        instrumentation.waitForIdleSync()
                        if (predicate()) return
                        SystemClock.sleep(100)
                    }
                    error(
                        "Timed out: $description; nodes=" + allNodes().joinToString {
                            "${it.text}:${it.className}:${it.isEnabled}"
                        }
                    )
                }
                fun click(node: AccessibilityNodeInfo): Boolean {
                    var target: AccessibilityNodeInfo? = node
                    while (target != null && !target.isClickable) target = target.parent
                    return target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                }
                waitFor("save screen") {
                    var opened = false
                    scenario.onActivity {
                        it.loadedUiState?.let { state ->
                            state.select(Screen.Save)
                            opened = true
                        }
                    }
                    opened
                }
                waitFor("preview") {
                    var ready = false
                    scenario.onActivity {
                        ready = it.viewModel.uiState.previewImage != null && !it.viewModel.uiState.previewLoading &&
                            it.loadedUiState?.isBusy == false
                    }
                    ready
                }
                fun resetNode() = allNodes().firstOrNull {
                    it.contentDescription?.toString() in setOf("Reset preview zoom", "プレビューの拡大率を戻す")
                }
                fun resetEnabled() = resetNode()?.let { it.isEnabled && it.parent?.isEnabled != false }
                waitFor("preview controls") { resetNode() != null }
                check(resetEnabled() == false)
                val preview = allNodes().first {
                    it.contentDescription?.toString() in setOf(
                        "Output preview",
                        "出力プレビュー"
                    )
                }
                val bounds = Rect().also(preview::getBoundsInScreen)
                val cx = bounds.exactCenterX()
                val cy = bounds.exactCenterY()
                val downTime = SystemClock.uptimeMillis()
                fun touch(action: Int, points: List<Pair<Float, Float>>) {
                    val properties = points.indices.map { index ->
                        MotionEvent.PointerProperties().apply {
                            id = index
                            toolType = MotionEvent.TOOL_TYPE_FINGER
                        }
                    }.toTypedArray()
                    val coords = points.map { (x, y) ->
                        MotionEvent.PointerCoords().apply {
                            this.x = x
                            this.y = y
                            pressure = 1f
                            size = 1f
                        }
                    }.toTypedArray()
                    val event = MotionEvent.obtain(
                        downTime, SystemClock.uptimeMillis(), action, points.size,
                        properties, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0
                    )
                    try { instrumentation.sendPointerSync(event) } finally { event.recycle() }
                }
                touch(MotionEvent.ACTION_DOWN, listOf((cx - 25) to cy))
                touch(
                    MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    listOf((cx - 25) to cy, (cx + 25) to cy)
                )
                for (i in 1..10) {
                    SystemClock.sleep(20)
                    touch(MotionEvent.ACTION_MOVE, listOf((cx - 25 - i * 3) to cy, (cx + 25 + i * 3) to cy))
                }
                touch(
                    MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    listOf((cx - 55) to cy, (cx + 55) to cy)
                )
                touch(MotionEvent.ACTION_UP, listOf((cx - 55) to cy))
                waitFor("pinch enables reset") { resetEnabled() == true }
                SystemClock.sleep(200)
                val beforePan = instrumentation.uiAutomation.takeScreenshot()
                val panTime = SystemClock.uptimeMillis()
                fun pan(action: Int, x: Float, y: Float) {
                    val event = MotionEvent.obtain(panTime, SystemClock.uptimeMillis(), action, x, y, 0)
                    try { instrumentation.sendPointerSync(event) } finally { event.recycle() }
                }
                pan(MotionEvent.ACTION_DOWN, cx, cy)
                for (i in 1..10) {
                    SystemClock.sleep(20)
                    pan(MotionEvent.ACTION_MOVE, cx + i * 4, cy + i * 4)
                }
                pan(MotionEvent.ACTION_UP, cx + 40, cy + 40)
                instrumentation.waitForIdleSync()
                SystemClock.sleep(200)
                val afterPan = instrumentation.uiAutomation.takeScreenshot()
                var changed = 0
                for (y in bounds.top.coerceAtLeast(0) until bounds.bottom.coerceAtMost(beforePan.height) step 3) {
                    for (x in bounds.left.coerceAtLeast(0) until bounds.right.coerceAtMost(beforePan.width) step 3) {
                        if (beforePan.getPixel(x, y) != afterPan.getPixel(x, y)) changed++
                    }
                }
                beforePan.recycle()
                afterPan.recycle()
                check(changed > 100) { "Panning did not visibly move the preview (changed samples: $changed)" }
                check(click(requireNotNull(resetNode())))
                waitFor("reset restores fit") { resetEnabled() == false }
                var opened = false
                waitFor("layout button") {
                    val current = allNodes()
                    val button = current.firstOrNull { it.text?.toString() in setOf("Image layout", "出力画像のレイアウト") }
                    if (button != null) opened = click(button)
                    if (!opened) {
                        current.filter { it.isScrollable }.any {
                            it.performAction(
                                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                            )
                        }
                    }
                    opened
                }
                val leftLabels = setOf("Outer frame 1 left width", "外枠1の左辺の幅")
                fun leftField(): AccessibilityNodeInfo? = allNodes().firstOrNull { node ->
                    node.isEditable && leftLabels.any { label ->
                        node.text?.toString()?.contains(label) == true || node.hintText?.toString() == label ||
                            nodes(node).any { it.text?.toString() == label }
                    }
                }
                waitFor("outer left width") {
                    if (leftField() != null) {
                        true
                    } else {
                        allNodes().filter { it.isScrollable }.any {
                            it.performAction(
                                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                            )
                        }
                        false
                    }
                }
                fun setLeft(value: String) {
                    val args = Bundle().apply {
                        putCharSequence(
                            AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                            value
                        )
                    }
                    check(
                        leftField()?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) == true
                    ) { "cannot edit outer left width" }
                }
                setLeft("-1")
                waitFor("invalid width disables OK") {
                    allNodes().any { it.text?.toString() == "OK" && (!it.isEnabled || it.parent?.isEnabled == false) }
                }
                setLeft("12")
                waitFor("valid width enables OK") {
                    allNodes().any { it.text?.toString() == "OK" && it.isEnabled && it.parent?.isEnabled != false }
                }
                // 回転しても同じActivity・同じ待機中ダイアログと未確定入力を維持する。
                lateinit var originalActivity: MainActivity
                var originalRequested = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                var originalOrientation = Configuration.ORIENTATION_UNDEFINED
                scenario.onActivity {
                    originalActivity = it
                    originalRequested = it.requestedOrientation
                    originalOrientation = it.resources.configuration.orientation
                }
                try {
                    val target = if (originalOrientation == Configuration.ORIENTATION_LANDSCAPE) {
                        Configuration.ORIENTATION_PORTRAIT
                    } else {
                        Configuration.ORIENTATION_LANDSCAPE
                    }
                    scenario.onActivity {
                        it.requestedOrientation = if (target == Configuration.ORIENTATION_LANDSCAPE) {
                            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        }
                    }
                    waitFor("rotation while editing") {
                        var rotated = false
                        scenario.onActivity {
                            check(it === originalActivity) { "Activity recreated during rotation" }
                            rotated = it.resources.configuration.orientation == target
                        }
                        rotated && leftField()?.text?.toString()?.contains("12") == true
                    }
                    scenario.onActivity {
                        it.requestedOrientation = if (originalOrientation == Configuration.ORIENTATION_LANDSCAPE) {
                            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        }
                    }
                    waitFor("rotation back while editing") {
                        var rotated = false
                        scenario.onActivity {
                            check(it === originalActivity)
                            rotated = it.resources.configuration.orientation == originalOrientation
                        }
                        rotated && leftField()?.text?.toString()?.contains("12") == true
                    }
                } finally {
                    scenario.onActivity { it.requestedOrientation = originalRequested }
                }
                check(click(allNodes().first { it.text?.toString() == "OK" }))
                waitFor("persisted width") { store.load()?.output?.outer?.left == 12L }
                waitFor("updated preview") {
                    var updated = false
                    scenario.onActivity {
                        updated = it.viewModel.uiState.previewImage?.width == 14 &&
                            it.viewModel.uiState.previewImage?.height == 2 && !it.viewModel.uiState.previewLoading
                    }
                    updated
                }
                scenario.recreate()
                waitFor("restored width") {
                    var restored = false
                    scenario.onActivity { restored = it.loadedUiState?.table?.output?.outer?.left == 12L }
                    restored
                }
                store.load()!!.output.outer.left shouldBe 12L
            }
        } finally {
            MainActivity.projectDirectoryOverride = null
            directory.deleteRecursively()
        }
    }
})
