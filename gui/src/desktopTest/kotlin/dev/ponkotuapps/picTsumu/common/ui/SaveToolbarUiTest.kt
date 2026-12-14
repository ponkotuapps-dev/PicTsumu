@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.moveTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.OutputFolderType
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.AppTheme
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.desktop_output_folder
import dev.ponkotuapps.picTsumu.common.resources.destination_available
import dev.ponkotuapps.picTsumu.common.resources.file_name
import dev.ponkotuapps.picTsumu.common.resources.output_dimensions
import dev.ponkotuapps.picTsumu.common.resources.output_folder
import dev.ponkotuapps.picTsumu.common.resources.output_layout
import dev.ponkotuapps.picTsumu.common.resources.pref_output_format
import dev.ponkotuapps.picTsumu.common.resources.preview
import dev.ponkotuapps.picTsumu.common.resources.save
import dev.ponkotuapps.picTsumu.common.resources.table
import dev.ponkotuapps.picTsumu.common.resources.workspace_available
import dev.ponkotuapps.picTsumu.common.test.testDispatchers
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsDarkChic
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsDarkHighContrast
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightChic
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightHighContrast
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.math.abs

@OptIn(ExperimentalTestApi::class)
internal class SaveToolbarUiTest : FreeSpec({
    "保存ツールバーは狭い画面と広い画面で中央寄せされ、スクロールしても固定される" {
        for ((theme, colors) in listOf(
            AppTheme.Light to AppColorsLightHighContrast,
            AppTheme.Dark to AppColorsDarkHighContrast,
            AppTheme.LightChic to AppColorsLightChic,
            AppTheme.Chic to AppColorsDarkChic,
        )) for (width in listOf(320.dp, 800.dp)) {
            val state = PicTsumuUiState(
                ProjectTable(
                    0,
                    1,
                    1,
                    listOf(
                        ProjectTable.Cell(0, 0, "/test/a.png", sourceSize = ProjectTable.SourceSize(20, 20)),
                    ),
                    emptyList()
                ),
                queueScope = CoroutineScope(testDispatchers.default)
            )
            val pref = AppPref(PrefStoreMock()).also { it.theme.set(theme) }
            var saved = 0
            try {
                state.select(Screen.Save)
                runComposeUiTest {
                    setContent {
                        Box(Modifier.size(width, 380.dp)) {
                            TestPicTsumuScreen(
                                state = state,
                                preferences = pref,
                                onPreview = { w, h ->
                                    state.enqueuePreview(state.table, w, h, pref.layoutOptions()) {
                                        state.previewImage = ImageBitmap(20, 20)
                                    }
                                },
                                onOutputSettingsChange = state::updateOutputSettings,
                                onSave = { saved++ },
                            )
                        }
                    }
                    val toolbar = onNodeWithTag("save-toolbar")
                    val scroll = onNodeWithTag("save-scroll")
                    val layout = onNodeWithText(getString(Res.string.output_layout))
                    val save = onNodeWithTag("save-output")
                    val preview = onNodeWithContentDescription(getString(Res.string.preview))
                    waitUntil(timeoutMillis = 10_000) { runCatching { save.assertIsEnabled() }.isSuccess }
                    val toolbarBounds = toolbar.fetchSemanticsNode().boundsInRoot
                    val layoutBounds = layout.fetchSemanticsNode().boundsInRoot
                    val saveBounds = save.fetchSemanticsNode().boundsInRoot
                    val scrollBounds = scroll.fetchSemanticsNode().boundsInRoot
                    val contentBounds = onNodeWithTag("save-content").fetchSemanticsNode().boundsInRoot
                    val previewBounds = preview.fetchSemanticsNode().boundsInRoot
                    (abs(contentBounds.width - minOf(scrollBounds.width, 500f)) <= 1f) shouldBe true
                    (abs(contentBounds.center.x - scrollBounds.center.x) <= 1f) shouldBe true
                    (abs(previewBounds.width - (scrollBounds.width - 32f)) <= 1f) shouldBe true
                    (abs((layoutBounds.left + saveBounds.right) / 2f - toolbarBounds.center.x) <= 1f) shouldBe true
                    (toolbarBounds.bottom <= preview.fetchSemanticsNode().boundsInRoot.top) shouldBe true
                    toolbarBounds.bottom shouldBe scrollBounds.top
                    toolbarBounds.width shouldBe scrollBounds.width
                    val expected = colors.bgToolbarNormal
                    val actual = toolbar.captureToImage().toPixelMap()[1, 1]
                    (
                        abs(actual.red - expected.red) < .02f && abs(actual.green - expected.green) < .02f &&
                            abs(actual.blue - expected.blue) < .02f
                        ) shouldBe true
                    fun assertTint(node: SemanticsNodeInteraction, expected: Color) {
                        val pixels = node.captureToImage().toPixelMap()
                        (0 until pixels.height).any { y ->
                            (0 until pixels.width).any { x ->
                                val pixel = pixels[x, y]
                                abs(pixel.red - expected.red) < .04f &&
                                    abs(pixel.green - expected.green) < .04f &&
                                    abs(pixel.blue - expected.blue) < .04f
                            }
                        } shouldBe true
                    }
                    assertTint(layout, colors.fgMain)
                    assertTint(save, colors.fgAccent)
                    assertTint(save, colors.bgAccent)
                    val dimensions = onNodeWithText(
                        getString(Res.string.output_dimensions, "20", "20", "400"),
                        useUnmergedTree = true,
                    )
                    val formatTitle = onNodeWithText(
                        getString(Res.string.pref_output_format),
                        useUnmergedTree = true,
                    )
                    val dimensionsLeft = dimensions.performScrollTo().fetchSemanticsNode().boundsInRoot.left
                    val formatLeft = formatTitle.performScrollTo().fetchSemanticsNode().boundsInRoot.left
                    (abs(dimensionsLeft - formatLeft) <= 1f) shouldBe true
                    scroll.performMouseInput {
                        moveTo(Offset(this.width * .97f, height * .8f))
                        press()
                        moveTo(Offset(this.width * .97f, height * .2f), delayMillis = 200)
                        release()
                    }
                    (
                        scroll.fetchSemanticsNode().config[
                            SemanticsProperties.VerticalScrollAxisRange
                        ].value() > 0f
                        ) shouldBe
                        true
                    toolbar.fetchSemanticsNode().boundsInRoot shouldBe toolbarBounds
                    layout.fetchSemanticsNode().boundsInRoot shouldBe layoutBounds
                    save.fetchSemanticsNode().boundsInRoot shouldBe saveBounds
                    layout.performClick()
                    onNode(isDialog()).assertIsDisplayed()
                    onNode(hasText(getString(Res.string.cancel)) and hasAnyAncestor(isDialog())).performClick()
                    save.performClick()
                    waitUntil(timeoutMillis = 10_000) { saved == 1 }
                    runOnIdle { saved shouldBe 1 }
                }
            } finally { runBlocking { state.closeQueue() } }
        }
    }
    "作業領域と保存先の空き容量は保存先の下に連続して表示される" {
        for (desktop in listOf(false, true)) {
            val state = PicTsumuUiState()
            try {
                state.select(Screen.Save)
                runComposeUiTest {
                    setContent {
                        TestPicTsumuScreen(
                            state = state,
                            onWorkSpaceBytes = { 1L shl 30 },
                            onDestinationSpaceBytes = { 2L shl 30 },
                            outputFolderType = if (desktop) OutputFolderType.Desktop else OutputFolderType.Android,
                            desktopOutputDirectory = if (desktop) "/test/output" else null,
                            onChooseDesktopOutputDirectory = {}
                        )
                    }
                    val work = onNodeWithText(getString(Res.string.workspace_available, "1 GiB"))
                    val destination = onNodeWithText(getString(Res.string.destination_available, "2 GiB"))
                    val folder = onNodeWithText(
                        getString(if (desktop) Res.string.desktop_output_folder else Res.string.output_folder)
                    )
                    waitUntil(timeoutMillis = 10_000) { work.isDisplayed() && destination.isDisplayed() }
                    val workBounds = work.fetchSemanticsNode().boundsInRoot
                    val destinationBounds = destination.fetchSemanticsNode().boundsInRoot
                    (abs(workBounds.bottom - destinationBounds.top) <= 1f) shouldBe true
                    (folder.fetchSemanticsNode().boundsInRoot.bottom <= workBounds.top) shouldBe true
                    val folderBounds = folder.performScrollTo().fetchSemanticsNode().boundsInRoot
                    val nameBounds = onNodeWithText(getString(Res.string.file_name)).performScrollTo()
                        .fetchSemanticsNode().boundsInRoot
                    val formatBounds = onNodeWithText(getString(Res.string.pref_output_format)).performScrollTo()
                        .fetchSemanticsNode().boundsInRoot
                    for (bounds in listOf(nameBounds, formatBounds)) {
                        (abs(bounds.left - folderBounds.left) <= 1f) shouldBe true
                        (abs(bounds.right - folderBounds.right) <= 1f) shouldBe true
                    }
                }
            } finally { runBlocking { state.closeQueue() } }
        }
    }
})
