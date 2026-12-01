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
                        PicTsumuApp(state = state, onPreview = { w, h ->
                            state.enqueuePreview(state.table, w, h) {
                                release.await()
                                state.previewImage = ImageBitmap(20, 20)
                            }.also { if (it) requests++ }
                        }, previewImage = snapshot.previewImage, previewLoading = snapshot.previewLoading,
                            onOutputNameChange = state::updateOutputName, onOutputFolderChange = state::updateOutputFolder,
                            onOutputSettingsChange = state::updateOutputSettings,
                            desktopOutputDirectory = "/output", onChooseDesktopOutputDirectory = { desktopFolderClicks++ },
                            onSave = {})
                    }
                }
                waitUntil(timeoutMillis = 10_000) { state.busyReason == BusyReason.PREVIEW }
                onNodeWithTag("save-output").assertIsNotEnabled()
                onNodeWithText(getString(Res.string.output_layout)).assertIsNotEnabled()
                suspend fun editField(label: String, text: String) {
                    onNode(hasText(label) and hasClickAction()).performScrollTo().assertIsEnabled().performClick()
                    onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement(text)
                    onNode(hasText(getString(Res.string.ok)) and hasAnyAncestor(isDialog())).assertIsEnabled().performClick()
                }
                editField(getString(Res.string.output_folder), "subfolder")
                onNode(hasText(getString(Res.string.desktop_output_folder)) and hasClickAction())
                    .performScrollTo().assertIsEnabled().performClick()
                editField(getString(Res.string.file_name), "new-name")
                onNodeWithText("JPEG").performScrollTo().assertIsEnabled().performClick()
                runOnIdle {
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
                onNodeWithTag("save-output").assertIsEnabled()
                runOnIdle { requests shouldBe 1 }
            }
        } finally {
            release.complete(Unit)
            runBlocking { state.closeQueue() }
        }
    }
})
