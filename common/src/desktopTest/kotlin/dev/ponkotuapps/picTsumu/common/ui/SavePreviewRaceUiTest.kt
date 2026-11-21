package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.awt.ComposeWindow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import kotlinx.coroutines.runBlocking
import java.awt.GraphicsEnvironment
import java.awt.Robot
import java.awt.event.InputEvent
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.SwingUtilities

class SavePreviewRaceUiTest : FreeSpec({
    "取込み中とプレビュー失敗中は保存せず復帰後は保存する".config(enabledIf = { !GraphicsEnvironment.isHeadless() }) {
        val table = ProjectTable(0, 1, 1, listOf(
            ProjectTable.Cell(0, 0, "/test/source.png", sourceSize = ProjectTable.SourceSize(20, 20)),
        ), emptyList())
        val state = PicTsumuUiState(table)
        state.select(Screen.Save)
        val previewed = CountDownLatch(1)
        val initialChecked = CountDownLatch(1)
        val checking = CountDownLatch(1)
        val release = CountDownLatch(1)
        val armed = AtomicBoolean(false)
        val saves = AtomicInteger()
        val saved = CountDownLatch(1)
        lateinit var window: ComposeWindow
        SwingUtilities.invokeAndWait {
            window = ComposeWindow().apply {
                setSize(800, 600)
                setLocation(48, 48)
                setContent {
                    val snapshot by state.snapshot.collectAsState()
                    PicTsumuApp(
                        state = state,
                        onPreview = { _, _ -> state.previewImage = ImageBitmap(20, 20); previewed.countDown() },
                        previewImage = snapshot.previewImage,
                        previewLoading = snapshot.previewLoading,
                        previewError = snapshot.previewError,
                        onCheckSource = {
                            if (armed.get()) { checking.countDown(); check(release.await(10, TimeUnit.SECONDS)) }
                            else initialChecked.countDown()
                            true
                        },
                        onSave = { saves.incrementAndGet(); saved.countDown() },
                    )
                }
                isVisible = true
            }
        }
        try {
            check(previewed.await(10, TimeUnit.SECONDS))
            check(initialChecked.await(10, TimeUnit.SECONDS))
            Thread.sleep(1000)
            armed.set(true)
            val robot = Robot()
            state.updateBusyReason(BusyReason.IMPORTING_IMAGE)
            Thread.sleep(500)
            val busyLocation = window.locationOnScreen
            robot.mouseMove(busyLocation.x + 55, busyLocation.y + window.height - 35)
            robot.mousePress(InputEvent.BUTTON1_DOWN_MASK)
            robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK)
            checking.await(500, TimeUnit.MILLISECONDS) shouldBe false
            saves.get() shouldBe 0
            state.operationError = OperationError.LOAD
            state.clearBusyReason(BusyReason.IMPORTING_IMAGE)
            val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (checking.count != 0L && System.nanoTime() < end) {
                val location = window.locationOnScreen
                robot.mouseMove(location.x + 55, location.y + window.height - 35)
                robot.mousePress(InputEvent.BUTTON1_DOWN_MASK)
                robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK)
                checking.await(150, TimeUnit.MILLISECONDS)
            }
            check(checking.count == 0L) { "save check did not start" }
            state.previewError = "preview failed during source check"
            release.countDown()
            Thread.sleep(1000)
            saves.get() shouldBe 0
            state.previewError = null
            val retryEnd = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (saved.count != 0L && System.nanoTime() < retryEnd) {
                val location = window.locationOnScreen
                robot.mouseMove(location.x + 55, location.y + window.height - 35)
                robot.mousePress(InputEvent.BUTTON1_DOWN_MASK)
                robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK)
                saved.await(150, TimeUnit.MILLISECONDS)
            }
            check(saved.count == 0L) { "save did not start after preview recovery" }
            saves.get() shouldBe 1
        } finally {
            release.countDown()
            SwingUtilities.invokeAndWait { window.dispose() }
            runBlocking { state.closeQueue() }
        }
    }
})
