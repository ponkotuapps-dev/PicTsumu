package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableLayout
import dev.ponkotuapps.picTsumu.common.resources.*
import dev.ponkotuapps.picTsumu.common.ui.dragVerticalScroll
import org.jetbrains.compose.resources.stringResource

/** Edits one cell's own settings; the caller commits only after confirmation. */
@Composable
internal fun CellSettingsDialog(
    cell: ProjectTable.Cell,
    image: ImageBitmap?,
    showImage: Boolean = true,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (ProjectTable.ImageSettings) -> Unit,
) {
    val initial = cell.settings
    var left by remember(cell) { mutableStateOf(initial.padding.left.toString()) }
    var top by remember(cell) { mutableStateOf(initial.padding.top.toString()) }
    var right by remember(cell) { mutableStateOf(initial.padding.right.toString()) }
    var bottom by remember(cell) { mutableStateOf(initial.padding.bottom.toString()) }
    var background by remember(cell) { mutableStateOf(initial.backgroundArgb.toString(16).uppercase().padStart(8, '0')) }
    var mode by remember(cell) { mutableStateOf(initial.sizeLimit.mode) }
    var limit by remember(cell) { mutableStateOf(initial.sizeLimit.value?.toString() ?: "") }
    var menu by remember { mutableStateOf(false) }
    var zoom by remember(cell) { mutableFloatStateOf(1f) }
    val padding = listOf(left, top, right, bottom).map { it.toLongOrNull() }
    val color = background.takeIf { it.length == 8 && it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' } }?.toLongOrNull(16)
    val limitValue = limit.toLongOrNull()
    val valid = padding.all { it != null && it >= 0 } && color != null &&
        (mode == ProjectTable.LimitMode.NONE || (limitValue != null && limitValue > 0))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (showImage) Res.string.cell_settings else Res.string.edit_cell_defaults)) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).dragVerticalScroll().testTag("cell-settings-scroll").padding(end = 8.dp)) {
                if (showImage) Box(Modifier.fillMaxWidth().height(160.dp).clipToBounds()
                    .pointerInput(cell.imageFile) {
                        // 単指・マウスドラッグを親の縦スクロールに任せ、複数指のピンチだけを消費する。
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                if (event.changes.any { it.isConsumed }) break
                                if (event.changes.count { it.pressed } > 1) {
                                    zoom = (zoom * event.calculateZoom()).coerceIn(1f, 5f)
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    },
                    contentAlignment = Alignment.Center) {
                    if (image != null) Image(image, contentDescription = stringResource(Res.string.image),
                        modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom }, contentScale = ContentScale.Fit)
                }
                if (!showImage) Text(stringResource(Res.string.pref_cell_defaults_desc), style = MaterialTheme.typography.bodyMedium)
                cell.warnings.forEach { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                @Composable fun PaddingField(value: String, update: (String) -> Unit, label: String) {
                    OutlinedTextField(value, update, enabled = enabled, label = { Text(label) }, singleLine = true,
                        isError = value.toLongOrNull()?.let { it < 0 } != false,
                        supportingText = { if (value.toLongOrNull()?.let { it >= 0 } != true) Text(stringResource(Res.string.nonnegative_integer_required)) },
                        modifier = Modifier.fillMaxWidth())
                }
                PaddingField(top, { top = it }, stringResource(Res.string.pref_cell_padding_top))
                PaddingField(bottom, { bottom = it }, stringResource(Res.string.pref_cell_padding_bottom))
                PaddingField(left, { left = it }, stringResource(Res.string.pref_cell_padding_left))
                PaddingField(right, { right = it }, stringResource(Res.string.pref_cell_padding_right))
                OutlinedTextField(background, { background = it }, enabled = enabled, label = { Text(stringResource(Res.string.cell_background_argb)) },
                    isError = color == null, supportingText = { if (color == null) Text(stringResource(Res.string.cell_color_invalid)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text(stringResource(Res.string.pref_cell_size_limit_mode))
                Box {
                    TextButton(onClick = { menu = true }, enabled = enabled) { Text(limitModeName(mode)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        ProjectTable.LimitMode.entries.forEach { option ->
                            DropdownMenuItem(text = { Text(limitModeName(option)) }, enabled = enabled, onClick = { mode = option; menu = false })
                        }
                    }
                }
                if (mode != ProjectTable.LimitMode.NONE) OutlinedTextField(limit, { limit = it }, enabled = enabled,
                    label = { Text(stringResource(Res.string.pref_cell_size_limit_value)) },
                    isError = limitValue == null || limitValue <= 0,
                    supportingText = { if (limitValue == null || limitValue <= 0) Text(stringResource(Res.string.positive_integer_required)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                if (showImage) {
                    Spacer(Modifier.height(8.dp))
                    val source = cell.sourceSize
                    Text(if (source == null) stringResource(Res.string.cell_source_dimensions_unavailable)
                        else stringResource(Res.string.cell_source_dimensions, source.width.toString(), source.height.toString()),
                        style = MaterialTheme.typography.bodySmall)
                    val dimensions = if (source != null && (mode == ProjectTable.LimitMode.NONE || limitValue != null && limitValue > 0)) {
                        runCatching { TableLayout.imageSize(source.width, source.height, ProjectTable.SizeLimit(mode, limitValue)) }.getOrNull()
                    } else null
                    Text(if (dimensions == null) stringResource(Res.string.cell_limited_dimensions_unavailable)
                        else stringResource(Res.string.cell_limited_dimensions, dimensions.first.toString(), dimensions.second.toString()),
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(enabled = enabled && valid, onClick = {
            onConfirm(initial.copy(padding = ProjectTable.Padding(padding[0]!!, padding[1]!!, padding[2]!!, padding[3]!!),
                backgroundArgb = color!!, sizeLimit = ProjectTable.SizeLimit(mode, if (mode == ProjectTable.LimitMode.NONE) null else limitValue)))
        }) { Text(stringResource(Res.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

@Composable
internal fun limitModeName(mode: ProjectTable.LimitMode): String = stringResource(when (mode) {
    ProjectTable.LimitMode.NONE -> Res.string.pref_limit_none
    ProjectTable.LimitMode.LONG_WITHIN -> Res.string.pref_limit_long_within
    ProjectTable.LimitMode.LONG_FIXED -> Res.string.pref_limit_long_fixed
    ProjectTable.LimitMode.SHORT_WITHIN -> Res.string.pref_limit_short_within
    ProjectTable.LimitMode.SHORT_FIXED -> Res.string.pref_limit_short_fixed
    ProjectTable.LimitMode.AREA_WITHIN -> Res.string.pref_limit_area_within
    ProjectTable.LimitMode.AREA_FIXED -> Res.string.pref_limit_area_fixed
})
