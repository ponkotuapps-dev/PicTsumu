@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.exporting_archive
import dev.ponkotuapps.picTsumu.common.resources.import_copied_bytes
import dev.ponkotuapps.picTsumu.common.resources.importing_archive
import dev.ponkotuapps.picTsumu.common.resources.importing_image
import dev.ponkotuapps.picTsumu.common.resources.processing_postprocess
import dev.ponkotuapps.picTsumu.common.resources.reset_table
import dev.ponkotuapps.picTsumu.common.resources.reset_table_confirmation
import dev.ponkotuapps.picTsumu.common.resources.saving_image
import dev.ponkotuapps.picTsumu.common.resources.settings
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.math.abs

@OptIn(ExperimentalTestApi::class)
internal class WindowProgressUiTest : FreeSpec({
    "取込み・アーカイブ・保存は進捗未受信時から全画面モーダルでタブ移動を禁止する" {
        for (size in listOf(Size(800f, 600f), Size(320f, 480f))) {
            val state = PicTsumuUiState()
            var bytes by mutableStateOf<Long?>(null)
            var cancels = 0
            try {
                runSkikoComposeUiTest(size = size) {
                    setContent {
                        TestPicTsumuScreen(
                            state = state,
                            importCopiedBytes = bytes,
                            onCancelImport = { cancels++ },
                            importCancelEnabled = bytes != null,
                            onCancel = { cancels++ },
                        )
                    }
                    val overlay = onNodeWithTag("window-progress-overlay")
                    val settingsTab = onNodeWithContentDescription(getString(Res.string.settings))
                    val settingsCenter = settingsTab.fetchSemanticsNode().boundsInRoot.center
                    val reasons = listOf(
                        BusyReason.IMPORTING_IMAGE to Res.string.importing_image,
                        BusyReason.IMPORTING_ARCHIVE to Res.string.importing_archive,
                        BusyReason.EXPORTING_ARCHIVE to Res.string.exporting_archive,
                        BusyReason.SAVING to Res.string.saving_image,
                    )
                    for ((reason, title) in reasons) {
                        runOnIdle { state.updateBusyReason(reason) }
                        val bounds = overlay.fetchSemanticsNode().boundsInRoot
                        (abs(bounds.width - size.width) <= 1f) shouldBe true
                        (abs(bounds.height - size.height) <= 1f) shouldBe true
                        onNodeWithText(getString(title)).assertIsDisplayed()
                        // A separate Dialog root must not be created, and the background must not be exposed.
                        onAllNodes(isDialog()).assertCountEquals(0)
                        settingsTab.assertDoesNotExist()
                        onRoot().performMouseInput { click(Offset(settingsCenter.x, settingsCenter.y)) }
                        overlay.performKeyInput {
                            pressKey(Key.Tab)
                            pressKey(Key.Enter)
                        }
                        runOnIdle { state.snapshot.value.screen shouldBe Screen.Table }
                        if (reason == BusyReason.IMPORTING_IMAGE) {
                            runOnIdle { bytes = 123 }
                            onNodeWithText(getString(Res.string.import_copied_bytes, "123")).assertIsDisplayed()
                            onNode(
                                hasText(getString(Res.string.cancel)) and
                                    hasAnyAncestor(hasTestTag("window-progress-overlay"))
                            ).performTouchInput { click(center) }
                            runOnIdle { bytes = null }
                        }
                        if (reason == BusyReason.SAVING) {
                            runOnIdle {
                                state.setSaveState(SaveState.Running)
                                state.beginSave()
                                state.reportSaveProgress(20, 20)
                            }
                            onNodeWithText(getString(Res.string.processing_postprocess)).assertIsDisplayed()
                            onNode(
                                hasText(getString(Res.string.cancel)) and
                                    hasAnyAncestor(hasTestTag("window-progress-overlay"))
                            ).performKeyInput { pressKey(Key.Enter) }
                            runOnIdle {
                                state.setSaveState(SaveState.Idle)
                                state.finishSave()
                            }
                        }
                        runOnIdle { state.clearBusyReason(reason) }
                        overlay.assertDoesNotExist()
                        settingsTab.assertIsEnabled()
                    }
                    // 複数の通知が一時的に重なっても保存→取込み→アーカイブの優先順を保つ。
                    runOnIdle {
                        state.updateBusyReason(BusyReason.IMPORTING_ARCHIVE)
                        bytes = 1
                        state.setSaveState(SaveState.Running)
                    }
                    onAllNodesWithTag("window-progress-overlay").assertCountEquals(1)
                    onNodeWithText(getString(Res.string.saving_image)).assertIsDisplayed()
                    runOnIdle { state.setSaveState(SaveState.Idle) }
                    onAllNodesWithTag("window-progress-overlay").assertCountEquals(1)
                    onNodeWithText(getString(Res.string.importing_image)).assertIsDisplayed()
                    runOnIdle { bytes = null }
                    onAllNodesWithTag("window-progress-overlay").assertCountEquals(1)
                    onNodeWithText(getString(Res.string.importing_archive)).assertIsDisplayed()
                    runOnIdle { state.clearBusyReason(BusyReason.IMPORTING_ARCHIVE) }
                    overlay.assertDoesNotExist()
                    runOnIdle { cancels shouldBe 2 }
                    settingsTab.performClick()
                    runOnIdle { state.snapshot.value.screen shouldBe Screen.Settings }
                }
            } finally { runBlocking { state.closeQueue() } }
        }
    }
    "進捗中は既に開いていた確認ダイアログを隠し、終了後に再表示する" {
        val state = PicTsumuUiState(
            ProjectTable(
                0,
                1,
                1,
                listOf(ProjectTable.Cell(0, 0, "/test/a.png")),
                emptyList()
            )
        )
        try {
            runSkikoComposeUiTest(size = Size(640f, 640f)) {
                setContent { TestPicTsumuScreen(state = state, onResetTable = {}) }
                val reset = onNodeWithContentDescription(getString(Res.string.reset_table))
                val confirmation = onNodeWithText(getString(Res.string.reset_table_confirmation))
                reset.performClick()
                confirmation.assertIsDisplayed()
                runOnIdle { state.updateBusyReason(BusyReason.IMPORTING_IMAGE) }
                onNodeWithTag("window-progress-overlay").assertIsDisplayed()
                confirmation.assertDoesNotExist()
                onAllNodes(isDialog()).assertCountEquals(0)
                runOnIdle { state.clearBusyReason(BusyReason.IMPORTING_IMAGE) }
                confirmation.assertIsDisplayed()
                onNode(hasText(getString(Res.string.cancel)) and hasAnyAncestor(isDialog())).performClick()
                confirmation.assertDoesNotExist()
                reset.assertIsEnabled()
            }
        } finally { runBlocking { state.closeQueue() } }
    }
})
