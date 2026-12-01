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
        "a single image can replace an occupied merge without destroying the merge" {
            val settings = ProjectTable.ImageSettings(padding = ProjectTable.Padding(1, 2, 3, 4))
            val table = ProjectTable(0, 3, 1, listOf(ProjectTable.Cell(0, 0, "/a", settings),
                ProjectTable.Cell(1, 0, "/b")), listOf(ProjectTable.Merge(1, 0, 2, 0, ProjectTable.Point(2, 0))))
            val move = table.prepareMove(setOf(ProjectTable.Point(0, 0)), ProjectTable.Point(2, 0))
            move.overwrittenImages.map { it.imageFile } shouldBe listOf("/b")
            val result = move.apply()
            result.cells.single() shouldBe ProjectTable.Cell(0, 0, "/a", settings)
            result.merges.single() shouldBe ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(1, 0))
            result.columns shouldBe 2
            table.cells.size shouldBe 2
        }
        "a single image can enter an empty merge, and a merged source can move into another merge" {
            val empty = ProjectTable(0, 3, 1, listOf(ProjectTable.Cell(0, 0, "/a")),
                listOf(ProjectTable.Merge(1, 0, 2, 0, null)))
            val emptyMove = empty.prepareMove(setOf(ProjectTable.Point(0, 0)), ProjectTable.Point(1, 0))
            emptyMove.overwrittenImages shouldBe emptyList()
            emptyMove.apply().merges.single() shouldBe ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(0, 0))
            val merged = ProjectTable(0, 4, 1, listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(2, 0, "/b")),
                listOf(ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(1, 0)),
                    ProjectTable.Merge(2, 0, 3, 0, ProjectTable.Point(3, 0))))
            val result = merged.prepareMove(setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0)), ProjectTable.Point(3, 0)).apply()
            result.cells.single() shouldBe ProjectTable.Cell(2, 0, "/a")
            result.merges shouldBe listOf(ProjectTable.Merge(0, 0, 1, 0, null), merged.merges[1])
        }
        "range moves still reject partial overwrite of a merged cell" {
            val table = ProjectTable(0, 5, 1, listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 0, "/b"),
                ProjectTable.Cell(3, 0, "/c")), listOf(ProjectTable.Merge(3, 0, 4, 0, ProjectTable.Point(3, 0))))
            shouldThrow<IllegalArgumentException> {
                table.prepareMove(setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0)), ProjectTable.Point(2, 0))
            }
        }
        "image exchange preserves cell settings and merges while swapping image metadata" {
            val a = ProjectTable.Cell(0, 0, "/a", ProjectTable.ImageSettings(padding = ProjectTable.Padding(1, 2, 3, 4)),
                ProjectTable.SourceSize(80, 60), listOf("warning a"))
            val b = ProjectTable.Cell(2, 0, "/b", ProjectTable.ImageSettings(backgroundArgb = 0xffabcdef),
                ProjectTable.SourceSize(30, 90), listOf("warning b"))
            val table = ProjectTable(0, 4, 1, listOf(a, b), listOf(ProjectTable.Merge(2, 0, 3, 0, ProjectTable.Point(3, 0))))
            val exchanged = table.swapImages(ProjectTable.Point(0, 0), ProjectTable.Point(3, 0))
            exchanged.cells shouldBe listOf(a.copy(imageFile = b.imageFile, sourceSize = b.sourceSize, warnings = b.warnings),
                b.copy(imageFile = a.imageFile, sourceSize = a.sourceSize, warnings = a.warnings))
            exchanged.merges shouldBe table.merges
            exchanged.columns shouldBe table.columns
            exchanged.references().toSet() shouldBe table.references().toSet()
            shouldThrow<IllegalArgumentException> { table.swapImages(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0)) }
            shouldThrow<IllegalArgumentException> { table.swapImages(ProjectTable.Point(2, 0), ProjectTable.Point(3, 0)) }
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
        "four outside edges expand and normalize without overwriting images" {
            val table = ProjectTable(0, 2, 2, listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 1, "/b")), emptyList())
            val selected = setOf(ProjectTable.Point(0, 0))
            for ((target, expected) in listOf(
                ProjectTable.Point(-1, 1) to setOf(0 to 0, 2 to 0),
                ProjectTable.Point(2, 1) to setOf(1 to 0, 0 to 0),
                ProjectTable.Point(1, -1) to setOf(0 to 0, 0 to 2),
                ProjectTable.Point(1, 2) to setOf(0 to 1, 0 to 0),
            )) {
                val move = table.prepareMove(selected, target)
                move.overwrittenImages shouldBe emptyList()
                move.apply().cells.map { it.x to it.y }.toSet() shouldBe expected
            }
            shouldThrow<IllegalArgumentException> { table.prepareMove(selected, ProjectTable.Point(-1, -1)) }
        }
        "moving all images outside still normalizes to the smallest rectangle" {
            val table = ProjectTable(0, 2, 1, listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 0, "/b")), emptyList())
            val selected = setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0))
            for (target in listOf(ProjectTable.Point(-1, 0), ProjectTable.Point(2, 0), ProjectTable.Point(0, -1), ProjectTable.Point(0, 1))) {
                val result = table.prepareMove(selected, target).apply()
                result.columns shouldBe 2
                result.rows shouldBe 1
                result.cells.map { it.x to it.y } shouldBe listOf(0 to 0, 1 to 0)
            }
        }
        "external merge remains whole and respects dimension limits" {
            val table = ProjectTable(0, 3, 1, listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(2, 0, "/b")),
                listOf(ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(1, 0))))
            val result = table.prepareMove(setOf(ProjectTable.Point(1, 0)), ProjectTable.Point(-1, 0)).apply()
            result.merges.single() shouldBe ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(1, 0))
            result.cells.first().x shouldBe 0
            result.cells.last().x shouldBe 4
            val tall = ProjectTable(0, 1, 1024, listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(0, 1023, "/b")), emptyList())
            shouldThrow<IllegalArgumentException> { tall.prepareMove(setOf(ProjectTable.Point(0, 0)), ProjectTable.Point(0, -1)) }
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
