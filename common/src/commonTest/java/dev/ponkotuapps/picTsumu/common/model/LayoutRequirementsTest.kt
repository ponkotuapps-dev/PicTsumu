@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class LayoutRequirementsTest : FreeSpec({
    "複数の結合セルはそれぞれ独立に要求し最大値を取る" {
        val a = ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(120, 10))
        val b = ProjectTable.Cell(1, 1, "/b", sourceSize = ProjectTable.SourceSize(180, 10))
        val c = ProjectTable.Cell(0, 1, "/c", sourceSize = ProjectTable.SourceSize(100, 10))
        val table = ProjectTable(
            0,
            3,
            2,
            listOf(a, b, c),
            listOf(
                ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(0, 0)),
                ProjectTable.Merge(1, 1, 2, 1, ProjectTable.Point(1, 1)),
            ),
            columnSizes = (0..2).associateWith { ProjectTable.AxisSize(ProjectTable.AxisSizeMode.AUTO) },
        )
        val request = TableLayout.plan(table, "/out", "/work")
        request.outputSize() shouldBe (280 to 20)
        val images = request.commands.filterIsInstance<DrawCommand.Image>().associateBy { it.filePath }
        images.getValue("/a").bounds shouldBe DrawBounds(35f, 0f, 155f, 10f)
        images.getValue("/b").bounds shouldBe DrawBounds(100f, 10f, 280f, 20f)
        images.getValue("/c").bounds shouldBe DrawBounds(0f, 10f, 100f, 20f)
        TableLayout.plan(table.copy(cells = table.cells.reversed(), merges = table.merges.reversed()), "/out", "/work")
            .commands shouldBe request.commands
    }
    "空行列の最低寸法と外枠二層を描画順に反映する" {
        val image = ProjectTable.Cell(
            0,
            0,
            "/a",
            sourceSize = ProjectTable.SourceSize(4, 2),
            settings = ProjectTable.ImageSettings(allowUpscale = false, allowDownscale = false)
        )
        val output = ProjectTable.OutputSettings(
            outer = ProjectTable.Padding(1, 2, 3, 4),
            outerFrameArgb = 0xff112233,
            innerFrame = ProjectTable.Padding(5, 6, 7, 8),
            innerFrameArgb = 0xff445566,
            backgroundArgb = 0xffabcdef,
            imagePadding = ProjectTable.Padding(1, 2, 3, 4),
        )
        val auto = mapOf(0 to ProjectTable.AxisSize(ProjectTable.AxisSizeMode.AUTO))
        val table = ProjectTable(0, 1, 1, listOf(image), emptyList(), output, rowSizes = auto, columnSizes = auto)
        val request = TableLayout.plan(
            table,
            "/out",
            "/work",
            LayoutOptions(emptyRowHeight = 20f, emptyColumnWidth = 30f)
        )
        request.outputSize() shouldBe (46 to 40)
        request.commands[0] shouldBe DrawCommand.Fill(DrawBounds(0f, 0f, 46f, 40f), 0xffabcdefu)
        request.commands[1] shouldBe DrawCommand.Stroke(DrawBounds(0f, 0f, 46f, 40f), 0xff112233u, 2f, 4f, 1f, 3f)
        request.commands[2] shouldBe DrawCommand.Stroke(DrawBounds(1f, 2f, 43f, 36f), 0xff445566u, 6f, 8f, 5f, 7f)
        request.commands.filterIsInstance<DrawCommand.Image>().single().bounds shouldBe DrawBounds(18f, 16f, 22f, 18f)
        Json.decodeFromString<ProjectTable>(Json.encodeToString(table)) shouldBe table
    }
    "区切り線が結合セルより広くても負の行列寸法を作らない" {
        val image = ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(2, 1))
        val table = ProjectTable(
            0,
            2,
            1,
            listOf(image),
            listOf(ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(0, 0))),
            ProjectTable.OutputSettings(horizontalGap = 10)
        )
        val request = TableLayout.plan(table, "/out", "/work")
        request.outputSize() shouldBe (10 to 1)
        request.commands.filterIsInstance<DrawCommand.Image>().single().bounds shouldBe DrawBounds(4f, 0f, 6f, 1f)
    }
    "空行列の不正な最低寸法を拒否する" {
        shouldThrow<IllegalArgumentException> { LayoutOptions(emptyRowHeight = -1f) }
        shouldThrow<IllegalArgumentException> { LayoutOptions(emptyColumnWidth = Float.NaN) }
        shouldThrow<IllegalArgumentException> { LayoutOptions(emptyRowHeight = Float.POSITIVE_INFINITY) }
    }
    "出力の以内と固定の制約を多様な縦横比で満たす" {
        val cases = listOf(1L to 1L, 1L to 1000L, 1000L to 1L, 3L to 7L, 7L to 3L, 91L to 89L)
        val modes = listOf(
            ProjectTable.LimitMode.LONG_WITHIN,
            ProjectTable.LimitMode.SHORT_WITHIN,
            ProjectTable.LimitMode.AREA_WITHIN,
            ProjectTable.LimitMode.LONG_FIXED,
            ProjectTable.LimitMode.SHORT_FIXED
        )
        for ((width, height) in cases) for (limit in listOf(1L, 2L, 7L, 100L)) for (mode in modes) {
            val cell = ProjectTable.Cell(0, 0, "/image", sourceSize = ProjectTable.SourceSize(width, height))
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(cell),
                emptyList(),
                ProjectTable.OutputSettings(sizeLimit = ProjectTable.SizeLimit(mode, limit))
            )
            val (w, h) = requireNotNull(TableLayout.plan(table, "/out", "/work").outputSize())
            (w > 0 && h > 0) shouldBe true
            when (mode) {
                ProjectTable.LimitMode.LONG_WITHIN -> (maxOf(w, h) <= limit) shouldBe true
                ProjectTable.LimitMode.SHORT_WITHIN -> (minOf(w, h) <= limit) shouldBe true
                ProjectTable.LimitMode.AREA_WITHIN -> (w.toLong() * h <= limit) shouldBe true
                ProjectTable.LimitMode.LONG_FIXED -> maxOf(w, h).toLong() shouldBe limit
                ProjectTable.LimitMode.SHORT_FIXED -> minOf(w, h).toLong() shouldBe limit
                else -> error("unexpected mode")
            }
        }
    }
})
