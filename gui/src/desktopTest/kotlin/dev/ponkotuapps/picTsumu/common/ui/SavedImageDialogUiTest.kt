@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.close
import dev.ponkotuapps.picTsumu.common.resources.copy_saved_file
import dev.ponkotuapps.picTsumu.common.resources.copy_saved_file_path
import dev.ponkotuapps.picTsumu.common.resources.open_saved_image
import dev.ponkotuapps.picTsumu.common.resources.save_succeeded
import dev.ponkotuapps.picTsumu.common.resources.saved_file_copied
import dev.ponkotuapps.picTsumu.common.resources.saved_file_path_copied
import dev.ponkotuapps.picTsumu.common.resources.saved_image_actions
import dev.ponkotuapps.picTsumu.common.resources.share_saved_image
import dev.ponkotuapps.picTsumu.common.ui.dialog.FullWidthTextButton
import dev.ponkotuapps.picTsumu.common.ui.dialog.SavedImageDialog
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalTestApi::class)
internal class SavedImageDialogUiTest : FreeSpec({
    "Desktopの保存完了で操作ダイアログを直接表示し、コピー結果と閉じる操作を扱う" {
        val state = PicTsumuUiState()
        var saved by mutableStateOf<String?>(null)
        var feedback by mutableStateOf<String?>(null)
        state.setSaveState(SaveState.Running)
        var opened = 0
        val message = getString(Res.string.save_succeeded, "/tmp/example.png")
        val copied = getString(Res.string.saved_file_copied)
        val pathCopied = getString(Res.string.saved_file_path_copied)
        try {
            runSkikoComposeUiTest(size = Size(800f, 600f)) {
                setContent {
                    TestPicTsumuScreen(
                        state = state,
                        savedImageMessage = saved,
                        savedImageActionMessage = feedback,
                        onDismissSavedImage = {
                            saved = null
                            feedback = null
                        },
                        savedImageActions = {
                            FullWidthTextButton(stringResource(Res.string.open_saved_image)) { opened++ }
                            FullWidthTextButton(stringResource(Res.string.copy_saved_file)) { feedback = copied }
                            FullWidthTextButton(
                                stringResource(Res.string.copy_saved_file_path)
                            ) { feedback = pathCopied }
                        },
                    )
                }
                val result = onNode(hasText(message) and hasAnyAncestor(isDialog()))
                val open = onNode(hasText(getString(Res.string.open_saved_image)) and hasAnyAncestor(isDialog()))
                val copy = onNode(hasText(getString(Res.string.copy_saved_file)) and hasAnyAncestor(isDialog()))
                val copyPath =
                    onNode(hasText(getString(Res.string.copy_saved_file_path)) and hasAnyAncestor(isDialog()))
                val close = onNode(hasText(getString(Res.string.close)) and hasAnyAncestor(isDialog()))
                runOnIdle {
                    state.updateBusyReason(BusyReason.SAVING)
                    saved = message
                }
                result.assertDoesNotExist()
                runOnIdle { state.setSaveState(SaveState.Idle) }
                result.assertDoesNotExist()
                runOnIdle { state.clearBusyReason(BusyReason.SAVING) }
                result.assertIsDisplayed()
                onNodeWithText(getString(Res.string.saved_image_actions)).assertDoesNotExist()
                val openBounds = open.fetchSemanticsNode().boundsInRoot
                val copyBounds = copy.fetchSemanticsNode().boundsInRoot
                val closeBounds = close.fetchSemanticsNode().boundsInRoot
                val pathBounds = copyPath.fetchSemanticsNode().boundsInRoot
                (
                    openBounds.bottom <= copyBounds.top && copyBounds.bottom <= pathBounds.top && pathBounds.bottom <=
                        closeBounds.top
                    ) shouldBe true
                pathBounds.width shouldBe closeBounds.width
                openBounds.width shouldBe copyBounds.width
                copyBounds.width shouldBe closeBounds.width
                open.performClick()
                copy.performClick()
                onNode(hasText(copied) and hasAnyAncestor(isDialog())).assertIsDisplayed()
                copyPath.performClick()
                onNode(hasText(pathCopied) and hasAnyAncestor(isDialog())).assertIsDisplayed()
                onNodeWithText(copied).assertDoesNotExist()
                runOnIdle { opened shouldBe 1 }
                close.performClick()
                result.assertDoesNotExist()
                runOnIdle { saved = message }
                result.assertIsDisplayed()
                onNodeWithText(copied).assertDoesNotExist()
                onNodeWithText(pathCopied).assertDoesNotExist()
                close.performClick()
                result.assertDoesNotExist()
            }
        } finally {
            runBlocking { state.closeQueue() }
        }
    }
    "狭い画面でも任意のプラットフォーム操作と閉じるボタンを縦に並べる" {
        var shared = 0
        var dismissed by mutableStateOf(false)
        runSkikoComposeUiTest(size = Size(320f, 480f)) {
            setContent {
                SavedImageDialog(
                    message = if (dismissed) null else "/very/long/" + "folder/".repeat(24) + "example.png",
                    actionMessage = null,
                    onDismiss = { dismissed = true },
                    actions = {
                        FullWidthTextButton(stringResource(Res.string.share_saved_image)) { shared++ }
                        FullWidthTextButton("Extra action") {}
                    },
                )
            }
            val share = onNodeWithText(getString(Res.string.share_saved_image))
            val extra = onNodeWithText("Extra action")
            val close = onNodeWithText(getString(Res.string.close))
            share.assertIsDisplayed()
            extra.assertIsDisplayed()
            close.assertIsDisplayed()
            (share.fetchSemanticsNode().boundsInRoot.bottom <= extra.fetchSemanticsNode().boundsInRoot.top) shouldBe
                true
            (extra.fetchSemanticsNode().boundsInRoot.bottom <= close.fetchSemanticsNode().boundsInRoot.top) shouldBe
                true
            share.performClick()
            runOnIdle { shared shouldBe 1 }
            close.performClick()
            close.assertDoesNotExist()
        }
    }
})
