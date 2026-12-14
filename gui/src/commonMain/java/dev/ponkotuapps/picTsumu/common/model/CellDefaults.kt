package dev.ponkotuapps.picTsumu.common.model

import dev.ponkotuapps.picTsumu.common.pref.AppPref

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
