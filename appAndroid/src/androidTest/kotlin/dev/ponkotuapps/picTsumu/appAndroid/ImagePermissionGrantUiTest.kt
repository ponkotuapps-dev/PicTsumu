@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

internal class ImagePermissionGrantUiTest : AppUiSpec({
    "利用者が画像権限を許可すると全画像の選択経路に切り替わる".config(
        enabled = Build.VERSION.SDK_INT >= 33 && !InstrumentationRegistry.getInstrumentation()
            .targetContext.hasFullImageAccess() &&
            InstrumentationRegistry.getArguments().getString("permissionGrant") == "true"
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val directory = File(context.cacheDir, "image-permission-${System.nanoTime()}").apply { check(mkdir()) }
        MainActivity.projectDirectoryOverride = directory
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitProject(scenario)
                clickApp("Settings", "設定")
                clickApp("Request access to all images", "すべての画像へのアクセスを要求", scroll = true)
                clickPermissionButton("Allow all", "すべて許可")
                awaitNode(label("All images: allowed", "すべての画像へのアクセス：許可"))
                    .performScrollTo().assertIsDisplayed()
                check(context.hasFullImageAccess())
                scenario.onActivity { check(it.loadedUiState?.table?.cells?.isEmpty() == true) }
            }
        } finally {
            MainActivity.projectDirectoryOverride = null
            directory.deleteRecursively()
        }
    }
})
