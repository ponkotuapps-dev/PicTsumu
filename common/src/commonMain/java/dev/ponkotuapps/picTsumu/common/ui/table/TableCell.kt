package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cell_merged_range
import dev.ponkotuapps.picTsumu.common.resources.cell_not_selected
import dev.ponkotuapps.picTsumu.common.resources.cell_position
import dev.ponkotuapps.picTsumu.common.resources.cell_selected
import dev.ponkotuapps.picTsumu.common.resources.choose_image
import dev.ponkotuapps.picTsumu.common.resources.image
import dev.ponkotuapps.picTsumu.common.resources.image_warning_accessible
import dev.ponkotuapps.picTsumu.common.resources.image_with_warning
import dev.ponkotuapps.picTsumu.common.resources.merged
import dev.ponkotuapps.picTsumu.common.resources.move_here
import dev.ponkotuapps.picTsumu.common.resources.shared_image_place
import dev.ponkotuapps.picTsumu.common.resources.swap_here
import dev.ponkotuapps.picTsumu.common.ui.icon.AddBoxIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.CellMergeIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.LocationOnIcon
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import dev.ponkotuapps.picTsumu.common.util.enableAlpha
import org.jetbrains.compose.resources.stringResource

internal const val DESTINATION_THUMBNAIL_ALPHA = 0.5f

/** 右クリックを通常のタップ・長押しから分離してセルメニューを開く。 */
@Composable
internal fun Modifier.cellMenuOnSecondaryClick(enabled: Boolean, onMenu: () -> Unit): Modifier {
    val currentMenu by rememberUpdatedState(onMenu)
    if (!enabled) return this
    return pointerInput(Unit) {
        awaitEachGesture {
            val press: PointerEvent = awaitPointerEvent(PointerEventPass.Initial)
            if (press.type != PointerEventType.Press || !press.buttons.isSecondaryPressed ||
                press.buttons.isPrimaryPressed
            ) {
                return@awaitEachGesture
            }
            val down: PointerInputChange = press.changes.firstOrNull { it.type == PointerType.Mouse && !it.isConsumed }
                ?: return@awaitEachGesture
            down.consume()
            var click = true
            do {
                val event: PointerEvent = awaitPointerEvent(PointerEventPass.Initial)
                val change: PointerInputChange = event.changes.firstOrNull { it.id == down.id }
                    ?: return@awaitEachGesture
                val position = change.position
                if (change.isConsumed || (position - down.position).getDistance() > viewConfiguration.touchSlop ||
                    position.x !in 0f..size.width.toFloat() || position.y !in 0f..size.height.toFloat() ||
                    event.buttons.isPrimaryPressed
                ) {
                    click = false
                }
                change.consume()
                if (!event.buttons.isSecondaryPressed) {
                    if (click && event.type == PointerEventType.Release) currentMenu()
                    break
                }
            } while (true)
        }
    }
}

/** セルのフォーカスを選択枠の内側に表示する。 */
@Composable
internal fun Modifier.cellFocusIndicator(): Modifier {
    var focused by remember { mutableStateOf(false) }
    val color = appColors().fgDestination
    return onFocusChanged { focused = it.isFocused }.drawWithContent {
        drawContent()
        if (focused) {
            val inset = 5.dp.toPx()
            val width = (size.width - inset * 2).coerceAtLeast(0f)
            val height = (size.height - inset * 2).coerceAtLeast(0f)
            drawRect(color, topLeft = Offset(inset, inset), size = Size(width, height), style = Stroke(2.dp.toPx()))
        }
    }
}

