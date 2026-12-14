@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.AppVersion
import dev.ponkotuapps.picTsumu.common.pref.AppLanguage
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.DesktopUiScale
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.close
import dev.ponkotuapps.picTsumu.common.resources.failure_history
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.oss_empty
import dev.ponkotuapps.picTsumu.common.resources.oss_title
import dev.ponkotuapps.picTsumu.common.resources.pref_language
import dev.ponkotuapps.picTsumu.common.resources.pref_language_japanese
import dev.ponkotuapps.picTsumu.common.resources.pref_preview_max_pixels
import dev.ponkotuapps.picTsumu.common.resources.pref_theme
import dev.ponkotuapps.picTsumu.common.resources.pref_theme_chic
import dev.ponkotuapps.picTsumu.common.resources.pref_theme_dark
import dev.ponkotuapps.picTsumu.common.resources.pref_theme_light_chic
import dev.ponkotuapps.picTsumu.common.resources.pref_ui_scale
import dev.ponkotuapps.picTsumu.common.resources.pref_usage_statistics
import dev.ponkotuapps.picTsumu.common.resources.settings_about
import dev.ponkotuapps.picTsumu.common.resources.settings_maintenance
import dev.ponkotuapps.picTsumu.common.resources.settings_performance
import dev.ponkotuapps.picTsumu.common.resources.settings_ui
import dev.ponkotuapps.picTsumu.common.resources.settings_usage_statistics
import dev.ponkotuapps.picTsumu.common.resources.settings_version
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_clear
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_description
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_size
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceAction
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceDescription
import dev.ponkotuapps.picTsumu.common.ui.settings.DesktopAppearanceSettings
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsDarkChic
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsDarkHighContrast
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightChic
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightHighContrast
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import dev.ponkotuapps.picTsumu.common.ui.theme.materialColorScheme
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import org.jetbrains.compose.resources.getString
import java.util.Locale
import kotlin.math.abs
import dev.ponkotuapps.picTsumu.common.pref.AppTheme as AppThemePreference

