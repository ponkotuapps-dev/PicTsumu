package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

@OptIn(ExperimentalTestApi::class)
class SavePreviewRaceUiTest : FreeSpec({
    "取込み中とプレビュー失敗中は保存せず復帰後は保存する" {
        val table = ProjectTable(0, 1, 1, listOf(
            ProjectTable.Cell(0, 0, "/test/source.png", sourceSize = ProjectTable.SourceSize(20, 20)),
        ), emptyList())
        val state = PicTsumuUiState(table, queueScope = CoroutineScope(Dispatchers.Default))
        state.select(Screen.Save)
        val checking = CountDownLatch(1)
        val release = CountDownLatch(1)
        val armed = AtomicBoolean(false)
        val saves = AtomicInteger()
        try {
            runComposeUiTest {
                setContent {
                    val snapshot by state.snapshot.collectAsState()
                    TestPicTsumuApp(
                        state = state,
                        previewEnabled = true, onPreview = { width, height -> state.enqueuePreview(state.table, width, height) { state.previewImage = ImageBitmap(20, 20) } },
                        previewImage = snapshot.previewImage,
                        previewLoading = snapshot.previewLoading,
                        previewError = snapshot.previewError,
                        onCheckSource = {
                            if (armed.get()) {
                                checking.countDown()
                                check(release.await(10, TimeUnit.SECONDS))
                            }
                            true
                        },
                        onSave = { saves.incrementAndGet() },
                    )
                }
                val save = onNodeWithTag("save-output")
                waitUntil(timeoutMillis = 10_000) {
                    runCatching { save.assertIsEnabled() }.isSuccess
                }
                runOnIdle { state.updateBusyReason(BusyReason.IMPORTING_IMAGE) }
                save.assertDoesNotExist()
                onNodeWithTag("window-progress-overlay").assertExists()
                saves.get() shouldBe 0
                runOnIdle {
                    state.operationError = OperationError.LOAD
                    state.clearBusyReason(BusyReason.IMPORTING_IMAGE)
                    armed.set(true)
                }
                try {
                    waitUntil(timeoutMillis = 10_000) { runCatching { save.assertIsEnabled() }.isSuccess }
                    save.performClick()
                    waitUntil(timeoutMillis = 10_000) { checking.count == 0L }
                    runOnIdle { state.previewError = "preview failed during source check" }
                    save.assertIsNotEnabled()
                } finally {
                    release.countDown()
                }
                waitForIdle()
                saves.get() shouldBe 0
                runOnIdle { state.previewError = null }
                waitUntil(timeoutMillis = 10_000) {
                    runCatching { save.assertIsEnabled() }.isSuccess
                }
                save.performClick()
                waitUntil(timeoutMillis = 10_000) { saves.get() == 1 }
            }
        } finally {
            runBlocking { state.closeQueue() }
        }
    }
})
