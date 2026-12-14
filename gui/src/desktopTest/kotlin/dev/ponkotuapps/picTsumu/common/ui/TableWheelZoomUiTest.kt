package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performMultiModalInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cell_position
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.math.abs

@OptIn(ExperimentalTestApi::class)
internal class TableWheelZoomUiTest : FreeSpec({
    "Ctrl+wheel zooms around the pointer while ordinary wheel scrolls" {
        val state = PicTsumuUiState(
            ProjectTable(
                0,
                12,
                12,
                listOf(
                    ProjectTable.Cell(0, 0, "/test/first.png"),
                    ProjectTable.Cell(11, 11, "/test/last.png"),
                ),
                emptyList(),
            ),
        )
        try {
            runComposeUiTest {
                setContent {
                    Box(Modifier.size(500.dp, 600.dp)) {
                        TestPicTsumuScreen(state = state, onChooseImage = { _, _ -> })
                    }
                }
                val viewport = onNodeWithTag("table-viewport")
                val cell = onNodeWithContentDescription(
                    getString(Res.string.cell_position, "2", "2"),
                    substring = true,
                )
                val before = cell.fetchSemanticsNode().boundsInRoot
                val position = before.center - viewport.fetchSemanticsNode().boundsInRoot.topLeft
                for (delta in listOf(-1f, 1f)) {
                    viewport.performMultiModalInput {
                        key { keyDown(Key.CtrlLeft) }
                        mouse {
                            moveTo(position)
                            scroll(delta)
                        }
                        key { keyUp(Key.CtrlLeft) }
                    }
                    val after = cell.fetchSemanticsNode().boundsInRoot
                    (abs(after.center.x - before.center.x) <= 2f) shouldBe true
                    (abs(after.center.y - before.center.y) <= 2f) shouldBe true
                    if (delta < 0) {
                        (after.width > before.width) shouldBe true
                    } else {
                        (abs(after.width - before.width) <= 1f) shouldBe true
                    }
                }
                viewport.performMouseInput {
                    moveTo(position)
                    scroll(1f)
                }
                val scrolled = cell.fetchSemanticsNode().boundsInRoot
                scrolled.width shouldBe before.width
                (scrolled.center.y < before.center.y) shouldBe true
            }
        } finally {
            runBlocking { state.closeQueue() }
        }
    }
    "Ctrl+wheel clamps the cell size at the existing pinch zoom limits" {
        val state = PicTsumuUiState()
        try {
            runComposeUiTest {
                setContent {
                    Box(Modifier.size(500.dp, 600.dp)) {
                        TestPicTsumuScreen(state = state, onChooseImage = { _, _ -> })
                    }
                }
                val viewport = onNodeWithTag("table-viewport")
                val cell = onNodeWithContentDescription(
                    getString(Res.string.cell_position, "1", "1"),
                    substring = true,
                )
                val initial = cell.fetchSemanticsNode().boundsInRoot
                for ((delta, expectedScale) in listOf(-3f to 2.5f, 3f to 0.96f)) {
                    repeat(8) {
                        viewport.performMultiModalInput {
                            key { keyDown(Key.CtrlLeft) }
                            mouse {
                                moveTo(center)
                                scroll(delta)
                            }
                            key { keyUp(Key.CtrlLeft) }
                        }
                    }
                    val bounds = cell.fetchSemanticsNode().boundsInRoot
                    (abs(bounds.width - initial.width * expectedScale) <= 1f) shouldBe true
                    (abs(bounds.center.x - initial.center.x) <= 1f) shouldBe true
                    (abs(bounds.center.y - initial.center.y) <= 1f) shouldBe true
                }
            }
        } finally {
            runBlocking { state.closeQueue() }
        }
    }
})
