package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import dev.ponkotuapps.picTsumu.common.model.ProjectTable

/** マウスホバーまたはタッチ押下中の交換先だけを通知する。クリック・スクロールは消費しない。 */
@Composable
internal fun Modifier.swapTargetPreview(
    enabled: Boolean,
    point: ProjectTable.Point,
    onPreview: (ProjectTable.Point, Boolean) -> Unit,
): Modifier {
    val update by rememberUpdatedState(onPreview)
    if (!enabled) return this
    return pointerInput(point) {
        try {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    when (event.type) {
                        PointerEventType.Enter, PointerEventType.Press -> update(point, true)
                        PointerEventType.Move -> if (event.changes.any { it.type == PointerType.Mouse }) {
                            update(
                                point,
                                true
                            )
                        }
                        PointerEventType.Exit -> update(point, false)
                        PointerEventType.Release -> if (event.changes.none { it.type == PointerType.Mouse }) {
                            update(
                                point,
                                false
                            )
                        }
                    }
                }
            }
        } finally {
            update(point, false)
        }
    }
}
