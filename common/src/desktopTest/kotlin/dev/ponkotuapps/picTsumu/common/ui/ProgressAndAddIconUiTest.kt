@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.AppTheme
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.add_image_above
import dev.ponkotuapps.picTsumu.common.resources.add_image_below
import dev.ponkotuapps.picTsumu.common.resources.add_image_left
import dev.ponkotuapps.picTsumu.common.resources.add_image_right
import dev.ponkotuapps.picTsumu.common.resources.cell_merged_range
import dev.ponkotuapps.picTsumu.common.resources.cell_position
import dev.ponkotuapps.picTsumu.common.resources.choose_image
import dev.ponkotuapps.picTsumu.common.resources.empty
import dev.ponkotuapps.picTsumu.common.resources.import_copied_bytes
import dev.ponkotuapps.picTsumu.common.resources.import_images_completed
import dev.ponkotuapps.picTsumu.common.resources.import_thumbnail_rows
import dev.ponkotuapps.picTsumu.common.resources.merged
import dev.ponkotuapps.picTsumu.common.resources.move
import dev.ponkotuapps.picTsumu.common.resources.move_here
import dev.ponkotuapps.picTsumu.common.resources.move_image_above
import dev.ponkotuapps.picTsumu.common.resources.move_image_below
import dev.ponkotuapps.picTsumu.common.resources.move_image_left
import dev.ponkotuapps.picTsumu.common.resources.move_image_right
import dev.ponkotuapps.picTsumu.common.resources.processing_postprocess
import dev.ponkotuapps.picTsumu.common.resources.select_cells
import dev.ponkotuapps.picTsumu.common.resources.selection_actions
import dev.ponkotuapps.picTsumu.common.resources.table
import dev.ponkotuapps.picTsumu.common.ui.progress.ImageImportOverlay
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsDarkChic
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsDarkHighContrast
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightChic
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightHighContrast
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.math.abs

