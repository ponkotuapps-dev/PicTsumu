@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.ui.save.PreviewViewport
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsDarkChic
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsDarkHighContrast
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightChic
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightHighContrast
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import dev.ponkotuapps.picTsumu.common.ui.theme.materialColorScheme
import dev.ponkotuapps.picTsumu.common.ui.theme.selectedAppColors
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.pref.AppTheme as AppThemePreference

@OptIn(ExperimentalTestApi::class)
internal class AppColorsTest : FreeSpec(
    {
        "4テーマのアクセントはコバルトブルー系でSwitchのON色に必要な彩度とコントラストを持つ" {
            fun hsv(color: Color): FloatArray {
                val argb = color.toArgb()
                return java.awt.Color.RGBtoHSB(argb ushr 16 and 255, argb ushr 8 and 255, argb and 255, null)
            }

            fun contrast(a: Color, b: Color): Float {
                val x = a.luminance()
                val y = b.luminance()
                return (maxOf(x, y) + .05f) / (minOf(x, y) + .05f)
            }
            for (colors in listOf(
                AppColorsLightHighContrast,
                AppColorsDarkHighContrast,
                AppColorsLightChic,
                AppColorsDarkChic,
            )) {
                val scheme = colors.materialColorScheme()
                val accentColors = listOf(
                    colors.fgAccent,
                    colors.fgInverseAccent,
                    colors.bgAccentSubtle,
                    colors.bgAccent,
                    scheme.primaryFixed,
                    scheme.primaryFixedDim,
                )
                for (color in accentColors) {
                    val (hue, saturation) = hsv(color)
                    if (saturation > .01f) (hue * 360f in 205f..215f) shouldBe true
                }
                val secondaryColors = listOf(
                    colors.fgAccentSecondary,
                    colors.bgAccentSecondary,
                    colors.bgAccentSecondarySubtle,
                    scheme.secondaryFixed,
                    scheme.secondaryFixedDim,
                )
                for (color in secondaryColors) {
                    val (hue, saturation) = hsv(color)
                    if (saturation > .01f) (hue * 360f in 20f..35f) shouldBe true
                }
                (contrast(colors.fgAccentSecondary, colors.bgMain) >= 4.5f) shouldBe true
                (contrast(colors.fgAccentSecondary, colors.bgAccentSecondary) >= 4.5f) shouldBe true
                (contrast(scheme.secondaryContainer, scheme.onSecondaryContainer) >= 4.5f) shouldBe true
                (contrast(scheme.secondaryFixedDim, scheme.onSecondaryFixed) >= 4.5f) shouldBe true
                (hsv(colors.fgAccent)[1] >= .5f) shouldBe true
                (contrast(colors.fgAccent, colors.bgMain) >= 4.5f) shouldBe true
                (contrast(colors.fgAccent, colors.bgAccent) >= 4.5f) shouldBe true
                (contrast(colors.fgInverseAccent, colors.fgMain) >= 4.5f) shouldBe true
                (contrast(scheme.primaryFixedDim, scheme.onPrimaryFixed) >= 4.5f) shouldBe true
            }
        }
        "4テーマのSwitchはON時にアクセント色を描画しOFF時には使用しない" {
            for (colors in listOf(
                AppColorsLightHighContrast,
                AppColorsDarkHighContrast,
                AppColorsLightChic,
                AppColorsDarkChic,
            )) {
                val checked = mutableStateOf(false)
                runSkikoComposeUiTest(size = Size(160f, 100f)) {
                    setContent {
                        AppTheme(colors) {
                            Box(Modifier.fillMaxSize().background(colors.bgMain)) {
                                Switch(
                                    checked.value,
                                    onCheckedChange = { checked.value = it },
                                    modifier = Modifier.testTag("theme-switch"),
                                )
                            }
                        }
                    }
                    fun accentPixels(): Int {
                        val pixels = onNodeWithTag("theme-switch").captureToImage().toPixelMap()
                        return (0 until pixels.height).sumOf { y ->
                            (0 until pixels.width).count { x -> pixels[x, y].toArgb() == colors.fgAccent.toArgb() }
                        }
                    }
                    accentPixels() shouldBe 0
                    runOnIdle { checked.value = true }
                    waitForIdle()
                    (accentPixels() > 50) shouldBe true
                }
            }
        }
        "4テーマのコンテナ背景は用途に依存しない5段階の明度を持つ" {
            for (colors in listOf(
                AppColorsLightHighContrast,
                AppColorsDarkHighContrast,
                AppColorsLightChic,
                AppColorsDarkChic,
            )) {
                val containers = colors.bgSurfaceContainers
                containers.size shouldBe 5
                containers.toSet().size shouldBe 5
                containers.all { it.alpha == 1f } shouldBe true
                containers.asList().zipWithNext().all { (a, b) ->
                    if (colors.isDark) a.luminance() < b.luminance() else a.luminance() > b.luminance()
                } shouldBe true
                val scheme = colors.materialColorScheme()
                listOf(
                    scheme.surfaceContainerLowest, scheme.surfaceContainerLow, scheme.surfaceContainer,
                    scheme.surfaceContainerHigh, scheme.surfaceContainerHighest,
                ) shouldBe containers.toList()
                (scheme.surfaceBright.luminance() >= scheme.surface.luminance()) shouldBe true
                (scheme.surfaceDim.luminance() <= scheme.surface.luminance()) shouldBe true
                scheme.surfaceVariant shouldBe containers[3]
            }
        }
        "Fixed配色は同一系統の明暗で共有し、FixedDimとVariantの強調度を区別する" {
            for ((light, dark) in listOf(
                AppColorsLightHighContrast to AppColorsDarkHighContrast,
                AppColorsLightChic to AppColorsDarkChic,
            )) {
                light.isDark shouldBe false
                dark.isDark shouldBe true
                (light.fixed === dark.fixed) shouldBe true
                for (colors in listOf(light, dark)) {
                    val fixed = colors.fixed
                    val scheme = colors.materialColorScheme()
                    fixed.fgAccents.size shouldBe 2
                    fixed.fgAccentSecondaries.size shouldBe 2
                    fixed.fgTertiaries.size shouldBe 2
                    scheme.primaryFixed shouldBe fixed.fgAccents[0]
                    scheme.primaryFixedDim shouldBe fixed.fgAccents[1]
                    scheme.onPrimaryFixed shouldBe fixed.bgAccent
                    scheme.onPrimaryFixedVariant shouldBe fixed.bgAccentVariant
                    scheme.secondaryFixed shouldBe fixed.fgAccentSecondaries[0]
                    scheme.secondaryFixedDim shouldBe fixed.fgAccentSecondaries[1]
                    scheme.onSecondaryFixed shouldBe fixed.bgAccentSecondary
                    scheme.onSecondaryFixedVariant shouldBe fixed.bgAccentSecondaryVariant
                    scheme.tertiaryFixed shouldBe fixed.fgTertiaries[0]
                    scheme.tertiaryFixedDim shouldBe fixed.fgTertiaries[1]
                    scheme.onTertiaryFixed shouldBe fixed.bgTertiary
                    scheme.onTertiaryFixedVariant shouldBe fixed.bgTertiaryVariant
                    scheme.tertiaryContainer shouldBe colors.bgDestinationSubtle
                    for ((backgrounds, on, variant) in listOf(
                        Triple(fixed.fgAccents, fixed.bgAccent, fixed.bgAccentVariant),
                        Triple(fixed.fgAccentSecondaries, fixed.bgAccentSecondary, fixed.bgAccentSecondaryVariant),
                        Triple(fixed.fgTertiaries, fixed.bgTertiary, fixed.bgTertiaryVariant),
                    )) {
                        (backgrounds[0].luminance() > backgrounds[1].luminance()) shouldBe true
                        (on.luminance() > variant.luminance()) shouldBe true
                        for (background in backgrounds) {
                            for (foreground in listOf(on, variant)) {
                                background.alpha shouldBe 1f
                                foreground.alpha shouldBe 1f
                                val a = background.luminance()
                                val b = foreground.luminance()
                                ((maxOf(a, b) + .05f) / (minOf(a, b) + .05f) >= 4.5f) shouldBe true
                            }
                        }
                    }
                }
            }
            val high = AppColorsLightHighContrast.fixed
            val chic = AppColorsLightChic.fixed
            (high.fgAccents.toList() != chic.fgAccents.toList()) shouldBe true
            fun saturation(color: Color): Float {
                val max = maxOf(color.red, color.green, color.blue)
                val min = minOf(color.red, color.green, color.blue)
                return if (max == 0f) 0f else (max - min) / max
            }
            for ((highColors, chicColors) in listOf(
                high.fgAccents to chic.fgAccents,
                high.fgAccentSecondaries to chic.fgAccentSecondaries,
                high.fgTertiaries to chic.fgTertiaries,
            )) {
                for (i in 0..1) (saturation(chicColors[i]) < saturation(highColors[i])) shouldBe true
            }
        }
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
                        scheme.surfaceContainerHigh shouldBe colors.bgSurfaceContainers[3]
                        scheme.errorContainer shouldBe colors.bgErrorSubtle
                        scheme.primary shouldBe colors.fgAccent
                        scheme.onPrimary shouldBe colors.bgAccent
                        scheme.secondary shouldBe colors.fgAccentSecondary
                        scheme.onSecondary shouldBe colors.bgAccentSecondary
                        scheme.tertiary shouldBe colors.fgDestination
                        scheme.onTertiary shouldBe colors.bgDestination
                        scheme.error shouldBe colors.fgError
                        scheme.onError shouldBe colors.bgError
                        scheme.inversePrimary shouldBe colors.fgInverseAccent
                        scheme.primaryContainer shouldBe colors.bgAccentSubtle
                        scheme.secondaryContainer shouldBe colors.bgAccentSecondarySubtle
                        Box(Modifier.fillMaxSize().background(colors.bgMain).testTag("theme-preview")) {
                            PreviewViewport(image) {}
                        }
                    }
                }
                for ((theme, colors) in listOf(
                    AppThemePreference.Light to AppColorsLightHighContrast,
                    AppThemePreference.Dark to AppColorsDarkHighContrast,
                    AppThemePreference.Chic to AppColorsDarkChic,
                    AppThemePreference.LightChic to AppColorsLightChic,
                )) {
                    runOnIdle { pref.theme.set(theme) }
                    waitForIdle()
                    val pixels = onNodeWithTag("theme-preview").captureToImage().toPixelMap()
                    pixels[4, 4] shouldBe colors.bgPreviewTile2
                    pixels[16, 4] shouldBe colors.bgPreviewTile1
                }
            }
        }
    },
)
