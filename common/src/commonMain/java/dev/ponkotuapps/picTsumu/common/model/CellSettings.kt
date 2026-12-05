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
                    padding = defaults.padding,
                    backgroundArgb = defaults.backgroundArgb,
                    sizeLimit = defaults.sizeLimit,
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

/** 選択画像に部分適用するセル設定。null の項目は元の値を保持する。
 * @property left 左余白の更新値。
 * @property top 上余白の更新値。
 * @property right 右余白の更新値。
 * @property bottom 下余白の更新値。
 * @property backgroundArgb 背景色の更新値。
 * @property sizeLimit 画像サイズ制限の更新値。
 */
data class ImageSettingsPatch(
    val left: Long? = null,
    val top: Long? = null,
    val right: Long? = null,
    val bottom: Long? = null,
    val backgroundArgb: Long? = null,
    val sizeLimit: ProjectTable.SizeLimit? = null,
) {
    /** 非 null 項目を設定に反映し、更新後の値を検証する。 */
    fun apply(settings: ProjectTable.ImageSettings): ProjectTable.ImageSettings = settings.copy(
        padding = settings.padding.copy(
            left = left ?: settings.padding.left,
            top = top ?: settings.padding.top,
            right = right ?: settings.padding.right,
            bottom = bottom ?: settings.padding.bottom
        ),
        backgroundArgb = backgroundArgb ?: settings.backgroundArgb,
        sizeLimit = sizeLimit ?: settings.sizeLimit,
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
        left = new.padding.left.takeIf { old.padding.left != it },
        top = new.padding.top.takeIf { old.padding.top != it },
        right = new.padding.right.takeIf { old.padding.right != it },
        bottom = new.padding.bottom.takeIf { old.padding.bottom != it },
        backgroundArgb = new.backgroundArgb.takeIf { old.backgroundArgb != it },
        sizeLimit = new.sizeLimit.takeIf { old.sizeLimit != it },
    )
}
