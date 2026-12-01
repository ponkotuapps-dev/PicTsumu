package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.ponkotuapps.picTsumu.common.resources.*
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.ui.dialog.ImageImportDialog
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class ProgressAndAddIconUiTest : FreeSpec({
    "行進捗が総行数に達しても完了ではなく後処理中を表示する" {
        val label = getString(Res.string.processing_postprocess)
        val state = PicTsumuUiState()
        try {
            runComposeUiTest {
                setContent { TestPicTsumuApp(state = state, saving = true, progress = 2L to 2L, onCancel = {}, cancelEnabled = true) }
                onNodeWithText(label).assertIsDisplayed()
            }
            runComposeUiTest {
                setContent {
                    MaterialTheme { ImageImportDialog(10, {}, generatingThumbnail = true, thumbnailProgress = 2L to 2L) }
                }
                onNodeWithText(label).assertIsDisplayed()
            }
        } finally {
            runBlocking { state.closeQueue() }
        }
    }

    "プレビューの後処理も表示し、終了後の古い通知を破棄する" {
        val label = getString(Res.string.processing_postprocess)
        val state = PicTsumuUiState(ProjectTable(0, 1, 1, listOf(
            ProjectTable.Cell(0, 0, "/test/source.png", sourceSize = ProjectTable.SourceSize(20, 20)),
        ), emptyList()))
        try {
            state.select(Screen.Save)
            state.previewLoading = true
            state.reportPreviewProgress(2, 2)
            runComposeUiTest {
                setContent {
                    TestPicTsumuApp(state = state, previewEnabled = true, onPreview = { _, _ -> }, previewLoading = true)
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
                setContent { TestPicTsumuApp(state = state, onChooseImage = { x, y -> chosen.add(x to y) }) }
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
})
