@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.intl.Locale
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.archive_export
import dev.ponkotuapps.picTsumu.common.resources.archive_export_description
import dev.ponkotuapps.picTsumu.common.resources.archive_import
import dev.ponkotuapps.picTsumu.common.resources.archive_import_description
import dev.ponkotuapps.picTsumu.common.resources.archive_section
import dev.ponkotuapps.picTsumu.common.resources.help_developer_site
import dev.ponkotuapps.picTsumu.common.resources.help_embedded
import dev.ponkotuapps.picTsumu.common.resources.help_official_site
import dev.ponkotuapps.picTsumu.common.resources.help_online
import dev.ponkotuapps.picTsumu.common.resources.help_section
import dev.ponkotuapps.picTsumu.common.test.testDispatchers
import dev.ponkotuapps.picTsumu.common.ui.advanced.AdvancedScreen
import dev.ponkotuapps.picTsumu.common.ui.progress.WindowProgressKind
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import org.jetbrains.compose.resources.getString
import kotlin.math.abs

@OptIn(ExperimentalTestApi::class)
internal class AdvancedPreferencesUiTest : FreeSpec(
    {
        "特殊タブの設定行は幅を制限し、処理中はアーカイブ操作を無効にする" {
            var enabled by mutableStateOf(true)
            var exports = 0
            var imports = 0
            var embedded = 0
            val opened = mutableListOf<String>()
            runSkikoComposeUiTest(size = Size(800f, 750f)) {
                setContent {
                    val scope = rememberCoroutineScope()
                    val controller = remember(scope) {
                        PicTsumuController(
                            uiState = PicTsumuUiState(queueScope = scope),
                            preferences = AppPref(PrefStoreMock()),
                            dispatchers = testDispatchers,
                            dialogContext = scope.coroutineContext,

                            createTableController = { mockk() },
                            createSaveController = { mockk() },
                            createSettingsController = { mockk() },
                            createAdvancedController = {
                                TestAdvancedController(
                                    it,
                                    export = { exports++ },
                                    importAction = { imports++ },
                                    onEmbeddedHelpUri = {
                                        embedded++
                                        "file:///help/index.html?la={lang}&theme={theme}"
                                    },
                                )
                            },
                            createDialogController = { mockk() },
                            createOperationController = { TestOperationController(it) },
                            launchBrowser = { opened.add(it) },
                            onDialogFailure = {},
                        )
                    }
                    MaterialTheme {
                        AdvancedScreen(
                            controller.advancedController,
                            windowProgressKind = if (enabled) null else WindowProgressKind.ARCHIVE_IMPORT,
                        )
                    }
                }
                val viewport = onNodeWithTag("advanced-scroll").fetchSemanticsNode().boundsInRoot
                val content = onNodeWithTag("advanced-content").fetchSemanticsNode().boundsInRoot
                (abs(content.width - 500f) <= 1f) shouldBe true
                (abs(content.center.x - viewport.center.x) <= 1f) shouldBe true
                val helpSection = onNodeWithText(getString(Res.string.help_section))
                val archiveSection = onNodeWithText(getString(Res.string.archive_section))
                val embeddedHelp = onNodeWithText(getString(Res.string.help_embedded))
                val onlineHelp = onNodeWithText(getString(Res.string.help_online))
                val officialSite = onNodeWithText(getString(Res.string.help_official_site))
                val developerSite = onNodeWithText(getString(Res.string.help_developer_site))
                val helpTop = helpSection.fetchSemanticsNode().boundsInRoot.top
                val archiveTop = archiveSection.fetchSemanticsNode().boundsInRoot.top
                (helpTop < archiveTop) shouldBe true
                embeddedHelp.assertIsDisplayed().performClick()
                onlineHelp.assertIsDisplayed().performClick()
                officialSite.assertIsDisplayed().performClick()
                developerSite.assertIsDisplayed().performClick()
                runOnIdle {
                    embedded shouldBe 1
                    val language = if (Locale.current.language == "ja") "ja" else "en"
                    opened shouldBe listOf(
                        "file:///help/index.html?la=$language&theme=system",
                        "https://pictsumu.ponkotuapps.dev/help/?la=$language&theme=system",
                        "https://pictsumu.ponkotuapps.dev/",
                        "https://ponkotuapps.dev/",
                    )
                }
                val export = onNodeWithText(getString(Res.string.archive_export))
                val import = onNodeWithText(getString(Res.string.archive_import))
                onNodeWithText(getString(Res.string.archive_export_description)).assertIsDisplayed()
                onNodeWithText(getString(Res.string.archive_import_description)).assertIsDisplayed()
                export.performClick()
                import.performClick()
                runOnIdle {
                    exports shouldBe 1
                    imports shouldBe 1
                    enabled = false
                }
                embeddedHelp.assertIsNotEnabled()
                onlineHelp.assertIsNotEnabled()
                officialSite.assertIsNotEnabled()
                developerSite.assertIsNotEnabled()
                export.performClick()
                import.performClick()
                runOnIdle {
                    exports shouldBe 1
                    imports shouldBe 1
                    embedded shouldBe 1
                    opened.size shouldBe 4
                }
            }
        }
    },
)
