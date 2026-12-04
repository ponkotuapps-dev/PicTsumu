package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.*
import dev.ponkotuapps.picTsumu.common.ui.save.PreviewViewport
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightHighContrast
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class PreviewReuseUiTest : FreeSpec({
    "プレビュー操作アイコンは文字サイズを拡大しても図柄・サイズが変わらない" {
        val fontScale = mutableStateOf(1f)
        val image = ImageBitmap(40, 20)
        runSkikoComposeUiTest(size = Size(320f, 240f)) {
            setContent {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale.value)) {
                    AppTheme(AppColorsLightHighContrast) { PreviewViewport(image) }
                }
            }
            val zoomOut = onNodeWithContentDescription(getString(Res.string.preview_zoom_out))
            val reset = onNodeWithContentDescription(getString(Res.string.preview_reset_zoom))
            val zoomIn = onNodeWithContentDescription(getString(Res.string.preview_zoom_in))
            val controls = listOf(zoomOut, reset, zoomIn)
            zoomOut.assertIsNotEnabled()
            reset.assertIsNotEnabled()
            zoomIn.assertIsEnabled()
            fun pixels(node: SemanticsNodeInteraction): List<Int> {
                val map = node.captureToImage().toPixelMap()
                return (0 until map.height).flatMap { y -> (0 until map.width).map { x -> map[x, y].toArgb() } }
            }
            val bounds = controls.map { it.fetchSemanticsNode().boundsInRoot }
            val before = controls.map(::pixels)
            runOnIdle { fontScale.value = 3f }
            controls.map { it.fetchSemanticsNode().boundsInRoot } shouldBe bounds
            controls.map(::pixels) shouldBe before
            zoomIn.performClick()
            zoomOut.assertIsEnabled()
            reset.assertIsEnabled()
            zoomOut.performClick()
            reset.assertIsNotEnabled()
            zoomIn.performClick()
            reset.performClick()
            zoomOut.assertIsNotEnabled()
            reset.assertIsNotEnabled()
        }
    }
    "表の処理中オーバーレイは位置を変えず入力を遮断し、保存タブ切替で生成済み画像を再利用する" {
        val table = ProjectTable(0, 3, 1, listOf(
            ProjectTable.Cell(0, 0, "/test/first.png", sourceSize = ProjectTable.SourceSize(20, 20)),
            ProjectTable.Cell(2, 0, "/test/last.png", sourceSize = ProjectTable.SourceSize(20, 20)),
        ), emptyList())
        val state = PicTsumuUiState(table, queueScope = CoroutineScope(Dispatchers.Default))
        val pref = AppPref(PrefStoreMock())
        val firstPreview = CompletableDeferred<Unit>()
        val width = mutableStateOf(600.dp)
        val height = mutableStateOf(500.dp)
        var requests = 0
        var picked = 0
        try {
            runComposeUiTest {
                setContent {
                    val snapshot by state.snapshot.collectAsState()
                    Box(Modifier.size(width.value, height.value)) {
                        TestPicTsumuApp(
                            state = state,
                            preferences = pref,
                            previewScreenSize = IntSize(1600, 900),
                            onChooseImage = { _, _ -> picked++ },
                            previewEnabled = true,
                            onPreview = { w, h ->
                                w shouldBe 1600
                                h shouldBe 900
                                state.enqueuePreview(
                                    state.table,
                                    w,
                                    h,
                                    pref.layoutOptions(),
                                    pref.previewMaxPixels.value,
                                ) {
                                    firstPreview.await()
                                    state.previewImage = ImageBitmap(40, 20)
                                }.also { if (it) requests++ }
                            },
                            previewImage = snapshot.previewImage,
                            previewLoading = snapshot.previewLoading,
                            previewError = snapshot.previewError,
                        )
                    }
                }
                val tableTab = onNodeWithContentDescription(getString(Res.string.table))
                val saveTab = onNodeWithContentDescription(getString(Res.string.save))
                val toolbar = onNodeWithTag("table-toolbar")
                val viewport = onNodeWithTag("table-viewport")
                val overlay = onNodeWithTag("table-busy-overlay")
                val processing = getString(Res.string.processing)
                val cell = onNodeWithContentDescription(getString(Res.string.cell_position, "1", "2") + ". " + getString(Res.string.choose_image))
                val originalToolbar = toolbar.fetchSemanticsNode().boundsInRoot
                val originalViewport = viewport.fetchSemanticsNode().boundsInRoot
                saveTab.performClick()
                waitUntil(timeoutMillis = 10_000) { state.busyReason == BusyReason.PREVIEW }
                tableTab.performClick()
                overlay.assertIsDisplayed()
                onNodeWithText(processing).assertIsDisplayed()
                toolbar.fetchSemanticsNode().boundsInRoot shouldBe originalToolbar
                viewport.fetchSemanticsNode().boundsInRoot shouldBe originalViewport
                val bounds = overlay.fetchSemanticsNode().boundsInRoot
                bounds.top shouldBe originalToolbar.top
                bounds.bottom shouldBe originalViewport.bottom
                cell.assertIsNotEnabled()
                cell.performMouseInput { click(center) }
                runOnIdle { picked shouldBe 0 }
                runOnIdle { state.reportPreviewProgress(20, 20) }
                onNodeWithText(getString(Res.string.processing_postprocess)).assertIsDisplayed()
                // 処理中でもタブ移動はでき、同じ仕事を再投入しない。
                saveTab.performClick()
                tableTab.performClick()
                runOnIdle { requests shouldBe 1 }
                firstPreview.complete(Unit)
                waitUntil(timeoutMillis = 10_000) { !state.isBusy }
                overlay.assertDoesNotExist()
                toolbar.fetchSemanticsNode().boundsInRoot shouldBe originalToolbar
                saveTab.performClick()
                onNodeWithContentDescription(getString(Res.string.preview)).assertIsDisplayed()
                tableTab.performClick()
                saveTab.performClick()
                onNodeWithContentDescription(getString(Res.string.preview)).assertIsDisplayed()
                runOnIdle { requests shouldBe 1 }
                // 名前とリビジョンだけの変更では描画不要。
                tableTab.performClick()
                runOnIdle {
                    state.replaceTable(state.table.copy(revision = 1, output = state.table.output.copy(nameTemplate = "new-name")))
                }
                saveTab.performClick()
                onNodeWithContentDescription(getString(Res.string.preview)).assertIsDisplayed()
                runOnIdle { requests shouldBe 1 }
                // 画素に影響する編集・空行設定・画素数上限変更は再生成するが、ウィンドウサイズ変更では再生成しない。
                tableTab.performClick()
                runOnIdle {
                    state.replaceTable(state.table.copy(revision = 2, output = state.table.output.copy(backgroundArgb = 0xff123456)))
                }
                saveTab.performClick()
                waitUntil(timeoutMillis = 10_000) { requests == 2 && !state.isBusy }
                val beforeResize = state.previewImage
                val zoomIn = onNodeWithContentDescription(getString(Res.string.preview_zoom_in))
                val reset = onNodeWithContentDescription(getString(Res.string.preview_reset_zoom))
                zoomIn.performClick()
                reset.assertIsEnabled()
                runOnIdle { width.value = 560.dp; height.value = 440.dp }
                reset.assertIsEnabled()
                onNodeWithContentDescription(getString(Res.string.preview)).assertIsDisplayed()
                runOnIdle {
                    requests shouldBe 2
                    state.isBusy shouldBe false
                    (state.previewImage === beforeResize) shouldBe true
                }
                tableTab.performClick()
                runOnIdle { width.value = 700.dp; height.value = 550.dp }
                saveTab.performClick()
                onNodeWithContentDescription(getString(Res.string.preview)).assertIsDisplayed()
                runOnIdle {
                    requests shouldBe 2
                    (state.previewImage === beforeResize) shouldBe true
                }
                runOnIdle { pref.emptyRowHeight.set(10L) }
                waitUntil(timeoutMillis = 10_000) { requests == 3 && !state.isBusy }
                onNodeWithContentDescription(getString(Res.string.settings)).performClick()
                val limitRow = onNodeWithText(getString(Res.string.pref_preview_max_pixels))
                fun limitValue(text: String) = onNodeWithText(text, useUnmergedTree = true)
                val limitField = onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
                val ok = onNode(hasText(getString(Res.string.ok)) and hasAnyAncestor(isDialog()))
                val cancel = onNode(hasText(getString(Res.string.cancel)) and hasAnyAncestor(isDialog()))
                limitRow.performScrollTo().assertIsEnabled()
                limitValue("1.5M").assertExists()
                limitField.assertDoesNotExist()
                limitRow.performClick()
                limitField.assertTextContains("1500000")
                for (invalid in listOf("", "0", "-1", "abc", "16777217", "9223372036854775808")) {
                    limitField.performTextReplacement(invalid)
                    ok.assertIsNotEnabled()
                }
                limitField.performTextReplacement("100000")
                ok.assertIsEnabled()
                runOnIdle { pref.previewMaxPixels.value shouldBe 1_500_000L }
                cancel.performClick()
                limitValue("1.5M").assertExists()
                limitRow.performClick()
                limitField.assertTextContains("1500000")
                limitField.performTextReplacement("100000")
                ok.performClick()
                limitValue("100K").assertExists()
                runOnIdle { pref.previewMaxPixels.value shouldBe 100_000L }
                saveTab.performClick()
                waitUntil(timeoutMillis = 10_000) { requests == 4 && !state.isBusy }
                onNodeWithContentDescription(getString(Res.string.preview)).assertIsDisplayed()
            }
        } finally {
            firstPreview.complete(Unit)
            runBlocking { state.closeQueue() }
        }
    }
})
