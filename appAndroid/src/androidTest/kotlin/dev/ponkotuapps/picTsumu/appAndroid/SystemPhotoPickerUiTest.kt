package dev.ponkotuapps.picTsumu.appAndroid

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.kotest.runner.junit4.FreeSpec
import java.io.ByteArrayOutputStream
import java.io.File

/** Opt in on an isolated emulator: exercises the real system picker, not a mocked activity. */
class SystemPhotoPickerUiTest : FreeSpec({
    "Photo Picker から選んだ画像を管理領域に取り込む".config(
        enabled = Build.VERSION.SDK_INT >= 33 && !InstrumentationRegistry.getInstrumentation().targetContext.hasFullImageAccess() &&
            InstrumentationRegistry.getArguments().getString("realSystemPicker") == "true"
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val sourceColor = Color.rgb(9, 217, 87)
        val bitmap = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888).apply { eraseColor(sourceColor) }
        val bytes = try { ByteArrayOutputStream().also { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }.toByteArray() }
            finally { bitmap.recycle() }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "pictsumu-real-picker-${System.nanoTime()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val source = checkNotNull(context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        val project = File(context.cacheDir, "real-picker-${System.nanoTime()}").apply { check(mkdir()) }
        MainActivity.projectDirectoryOverride = project
        try {
            checkNotNull(context.contentResolver.openOutputStream(source)).use { it.write(bytes) }
            check(context.contentResolver.update(source, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null) == 1)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun nodes(node: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> = if (node == null) emptyList() else
                    listOf(node) + (0 until node.childCount).flatMap { nodes(node.getChild(it)) }
                fun all() = nodes(instrumentation.uiAutomation.rootInActiveWindow)
                fun await(label: String, predicate: () -> Boolean) {
                    val deadline = SystemClock.uptimeMillis() + 25_000
                    while (SystemClock.uptimeMillis() < deadline) {
                        instrumentation.waitForIdleSync()
                        if (predicate()) return
                        SystemClock.sleep(100)
                    }
                    error("Timed out $label: " + all().mapNotNull { it.text ?: it.contentDescription })
                }
                await("project") { var loaded = false; scenario.onActivity { loaded = it.loadedUiState != null }; loaded }
                await("choose image") {
                    var node = all().firstOrNull { it.text?.toString() in setOf("Choose an image", "画像を選択") }
                    while (node != null && !node.isClickable) node = node.parent
                    node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                }
                var point: Pair<Float, Float>? = null
                await("system picker thumbnail") {
                    val screen = instrumentation.uiAutomation.takeScreenshot() ?: return@await false
                    var left = screen.width; var right = -1; var top = screen.height; var bottom = -1; var count = 0
                    for (y in 0 until screen.height step 4) for (x in 0 until screen.width step 4) {
                        if (screen.getPixel(x, y) == sourceColor) { left = minOf(left, x); right = maxOf(right, x); top = minOf(top, y); bottom = maxOf(bottom, y); count++ }
                    }
                    screen.recycle()
                    if (count >= 64 && right > left && bottom > top) point = (left + right) / 2f to (top + bottom) / 2f
                    if (point == null) {
                        // Some system pickers alter screenshot colors. In an isolated
                        // emulator, a single accessible photo can be selected safely;
                        // the copied bytes below still prove which image was selected.
                        val photos = all().filter {
                            val description = it.contentDescription?.toString().orEmpty()
                            it.isVisibleToUser && (description.startsWith("Photo taken on ") || description.startsWith("写真の撮影日時"))
                        }
                        if (photos.size == 1) {
                            val bounds = Rect().also(photos.single()::getBoundsInScreen)
                            if (!bounds.isEmpty) point = bounds.exactCenterX() to bounds.exactCenterY()
                        }
                    }
                    point != null
                }
                val (x, y) = checkNotNull(point)
                val down = SystemClock.uptimeMillis()
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { this.source = InputDevice.SOURCE_TOUCHSCREEN }
                    try { check(instrumentation.uiAutomation.injectInputEvent(event, true)) } finally { event.recycle() }
                    if (action == MotionEvent.ACTION_DOWN) SystemClock.sleep(50)
                }
                await("imported image") { var done = false; scenario.onActivity { done = it.loadedUiState?.table?.cells?.size == 1 && it.loadedUiState?.isBusy == false }; done }
                val table = checkNotNull(AndroidProjectStore(File(project, "project.json")).load())
                val copy = File(table.cells.single().imageFile)
                check(copy.isFile && copy.readBytes().contentEquals(bytes))
                check(File(copy.path + ".thum").isFile)
                checkNotNull(context.contentResolver.openInputStream(source)).use { check(it.readBytes().contentEquals(bytes)) }
            }
        } finally {
            MainActivity.projectDirectoryOverride = null
            context.contentResolver.delete(source, null, null)
            project.deleteRecursively()
        }
    }
})
