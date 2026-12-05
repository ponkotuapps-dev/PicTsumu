@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class ProjectTableTest : FreeSpec() {
    private val first = ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, "/one")), emptyList())

    init {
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
                ProjectTable.ImageSettings(padding = ProjectTable.Padding(left = -1)),
                ProjectTable.ImageSettings(backgroundArgb = 0x100000000L),
                ProjectTable.ImageSettings(sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.AREA_FIXED, 0)),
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