@OptIn(ExperimentalTestApi::class)
internal class SettingsSectionsUiTest : FreeSpec({
    "設定項目は5つの見出しの下に順序どおり配置し、狭い画面でも操作できる" {
        val pref = AppPref(PrefStoreMock())
        val headings = listOf(
            Res.string.settings_about,
            Res.string.settings_ui,
            Res.string.settings_performance,
            Res.string.settings_maintenance,
            Res.string.settings_usage_statistics
        ).map { getString(it) }
        val labels = listOf(
            Res.string.oss_title, Res.string.pref_language, Res.string.pref_ui_scale, Res.string.pref_theme,
            Res.string.pref_preview_max_pixels
        ).map { getString(it) } +
            listOf(getString(Res.string.temporary_work_size, "1234 B"), getString(Res.string.failure_history))
        val version = getString(Res.string.settings_version, AppVersion.versionCode.toString())
        val stats = getString(Res.string.pref_usage_statistics)
        for (size in listOf(Size(800f, 1200f), Size(320f, 480f))) {
            pref.language.set(AppLanguage.System)
            pref.theme.set(AppThemePreference.System)
            pref.desktopUiScale.set(DesktopUiScale.entries.first { it.percent == null })
            var oss = 0
            var history = 0
            var refreshed = 0
            var permissionActions = 0
            runSkikoComposeUiTest(size = size) {
                setContent {
                    WithTestDispatchers {
                        MaterialTheme {
                            TestSettingsScreen(
                                preferences = pref,
                                onFailureHistory = { history++ },
                                temporaryWorkBytes = 1234,
                                loadOssInfo = {
                                    oss++
                                    emptyList()
                                },
                                onRefreshTemporaryWork = { refreshed++ },
                                onClearTemporaryWork = {},
                                platformSettings = { enabled ->
                                    PreferenceDescription("Permission control")
                                    PreferenceAction(
                                        title = "Permission action",
                                        enabled = enabled,
                                        onClick = { permissionActions++ },
                                    )
                                },
                                appearanceSettings = { DesktopAppearanceSettings(pref, it) },
                            )
                        }
                    }
                }
                val scrollBounds = onNodeWithTag("settings-scroll").fetchSemanticsNode().boundsInRoot
                val contentBounds = onNodeWithTag("settings-content").fetchSemanticsNode().boundsInRoot
                (abs(contentBounds.width - minOf(scrollBounds.width, 500f)) <= 1f) shouldBe true
                (abs(contentBounds.center.x - scrollBounds.center.x) <= 1f) shouldBe true
                val headingNodes = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
                    .fetchSemanticsNodes()
                headingNodes.map { it.config[SemanticsProperties.Text].single().text } shouldBe headings
                if (size.width > 320f) {
                    val order = listOf(
                        headings[0], version, labels[0], headings[1], labels[1], labels[2], labels[3],
                        headings[2], labels[4], headings[3], labels[5], "Permission control", "Permission action",
                        headings[4], labels[6], stats
                    )
                    val positions = order.map { onNodeWithText(it).fetchSemanticsNode().positionInRoot.y }
                    positions.zipWithNext().all { (a, b) -> a < b } shouldBe true
                }
                val permissionLeft = onNodeWithText("Permission control").performScrollTo()
                    .fetchSemanticsNode().boundsInRoot.left
                val versionLeft = onNodeWithText(version).performScrollTo().fetchSemanticsNode().boundsInRoot.left
                (abs(permissionLeft - versionLeft) <= 1f) shouldBe true
                val permissionAction = onNodeWithText("Permission action")
                permissionAction.performScrollTo().assertIsEnabled().performClick()
                runOnIdle { permissionActions shouldBe 1 }
                // 画面に表示済みの現在値ではなく、Spinnerの項目から選択する。
                onNodeWithText(labels[1]).performScrollTo().performClick()
                onNode(
                    hasText(getString(Res.string.pref_language_japanese)) and hasAnyAncestor(isPopup())
                ).performClick()
                runOnIdle { pref.language.value shouldBe AppLanguage.Japanese }
                onNodeWithText(labels[2]).performScrollTo().performClick()
                onNode(hasText("200%") and hasAnyAncestor(isPopup())).performClick()
                runOnIdle { pref.desktopUiScale.value.percent shouldBe 200 }
                onNodeWithText(labels[3]).performScrollTo().performClick()
                onNode(hasText(getString(Res.string.pref_theme_dark)) and hasAnyAncestor(isPopup())).performClick()
                runOnIdle { pref.theme.value shouldBe AppThemePreference.Dark }
                onNodeWithText(labels[3]).performScrollTo().performClick()
                onNode(hasText(getString(Res.string.pref_theme_chic)) and hasAnyAncestor(isPopup())).performClick()
                runOnIdle { pref.theme.value shouldBe AppThemePreference.Chic }
                onNodeWithText(labels[3]).performScrollTo().performClick()
                onNode(
                    hasText(getString(Res.string.pref_theme_light_chic)) and hasAnyAncestor(isPopup())
                ).performClick()
                runOnIdle { pref.theme.value shouldBe AppThemePreference.LightChic }
                onNodeWithText(version).performScrollTo().assertIsDisplayed()
                onNodeWithText(labels[0]).performScrollTo().performClick()
                val emptyOssLabel = getString(Res.string.oss_empty)
                waitUntil(timeoutMillis = 10_000) {
                    onAllNodes(hasText(emptyOssLabel)).fetchSemanticsNodes().isNotEmpty()
                }
                onNodeWithText(emptyOssLabel).assertIsDisplayed()
                onNodeWithText(getString(Res.string.close)).performClick()
                onNodeWithText(labels[6]).performScrollTo().performClick()
                // 一時作業データ行自身をタップすると容量を更新する。
                val temporaryTitle = onNodeWithText(labels[5]).performScrollTo()
                val beforeRefresh = runOnIdle { refreshed }
                temporaryTitle.performClick()
                runOnIdle { refreshed shouldBe beforeRefresh + 1 }
                val description = getString(Res.string.temporary_work_description)
                description.contains('\n') shouldBe true
                onNodeWithText(description, substring = true).assertExists()
                onNodeWithTag("temporary-work-refresh-icon", useUnmergedTree = true).assertExists()
                val send = onNodeWithText(stats)
                send.performScrollTo().assertIsDisplayed()
                val before = pref.sendUsageStatistics.value
                send.performClick()
                runOnIdle {
                    oss shouldBe 1
                    history shouldBe 1
                    (refreshed > 0) shouldBe true
                    pref.sendUsageStatistics.value shouldBe !before
                }
            }
        }
    }
    "テーマの選択肢は表示言語のラベル順に並ぶ" {
        val previous = Locale.getDefault()
        try {
            for ((locale, language, expected) in listOf(
                Triple(
                    Locale.ENGLISH,
                    AppLanguage.English,
                    listOf("Dark high contrast", "Dark soft", "Light high contrast", "Light soft", "System default")
                ),
                Triple(
                    Locale.JAPANESE,
                    AppLanguage.Japanese,
                    listOf("システムに合わせる", "明るいソフト", "明るいハイコントラスト", "暗いソフト", "暗いハイコントラスト")
                ),
            )) {
                Locale.setDefault(locale)
                val pref = AppPref(PrefStoreMock())
                pref.language.set(language)
                pref.theme.set(AppThemePreference.LightChic)
                runSkikoComposeUiTest(size = Size(800f, 900f)) {
                    setContent {
                        WithTestDispatchers {
                            MaterialTheme {
                                TestSettingsScreen(
                                    preferences = pref,
                                    onFailureHistory = {},
                                    temporaryWorkBytes = 0,
                                    loadOssInfo = { emptyList() },
                                    onRefreshTemporaryWork = {},
                                    onClearTemporaryWork = {},
                                )
                            }
                        }
                    }
                    onNodeWithText(getString(Res.string.pref_theme)).performClick()
                    val positions = expected.map { label ->
                        onNode(hasText(label) and hasAnyAncestor(isPopup())).fetchSemanticsNode().positionInRoot.y
                    }
                    positions.zipWithNext().all { (a, b) -> a < b } shouldBe true
                    onNode(hasText(getString(Res.string.pref_theme_light_chic)) and hasAnyAncestor(isPopup()))
                        .assertIsSelected().performClick()
                    runOnIdle { pref.theme.value shouldBe AppThemePreference.LightChic }
                }
            }
        } finally {
            Locale.setDefault(previous)
        }
    }
    "画素数上限は幅320dpでも設定行から編集でき、端数は省略しない" {
        val pref = AppPref(PrefStoreMock())
        runSkikoComposeUiTest(size = Size(320f, 600f)) {
            setContent {
                WithTestDispatchers {
                    MaterialTheme {
                        TestSettingsScreen(
                            preferences = pref,
                            onFailureHistory = {},
                            temporaryWorkBytes = 0,
                            loadOssInfo = { emptyList() },
                            onRefreshTemporaryWork = {},
                            onClearTemporaryWork = {},
                        )
                    }
                }
            }
            val row = onNodeWithText(getString(Res.string.pref_preview_max_pixels)).performScrollTo()
            onNodeWithText("1.5M", useUnmergedTree = true).assertIsDisplayed()
            row.performClick()
            val input = onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
            val ok = onNode(hasText(getString(Res.string.ok)) and hasAnyAncestor(isDialog()))
            input.performTextReplacement("16777217")
            ok.assertIsNotEnabled()
            input.performTextReplacement("16777215")
            ok.assertIsEnabled().performClick()
            onNodeWithText("16777215", useUnmergedTree = true).assertIsDisplayed()
            runOnIdle { pref.previewMaxPixels.value shouldBe 16_777_215L }
            row.performClick()
            input.performTextReplacement("16777216")
            ok.assertIsEnabled().performClick()
            onNodeWithText("16Mi", useUnmergedTree = true).assertIsDisplayed()
            runOnIdle { pref.previewMaxPixels.value shouldBe 16_777_216L }
        }
    }
    "情報行と操作行はライト・ダークで同じ背景を持ち、操作ボタンに先頭アイコン、更新行にインラインアイコンがある" {
        for (colors in listOf(
            AppColorsLightHighContrast,
            AppColorsDarkHighContrast,
            AppColorsDarkChic,
            AppColorsLightChic
        )) {
            val scheme = colors.materialColorScheme()
            val pref = AppPref(PrefStoreMock())
            runSkikoComposeUiTest(size = Size(800f, 900f)) {
                setContent {
                    WithTestDispatchers {
                        AppTheme(colors) {
                            TestSettingsScreen(
                                preferences = pref,
                                onFailureHistory = {},
                                temporaryWorkBytes = 1234,
                                loadOssInfo = { emptyList() },
                                onRefreshTemporaryWork = {},
                                onClearTemporaryWork = {},
                            )
                        }
                    }
                }
                fun assertBackground(label: String, expected: Color) {
                    val node = onNodeWithText(label).performScrollTo()
                    val pixels = node.captureToImage().toPixelMap()
                    // The version label can end in a digit at the horizontal sampling position.
                    val actual = pixels[pixels.width - 6, 1]
                    (
                        abs(actual.red - expected.red) < .02f &&
                            abs(actual.green - expected.green) < .02f &&
                            abs(actual.blue - expected.blue) < .02f
                        ) shouldBe true
                }
                onAllNodesWithTag("preference-action-icon", useUnmergedTree = true).assertCountEquals(3)
                val version = getString(Res.string.settings_version, AppVersion.versionCode.toString())
                val temporary = getString(Res.string.temporary_work_size, "1234 B")
                for (label in listOf(version)) {
                    onNodeWithText(label).assert(!hasClickAction() and !hasAnyAncestor(hasClickAction()))
                    assertBackground(label, scheme.surface)
                }
                for (label in listOf(
                    Res.string.oss_title,
                    Res.string.temporary_work_clear, Res.string.failure_history
                ).map { getString(it) } + temporary) {
                    onNodeWithText(label).assert(hasClickAction() or hasAnyAncestor(hasClickAction()))
                    assertBackground(label, scheme.surface)
                }
            }
        }
    }
})
