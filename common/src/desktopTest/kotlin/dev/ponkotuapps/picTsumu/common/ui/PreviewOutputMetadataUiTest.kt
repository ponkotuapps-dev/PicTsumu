package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.*
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class PreviewOutputMetadataUiTest : FreeSpec({
    "生成中でも名前・保存先・形式を変更でき、完了画像を再利用する" {
        val state = PicTsumuUiState(ProjectTable(0, 1, 1, listOf(
            ProjectTable.Cell(0, 0, "/test/a.png", sourceSize = ProjectTable.SourceSize(20, 20)),
        ), emptyList()), queueScope = CoroutineScope(Dispatchers.Default))
        val release = CompletableDeferred<Unit>()
        var requests = 0
        var desktopFolderClicks = 0
        try {
            state.select(Screen.Save)
            runComposeUiTest {
                setContent {
                    val snapshot by state.snapshot.collectAsState()
                    Box(Modifier.size(600.dp, 500.dp)) {
                        TestPicTsumuApp(state = state, previewEnabled = true, onPreview = { w, h ->
                            state.enqueuePreview(state.table, w, h) {
                                release.await()
                                state.previewImage = ImageBitmap(20, 20)
                            }.also { if (it) requests++ }
                        }, previewImage = snapshot.previewImage, previewLoading = snapshot.previewLoading,
                            onOutputNameChange = state::updateOutputName, showAndroidOutputFolder = true, onOutputFolderChange = state::updateOutputFolder,
                            onOutputSettingsChange = state::updateOutputSettings,
                            desktopOutputDirectory = "/output", showDesktopOutputFolder = true, onChooseDesktopOutputDirectory = { desktopFolderClicks++ },
                            onSave = {})
                    }
                }
                waitUntil(timeoutMillis = 10_000) { state.busyReason == BusyReason.PREVIEW }
                onNodeWithTag("save-output").assertIsNotEnabled()
                onNodeWithText(getString(Res.string.output_layout)).assertIsNotEnabled()
                suspend fun editField(label: String, text: String) {
                    onNodeWithText(label).performScrollTo().assertIsEnabled().performClick()
                    onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement(text)
                    onNode(hasText(getString(Res.string.ok)) and hasAnyAncestor(isDialog())).assertIsEnabled().performClick()
                }
                editField(getString(Res.string.output_folder), "subfolder")
                onNodeWithText(getString(Res.string.desktop_output_folder))
                    .performScrollTo().assertIsEnabled().performClick()
                editField(getString(Res.string.file_name), "new-name")
                onNodeWithText(getString(Res.string.pref_output_format)).performScrollTo().assertIsEnabled().performClick()
                onNode(hasText("JPEG") and hasClickAction() and hasAnyAncestor(isPopup())).performClick()
                editField(getString(Res.string.pref_jpeg_quality), "75")
                runOnIdle {
                    state.table.output.jpegQuality shouldBe 75
                    state.outputFolder shouldBe "subfolder"
                    state.outputName shouldBe "new-name"
                    state.table.output.format shouldBe ProjectTable.OutputFormat.JPEG
                    state.busyReason shouldBe BusyReason.PREVIEW
                    desktopFolderClicks shouldBe 1
                    requests shouldBe 1
                }
                release.complete(Unit)
                waitUntil(timeoutMillis = 10_000) { !state.isBusy }
                onNodeWithContentDescription(getString(Res.string.preview)).performScrollTo().assertIsDisplayed()
                waitUntil(timeoutMillis = 10_000) { runCatching { onNodeWithTag("save-output").assertIsEnabled() }.isSuccess }
                runOnIdle { requests shouldBe 1 }
            }
        } finally {
            release.complete(Unit)
            runBlocking { state.closeQueue() }
        }
    }
})