@OptIn(ExperimentalTestApi::class)
internal class ProgressAndAddIconUiTest : FreeSpec({
    "行進捗が総行数に達しても完了ではなく後処理中を表示する" {
        val label = getString(Res.string.processing_postprocess)
        val state = PicTsumuUiState()
        state.setSaveState(SaveState.Running)
        state.beginSave()
        state.reportSaveProgress(2, 2)
        try {
            runComposeUiTest {
                setContent {
                    TestPicTsumuScreen(
                        state = state,
                        onCancel = {},
                    )
                }
                onNodeWithText(label).assertIsDisplayed()
            }
            runComposeUiTest {
                setContent {
                    MaterialTheme {
                        ImageImportOverlay(
                            ImageImportProgress(
                                copiedBytes = 10,
                                generatingThumbnail = true,
                                thumbnailProgress = 2L to 2L,
                                cancelEnabled = true,
                            ),
                            {},
                        )
                    }
                }
                onNodeWithText(label).assertIsDisplayed()
            }
        } finally {
            runBlocking { state.closeQueue() }
        }
    }

    "複数画像の進捗バーは準備枚数と累計バイト数を表示し個別画像の行進捗を表示しない" {
        val progress = mutableStateOf(ImageImportProgress(copiedBytes = 0, cancelEnabled = true, totalImages = 3))
        runComposeUiTest {
            setContent {
                MaterialTheme { ImageImportOverlay(progress.value, {}) }
            }
            fun count(completed: Int) = runBlocking {
                getString(Res.string.import_images_completed, completed.toString(), "3")
            }
            fun bytes(copied: Int) = runBlocking {
                getString(Res.string.import_copied_bytes, copied.toString())
            }
            fun bar(fraction: Float) = onNode(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ProgressBarRangeInfo,
                    ProgressBarRangeInfo(fraction, 0f..1f),
                ),
            )
            onNodeWithText(count(0)).assertIsDisplayed()
            bar(0f).assertIsDisplayed()
            runOnIdle {
                progress.value = progress.value.thumbnailStarted(100).thumbnailRows(2, 2).imagePrepared().copied(20)
            }
            onNodeWithText(count(1)).assertIsDisplayed()
            onNodeWithText(bytes(120)).assertIsDisplayed()
            bar(1f / 3f).assertIsDisplayed()
            runOnIdle {
                progress.value = progress.value.thumbnailStarted(50).thumbnailRows(1, 4)
            }
            onNodeWithText(count(1)).assertIsDisplayed()
            onNodeWithText(bytes(150)).assertIsDisplayed()
            val rowLabel = runBlocking { getString(Res.string.import_thumbnail_rows, "1", "4") }
            onNodeWithText(rowLabel).assertDoesNotExist()
            bar(1f / 3f).assertIsDisplayed()
            runOnIdle {
                progress.value = progress.value.imagePrepared().thumbnailStarted(30).imagePrepared()
            }
            onNodeWithText(count(3)).assertIsDisplayed()
            onNodeWithText(bytes(180)).assertIsDisplayed()
            onNodeWithText(runBlocking { getString(Res.string.processing_postprocess) }).assertIsDisplayed()
            bar(1f).assertIsDisplayed()
        }
    }

    "プレビューの後処理も表示し、終了後の古い通知を破棄する" {
        val label = getString(Res.string.processing_postprocess)
        val state = PicTsumuUiState(
            ProjectTable(
                0,
                1,
                1,
                listOf(
                    ProjectTable.Cell(0, 0, "/test/source.png", sourceSize = ProjectTable.SourceSize(20, 20)),
                ),
                emptyList()
            )
        )
        try {
            state.select(Screen.Save)
            state.previewLoading = true
            state.reportPreviewProgress(2, 2)
            runComposeUiTest {
                setContent {
                    TestPicTsumuScreen(
                        state = state,
                        onPreview = { _, _ -> },
                    )
                }
                onNodeWithText(label).assertIsDisplayed()
            }
            state.previewLoading = false
            state.reportPreviewProgress(2, 2)
            state.snapshot.value.previewProgress shouldBe null
        } finally {
            runBlocking { state.closeQueue() }
        }
    }

    "空セルと四辺の追加アイコンは翻訳済み読み上げ名と従来の座標を維持する" {
        val choose = getString(Res.string.choose_image)
        val position = getString(Res.string.cell_position, "1", "1")
        val targets = listOf(
            "$position. $choose" to (0 to 0),
            getString(Res.string.add_image_above, "1") to (0 to -1),
            getString(Res.string.add_image_below, "1") to (0 to 1),
            getString(Res.string.add_image_left, "1") to (-1 to 0),
            getString(Res.string.add_image_right, "1") to (1 to 0),
        )
        val state = PicTsumuUiState()
        try {
            runComposeUiTest {
                val chosen = mutableListOf<Pair<Int, Int>>()
                setContent { TestPicTsumuScreen(state = state, onChooseImage = { x, y -> chosen.add(x to y) }) }
                onNodeWithText(choose).assertDoesNotExist()
                for ((description, _) in targets) {
                    onNodeWithContentDescription(description).assertIsDisplayed().performClick()
                }
                runOnIdle { chosen shouldBe targets.map { it.second } }
            }
        } finally {
            runBlocking { state.closeQueue() }
        }
    }
    "通常・選択・対象選択のセルと外周の操作アイコンを全テーマのfgMainで描画する" {
        for ((theme, colors) in listOf(
            AppTheme.Light to AppColorsLightHighContrast,
            AppTheme.Dark to AppColorsDarkHighContrast,
            AppTheme.Chic to AppColorsDarkChic,
            AppTheme.LightChic to AppColorsLightChic
        )) {
            val table = ProjectTable(
                0,
                4,
                2,
                listOf(ProjectTable.Cell(0, 0, "/a")),
                listOf(ProjectTable.Merge(2, 0, 3, 1, null))
            )
            val state = PicTsumuUiState(table)
            val pref = AppPref(PrefStoreMock()).also { it.theme.set(theme) }
            try {
                runComposeUiTest {
                    setContent {
                        Box(Modifier.size(640.dp, 560.dp)) {
                            TestPicTsumuScreen(state = state, preferences = pref)
                        }
                    }
                    fun SemanticsNodeInteraction.assertGlyphTint() {
                        val pixels = captureToImage().toPixelMap()
                        // 枠や背景ではなく、中央24dpの図柄部分を検査する。
                        val centerX = pixels.width / 2
                        val centerY = pixels.height / 2
                        (maxOf(0, centerY - 12) until minOf(pixels.height, centerY + 12)).any { y ->
                            (maxOf(0, centerX - 12) until minOf(pixels.width, centerX + 12)).any { x ->
                                val color = pixels[x, y]
                                abs(color.red - colors.fgMain.red) < .10f &&
                                    abs(color.green - colors.fgMain.green) < .10f &&
                                    abs(color.blue - colors.fgMain.blue) < .10f
                            }
                        } shouldBe true
                    }
                    val empty = getString(Res.string.cell_position, "1", "2")
                    val merged = getString(Res.string.cell_merged_range, "1", "2", "3", "4")
                    val first = getString(Res.string.cell_position, "1", "1")
                    val additions = listOf(
                        Res.string.add_image_above,
                        Res.string.add_image_below,
                        Res.string.add_image_left,
                        Res.string.add_image_right
                    )
                    val destinations = listOf(
                        Res.string.move_image_above,
                        Res.string.move_image_below,
                        Res.string.move_image_left,
                        Res.string.move_image_right
                    )
                    onNodeWithContentDescription(empty + ". " + getString(Res.string.choose_image)).assertGlyphTint()
                    onNodeWithContentDescription(merged, substring = true).assertGlyphTint()
                    for (edge in additions) onNodeWithContentDescription(getString(edge, "1")).assertGlyphTint()
                    onNodeWithContentDescription(getString(Res.string.select_cells)).performClick()
                    onNodeWithContentDescription(empty, substring = true).assertGlyphTint()
                    onNodeWithContentDescription(merged, substring = true).assertGlyphTint()
                    onNodeWithContentDescription(first).performClick()
                    onNodeWithContentDescription(getString(Res.string.selection_actions)).performClick()
                    onNodeWithText(getString(Res.string.move)).performClick()
                    onNodeWithContentDescription(empty + ". " + getString(Res.string.move_here)).assertGlyphTint()
                    onNodeWithContentDescription(merged, substring = true).assertGlyphTint()
                    for (edge in destinations) onNodeWithContentDescription(getString(edge, "1")).assertGlyphTint()
                }
            } finally { runBlocking { state.closeQueue() } }
        }
    }
})
