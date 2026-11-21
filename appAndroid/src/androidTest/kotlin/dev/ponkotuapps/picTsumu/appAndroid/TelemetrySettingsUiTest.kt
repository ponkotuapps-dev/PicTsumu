package dev.ponkotuapps.picTsumu.appAndroid

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.pref.appPref
import dev.ponkotuapps.picTsumu.common.stats.PostHogTelemetry
import dev.ponkotuapps.picTsumu.common.stats.Telemetry
import dev.ponkotuapps.picTsumu.common.util.koin
import dev.ponkotuapps.picTsumu.common.ui.Screen
import io.kotest.runner.junit4.FreeSpec as PlatformFreeSpec
import org.junit.Rule
import java.io.File

/** 設定画面と保存された送信設定を検証する。 */
class TelemetrySettingsUiTest : PlatformFreeSpec() {
    @get:Rule
    val compose = createEmptyComposeRule()

    init {
        "送信設定の変更が画面と設定に反映される" {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val directory = File(context.cacheDir, "telemetry-ui-${System.nanoTime()}")
            check(directory.mkdir())
            MainActivity.projectDirectoryOverride = directory
            val previous = appPref.sendUsageStatistics.value
            val telemetry = koin.get<Telemetry>() as PostHogTelemetry
            try {
                appPref.sendUsageStatistics.set(true)
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    compose.waitUntil(20_000) {
                        var opened = false
                        scenario.onActivity { it.loadedUiState?.let { state -> state.select(Screen.Settings); opened = true } }
                        opened
                    }
                    val control = compose.onNode(hasContentDescription("Send usage statistics and error reports") or
                        hasContentDescription("利用統計やエラー記録を送信する"))
                    control.performScrollTo().assertIsOn().performClick()
                    compose.waitUntil(10_000) { !appPref.sendUsageStatistics.value }
                    check(telemetry.optOut())
                    control.assertIsOff().performClick()
                    compose.waitUntil(10_000) { appPref.sendUsageStatistics.value }
                    check(!telemetry.optOut())
                    control.assertIsOn()
                }
            } finally {
                appPref.sendUsageStatistics.set(previous)
                MainActivity.projectDirectoryOverride = null
                directory.deleteRecursively()
            }
        }
    }
}
