package dev.ponkotuapps.picTsumu.common.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class InputSizeLimitTest : FreeSpec() {
    init {
        "source-based scaling interpolates the actual image factors including clipping" {
            val fixed = ProjectTable.AxisSizeMode.FIXED
            val table = ProjectTable(
                0,
                2,
                1,
                listOf(
                    ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(50, 50)),
                    ProjectTable.Cell(
                        1,
                        0,
                        "/b",
                        settings = ProjectTable.ImageSettings(scaleRatio = 0),
                        sourceSize = ProjectTable.SourceSize(200, 400),
                    ),
                ),
                emptyList(),
                rowSizes = mapOf(0 to ProjectTable.AxisSize(fixed, 100)),
                columnSizes = (0..1).associateWith { ProjectTable.AxisSize(fixed, 100) },
            )
            // Logical 200x100. Cell factors: 2 and 0.5 (cover with cropping).
            val dimensions = mapOf(
                0 to (32 to 16),
                7 to (80 to 40),
                10 to (100 to 50),
                13 to (190 to 95),
                20 to (400 to 200),
            )
            for ((ratio, expected) in dimensions) {
                val limit = ProjectTable.SizeLimit(inputRatio = ratio)
                val plan = TableLayout.plan(table.copy(output = table.output.copy(sizeLimit = limit)), "out", "work")
                plan.outputSize() shouldBe expected
                val images = plan.commands.filterIsInstance<DrawCommand.Image>()
                if (ratio == 10) images[0].bounds.width shouldBe 50f
                if (ratio == 20) images[1].bounds.height shouldBe 400f
                Json.decodeFromString<ProjectTable.SizeLimit>(Json.encodeToString(limit)) shouldBe limit
            }
            val noUpscale = table.copy(
                cells = listOf(
                    table.cells[0].copy(settings = ProjectTable.ImageSettings(allowUpscale = false)),
                    table.cells[1],
                )
            )
            TableLayout.plan(noUpscale, "out", "work").outputSize() shouldBe (200 to 100)
        }
        "minimum collapses to no upscaling for tiny images" {
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(4, 2))),
                emptyList(),
                ProjectTable.OutputSettings(sizeLimit = ProjectTable.SizeLimit(inputRatio = 0)),
            )
            TableLayout.plan(table, "out", "work").outputSize() shouldBe (4 to 2)
        }
        "input ratio must be between zero and twenty" {
            for (ratio in listOf(-1, 21)) {
                shouldThrow<IllegalArgumentException> {
                    ProjectTable.OutputSettings(sizeLimit = ProjectTable.SizeLimit(inputRatio = ratio)).validate()
                }
            }
        }
    }
}
