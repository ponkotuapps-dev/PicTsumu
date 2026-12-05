package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.pref.DragControl
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.drag_control_pan
import dev.ponkotuapps.picTsumu.common.resources.drag_control_rect
import dev.ponkotuapps.picTsumu.common.ui.icon.PanToolIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.SelectIcon
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import org.jetbrains.compose.resources.stringResource

/** 表の表示端に固定する排他的なドラッグモード選択ボタン。 */
@Composable
internal fun DragControlBar(
    value: DragControl,
    enabled: Boolean,
    onChange: (DragControl) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = appColors()
    val shape = RoundedCornerShape(8.dp)
    Column(modifier.selectableGroup().clip(shape)) {
        DragControl.entries.forEach { mode ->
            val selected = mode == value
            Box(
                Modifier.size(48.dp)
                    .background(if (selected) colors.bgSelection else colors.bgToolbarNormal)
                    .then(if (selected) Modifier.border(2.dp, colors.fgSelection, shape) else Modifier)
                    .selectable(
                        selected = selected,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = { onChange(mode) }
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (mode == DragControl.Pan) PanToolIcon else SelectIcon,
                    contentDescription = stringResource(
                        if (mode == DragControl.Pan) Res.string.drag_control_pan else Res.string.drag_control_rect,
                    ),
                    tint = colors.fgMain,
                )
            }
        }
    }
}
