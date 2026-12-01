package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.AppVersion
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.*
import dev.ponkotuapps.picTsumu.common.ui.settings.DesktopAppearanceSettings
import dev.ponkotuapps.picTsumu.common.ui.settings.SettingsScreen
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import org.jetbrains.compose.resources.getString
import kotlin.math.abs

@OptIn(ExperimentalTestApi::class)
class SettingsSectionsUiTest : FreeSpec({
    "設定項目は5つの見出しの下に順序どおり配置し、狭い画面でも操作できる" {
        val pref = AppPref(PrefStoreMock())
        val headings = listOf(Res.string.settings_about, Res.string.settings_ui, Res.string.settings_performance,
            Res.string.settings_maintenance, Res.string.settings_usage_statistics).map { getString(it) }
        val labels = listOf(Res.string.oss_title, Res.string.pref_language, Res.string.pref_ui_scale, Res.string.pref_theme,
            Res.string.pref_preview_max_pixels, Res.string.pref_temporary_data, Res.string.failure_history).map { getString(it) }
        val version = getString(Res.string.settings_version, AppVersion.versionName)
        val stats = getString(Res.string.pref_usage_statistics)
        for (size in listOf(Size(800f, 1200f), Size(320f, 480f))) {
            var oss = 0
            var history = 0
            var refreshed = 0
            runSkikoComposeUiTest(size = size) {
                setContent {
                    MaterialTheme {
                        SettingsScreen(pref, enabled = true, onFailureHistory = { history++ }, temporaryWorkBytes = 1234,
                            onRefreshTemporaryWork = { refreshed++ }, onClearTemporaryWork = {},
                            platformSettings = { Text("Permission control") },
                            appearanceSettings = { DesktopAppearanceSettings(pref, it) }, onOssInfo = { oss++ })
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
                    val order = listOf(headings[0], version, labels[0], headings[1], labels[1], labels[2], labels[3],
                        headings[2], labels[4], headings[3], labels[5], "Permission control", headings[4], labels[6], stats)
                    val positions = order.map { onNodeWithText(it).fetchSemanticsNode().positionInRoot.y }
                    positions.zipWithNext().all { (a, b) -> a < b } shouldBe true
                }
                onNodeWithText(version).performScrollTo().assertIsDisplayed()
                onNodeWithText(labels[0]).performScrollTo().performClick()
                onNodeWithText(labels[6]).performScrollTo().performClick()
                val send = onNodeWithContentDescription(stats)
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
})
