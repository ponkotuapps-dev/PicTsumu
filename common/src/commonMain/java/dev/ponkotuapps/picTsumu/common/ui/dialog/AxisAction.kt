package dev.ponkotuapps.picTsumu.common.ui.dialog

import dev.ponkotuapps.picTsumu.common.model.GridEdit
import dev.ponkotuapps.picTsumu.common.model.ProjectTable

internal sealed interface AxisAction {
    data class Size(val size: ProjectTable.AxisSize) : AxisAction
    data class Grid(val operation: GridEdit, val index: Int) : AxisAction
}
