package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect

/** Remembered viewport state is independent of the grid's current editing mode. */
internal class TableViewportState(val vertical: LazyListState) {
    var horizontalOffset by mutableFloatStateOf(0f)
    var tableZoom by mutableFloatStateOf(1f)
    var rectanglePreview by mutableStateOf<Rect?>(null)
    var tableFocused by mutableStateOf(false)
    var viewportWidth by mutableStateOf(0)
}
