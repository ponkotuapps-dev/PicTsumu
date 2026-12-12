@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.bulk_cell_settings
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.cell_settings
import dev.ponkotuapps.picTsumu.common.resources.cell_settings_default
import dev.ponkotuapps.picTsumu.common.resources.cell_vertical_align
import dev.ponkotuapps.picTsumu.common.resources.image
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.output_layout
import dev.ponkotuapps.picTsumu.common.ui.dialog.BulkCellSettingsDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.CellSettingsDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.OutputLayoutDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.ScrollableSettingsDialog
import dev.ponkotuapps.picTsumu.common.ui.preference.LocalPreferencePanelWidth
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsDarkChic
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsDarkHighContrast
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightChic
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightHighContrast
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import dev.ponkotuapps.picTsumu.common.ui.theme.materialColorScheme
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.math.abs
import dev.ponkotuapps.picTsumu.common.pref.AppTheme as AppThemePreference

@OptIn(ExperimentalTestApi::class)
internal class ScrollIndicatorUiTest : FreeSpec(
    {
        "スクロールインジケーターはスクロール量に応じて移動し、収まる内容では表示しない" {
            for (rows in listOf(2, 20)) {
                val state = ScrollState(0)
                val colors = AppColorsLightHighContrast
                val scheme = colors.materialColorScheme()
                runComposeUiTest {
                    setContent {
                        AppTheme(colors) {
                            Box(Modifier.size(240.dp, 200.dp).background(scheme.surface).testTag("indicator-root")) {
                                Column(Modifier.fillMaxSize().dragVerticalScroll(state).testTag("indicator-scroll")) {
                                    repeat(rows) { Text("Row $it", Modifier.height(40.dp)) }
                                }
                            }
                        }
                    }
                    val root = onNodeWithTag("indicator-root")
                    fun pixel(y: Int): Color {
                        val pixels = root.captureToImage().toPixelMap()
                        return pixels[pixels.width - 4, y]
                    }

                    fun near(a: Color, b: Color) =
                        abs(a.red - b.red) < .03f && abs(a.green - b.green) < .03f && abs(a.blue - b.blue) < .03f

                    val expected = colors.fgBorder.copy(alpha = .5f).compositeOver(scheme.surface)
                    near(pixel(12), if (rows == 20) expected else scheme.surface) shouldBe true
                    if (rows == 20) {
                        onNodeWithTag("indicator-scroll").performMouseInput {
                            moveTo(Offset(center.x, height * .8f))
                            press()
                            moveTo(Offset(center.x, height * .2f), delayMillis = 200)
                            release()
                        }
                        runOnIdle { (state.value > 0) shouldBe true }
                        near(pixel(12), scheme.surface) shouldBe true
                        val thumbTop = 2 + ((200 - 4 - 49) * state.value / state.maxValue)
                        near(pixel(thumbTop + 10), expected) shouldBe true
                    }
                }
            }
        }
        "表は溢れる軸だけにインジケーターを表示し、縦横のスクロール位置に追従する" {
            for ((columns, rows) in listOf(1 to 1, 12 to 1, 1 to 12, 12 to 12)) {
                val table = ProjectTable(
                    0,
                    columns,
                    rows,
                    listOf(
                        ProjectTable.Cell(0, 0, "/first"),
                        ProjectTable.Cell(columns - 1, rows - 1, "/last"),
                    ).distinctBy { it.x to it.y },
                    emptyList(),
                )
                val state = PicTsumuUiState(table)
                val pref = AppPref(PrefStoreMock()).also { it.theme.set(AppThemePreference.Light) }
                val colors = AppColorsLightHighContrast
                val scheme = colors.materialColorScheme()
                val expected = scheme.onSurfaceVariant.copy(alpha = .6f).compositeOver(scheme.surface)
                fun near(a: Color, b: Color) =
                    abs(a.red - b.red) < .03f && abs(a.green - b.green) < .03f && abs(a.blue - b.blue) < .03f
                try {
                    runComposeUiTest {
                        setContent {
                            Box(Modifier.size(400.dp, 500.dp)) {
                                TestPicTsumuScreen(
                                    state = state,
                                    preferences = pref,
                                    onChooseImage = { _, _ -> },
                                )
                            }
                        }
                        val viewport = onNodeWithTag("table-scroll-indicators")
                        val list = onNodeWithTag("table-viewport")
                        val before = viewport.captureToImage().toPixelMap()
                        near(before[before.width - 4, 12], if (rows > 1) expected else scheme.surface) shouldBe true
                        near(before[12, before.height - 4], if (columns > 1) expected else scheme.surface) shouldBe true
                        if (columns > 1) {
                            repeat(8) {
                                list.performMouseInput {
                                    moveTo(Offset(width * .9f, center.y))
                                    press()
                                    moveTo(Offset(width * .1f, center.y), delayMillis = 200)
                                    release()
                                }
                            }
                        }
                        if (rows > 1) list.performScrollToIndex(rows + 1)
                        val after = viewport.captureToImage().toPixelMap()
                        near(after[after.width - 4, 12], scheme.surface) shouldBe true
                        near(after[12, after.height - 4], scheme.surface) shouldBe true
                        near(
                            after[after.width - 4, after.height - 20],
                            if (rows > 1) expected else scheme.surface,
                        ) shouldBe
                            true
                        near(
                            after[after.width - 12, after.height - 4], if (columns > 1) expected else scheme.surface,
                        ) shouldBe
                            true
                    }
                } finally {
                    runBlocking { state.closeQueue() }
                }
            }
        }
        "セル設定・新しい画像の既定値・全体レイアウト・一括設定のダイアログをドラッグでスクロールできる" {
            for (dialog in listOf("cell", "defaults", "layout", "bulk")) {
                runSkikoComposeUiTest(size = Size(640f, 420f)) {
                    setContent {
                        MaterialTheme {
                            when (dialog) {
                                "cell" -> CellSettingsDialog(
                                    ProjectTable.Cell(0, 0, "/a"),
                                    ImageBitmap(20, 20),
                                    enabled = true,
                                    onDismiss = {},
                                    onConfirm = {},
                                )

                                "defaults" -> CellSettingsDialog(
                                    ProjectTable.Cell(0, 0, "/defaults"),
                                    null,
                                    showImage = false,
                                    enabled = true,
                                    onDismiss = {},
                                    onConfirm = {},
                                )

                                "layout" -> OutputLayoutDialog(
                                    ProjectTable(0, 1, 1, emptyList(), emptyList()),
                                    true,
                                    {},
                                    onConfirm = { _, _, _ -> },
                                )

                                else -> BulkCellSettingsDialog(2, true, {}, {})
                            }
                        }
                    }
                    val scroll = onNodeWithTag(
                        when (dialog) {
                            "cell", "defaults" -> "cell-settings-scroll"
                            "layout" -> "output-layout-scroll"
                            else -> "bulk-cell-settings-scroll"
                        },
                    )
                    val title = onNode(
                        hasText(
                            getString(
                                when (dialog) {
                                    "cell" -> Res.string.cell_settings
                                    "defaults" -> Res.string.cell_settings_default
                                    "layout" -> Res.string.output_layout
                                    else -> Res.string.bulk_cell_settings
                                },
                            ),
                        ) and hasAnyAncestor(
                            hasTestTag(
                                when (dialog) {
                                    "cell", "defaults" -> "cell-settings-scroll"
                                    "layout" -> "output-layout-scroll"
                                    else -> "bulk-cell-settings-scroll"
                                },
                            ),
                        ),
                    )
                    title.assertIsDisplayed()
                    val footer = onNodeWithTag("scrollable-settings-footer")
                    val footerBoundsBefore = footer.fetchSemanticsNode().boundsInRoot
                    val surfaceBounds = onNodeWithTag("scrollable-settings-dialog").fetchSemanticsNode().boundsInRoot
                    val scrollBounds = scroll.fetchSemanticsNode().boundsInRoot
                    scrollBounds.left shouldBe surfaceBounds.left
                    scrollBounds.right shouldBe surfaceBounds.right
                    scrollBounds.top shouldBe surfaceBounds.top
                    fun position() =
                        scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
                    (
                        scroll.fetchSemanticsNode().config[
                            SemanticsProperties.VerticalScrollAxisRange
                        ].maxValue() > 0f
                        ) shouldBe
                        true
                    val before = position()
                    if (dialog == "cell") {
                        // サムネイルからの単一ポインタードラッグも親に渡す。
                        onNodeWithContentDescription(getString(Res.string.image)).performMouseInput {
                            moveTo(Offset(center.x, height * .8f))
                            press()
                            moveTo(Offset(center.x, height * .2f), delayMillis = 200)
                            release()
                        }
                    } else {
                        scroll.performMouseInput {
                            moveTo(Offset(width * .99f, height * .8f))
                            press()
                            moveTo(Offset(width * .99f, height * .2f), delayMillis = 200)
                            release()
                        }
                    }
                    (position() > before) shouldBe true
                    scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 10000f) }
                    title.assertIsNotDisplayed()
                    footer.fetchSemanticsNode().boundsInRoot shouldBe footerBoundsBefore
                    onNodeWithText(getString(Res.string.cancel)).assertIsDisplayed()
                }
            }
        }
        "セル設定のスクロールインジケーターは入力欄ではなくダイアログの外周に重なる" {
            for (colors in listOf(
                AppColorsLightHighContrast,
                AppColorsDarkHighContrast,
                AppColorsDarkChic,
                AppColorsLightChic,
            )) {
                val scheme = colors.materialColorScheme()
                runSkikoComposeUiTest(size = Size(600f, 480f)) {
                    setContent {
                        AppTheme(colors) {
                            CellSettingsDialog(
                                ProjectTable.Cell(0, 0, "/a"),
                                ImageBitmap(20, 20),
                                enabled = true,
                                onDismiss = {},
                                onConfirm = {},
                            )
                        }
                    }
                    val dialog = onNodeWithTag("scrollable-settings-dialog")
                    val scroll = onNodeWithTag("cell-settings-scroll")
                    val surfaceBounds = dialog.fetchSemanticsNode().boundsInRoot
                    val scrollBounds = scroll.fetchSemanticsNode().boundsInRoot
                    scrollBounds.left shouldBe surfaceBounds.left
                    scrollBounds.right shouldBe surfaceBounds.right
                    val thumbY = (scrollBounds.top - surfaceBounds.top).toInt() + 28
                    val background = scheme.surfaceContainerHigh
                    val expected = colors.fgBorder.copy(alpha = .5f).compositeOver(background)
                    fun near(a: Color, b: Color) =
                        abs(a.red - b.red) < .03f && abs(a.green - b.green) < .03f && abs(a.blue - b.blue) < .03f

                    val before = dialog.captureToImage().toPixelMap()
                    near(before[before.width - 4, thumbY], expected) shouldBe true
                    near(before[before.width - 28, thumbY], background) shouldBe true
                    val topField = onNodeWithText(getString(Res.string.cell_vertical_align))
                    topField.performScrollTo()
                    val fieldBounds = topField.fetchSemanticsNode().boundsInRoot
                    (fieldBounds.left - surfaceBounds.left >= 23f) shouldBe true
                    (surfaceBounds.right - fieldBounds.right >= 23f) shouldBe true
                    onNodeWithText(getString(Res.string.cancel)).assertIsDisplayed()
                    onNodeWithText(getString(Res.string.ok)).assertIsDisplayed()
                }
            }
        }
        "フッターがnullならFlowRowも固定領域も作らない" {
            runSkikoComposeUiTest(size = Size(320f, 320f)) {
                setContent {
                    MaterialTheme {
                        ScrollableSettingsDialog(onDismissRequest = {}, scrollTag = "no-footer-scroll", footer = null) {
                            repeat(20) { Text("Row $it", Modifier.height(40.dp)) }
                        }
                    }
                }
                onNodeWithTag("scrollable-settings-footer").assertDoesNotExist()
                val surface = onNodeWithTag("scrollable-settings-dialog").fetchSemanticsNode().boundsInRoot
                val scroll = onNodeWithTag("no-footer-scroll").fetchSemanticsNode().boundsInRoot
                scroll shouldBe surface
            }
        }
        "設定ダイアログはスクロール内容全体にのみ利用可能幅を提供する" {
            for (size in listOf(Size(320f, 480f), Size(800f, 640f))) {
                runSkikoComposeUiTest(size = size) {
                    setContent {
                        MaterialTheme {
                            ScrollableSettingsDialog(
                                onDismissRequest = {},
                                scrollTag = "settings-panel-scroll",
                                footer = {
                                    Text("Footer panel: ${LocalPreferencePanelWidth.current.value.isFinite()}")
                                },
                                content = {
                                    Text("Body panel: ${LocalPreferencePanelWidth.current.value.isFinite()}")
                                    Text("Second row: ${LocalPreferencePanelWidth.current.value.isFinite()}")
                                },
                            )
                        }
                    }
                    onNodeWithText("Body panel: true").assertIsDisplayed()
                    onNodeWithText("Second row: true").assertIsDisplayed()
                    onNodeWithText("Footer panel: false").assertIsDisplayed()
                }
            }
        }
    },
)
