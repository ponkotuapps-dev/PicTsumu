package dev.ponkotuapps.picTsumu.common.model

import dev.ponkotuapps.picTsumu.common.archive.ArchiveManifest
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class WhitespaceReductionTest : FreeSpec() {
    private fun logicalPlan(table: ProjectTable, options: LayoutOptions = LayoutOptions()) = TableLayout.plan(
        table.copy(
            output = table.output.copy(
                sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_WITHIN, Long.MAX_VALUE),
            ),
        ),
        "out",
        "work",
        options,
    )

    init {
        val reduce = ProjectTable.AxisSize(reduceWhitespace = true)
        val fixed = ProjectTable.AxisSizeMode.FIXED
        "both axes reduce excess margins without changing common padding, image scale, or disabled axes" {
            val table = ProjectTable(
                0,
                2,
                2,
                listOf(
                    ProjectTable.Cell(
                        0,
                        0,
                        "/a",
                        settings = ProjectTable.ImageSettings(allowUpscale = false),
                        sourceSize = ProjectTable.SourceSize(20, 20),
                    ),
                    ProjectTable.Cell(1, 0, "/b", sourceSize = ProjectTable.SourceSize(100, 20)),
                    ProjectTable.Cell(0, 1, "/c", sourceSize = ProjectTable.SourceSize(20, 100)),
                    ProjectTable.Cell(1, 1, "/d", sourceSize = ProjectTable.SourceSize(100, 100)),
                ),
                emptyList(),
                ProjectTable.OutputSettings(imagePadding = ProjectTable.Padding(5, 5, 5, 5)),
            )
            val disabled = ProjectTable.AxisSize(reduceWhitespace = false)
            ProjectTable.AxisSize.default.reduceWhitespace shouldBe true
            disabled.isDefault shouldBe false
            Json.decodeFromString<ProjectTable.AxisSize>(Json.encodeToString(disabled)) shouldBe disabled
            val baseline = logicalPlan(
                table.copy(
                    columnSizes = (0..1).associateWith { disabled },
                    rowSizes = (0..1).associateWith { disabled },
                )
            )
            baseline.outputSize() shouldBe (140 to 140)
            val reduced = table.copy(columnSizes = mapOf(1 to disabled), rowSizes = mapOf(1 to disabled))
            logicalPlan(table).commands shouldBe logicalPlan(reduced).commands
            val result = logicalPlan(reduced)
            result.outputSize() shouldBe (100 to 100)
            val images = result.commands.filterIsInstance<DrawCommand.Image>()
            images.first().bounds shouldBe DrawBounds(5f, 5f, 25f, 25f)
            images.first().clipBounds shouldBe DrawBounds(5f, 5f, 25f, 25f)
            images.last().clipBounds shouldBe DrawBounds(35f, 35f, 95f, 95f)
            images.map { it.bounds.width to it.bounds.height } shouldBe
                baseline.commands.filterIsInstance<DrawCommand.Image>().map { it.bounds.width to it.bounds.height }
            // Source-based output sizing must retain the baseline cell magnification.
            TableLayout.plan(reduced, "out", "work").outputSize() shouldBe (100 to 100)
            val preview = TableLayout.previewPlan(reduced, "preview", "work", 50, 50)
            preview.outputSize() shouldBe (50 to 50)
            preview.commands.filterIsInstance<DrawCommand.Image>().first().bounds shouldBe
                DrawBounds(2.5f, 2.5f, 12.5f, 12.5f)
        }
        "mixed cover and contain preserves baseline image factor and crop rather than recomputing it" {
            val table = ProjectTable(
                0,
                2,
                1,
                listOf(
                    ProjectTable.Cell(
                        0,
                        0,
                        "/a",
                        settings = ProjectTable.ImageSettings(scaleRatio = 5),
                        sourceSize = ProjectTable.SourceSize(100, 100),
                    ),
                    ProjectTable.Cell(1, 0, "/b", sourceSize = ProjectTable.SourceSize(300, 100)),
                ),
                emptyList(),
                rowSizes = mapOf(0 to ProjectTable.AxisSize(fixed, 100)),
                columnSizes = mapOf(0 to reduce),
            )
            val request = logicalPlan(table)
            request.outputSize() shouldBe (350 to 100)
            val first = request.commands.filterIsInstance<DrawCommand.Image>().first()
            first.bounds shouldBe DrawBounds(0f, -25f, 150f, 125f)
            first.visibleBounds shouldBe DrawBounds(0f, 0f, 150f, 100f)
            TableLayout.plan(table, "out", "work").outputSize() shouldBe (233 to 67)
        }
        "auto and at-least respect their minimum and fixed sizes cannot be reduced" {
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(200, 100))),
                emptyList(),
                rowSizes = mapOf(0 to ProjectTable.AxisSize(fixed, 25)),
            )
            val cases = listOf(
                reduce to 50,
                ProjectTable.AxisSize(ProjectTable.AxisSizeMode.AUTO, reduceWhitespace = true) to 60,
                ProjectTable.AxisSize(ProjectTable.AxisSizeMode.AT_LEAST, 80, reduceWhitespace = true) to 80,
                ProjectTable.AxisSize(fixed, 200) to 200,
            )
            for ((setting, width) in cases) {
                val result = logicalPlan(
                    table.copy(columnSizes = mapOf(0 to setting)),
                    LayoutOptions(emptyColumnWidth = 60f),
                )
                result.outputSize() shouldBe (width to 25)
            }
            shouldThrow<IllegalArgumentException> {
                ProjectTable.AxisSize(fixed, 100, reduceWhitespace = true).validate()
            }
        }
        "merged cells share reduction across selected tracks while preserving gap and common padding" {
            val table = ProjectTable(
                0,
                2,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(100, 100))),
                listOf(ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(0, 0))),
                output = ProjectTable.OutputSettings(
                    horizontalGap = 10,
                    imagePadding = ProjectTable.Padding(5, 5, 5, 5),
                    verticalDivider = ProjectTable.Divider(2, 0xff000000),
                ),
                rowSizes = mapOf(0 to ProjectTable.AxisSize(fixed, 60)),
                columnSizes = mapOf(0 to reduce, 1 to reduce),
            )
            val request = logicalPlan(table)
            request.outputSize() shouldBe (64 to 60)
            request.commands.filterIsInstance<DrawCommand.Image>().single().bounds shouldBe
                DrawBounds(7f, 5f, 57f, 55f)
            // Only selected tracks may lose width; a fixed track consumes its whole dimension.
            val mixed = table.copy(columnSizes = mapOf(0 to reduce, 1 to ProjectTable.AxisSize(fixed, 40)))
            logicalPlan(mixed).outputSize() shouldBe (64 to 60)
            val archive = ArchiveManifest.fromTable(table, ArchiveManifest.Settings(0, 0)) { "000000" }
            Json.decodeFromString<ArchiveManifest>(Json.encodeToString(archive))
                .toTable(ProjectTable.OutputSettings()) { "/a" } shouldBe table
            Json.decodeFromString<ProjectTable>(Json.encodeToString(table)) shouldBe table
        }
        "direct image constraints take precedence over shared merged slack" {
            val sizes = floatArrayOf(100f, 100f, 100f)
            reduceTrackWhitespace(
                sizes,
                (0..2).associateWith { reduce },
                0f,
                listOf(
                    WhitespaceConstraint(0, 2, 90.0),
                    WhitespaceConstraint(0, 0, 0.0),
                    WhitespaceConstraint(1, 1, 20.0),
                ),
            )
            // The merged constraint can consume at most 90 across the eligible tracks.
            sizes.toList() shouldBe listOf(100f, 85f, 25f)

            val withEmptyTrack = floatArrayOf(50f, 100f)
            reduceTrackWhitespace(
                withEmptyTrack,
                (0..1).associateWith { reduce },
                0f,
                listOf(WhitespaceConstraint(0, 0, 20.0)),
            )
            withEmptyTrack.toList() shouldBe listOf(30f, 100f)
        }
    }
}
