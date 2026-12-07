package dev.ponkotuapps.picTsumu.common.model

/** Reset only image cells in the selection, preserving unrelated image properties. */
fun ProjectTable.resetImageSettings(
    points: Set<ProjectTable.Point>,
    defaults: ProjectTable.ImageSettings
): ProjectTable {
    validate()
    defaults.validate()
    require(points.isNotEmpty() && points.all { it.x in 0 until columns && it.y in 0 until rows })
    val updatedCells = cells.map { cell ->
        if (ProjectTable.Point(cell.x, cell.y) in points) {
            cell.copy(
                settings = cell.settings.copy(
                    allowUpscale = defaults.allowUpscale,
                    allowDownscale = defaults.allowDownscale,
                    scaleRatio = defaults.scaleRatio,
                    horizontalAlign = defaults.horizontalAlign,
                    verticalAlign = defaults.verticalAlign,
                    backgroundArgb = defaults.backgroundArgb,
                )
            )
        } else {
            cell
        }
    }
    if (updatedCells == cells) return detached()
    check(revision < Long.MAX_VALUE) { "project revision exhausted" }
    return copy(revision = revision + 1, cells = updatedCells).also { it.validate() }
}

/** 選択画像に部分適用するセル設定。null の項目は元の値を保持する。 */
data class ImageSettingsPatch(
    val backgroundArgb: Long? = null,
    val allowUpscale: Boolean? = null,
    val allowDownscale: Boolean? = null,
    val scaleRatio: Int? = null,
    val horizontalAlign: Int? = null,
    val verticalAlign: Int? = null,
) {
    /** 非 null 項目を設定に反映し、更新後の値を検証する。 */
    fun apply(settings: ProjectTable.ImageSettings): ProjectTable.ImageSettings = settings.copy(
        backgroundArgb = backgroundArgb ?: settings.backgroundArgb,
        allowUpscale = allowUpscale ?: settings.allowUpscale,
        allowDownscale = allowDownscale ?: settings.allowDownscale,
        scaleRatio = scaleRatio ?: settings.scaleRatio,
        horizontalAlign = horizontalAlign ?: settings.horizontalAlign,
        verticalAlign = verticalAlign ?: settings.verticalAlign,
    ).also { it.validate() }
}

/** Apply a field-wise patch using original coordinates and a single revision. */
fun ProjectTable.patchImageSettings(points: Set<ProjectTable.Point>, patch: ImageSettingsPatch): ProjectTable {
    validate()
    require(points.isNotEmpty() && points.all { it.x in 0 until columns && it.y in 0 until rows })
    require(cells.any { ProjectTable.Point(it.x, it.y) in points }) { "selection has no images" }
    val updated = cells.map { cell ->
        if (ProjectTable.Point(cell.x, cell.y) in points) cell.copy(settings = patch.apply(cell.settings)) else cell
    }
    if (updated == cells) return detached()
    check(revision < Long.MAX_VALUE) { "project revision exhausted" }
    return copy(revision = revision + 1, cells = updated).also { it.validate() }
}

/** The changed default fields only; unrelated cell overrides must stay untouched. */
fun changedImageDefaults(old: ProjectTable.ImageSettings, new: ProjectTable.ImageSettings): ImageSettingsPatch {
    old.validate()
    new.validate()
    return ImageSettingsPatch(
        backgroundArgb = new.backgroundArgb.takeIf { old.backgroundArgb != it },
        allowUpscale = new.allowUpscale.takeIf { old.allowUpscale != it },
        allowDownscale = new.allowDownscale.takeIf { old.allowDownscale != it },
        scaleRatio = new.scaleRatio.takeIf { old.scaleRatio != it },
        horizontalAlign = new.horizontalAlign.takeIf { old.horizontalAlign != it },
        verticalAlign = new.verticalAlign.takeIf { old.verticalAlign != it },
    )
}
