@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.IntentCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

internal class ImagePickerPolicyTest : AppUiSpec({
    "API 別の権限と限定アクセスを判定する" {
        check(imageReadPermissions(29).contentEquals(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)))
        check(imageReadPermissions(33).contentEquals(arrayOf(android.Manifest.permission.READ_MEDIA_IMAGES)))
        check(
            imageReadPermissions(
                34
            ).contentEquals(
                arrayOf(
                    android.Manifest.permission.READ_MEDIA_IMAGES,
                    android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                )
            )
        )
        check(hasFullImageAccess(33, true, false))
        check(!hasFullImageAccess(34, false, true))
        check(hasFullImageAccess(34, true, true))
        check(hasFullImageAccess(34, true, false))
        check(!hasFullImageAccess(34, false, false))
        val chooser = imageAppChooser()
        check(chooser.action == Intent.ACTION_CHOOSER)
        val target = checkNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
        check(
            target.action == Intent.ACTION_GET_CONTENT && target.type == "image/*" &&
                target.hasCategory(Intent.CATEGORY_OPENABLE) &&
                target.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
        )
    }
    "ピッカー戻り値は ClipData の順序を維持し data の重複を除く" {
        val first = android.net.Uri.parse("content://example.invalid/first")
        val second = android.net.Uri.parse("content://example.invalid/second")
        val result = Intent().setData(first).apply {
            clipData = android.content.ClipData.newRawUri("first", first).apply {
                addItem(android.content.ClipData.Item(second))
            }
        }
        check(pickedImageUris(result) == listOf(first, second))
        check(pickedImageUris(Intent().setData(second)) == listOf(second))
        check(pickedImageUris(null).isEmpty())
    }
    "全画像アクセスがない時は Photo Picker を開く".config(
        enabled = Build.VERSION.SDK_INT >= 33 && !InstrumentationRegistry.getInstrumentation()
            .targetContext.hasFullImageAccess()
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val directory = File(context.cacheDir, "picker-limited-${System.nanoTime()}").apply { check(mkdir()) }
        MainActivity.projectDirectoryOverride = directory
        val filter = IntentFilter(MediaStore.ACTION_PICK_IMAGES).apply { addDataType("image/*") }
        val picker = instrumentation.addMonitor(
            filter,
            Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null),
            true
        )
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitProject(scenario)
                clickApp("Settings", "設定")
                awaitNode(
                    label("You can still use the system photo picker", "フォトピッカーは利用できます", substring = true)
                ).performScrollTo().assertIsDisplayed()
                if (InstrumentationRegistry.getArguments().getString("capture") == "true") {
                    val bitmap = compose.onRoot().bitmap()
                    try {
                        File(
                            context.cacheDir,
                            "pictsumu-access-limited.png"
                        ).outputStream().use {
                            bitmap.compress(
                                Bitmap.CompressFormat.PNG,
                                100,
                                it
                            )
                        }
                    } finally { bitmap.recycle() }
                }
                clickApp("Table", "テーブル")
                chooseFirstCell()
                compose.waitUntil(15_000) { picker.hits == 1 }
                compose.onNode(label("Choose how to select an image", "画像の選択方法")).assertDoesNotExist()
                var empty = false
                scenario.onActivity { empty = it.loadedUiState?.table?.cells?.isEmpty() == true }
                check(empty)
            }
        } finally {
            instrumentation.removeMonitor(picker)
            MainActivity.projectDirectoryOverride = null
            directory.deleteRecursively()
        }
    }
    "全画像アクセス時にシステム chooser を直接開く".config(
        enabled = InstrumentationRegistry.getInstrumentation().targetContext.hasFullImageAccess()
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        check(context.hasFullImageAccess()) { "Grant full image access before running this test" }
        val directory = File(context.cacheDir, "picker-policy-${System.nanoTime()}").apply { check(mkdir()) }
        MainActivity.projectDirectoryOverride = directory
        val galleryFilter = IntentFilter(Intent.ACTION_CHOOSER)
        val gallery = instrumentation.addMonitor(
            galleryFilter,
            Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null),
            true
        )
        val settingsFilter = IntentFilter(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS
        ).apply { addDataScheme("package") }
        val settings = instrumentation.addMonitor(
            settingsFilter,
            Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null),
            true
        )
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitProject(scenario)
                clickApp("Settings", "設定")
                awaitNode(label("All images: allowed", "すべての画像へのアクセス：許可"))
                    .performScrollTo().assertIsDisplayed()
                clickApp("Open app permissions", "アプリの権限設定を開く", scroll = true)
                compose.waitUntil(15_000) { settings.hits == 1 }
                clickApp("Table", "テーブル")
                chooseFirstCell()
                compose.waitUntil(15_000) { gallery.hits == 1 }
                compose.onNode(label("Choose how to select an image", "画像の選択方法")).assertDoesNotExist()
                compose.waitUntil(15_000) {
                    var empty = false
                    scenario.onActivity { empty = it.loadedUiState?.table?.cells?.isEmpty() == true }
                    empty
                }
            }
        } finally {
            instrumentation.removeMonitor(gallery)
            instrumentation.removeMonitor(settings)
            MainActivity.projectDirectoryOverride = null
            directory.deleteRecursively()
        }
    }
})
