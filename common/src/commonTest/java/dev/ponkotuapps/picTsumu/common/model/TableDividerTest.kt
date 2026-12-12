package dev.ponkotuapps.picTsumu.common.model

import dev.ponkotuapps.picTsumu.common.archive.ArchiveManifest
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class TableDividerTest : FreeSpec() {
    init {
        val vertical = ProjectTable.Divider(4, 0xffff0000)
        val horizontal = ProjectTable.Divider(6, 0x8000ff00)
        val table = ProjectTable(
            0,
            2,
            2,
            (0..1).flatMap { y ->
                (0..1).map { x ->
                    ProjectTable.Cell(x, y, "/$x-$y", sourceSize = ProjectTable.SourceSize(10, 10))
                }
            },
            emptyList(),
            ProjectTable.OutputSettings(
                horizontalGap = 8,
                verticalGap = 2,
                verticalDivider = vertical,
                horizontalDivider = horizontal,
            ),
        )
        "divider and gap use their maximum and lines are centered within the spacing" {
            val request = TableLayout.plan(table, "out", "work")
            request.outputSize() shouldBe (36 to 38)
            request.commands.filterIsInstance<DrawCommand.Fill>().take(7) shouldBe listOf(
                DrawCommand.Fill(DrawBounds(0f, 0f, 36f, 38f), 0u),
                DrawCommand.Fill(DrawBounds(0f, 0f, 4f, 38f), vertical.argb.toUInt()),
                DrawCommand.Fill(DrawBounds(16f, 0f, 20f, 38f), vertical.argb.toUInt()),
                DrawCommand.Fill(DrawBounds(32f, 0f, 36f, 38f), vertical.argb.toUInt()),
                DrawCommand.Fill(DrawBounds(0f, 0f, 36f, 6f), horizontal.argb.toUInt()),
                DrawCommand.Fill(DrawBounds(0f, 16f, 36f, 22f), horizontal.argb.toUInt()),
                DrawCommand.Fill(DrawBounds(0f, 32f, 36f, 38f), horizontal.argb.toUInt()),
            )
            val image = request.commands.filterIsInstance<DrawCommand.Image>().last()
            image.bounds shouldBe DrawBounds(22f, 22f, 32f, 32f)
        }
        "zero thickness and fully transparent color suppress both drawing and spacing" {
            val settings = table.output.copy(
                horizontalGap = 2,
                verticalDivider = ProjectTable.Divider(8, 0x00ff0000),
                horizontalDivider = ProjectTable.Divider(0, 0xff00ff00),
            )
            val invisible = table.copy(output = settings)
            val absent = invisible.copy(
                output = settings.copy(
                    verticalDivider = ProjectTable.Divider(),
                    horizontalDivider = ProjectTable.Divider(),
                )
            )
            val request = TableLayout.plan(invisible, "out", "work")
            request.outputSize() shouldBe (22 to 22)
            request.commands shouldBe TableLayout.plan(absent, "out", "work").commands
            request.commands.filterIsInstance<DrawCommand.Fill>().size shouldBe 5
            TableLayout.previewPlan(invisible, "preview", "work", 11, 11) shouldBe
                TableLayout.previewPlan(absent, "preview", "work", 11, 11)
            settings.verticalDivider.effectiveThickness shouldBe 0L
            // Configured thickness remains available when color is restored.
            val restored = Json.decodeFromString<ProjectTable>(Json.encodeToString(invisible))
            restored shouldBe invisible
            val visible = restored.copy(
                output = settings.copy(verticalDivider = settings.verticalDivider.copy(argb = 0x01ff0000)),
            )
            TableLayout.plan(visible, "out", "work").outputSize() shouldBe (44 to 22)
        }
        "only visible divider axes reserve outer strips and interior gaps" {
            val invisibleVertical = vertical.copy(thickness = 30, argb = 0x00ff0000)
            val invisibleHorizontal = horizontal.copy(thickness = 30, argb = 0x0000ff00)
            val settings = table.output.copy(horizontalGap = 2, verticalDivider = invisibleVertical)
            val request = TableLayout.plan(table.copy(output = settings), "out", "work")
            request.outputSize() shouldBe (22 to 38)
            request.commands.filterIsInstance<DrawCommand.Fill>().filter { it.argb == horizontal.argb.toUInt() }
                .map { it.bounds } shouldBe listOf(
                DrawBounds(0f, 0f, 22f, 6f),
                DrawBounds(0f, 16f, 22f, 22f),
                DrawBounds(0f, 32f, 22f, 38f),
            )
            val one = table.copy(
                columns = 1,
                rows = 1,
                cells = listOf(table.cells.first()),
                output = settings.copy(
                    horizontalDivider = invisibleHorizontal,
                    outer = ProjectTable.Padding(1, 2, 3, 4),
                    innerFrame = ProjectTable.Padding(5, 6, 7, 8),
                ),
            )
            val oneRequest = TableLayout.plan(one, "out", "work")
            oneRequest.outputSize() shouldBe (26 to 30)
            oneRequest.commands.filterIsInstance<DrawCommand.Image>().single().bounds shouldBe
                DrawBounds(6f, 8f, 16f, 18f)
        }
        "merged rectangles interrupt both divider directions even where the merge is empty or transparent" {
            val fixed = ProjectTable.AxisSize(ProjectTable.AxisSizeMode.FIXED, 10)
            val grid = ProjectTable(
                0,
                4,
                3,
                listOf(
                    ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(10, 10)),
                    ProjectTable.Cell(3, 2, "/b", sourceSize = ProjectTable.SourceSize(10, 10)),
                ),
                listOf(
                    ProjectTable.Merge(0, 0, 1, 1, ProjectTable.Point(0, 0)),
                    ProjectTable.Merge(2, 0, 3, 1, null),
                ),
                table.output.copy(
                    horizontalGap = 4,
                    verticalGap = 4,
                    verticalDivider = vertical.copy(thickness = 2),
                    horizontalDivider = horizontal.copy(thickness = 2),
                    sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_WITHIN, Long.MAX_VALUE),
                ),
                rowSizes = (0..2).associateWith { fixed },
                columnSizes = (0..3).associateWith { fixed },
            )
            val request = TableLayout.plan(grid, "out", "work")
            request.outputSize() shouldBe (56 to 42)
            val fills = request.commands.filterIsInstance<DrawCommand.Fill>()
            fills.filter { it.argb == vertical.argb.toUInt() }.map { it.bounds } shouldBe listOf(
                DrawBounds(0f, 0f, 2f, 42f),
                DrawBounds(13f, 27f, 15f, 42f),
                DrawBounds(27f, 0f, 29f, 42f),
                DrawBounds(41f, 27f, 43f, 42f),
                DrawBounds(54f, 0f, 56f, 42f),
            )
            fills.filter { it.argb == horizontal.argb.toUInt() }.map { it.bounds } shouldBe listOf(
                DrawBounds(0f, 0f, 56f, 2f),
                DrawBounds(0f, 27f, 56f, 29f),
                DrawBounds(0f, 40f, 56f, 42f),
            )
        }
        "T junction endpoints stop at the perpendicular junction even when image gaps are wider" {
            val fixed = ProjectTable.AxisSize(ProjectTable.AxisSizeMode.FIXED, 10)
            val grid = ProjectTable(
                0,
                2,
                3,
                listOf(
                    ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(10, 10)),
                    ProjectTable.Cell(0, 1, "/b", sourceSize = ProjectTable.SourceSize(10, 10)),
                    ProjectTable.Cell(1, 2, "/c", sourceSize = ProjectTable.SourceSize(10, 10)),
                ),
                listOf(ProjectTable.Merge(0, 1, 1, 1, ProjectTable.Point(0, 1))),
                table.output.copy(
                    horizontalGap = 8,
                    verticalGap = 8,
                    verticalDivider = vertical.copy(thickness = 2),
                    horizontalDivider = horizontal.copy(thickness = 2),
                    sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_WITHIN, Long.MAX_VALUE),
                ),
                rowSizes = (0..2).associateWith { fixed },
                columnSizes = (0..1).associateWith { fixed },
            )
            val request = TableLayout.plan(grid, "out", "work")
            request.outputSize() shouldBe (32 to 50)
            // Row starts are 2,20,38; the junctions bordering the merged row are [15,17) and [33,35).
            val fills = request.commands.filterIsInstance<DrawCommand.Fill>()
            fills.filter { it.argb == vertical.argb.toUInt() }.map { it.bounds } shouldBe listOf(
                DrawBounds(0f, 0f, 2f, 50f),
                DrawBounds(15f, 0f, 17f, 17f),
                DrawBounds(15f, 33f, 17f, 50f),
                DrawBounds(30f, 0f, 32f, 50f),
            )
            val noHorizontal = grid.copy(
                output = grid.output.copy(horizontalDivider = ProjectTable.Divider(30, 0x0000ff00)),
            )
            val noHorizontalRequest = TableLayout.plan(noHorizontal, "out", "work")
            noHorizontalRequest.outputSize() shouldBe (32 to 46)
            noHorizontalRequest.commands.filterIsInstance<DrawCommand.Fill>()
                .filter { it.argb == vertical.argb.toUInt() }.map { it.bounds } shouldBe listOf(
                DrawBounds(0f, 0f, 2f, 46f),
                DrawBounds(15f, 0f, 17f, 14f),
                DrawBounds(15f, 32f, 17f, 46f),
                DrawBounds(30f, 0f, 32f, 46f),
            )
            val preview = TableLayout.previewPlan(grid, "preview", "work", 16, 25)
            preview.outputSize() shouldBe (16 to 25)
            val previewFills = preview.commands.filterIsInstance<DrawCommand.Fill>()
            previewFills.filter { it.argb == vertical.argb.toUInt() }.map { it.bounds } shouldBe listOf(
                DrawBounds(0f, 0f, 1f, 25f),
                DrawBounds(7.5f, 0f, 8.5f, 8.5f),
                DrawBounds(7.5f, 16.5f, 8.5f, 25f),
                DrawBounds(15f, 0f, 16f, 25f),
            )
            // Transpose the entire layout to exercise horizontal T junctions as well.
            val transposed = grid.copy(
                columns = grid.rows,
                rows = grid.columns,
                cells = grid.cells.map { it.copy(x = it.y, y = it.x) },
                merges = listOf(ProjectTable.Merge(1, 0, 1, 1, ProjectTable.Point(1, 0))),
                rowSizes = grid.columnSizes,
                columnSizes = grid.rowSizes,
                output = grid.output.copy(
                    horizontalDivider = grid.output.verticalDivider,
                    verticalDivider = grid.output.horizontalDivider,
                ),
            )
            val transposedFills = TableLayout.plan(transposed, "out", "work")
                .commands.filterIsInstance<DrawCommand.Fill>()
            transposedFills.filter { it.argb == vertical.argb.toUInt() }.map { it.bounds } shouldBe listOf(
                DrawBounds(0f, 0f, 50f, 2f),
                DrawBounds(0f, 15f, 17f, 17f),
                DrawBounds(33f, 15f, 50f, 17f),
                DrawBounds(0f, 30f, 50f, 32f),
            )
        }
        "divider geometry and colors scale together with the output and round trip through an archive" {
            val scaled = table.copy(
                output = table.output.copy(sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_FIXED, 76))
            )
            val request = TableLayout.plan(scaled, "out", "work")
            request.outputSize() shouldBe (72 to 76)
            request.commands.filterIsInstance<DrawCommand.Fill>()[1] shouldBe
                DrawCommand.Fill(DrawBounds(0f, 0f, 8f, 76f), vertical.argb.toUInt())
            val names = scaled.cells.mapIndexed { i, cell -> cell.imageFile to i.toString().padStart(6, '0') }.toMap()
            val archive = ArchiveManifest.fromTable(scaled, ArchiveManifest.Settings(0, 0)) { names.getValue(it) }
            val restored = Json.decodeFromString<ArchiveManifest>(Json.encodeToString(archive)).toTable(scaled.output) {
                names.entries.single { entry -> entry.value == it }.key
            }
            restored shouldBe scaled
            Json.decodeFromString<ProjectTable>(Json.encodeToString(scaled)) shouldBe scaled
        }
        "single image has four outer dividers inside both frames without reserving interior gaps" {
            val one = table.copy(
                columns = 1,
                rows = 1,
                cells = listOf(table.cells.first()),
                output = table.output.copy(
                    outer = ProjectTable.Padding(1, 2, 3, 4),
                    innerFrame = ProjectTable.Padding(5, 6, 7, 8),
                    horizontalGap = 100,
                    verticalGap = 100,
                ),
            )
            val request = TableLayout.plan(one, "out", "work")
            request.outputSize() shouldBe (34 to 42)
            val fills = request.commands.filterIsInstance<DrawCommand.Fill>()
            fills.drop(1).take(4) shouldBe listOf(
                DrawCommand.Fill(DrawBounds(6f, 8f, 10f, 30f), vertical.argb.toUInt()),
                DrawCommand.Fill(DrawBounds(20f, 8f, 24f, 30f), vertical.argb.toUInt()),
                DrawCommand.Fill(DrawBounds(6f, 8f, 24f, 14f), horizontal.argb.toUInt()),
                DrawCommand.Fill(DrawBounds(6f, 24f, 24f, 30f), horizontal.argb.toUInt()),
            )
            request.commands.filterIsInstance<DrawCommand.Image>().single().bounds shouldBe
                DrawBounds(10f, 14f, 20f, 24f)
        }
        "invalid divider thickness and ARGB values are rejected" {
            val invalid = listOf(
                ProjectTable.Divider(-1),
                ProjectTable.Divider(1, -1),
                ProjectTable.Divider(1, 1L shl 32),
            )
            for (divider in invalid) {
                shouldThrow<IllegalArgumentException> { table.output.copy(verticalDivider = divider).validate() }
                shouldThrow<IllegalArgumentException> { table.output.copy(horizontalDivider = divider).validate() }
            }
        }
    }
}
