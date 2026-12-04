package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.AppTheme as AppThemePreference
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.ui.save.PreviewViewport
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsChic
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsDark
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLight
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import dev.ponkotuapps.picTsumu.common.ui.theme.selectedAppColors
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe

@OptIn(ExperimentalTestApi::class)
class AppColorsTest : FreeSpec({
    "テーマ設定変更をCompositionLocal・Material配色・プレビューの市松模様に反映する" {
        val pref = AppPref(PrefStoreMock()).also { it.theme.set(AppThemePreference.Light) }
        val image = ImageBitmap(24, 24)
        runSkikoComposeUiTest(size = Size(240f, 240f)) {
            setContent {
                AppTheme(selectedAppColors(pref)) {
                    val colors = appColors()
                    val scheme = MaterialTheme.colorScheme
                    scheme.surface shouldBe colors.bgMain
                    scheme.onSurface shouldBe colors.fgMain
                    scheme.surfaceContainerHigh shouldBe colors.bgDialog
                    scheme.errorContainer shouldBe colors.bgError
                    scheme.primary shouldBe colors.fgAccent
                    scheme.inversePrimary shouldBe colors.fgInverseAccent
                    scheme.primaryContainer shouldBe colors.bgAccent
                    scheme.secondaryContainer shouldBe colors.bgAccent
                    scheme.primaryFixed shouldBe colors.bgAccentFixed
                    scheme.primaryFixedDim shouldBe colors.bgAccentFixedDim
                    scheme.tertiaryFixed shouldBe colors.bgDestinationFixed
                    Box(Modifier.fillMaxSize().background(colors.bgMain).testTag("theme-preview")) {
                        PreviewViewport(image)
                    }
                }
            }
            for ((theme, colors) in listOf(AppThemePreference.Light to AppColorsLight, AppThemePreference.Dark to AppColorsDark, AppThemePreference.Chic to AppColorsChic)) {
                runOnIdle { pref.theme.set(theme) }
                waitForIdle()
                val pixels = onNodeWithTag("theme-preview").captureToImage().toPixelMap()
                pixels[4, 4] shouldBe colors.bgPreviewTile2
                pixels[16, 4] shouldBe colors.bgPreviewTile1
            }
        }
    }
})