@Composable
internal fun CellThumbnail(cell: ProjectTable.Cell, loader: (String) -> ImageBitmap?) {
    val bitmap = rememberThumbnail(cell.imageFile, loader)
    Box(modifier = Modifier.fillMaxSize().padding(4.dp), contentAlignment = Alignment.Center) {
        val label = stringResource(if (cell.warnings.isEmpty()) Res.string.image else Res.string.image_with_warning)
        val accessibleLabel =
            stringResource(if (cell.warnings.isEmpty()) Res.string.image else Res.string.image_warning_accessible)
        if (bitmap != null) {
            Image(
                bitmap,
                contentDescription = accessibleLabel,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        } else {
            Text(
                label,
                modifier = Modifier.semantics { contentDescription = accessibleLabel },
                textAlign = TextAlign.Center,
            )
        }
        if (bitmap != null && cell.warnings.isNotEmpty()) {
            Text(
                "⚠",
                modifier = Modifier.align(Alignment.TopEnd),
                color = appColors().fgError,
            )
        }
    }
}

/** 結合セルは可視矩形に一つだけ配置し、サムネイル・枠・アイコンを全体座標で描画する。 */
@Composable
internal fun MergedTableCell(
    merge: ProjectTable.Merge,
    bounds: MergedViewportBounds,
    cell: ProjectTable.Cell?,
    isSelected: Boolean,
    isPreviewTarget: Boolean,
    selecting: Boolean,
    moving: Boolean,
    longPressEnabled: Boolean,
    swapping: Boolean,
    targetAllowed: Boolean,
    targetPreview: Modifier,
    enabled: Boolean,
    sharedImagePending: Boolean,
    onLoadThumbnail: (String) -> ImageBitmap?,
    dropTarget: Modifier,
    wheelScroll: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val appColors = appColors()
    val density = LocalDensity.current
    val full = bounds.full
    val visible = bounds.visible
    val origin = Offset((full.left - visible.left).toFloat(), (full.top - visible.top).toFloat())
    val centerOffset = IntOffset(
        (full.left + full.right - visible.left - visible.right) / 2,
        (full.top + full.bottom - visible.top - visible.bottom) / 2,
    )
    val centerVisible =
        full.center.x in visible.left until visible.right && full.center.y in visible.top until visible.bottom
    val position = stringResource(Res.string.cell_position, (merge.top + 1).toString(), (merge.left + 1).toString())
    val range = stringResource(
        Res.string.cell_merged_range,
        (merge.top + 1).toString(),
        (merge.bottom + 1).toString(),
        (merge.left + 1).toString(),
        (merge.right + 1).toString(),
    )
    val description = "$position. $range"
    val actionDescription = when {
        moving && targetAllowed ->
            description + ". " +
                stringResource(if (swapping) Res.string.swap_here else Res.string.move_here)

        moving -> description
        !selecting && cell == null ->
            description + ". " +
                stringResource(if (sharedImagePending) Res.string.shared_image_place else Res.string.choose_image)

        else -> description
    }
    val selectionDescription =
        stringResource(if (isSelected) Res.string.cell_selected else Res.string.cell_not_selected)
    val imageLabel = if (cell == null) {
        stringResource(Res.string.merged)
    } else {
        stringResource(if (cell.warnings.isEmpty()) Res.string.image else Res.string.image_warning_accessible)
    }
    val borderColor = when {
        isPreviewTarget -> appColors.fgDestination
        isSelected -> appColors.fgSelection
        else -> appColors.fgBorder
    }
    val contentModifier = mergedCellInputModifier(
        moving, targetAllowed, selecting, enabled, longPressEnabled,
        targetPreview, dropTarget, onClick, onLongClick,
    )
    Box(
        Modifier.offset { IntOffset(visible.left, visible.top) }
            .size(with(density) { visible.width.toDp() }, with(density) { visible.height.toDp() })
            .clipToBounds()
            .then(
                if (isPreviewTarget) {
                    Modifier.background(borderColor.copy(alpha = .18f))
                        .testTag("swap-preview-${merge.left}-${merge.top}")
                } else {
                    Modifier
                },
            )
            .drawBehind {
                val stroke = (if (isSelected || isPreviewTarget) 3.dp else 1.dp).toPx()
                drawRect(
                    borderColor,
                    topLeft = origin + Offset(stroke / 2, stroke / 2),
                    size = Size((full.width - stroke).coerceAtLeast(0f), (full.height - stroke).coerceAtLeast(0f)),
                    style = Stroke(stroke),
                )
            }.then(wheelScroll).then(contentModifier).semantics {
                contentDescription = actionDescription
                if (!moving) contentDescription = listOf(actionDescription, imageLabel).joinToString(". ")
                if (selecting && !moving) {
                    selected = isSelected
                    stateDescription = selectionDescription
                }
            },
    ) {
        if (cell != null) {
            MergedCellThumbnail(cell, bounds, origin, centerOffset, centerVisible, moving, imageLabel, onLoadThumbnail)
        }
        MergedCellIcon(centerVisible, moving, targetAllowed, cell != null, selecting, centerOffset, enabled)
    }
}

@Composable
private fun MergedCellThumbnail(
    cell: ProjectTable.Cell,
    bounds: MergedViewportBounds,
    origin: Offset,
    centerOffset: IntOffset,
    centerVisible: Boolean,
    moving: Boolean,
    imageLabel: String,
    onLoadThumbnail: (String) -> ImageBitmap?,
) {
    val full = bounds.full
    val visible = bounds.visible
    val appColors = appColors()
    val bitmap = rememberThumbnail(cell.imageFile, onLoadThumbnail)
    Box(
        modifier = Modifier.fillMaxSize().then(
            when {
                moving -> Modifier.alpha(DESTINATION_THUMBNAIL_ALPHA)
                else -> Modifier
            },
        ).clearAndSetSemantics {},
    ) {
        if (bitmap != null) {
            Canvas(Modifier.fillMaxSize()) {
                val padding = 4.dp.toPx()
                val scale = minOf(
                    (full.width - padding * 2) / bitmap.width,
                    (full.height - padding * 2) / bitmap.height,
                )
                val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
                val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
                drawImage(
                    bitmap,
                    dstOffset = IntOffset(
                        origin.x.toInt() + (full.width - width) / 2,
                        origin.y.toInt() + (full.height - height) / 2,
                    ),
                    dstSize = IntSize(width, height),
                )
            }
            if (cell.warnings.isNotEmpty() && full.right <= visible.right && full.top >= visible.top) {
                Text(
                    "⚠",
                    Modifier.align(Alignment.TopEnd).padding(4.dp),
                    color = appColors.fgError,
                )
            }
        } else if (centerVisible) {
            Text(
                imageLabel,
                Modifier.align(Alignment.Center).offset { centerOffset },
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.MergedCellIcon(
    centerVisible: Boolean,
    moving: Boolean,
    targetAllowed: Boolean,
    hasImage: Boolean,
    selecting: Boolean,
    centerOffset: IntOffset,
    enabled: Boolean,
) {
    val appColors = appColors()
    if (centerVisible) {
        val icon = when {
            moving -> if (targetAllowed) LocationOnIcon else null
            hasImage -> null
            selecting -> CellMergeIcon
            else -> AddBoxIcon
        }
        icon?.let {
            Icon(
                it,
                contentDescription = null,
                modifier = Modifier.align(Alignment.Center).offset { centerOffset },
                tint = appColors.fgMain.enableAlpha(enabled),
            )
        }
    }
}

@Composable
private fun mergedCellInputModifier(
    moving: Boolean,
    targetAllowed: Boolean,
    selecting: Boolean,
    enabled: Boolean,
    longPressEnabled: Boolean,
    targetPreview: Modifier,
    dropTarget: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
): Modifier {
    return when {
        moving -> if (targetAllowed) targetPreview.clickable(enabled = enabled, onClick = onClick) else Modifier
        selecting -> Modifier.cellFocusIndicator()
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = { if (longPressEnabled) onLongClick() },
            )

        else -> Modifier.cellFocusIndicator().then(dropTarget).cellMenuOnSecondaryClick(enabled, onLongClick)
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = { if (longPressEnabled) onLongClick() },
            )
    }
}
