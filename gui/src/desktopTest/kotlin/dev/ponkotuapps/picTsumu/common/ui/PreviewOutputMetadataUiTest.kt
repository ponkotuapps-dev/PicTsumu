@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.OutputFolderType
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.desktop_output_folder
import dev.ponkotuapps.picTsumu.common.resources.file_name
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.output_folder
import dev.ponkotuapps.picTsumu.common.resources.output_layout
import dev.ponkotuapps.picTsumu.common.resources.pref_jpeg_quality
import dev.ponkotuapps.picTsumu.common.resources.pref_output_format
import dev.ponkotuapps.picTsumu.common.resources.preview
import dev.ponkotuapps.picTsumu.common.resources.table
import dev.ponkotuapps.picTsumu.common.test.testDispatchers
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class PreviewOutputMetadataUiTest : FreeSpec({
    for (folderType in OutputFolderType.entries) {
        "${folderType.name}: 生成中でも名前・保存先・形式を変更でき、完了画像を再利用する" {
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
            val preferences = AppPref(PrefStoreMock())
            val release = CompletableDeferred<Unit>()
            var requests = 0
            var desktopFolderClicks = 0
            try {
                state.select(Screen.Save)
                runComposeUiTest {
                    setContent {
                        Box(Modifier.size(600.dp, 500.dp)) {
                            TestPicTsumuScreen(
                                state = state, onPreview = { w, h ->
                                    state.enqueuePreview(state.table, w, h) {
                                        release.await()
                                        state.previewImage = ImageBitmap(20, 20)
                                    }.also { if (it) requests++ }
                                },
                                onOutputNameChange = state::updateOutputName, outputFolderType = folderType,
                                preferences = preferences,
                                onOutputSettingsChange = state::updateOutputSettings,
                                desktopOutputDirectory = if (folderType == OutputFolderType.Desktop) {
                                    "/output"
                                } else {
                                    null
                                },
                                onChooseDesktopOutputDirectory = {
                                    desktopFolderClicks++
                                },
                                onSave = {}
                            )
                        }
                    }
                    waitUntil(timeoutMillis = 10_000) { state.busyReason == BusyReason.PREVIEW }
                    onNodeWithTag("save-output").assertIsNotEnabled()
                    onNodeWithText(getString(Res.string.output_layout)).assertIsNotEnabled()
                    val confirmLabel = getString(Res.string.ok)
                    fun editField(label: String, text: String) {
                        onNodeWithText(label).performScrollTo().assertIsEnabled().performClick()
                        onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement(text)
                        onNode(
                            hasText(confirmLabel) and hasAnyAncestor(isDialog())
                        ).assertIsEnabled().performClick()
                    }
                    when (folderType) {
                        OutputFolderType.Android -> editField(getString(Res.string.output_folder), "subfolder")
                        OutputFolderType.Desktop -> onNodeWithText(getString(Res.string.desktop_output_folder))
                            .performScrollTo().assertIsEnabled().performClick()
                    }
                    editField(getString(Res.string.file_name), "new-name")
                    onNodeWithText(
                        getString(Res.string.pref_output_format)
                    ).performScrollTo().assertIsEnabled().performClick()
                    onNode(hasText("JPEG") and hasClickAction() and hasAnyAncestor(isPopup())).performClick()
                    editField(getString(Res.string.pref_jpeg_quality), "75")
                    runOnIdle {
                        state.table.output.jpegQuality shouldBe 75
                        val expectedFolder = if (folderType == OutputFolderType.Android) "subfolder" else ""
                        preferences.androidOutputFolder.value shouldBe expectedFolder
                        state.outputName shouldBe "new-name"
                        state.table.output.format shouldBe ProjectTable.OutputFormat.JPEG
                        state.busyReason shouldBe BusyReason.PREVIEW
                        desktopFolderClicks shouldBe if (folderType == OutputFolderType.Desktop) 1 else 0
                        requests shouldBe 1
                    }
                    release.complete(Unit)
                    waitUntil(timeoutMillis = 10_000) { !state.isBusy }
                    onNodeWithContentDescription(getString(Res.string.preview)).performScrollTo().assertIsDisplayed()
                    waitUntil(
                        timeoutMillis = 10_000
                    ) { runCatching { onNodeWithTag("save-output").assertIsEnabled() }.isSuccess }
                    runOnIdle { requests shouldBe 1 }
                }
            } finally {
                release.complete(Unit)
                runBlocking { state.closeQueue() }
            }
        }
    }
})
