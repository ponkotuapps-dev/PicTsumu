@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class ProjectTableTest : FreeSpec() {
    private val first = ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, "/one")), emptyList())

    init {
        "large sparse table and merge validation do not allocate the grid area" {
            val table = ProjectTable(
                0,
                100000,
                100000,
                listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(99999, 99999, "/b")),
                listOf(ProjectTable.Merge(0, 0, 99998, 99998, ProjectTable.Point(0, 0))),
            )
            table.validate()
            table.copy(merges = table.merges + ProjectTable.Merge(1, 1, 2, 2, null)).let {
                shouldThrow<IllegalArgumentException> { it.validate() }
            }
        }

        "sparse grid editing remains available beyond the old limits" {
            val size = 100000
            val a = ProjectTable.Cell(0, 0, "/a")
            val b = ProjectTable.Cell(size - 1, size - 1, "/b")
            val table = ProjectTable(0, size, size, listOf(a, b), emptyList())
            table.editGrid(GridEdit.INSERT_ROW, 1).rows shouldBe size + 1
            table.editGrid(GridEdit.INSERT_COLUMN, 1).columns shouldBe size + 1
            val selected = setOf(ProjectTable.Point(0, 0))
            val target = ProjectTable.Point(size, size - 1)
            table.prepareMoveSelection(selected).isTargetAllowed(target) shouldBe true
            table.prepareSwapSelection(selected).isTargetAllowed(target) shouldBe true
            table.prepareMove(selected, target).apply().columns shouldBe 2
            table.prepareSwap(selected, target).apply().columns shouldBe 2
            table.prepareMerge(selected + ProjectTable.Point(1, 0)).apply().merges.size shouldBe 1
        }

        "axis expansion checks Int coordinate representation rather than the previous limit" {
            val table = ProjectTable(
                0,
                Int.MAX_VALUE,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(Int.MAX_VALUE - 1, 0, "/b")),
                emptyList(),
            )
            table.validate()
            table.canInsertColumn(1) shouldBe false
            shouldThrow<IllegalArgumentException> { table.insertImage(Int.MAX_VALUE, 0, "/c") }
            shouldThrow<IllegalArgumentException> { table.prepareDropPlacement(Int.MAX_VALUE, 0, 1, 1) }
        }

        "rejectsInvalidTableAndImagePaths" {
            val bad = listOf(
                ProjectTable(1, 2, 1, listOf(ProjectTable.Cell(0, 0, "/one")), emptyList()),
                ProjectTable(
                    1,
                    1,
                    1,
                    listOf(ProjectTable.Cell(0, 0, "/one"), ProjectTable.Cell(0, 0, "/one")),
                    emptyList()
                ),
                ProjectTable(
                    1,
                    2,
                    1,
                    listOf(ProjectTable.Cell(0, 0, "/one")),
                    listOf(ProjectTable.Merge(0, 0, 1, 0, null))
                ),
                first.copy(cells = listOf(ProjectTable.Cell(0, 0, "relative"))),
            )
            bad.forEach { shouldThrow<IllegalArgumentException> { it.validate() } }
            first.validate()
            (ProjectTable.validImageFile("C:\\images\\one")) shouldBe true
            (ProjectTable.validImageFile("\\\\server\\share\\one")) shouldBe true
        }

        "image warnings are bounded and detached from mutable input" {
            val warnings = mutableListOf("warning")
            val table = first.copy(cells = listOf(first.cells.single().copy(warnings = warnings))).detached()
            warnings.add("changed")
            table.cells.single().warnings shouldBe listOf("warning")
            table.validate()
            shouldThrow<IllegalArgumentException> {
                first.copy(
                    cells = listOf(
                        first.cells.single().copy(warnings = List(ProjectTable.MAX_WARNINGS_PER_IMAGE + 1) { "x" })
                    )
                ).validate()
            }
            shouldThrow<IllegalArgumentException> {
                first.copy(
                    cells = listOf(
                        first.cells.single().copy(warnings = listOf("x".repeat(ProjectTable.MAX_WARNING_LENGTH + 1)))
                    )
                ).validate()
            }
        }

        "rejectsInvalidImageSettings" {
            val invalid = listOf(
                ProjectTable.ImageSettings(quarterTurns = 4),
                ProjectTable.ImageSettings(crop = ProjectTable.Crop(2, 0, 1, 1)),
                ProjectTable.ImageSettings(horizontalAlign = -1),
                ProjectTable.ImageSettings(backgroundArgb = 0x100000000L),
                ProjectTable.ImageSettings(scaleRatio = 11),
            )
            invalid.forEach { settings ->
                shouldThrow<IllegalArgumentException> {
                    first.copy(
                        cells = listOf(first.cells.single().copy(settings = settings))
                    ).validate()
                }
            }
        }

        "rejectsInvalidOutputSettings" {
            val invalid = listOf(
                ProjectTable.OutputSettings(horizontalGap = -1),
                ProjectTable.OutputSettings(backgroundArgb = 0x100000000L),
                ProjectTable.OutputSettings(jpegQuality = 0),
                ProjectTable.OutputSettings(nameTemplate = ""),
                ProjectTable.OutputSettings(sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_FIXED, 0)),
            )
            invalid.forEach { output ->
                shouldThrow<IllegalArgumentException> {
                    first.copy(
                        output = output
                    ).validate()
                }
            }
        }
    }
}
