@file:Suppress("MagicNumber")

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
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Opt in to exercise the real system picker using a generated image. */
internal class SystemPhotoPickerUiTest : FreeSpec({
    "Photo Picker から選んだ画像を管理領域に取り込む".config(
        enabled = Build.VERSION.SDK_INT >= 33 && !InstrumentationRegistry.getInstrumentation()
            .targetContext.hasFullImageAccess() &&
            InstrumentationRegistry.getArguments().getString("realSystemPicker") == "true"
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val sourceColor = Color.rgb(9, 217, 87)
        val bitmap = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888).apply { eraseColor(sourceColor) }
        val bytes = try {
            ByteArrayOutputStream().also {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }.toByteArray()
        } finally { bitmap.recycle() }
        // A distinctive synthetic date lets the test identify its own media
        // even when the device color pipeline changes thumbnail screenshot pixels.
        val dateTaken = Calendar.getInstance().apply {
            clear()
            set(2035, Calendar.JANUARY, 19, 12, 34, 0)
        }.timeInMillis
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "pictsumu-real-picker-${System.nanoTime()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.DATE_TAKEN, dateTaken)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val source = checkNotNull(context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        val project = File(context.cacheDir, "real-picker-${System.nanoTime()}").apply { check(mkdir()) }
        MainActivity.projectDirectoryOverride = project
        try {
            checkNotNull(context.contentResolver.openOutputStream(source)).use { it.write(bytes) }
            check(
                context.contentResolver.update(
                    source,
                    ContentValues().apply {
                        put(MediaStore.Images.Media.IS_PENDING, 0)
                    },
                    null, null
                ) == 1
            )
            val fixtureTimes = context.contentResolver.query(
                source,
                arrayOf(MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.DATE_ADDED),
                null,
                null,
                null
            )!!.use { cursor ->
                check(cursor.moveToFirst())
                listOf(cursor.getLong(0), cursor.getLong(1) * 1000).filter { it > 0 } + dateTaken
            }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun nodes(node: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> = if (node == null) {
                    emptyList()
                } else {
                    listOf(node) + (0 until node.childCount).flatMap { nodes(node.getChild(it)) }
                }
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
                await("project") {
                    var loaded = false
                    scenario.onActivity { loaded = it.loadedUiState != null }
                    loaded
                }
                await("choose image") {
                    var node = all().firstOrNull { it.text?.toString() in setOf("Choose an image", "画像を選択") }
                    while (node != null && !node.isClickable) node = node.parent
                    node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                }
                var point: Pair<Float, Float>? = null
                var clickedFixture = false
                await("system picker thumbnail") {
                    val currentNodes = all()
                    if (currentNodes.any { it.text?.toString()?.contains("アカウントが必要") == true }) {
                        var dismiss = currentNodes.firstOrNull {
                            (it.text ?: it.contentDescription)?.toString() in setOf("閉じる", "Close", "Dismiss")
                        }
                        while (dismiss != null && !dismiss.isClickable) dismiss = dismiss.parent
                        if (dismiss?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return@await false
                    }
                    val screen = instrumentation.uiAutomation.takeScreenshot() ?: return@await false
                    var left = screen.width
                    var right = -1
                    var top = screen.height
                    var bottom = -1
                    var count = 0
                    for (y in 0 until screen.height step 4) for (x in 0 until screen.width step 4) {
                        if (screen.getPixel(x, y) == sourceColor) {
                            left = minOf(left, x)
                            right = maxOf(right, x)
                            top = minOf(top, y)
                            bottom = maxOf(bottom, y)
                            count++
                        }
                    }
                    screen.recycle()
                    if (count >= 64 && right > left && bottom > top) point = (left + right) / 2f to (top + bottom) / 2f
                    if (point == null) {
                        val fixtureLabels = fixtureTimes.flatMap { time ->
                            val date = Date(time)
                            listOf(
                                SimpleDateFormat("yyyy/M/d H:mm", Locale.JAPAN).format(date),
                                SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.JAPAN).format(date),
                                SimpleDateFormat("MMM d, yyyy, h:mm a", Locale.ENGLISH).format(date),
                                SimpleDateFormat("MMMM d, yyyy, h:mm a", Locale.ENGLISH).format(date),
                                SimpleDateFormat("M/d/yyyy h:mm a", Locale.ENGLISH).format(date),
                            )
                        }
                        val fixture = all().filter { node ->
                            val description = (node.contentDescription ?: node.text)?.toString().orEmpty()
                            node.isVisibleToUser && fixtureLabels.any(description::contains) &&
                                (description.contains("に撮影した写真") || description.startsWith("Photo taken on "))
                        }.singleOrNull()
                        if (fixture != null) {
                            var target: AccessibilityNodeInfo? = fixture
                            while (target != null && !target.isClickable) target = target.parent
                            clickedFixture = target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                            if (!clickedFixture) {
                                val bounds = Rect().also(fixture::getBoundsInScreen)
                                if (!bounds.isEmpty) point = bounds.exactCenterX() to bounds.exactCenterY()
                            }
                        }
                    }
                    if (point == null && !clickedFixture && InstrumentationRegistry.getArguments()
                            .getString("isolatedPhotoLibrary") == "true"
                    ) {
                        // Some system pickers alter screenshot colors. In an isolated
                        // emulator, a single accessible photo can be selected safely;
                        // the copied bytes below still prove which image was selected.
                        val photos = all().filter {
                            val description = it.contentDescription?.toString().orEmpty()
                            it.isVisibleToUser && (
                                description.startsWith("Photo taken on ") ||
                                    description.startsWith("写真の撮影日時")
                                )
                        }
                        if (photos.size == 1) {
                            val bounds = Rect().also(photos.single()::getBoundsInScreen)
                            if (!bounds.isEmpty) point = bounds.exactCenterX() to bounds.exactCenterY()
                        }
                    }
                    point != null || clickedFixture
                }
                if (!clickedFixture) {
                    val (x, y) = checkNotNull(point)
                    val down = SystemClock.uptimeMillis()
                    for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply {
                            this.source = InputDevice.SOURCE_TOUCHSCREEN
                        }
                        try {
                            check(
                                instrumentation.uiAutomation.injectInputEvent(event, true)
                            )
                        } finally { event.recycle() }
                        if (action == MotionEvent.ACTION_DOWN) SystemClock.sleep(50)
                    }
                }
                await("imported image") {
                    var done = false
                    scenario.onActivity {
                        done = it.loadedUiState?.table?.cells?.size == 1 && it.loadedUiState?.isBusy ==
                            false
                    }
                    if (!done) {
                        val current = all()
                        // Multiple selection requires an explicit confirmation.
                        if (current.any {
                                (it.text ?: it.contentDescription)?.toString()?.let { text ->
                                    text.startsWith("選択した写真") || text.startsWith("Selected photo", ignoreCase = true)
                                } == true
                            }
                        ) {
                            var button = current.firstOrNull {
                                (it.text ?: it.contentDescription)?.toString()?.let { label ->
                                    label in setOf("完了", "Done", "追加", "Add") ||
                                        label.startsWith("Add (") || label.startsWith("追加 (") ||
                                        label.startsWith("追加（")
                                } == true
                            }
                            while (button != null && !button.isClickable) button = button.parent
                            button?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        }
                    }
                    done
                }
                val table = checkNotNull(AndroidProjectStore(File(project, "project.json")).load())
                val copy = File(table.cells.single().imageFile)
                check(copy.isFile && copy.readBytes().contentEquals(bytes))
                check(File(copy.path + ".thum").isFile)
                checkNotNull(
                    context.contentResolver.openInputStream(source)
                ).use { check(it.readBytes().contentEquals(bytes)) }
            }
        } finally {
            MainActivity.projectDirectoryOverride = null
            context.contentResolver.delete(source, null, null)
            project.deleteRecursively()
        }
    }
})
