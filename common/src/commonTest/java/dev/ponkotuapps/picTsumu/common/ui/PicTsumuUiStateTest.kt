@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntRect
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.DragControl
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.ui.table.rectangleCellBounds
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class PicTsumuUiStateTest : FreeSpec() {
    init {
        "drag control is restored from preferences and changes are persisted by UI state" {
            val store = PrefStoreMock()
            val pref = AppPref(store)
            pref.dragControl.set(DragControl.Rect)
            val state = PicTsumuUiState(preferences = pref)
            state.dragControl.value shouldBe DragControl.Rect
            state.setDragControl(DragControl.Pan)
            state.dragControl.value shouldBe DragControl.Pan
            AppPref(store).dragControl.value shouldBe DragControl.Pan
        }
        "cleanup warnings retain earlier paths and reasons" {
            val state = PicTsumuUiState()
            state.addCleanupWarning("/first" to "first error")
            state.addCleanupWarning("/second" to "second error")
            state.cleanupWarning shouldBe ("/first" to "first error")
            state.dismissCleanupWarning()
            state.cleanupWarning shouldBe ("/second" to "second error")
            state.dismissCleanupWarning()
            state.cleanupWarning shouldBe null
            state.addCleanupWarning("/third" to "third error")
            state.cleanupWarning shouldBe ("/third" to "third error")
        }
        "invalid folder draft does not overwrite committed output settings" {
            val state = PicTsumuUiState()
            state.updateOutputFolder("trip/2026")
            state.table.output.androidRelativeFolder shouldBe "trip/2026"
            state.updateOutputFolder("../invalid")
            state.outputFolder shouldBe "../invalid"
            state.table.output.androidRelativeFolder shouldBe "trip/2026"
        }
        "selecting any part of a merge toggles all covered cells" {
            val table = ProjectTable(
                0,
                3,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 0, "/b")),
                listOf(ProjectTable.Merge(1, 0, 2, 0, ProjectTable.Point(1, 0)))
            )
            val state = PicTsumuUiState(table)
            state.startSelection()
            state.toggleSelection(2, 0)
            state.selectedCells shouldBe setOf(ProjectTable.Point(1, 0), ProjectTable.Point(2, 0))
            state.toggleSelection(1, 0)
            state.selectedCells shouldBe emptySet()
            state.selecting shouldBe true
        }
        "rectangle selection clips to the table and toggles every intersecting logical merge once" {
            val table = ProjectTable(
                0,
                4,
                2,
                listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(3, 1, "/b")),
                listOf(ProjectTable.Merge(1, 0, 2, 1, null))
            )
            val state = PicTsumuUiState(table)
            val merged = setOf(
                ProjectTable.Point(1, 0),
                ProjectTable.Point(2, 0),
                ProjectTable.Point(1, 1),
                ProjectTable.Point(2, 1)
            )
            val ordinary = setOf(ProjectTable.Point(0, 0), ProjectTable.Point(0, 1))
            val bounds = rectangleCellBounds(Offset(255f, 210f), Offset(75f, 90f), 100, 100, 100, 4, 2)
            bounds shouldBe IntRect(0, 0, 2, 2)
            state.toggleRectangleSelection(bounds, table.revision)
            state.selectedCells shouldBe ordinary + merged
            // 代表セルに触れずに、結合の右下だけをドラッグして全体を解除。
            state.toggleRectangleSelection(IntRect(2, 1, 3, 2), table.revision)
            state.selectedCells shouldBe ordinary
            state.toggleRectangleSelection(IntRect(0, 0, 3, 2), table.revision)
            state.selectedCells shouldBe merged
            state.toggleRectangleSelection(IntRect(2, 0, 2, 2), table.revision)
            state.selectedCells shouldBe merged
            state.toggleRectangleSelection(IntRect(1, 0, 3, 2), table.revision)
            state.selectedCells shouldBe emptySet()
            state.selecting shouldBe true
        }
        "preview allows output metadata but rejects visual edits and other busy states" {
            val state = PicTsumuUiState()
            state.updateBusyReason(BusyReason.PREVIEW)
            state.updateOutputName("new-name")
            state.updateOutputFolder("subfolder")
            state.updateOutputSettings(
                state.table.output.copy(format = ProjectTable.OutputFormat.JPEG, jpegQuality = 80)
            )
            state.outputName shouldBe "new-name"
            state.outputFolder shouldBe "subfolder"
            state.table.output.format shouldBe ProjectTable.OutputFormat.JPEG
            state.busyReason shouldBe BusyReason.PREVIEW
            shouldThrow<IllegalStateException> {
                state.updateOutputSettings(
                    state.table.output.copy(backgroundArgb = 0xff123456)
                )
            }
            shouldThrow<IllegalStateException> { state.startSelection() }
            state.updateBusyReason(BusyReason.SAVING)
            shouldThrow<IllegalStateException> { state.updateOutputName("blocked") }
            shouldThrow<IllegalStateException> { state.updateOutputFolder("blocked") }
            shouldThrow<IllegalStateException> {
                state.updateOutputSettings(
                    state.table.output.copy(format = ProjectTable.OutputFormat.PNG)
                )
            }
        }
        "selection stays active when its last cell is deselected" {
            val state = PicTsumuUiState()
            state.startSelection()
            state.toggleSelection(0, 0)
            state.toggleSelection(0, 0)
            state.selecting shouldBe true
            state.selectedCells shouldBe emptySet()
            state.endSelection()
            state.selecting shouldBe false
            state.updateBusyReason(BusyReason.SAVING)
            shouldThrow<IllegalStateException> { state.startSelection() }
        }
        "committedTableReplacesStateOnlyWhenIdle" {
            val state = PicTsumuUiState()
            val committed = state.table.copy(revision = 1, cells = listOf(ProjectTable.Cell(0, 0, "/image")))
            state.updateBusyReason(BusyReason.SAVING)
            shouldThrow<IllegalStateException> { state.replaceTable(committed) }
            (state.table.cells.isEmpty()) shouldBe true
            state.clearBusyReason(BusyReason.SAVING)
            state.replaceTable(committed)
            (state.table) shouldBe (committed)
            (state.outputName) shouldBe (committed.output.nameTemplate)
        }
        "tabChangesAndProcessingPreserveTableAndSettings" {
            val state = PicTsumuUiState()
            state.select(Screen.Save)
            state.updateOutputName("example")
            state.select(Screen.Table)
            state.select(Screen.Save)
            (state.outputName) shouldBe ("example")
            (state.table.output.nameTemplate) shouldBe ("example")
            (state.table.columns) shouldBe (1)
            state.updateBusyReason(BusyReason.SAVING)
            shouldThrow<IllegalStateException> { state.updateOutputName("changed") }
            (state.table.output.nameTemplate) shouldBe ("example")
            state.clearBusyReason(BusyReason.SAVING)
            state.updateOutputName("")
            (state.outputName) shouldBe ("")
            (state.table.output.nameTemplate) shouldBe ("example")
        }
        "busy reasons gate editing and stale completions cannot clear another operation" {
            val state = PicTsumuUiState()
            state.busyReason shouldBe BusyReason.IDLE
            for (reason in BusyReason.entries.filter { it != BusyReason.IDLE }) {
                state.updateBusyReason(reason)
                state.isBusy shouldBe true
                if (reason == BusyReason.PREVIEW) {
                    state.updateOutputName("allowed")
                } else {
                    shouldThrow<IllegalStateException> { state.updateOutputName("not allowed") }
                }
                shouldThrow<IllegalStateException> { state.startSelection() }
                state.clearBusyReason(BusyReason.IDLE)
                state.busyReason shouldBe reason
                state.clearBusyReason(reason)
                state.isBusy shouldBe false
            }
        }
        "loading rejects every other busy reason without changing state" {
            for (reason in BusyReason.entries.filter { it != BusyReason.IDLE && it != BusyReason.LOADING }) {
                val state = PicTsumuUiState()
                state.updateOutputName("preserve")
                state.updateBusyReason(reason)
                val before = state.snapshot.value
                shouldThrow<IllegalStateException> { state.beginLoading() }
                state.snapshot.value shouldBe before
            }
        }
        "loading can start from idle or an existing loading reservation" {
            val state = PicTsumuUiState()
            state.beginLoading()
            state.busyReason shouldBe BusyReason.LOADING
            state.beginLoading()
            state.busyReason shouldBe BusyReason.LOADING
            state.loadStatus shouldBe LoadStatus.LOADING
            state.completeLoading(ProjectTable(0, 1, 1, emptyList(), emptyList()))
            state.busyReason shouldBe BusyReason.IDLE
            state.isBusy shouldBe false
        }
        "loading and failed projects reject edits while retaining the save state" {
            val state = PicTsumuUiState()
            state.setSaveState(SaveState.Running)
            state.beginSave()
            state.reportSaveProgress(4, 10)
            state.beginLoading()
            state.loadStatus shouldBe LoadStatus.LOADING
            shouldThrow<IllegalStateException> { state.updateOutputName("new") }
            state.failLoading()
            state.loadStatus shouldBe LoadStatus.FAILED
            shouldThrow<IllegalStateException> { state.startSelection() }
            val table = ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, "/image")), emptyList())
            state.completeLoading(table)
            state.loadStatus shouldBe LoadStatus.READY
            state.table shouldBe table
            state.saveState.value shouldBe SaveState.Running
            state.saveProgress.value.row shouldBe 4L
        }
    }
}
