package dev.ponkotuapps.picTsumu.common.model

import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

class PreviewPlanTest : FreeSpec() {
    init {
        "preview retains transparency regardless of output format" {
            val base = ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(20, 10))), emptyList())
            val png = TableLayout.previewPlan(base, "/preview.webp", "/work", 100, 100)
            val jpeg = TableLayout.previewPlan(base.copy(output = base.output.copy(format = ProjectTable.OutputFormat.JPEG)), "/preview.webp", "/work", 100, 100)
            jpeg.commands shouldBe png.commands
            jpeg.format shouldBe ProjectTable.OutputFormat.WEBP
        }
        "preview preserves layout and fits the UI viewport" {
            val table = ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(400, 200))), emptyList())
            val request = TableLayout.previewPlan(table, "/preview.webp", "/work", 100, 100)
            request.outputSize() shouldBe (100 to 50)
            request.format shouldBe ProjectTable.OutputFormat.WEBP
            request.webpQuality shouldBe 90
            val image = request.commands.filterIsInstance<DrawCommand.Image>().single()
            image.bounds shouldBe DrawBounds(0f, 0f, 100f, 50f)
        }
        "small images are not enlarged and a thin image remains visible" {
            fun preview(width: Long, height: Long) = TableLayout.previewPlan(
                ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(width, height))), emptyList()),
                "/preview.webp", "/work", 100, 100)
            preview(20, 10).outputSize() shouldBe (20 to 10)
            preview(1000, 1).outputSize() shouldBe (100 to 1)
        }
    }
}
