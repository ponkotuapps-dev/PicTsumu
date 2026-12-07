package dev.ponkotuapps.picTsumu.common.model

import dev.ponkotuapps.picTsumu.common.pref.AppPref

/** 確認済みのセル構成だけを照合し、最新の出力設定は保持する。 */
fun ProjectTable.requireSameCellContent(expected: ProjectTable) {
    check(
        columns == expected.columns && rows == expected.rows && cells == expected.cells && merges == expected.merges &&
            rowSizes == expected.rowSizes && columnSizes == expected.columnSizes
    ) {
        "table changed while editing cells"
    }
}

/** 単一画像の設定を変更する。値が同じ場合はリビジョンを更新しない。 */
fun ProjectTable.updateImageSettings(x: Int, y: Int, settings: ProjectTable.ImageSettings): ProjectTable {
    settings.validate()
    val cell = requireNotNull(cells.firstOrNull { it.x == x && it.y == y }) { "image cell is missing" }
    if (cell.settings == settings) return detached()
    check(revision < Long.MAX_VALUE) { "project revision exhausted" }
    return copy(
        revision = revision + 1,
        cells = cells.map { if (it.x == x && it.y == y) it.copy(settings = settings) else it },
    ).also { it.validate() }
}

/** 出力設定を保持し、表だけを空にする。 */
fun ProjectTable.resetAllCells(): ProjectTable {
    check(revision < Long.MAX_VALUE) { "project revision exhausted" }
    return copy(
        revision = revision + 1,
        columns = 1,
        rows = 1,
        cells = emptyList(),
        merges = emptyList(),
        rowSizes = emptyMap(),
        columnSizes = emptyMap(),
    )
}

/** 既定値の更新に必要な復旧記録を表に含める。永続化と復旧記録の解消は保存側が行う。 */
fun ProjectTable.prepareCellDefaults(
    preferences: AppPref,
    newDefaults: ProjectTable.ImageSettings,
    expectedDefaults: ProjectTable.ImageSettings,
    applyToCells: Boolean,
): ProjectTable {
    newDefaults.validate()
    check(preferences.defaultImageSettings() == expectedDefaults) { "Cell defaults changed while editing" }
    val patch = changedImageDefaults(expectedDefaults, newDefaults)
    if (patch == ImageSettingsPatch()) return detached()
    check(revision < Long.MAX_VALUE) { "project revision exhausted" }
    val updated = if (applyToCells && cells.isNotEmpty()) {
        patchImageSettings(cells.map { ProjectTable.Point(it.x, it.y) }.toSet(), patch)
    } else {
        this
    }
    return updated.copy(revision = revision + 1, pendingCellDefaults = newDefaults)
}
