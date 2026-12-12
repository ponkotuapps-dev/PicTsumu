package dev.ponkotuapps.picTsumu.common.archive

import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import kotlinx.serialization.Serializable

/** ZIP と展開ディレクトリで共通の、端末に依存しない表データ。 */
@Serializable
data class ArchiveManifest(
    val version: Int = 1,
    val columns: Int,
    val rows: Int,
    val cells: List<Cell>,
    val merges: List<ProjectTable.Merge>,
    val layout: Layout,
    val settings: Settings,
    val rowSizes: Map<Int, ProjectTable.AxisSize> = emptyMap(),
    val columnSizes: Map<Int, ProjectTable.AxisSize> = emptyMap(),
) {
    companion object {
        /** 画像パスを ZIP 内の識別名に置換し、表設定をポータブルにする。 */
        fun fromTable(table: ProjectTable, settings: Settings, imageName: (String) -> String): ArchiveManifest {
            table.validate()
            val output = table.output
            return ArchiveManifest(
                columns = table.columns,
                rows = table.rows,
                cells = table.cells.map {
                    Cell(
                        it.x,
                        it.y,
                        imageName(it.imageFile),
                        it.settings,
                        it.sourceSize,
                        it.warnings,
                    )
                },
                merges = table.merges,
                rowSizes = table.rowSizes,
                columnSizes = table.columnSizes,
                layout = Layout(
                    output.outer,
                    output.horizontalGap,
                    output.verticalGap,
                    output.backgroundArgb,
                    output.sizeLimit,
                    output.outerFrameArgb,
                    output.innerFrame,
                    output.innerFrameArgb,
                    output.imagePadding,
                    output.verticalDivider,
                    output.horizontalDivider,
                ),
                settings = settings,
            ).also { it.validate() }
        }
    }

    /** 画像データは images/ 内の識別名で参照する。 */
    @Serializable
    data class Cell(
        val x: Int,
        val y: Int,
        val image: String,
        val settings: ProjectTable.ImageSettings,
        val sourceSize: ProjectTable.SourceSize?,
        val warnings: List<String>,
    )

    /** 出力先・ファイル名・形式・品質を含まないレイアウト。 */
    @Serializable
    data class Layout(
        val outer: ProjectTable.Padding,
        val horizontalGap: Long,
        val verticalGap: Long,
        val backgroundArgb: Long,
        val sizeLimit: ProjectTable.SizeLimit,
        val outerFrameArgb: Long,
        val innerFrame: ProjectTable.Padding,
        val innerFrameArgb: Long,
        val imagePadding: ProjectTable.Padding = ProjectTable.Padding(),
        val verticalDivider: ProjectTable.Divider = ProjectTable.Divider(),
        val horizontalDivider: ProjectTable.Divider = ProjectTable.Divider(),
    ) {
        /** 呼出し元の保存先・形式・品質を残して適用する。 */
        fun applyTo(output: ProjectTable.OutputSettings): ProjectTable.OutputSettings = output.copy(
            outer = outer,
            horizontalGap = horizontalGap,
            verticalGap = verticalGap,
            backgroundArgb = backgroundArgb,
            sizeLimit = sizeLimit,
            outerFrameArgb = outerFrameArgb,
            innerFrame = innerFrame,
            innerFrameArgb = innerFrameArgb,
            imagePadding = imagePadding,
            verticalDivider = verticalDivider,
            horizontalDivider = horizontalDivider,
        )
    }

    /** 表の出力寸法に影響する空行・空列の最低寸法。 */
    @Serializable
    data class Settings(
        val emptyRowHeight: Long,
        val emptyColumnWidth: Long,
    )

    /** 画像名と表・設定の整合性を検証する。 */
    fun validate() {
        require(version == 1) { "Unsupported archive version: $version" }
        require(settings.emptyRowHeight >= 0L && settings.emptyColumnWidth >= 0L)
        require(cells.all { it.image.matches(Regex("[0-9]{6,}")) }) { "Invalid image name" }
        toTable(ProjectTable.OutputSettings()) { "/archive/images/$it" }.validate()
    }

    /** 対象環境の管理画像パスと保持する出力設定を適用する。 */
    fun toTable(output: ProjectTable.OutputSettings, imagePath: (String) -> String): ProjectTable = ProjectTable(
        revision = 0,
        columns = columns,
        rows = rows,
        cells = cells.map {
            ProjectTable.Cell(
                it.x,
                it.y,
                imagePath(it.image),
                it.settings,
                it.sourceSize,
                it.warnings,
            )
        },
        merges = merges,
        rowSizes = rowSizes,
        columnSizes = columnSizes,
        output = layout.applyTo(output),
    )
}
