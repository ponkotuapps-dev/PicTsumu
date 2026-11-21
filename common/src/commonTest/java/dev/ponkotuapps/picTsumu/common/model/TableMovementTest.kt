package dev.ponkotuapps.picTsumu.common.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

class TableMovementTest : FreeSpec() {
    init {
        "sparse move preserves gaps and identifies overwritten images" {
            val table = ProjectTable(0, 4, 2, listOf(
                ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(2, 0, "/b"),
                ProjectTable.Cell(1, 1, "/c"), ProjectTable.Cell(3, 1, "/d"),
            ), emptyList())
            val move = table.prepareMove(setOf(ProjectTable.Point(0, 0), ProjectTable.Point(2, 0)), ProjectTable.Point(1, 1))
            move.overwrittenImages.map { it.imageFile } shouldBe listOf("/c", "/d")
            val result = move.apply()
            result.cells.map { it.imageFile }.toSet() shouldBe setOf("/a", "/b")
            result.cells.map { it.x to it.y }.toSet() shouldBe setOf(0 to 0, 2 to 0)
            table.cells.size shouldBe 4
        }
        "overlapping move reads original cells and does not warn for selected destinations" {
            val table = ProjectTable(0, 3, 1, listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 0, "/b"), ProjectTable.Cell(2, 0, "/c")), emptyList())
            val move = table.prepareMove(setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0)), ProjectTable.Point(1, 0))
            move.overwrittenImages.map { it.imageFile } shouldBe listOf("/c")
            move.apply().cells.map { it.imageFile } shouldBe listOf("/a", "/b")
        }
        "rejects move across merged cells without changing source" {
            val table = ProjectTable(0, 3, 1, listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 0, "/b")), listOf(ProjectTable.Merge(1, 0, 2, 0, ProjectTable.Point(1, 0))))
            shouldThrow<IllegalArgumentException> { table.prepareMove(setOf(ProjectTable.Point(0, 0)), ProjectTable.Point(1, 0)) }
            table.cells.size shouldBe 2
        }
        "moves a selected merge as a unit and preserves its restore position" {
            val table = ProjectTable(0, 5, 1, listOf(
                ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 0, "/b"), ProjectTable.Cell(4, 0, "/c"),
            ), listOf(ProjectTable.Merge(1, 0, 2, 0, ProjectTable.Point(2, 0))))
            val move = table.prepareMove(setOf(ProjectTable.Point(2, 0)), ProjectTable.Point(2, 0))
            move.overwrittenImages shouldBe emptyList()
            val result = move.apply()
            result.merges.single() shouldBe ProjectTable.Merge(2, 0, 3, 0, ProjectTable.Point(3, 0))
            result.cells.map { it.imageFile to it.x } shouldBe listOf("/a" to 0, "/b" to 2, "/c" to 4)
        }
        "fully covering a destination merge removes it after confirmation" {
            val table = ProjectTable(0, 3, 2, listOf(
                ProjectTable.Cell(0, 1, "/a"), ProjectTable.Cell(1, 1, "/b"), ProjectTable.Cell(1, 0, "/old"),
            ), listOf(ProjectTable.Merge(1, 0, 2, 0, ProjectTable.Point(2, 0))))
            val move = table.prepareMove(setOf(ProjectTable.Point(0, 1), ProjectTable.Point(1, 1)), ProjectTable.Point(1, 0))
            move.overwrittenImages.map { it.imageFile } shouldBe listOf("/old")
            val result = move.apply()
            result.merges shouldBe emptyList()
            result.cells.map { it.imageFile } shouldBe listOf("/a", "/b")
        }
    }
}
