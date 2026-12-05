@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Activity
import android.app.Instrumentation
import android.content.ContentValues
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.kotest.runner.junit4.FreeSpec
import java.io.File

internal class FullImagePickerImportTest : FreeSpec({
    "システム chooser の結果を管理領域にコピーする".config(
        enabled = InstrumentationRegistry.getInstrumentation().targetContext.hasFullImageAccess()
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val bytes = instrumentation.context.assets.open("input.png").use { it.readBytes() }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "pictsumu-picker-${System.nanoTime()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = checkNotNull(context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        try {
            checkNotNull(context.contentResolver.openOutputStream(uri)).use { it.write(bytes) }
            check(
                context.contentResolver.update(
                    uri,
                    ContentValues().apply {
                        put(MediaStore.Images.Media.IS_PENDING, 0)
                    },
                    null, null
                ) == 1
            )
            run {
                val project = File(context.cacheDir, "picker-import-${System.nanoTime()}").apply { check(mkdir()) }
                MainActivity.projectDirectoryOverride = project
                val filter = IntentFilter(Intent.ACTION_CHOOSER)
                val monitor = instrumentation.addMonitor(
                    filter,
                    Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri)),
                    true
                )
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
                                var node = all().firstOrNull { it.isVisibleToUser && it.text?.toString() in labels }
                                while (node != null && !node.isClickable) node = node.parent
                                node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                            }
                        }
                        await(
                            "project"
                        ) {
                            var loaded = false
                            scenario.onActivity { loaded = it.loadedUiState != null }
                            loaded
                        }
                        click("Choose an image", "画像を選択")
                        await("selected URI imported") {
                            var done = false
                            scenario.onActivity {
                                done = it.loadedUiState?.table?.cells?.size == 1 &&
                                    it.loadedUiState?.isBusy == false
                            }
                            done
                        }
                        val saved = checkNotNull(AndroidProjectStore(File(project, "project.json")).load())
                        val managed = File(saved.cells.single().imageFile)
                        check(monitor.hits == 1 && managed.isFile && managed.readBytes().contentEquals(bytes))
                        check(File(managed.path + ".thum").isFile)
                    }
                } finally {
                    instrumentation.removeMonitor(monitor)
                    MainActivity.projectDirectoryOverride = null
                    project.deleteRecursively()
                }
            }
            checkNotNull(
                context.contentResolver.openInputStream(uri)
            ).use { check(it.readBytes().contentEquals(bytes)) }
        } finally {
            context.contentResolver.delete(uri, null, null)
        }
    }
})
