package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toString
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableLayout
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.cell_background_argb
import dev.ponkotuapps.picTsumu.common.resources.cell_limited_dimensions
import dev.ponkotuapps.picTsumu.common.resources.cell_limited_dimensions_unavailable
import dev.ponkotuapps.picTsumu.common.resources.cell_settings
import dev.ponkotuapps.picTsumu.common.resources.cell_source_dimensions
import dev.ponkotuapps.picTsumu.common.resources.cell_source_dimensions_unavailable
import dev.ponkotuapps.picTsumu.common.resources.cell_defaults_title
import dev.ponkotuapps.picTsumu.common.resources.image
import dev.ponkotuapps.picTsumu.common.resources.nonnegative_integer_required
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.positive_integer_required
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_defaults_desc
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_bottom
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_left
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_right
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_top
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_size_limit_value
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_area_fixed
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_area_within
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_long_fixed
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_long_within
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_none
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_short_fixed
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_short_within
import dev.ponkotuapps.picTsumu.common.ui.preference.ArgbPreferenceField
import dev.ponkotuapps.picTsumu.common.ui.preference.NumericPreferenceField
import dev.ponkotuapps.picTsumu.common.ui.preference.SizeLimitModePreference
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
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
    var background by remember(cell) {
        mutableStateOf(
            initial.backgroundArgb.toString(16).uppercase().padStart(8, '0'),
        )
    }
    var mode by remember(cell) { mutableStateOf(initial.sizeLimit.mode) }
    var limit by remember(cell) { mutableStateOf(initial.sizeLimit.value?.toString() ?: "") }
    var zoom by remember(cell) { mutableFloatStateOf(1f) }
    val padding = listOf(left, top, right, bottom).map { it.toLongOrNull() }
    val color = background.takeIf { it.length == 8 && it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' } }
        ?.toLongOrNull(16)
    val limitValue = limit.toLongOrNull()
    val valid = padding.all { it != null && it >= 0 } && color != null &&
        (mode == ProjectTable.LimitMode.NONE || (limitValue != null && limitValue > 0))
    ScrollableSettingsDialog(
        scrollTag = "cell-settings-scroll",
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    when {
                        showImage -> Res.string.cell_settings
                        else -> Res.string.cell_defaults_title
                    },
                ),
            )
        },
        content = {
            if (showImage) Box(
                Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .clipToBounds()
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
                contentAlignment = Alignment.Center,
            ) {
                if (image != null) Image(
                    image,
                    contentDescription = stringResource(Res.string.image),
                    modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom },
                    contentScale = ContentScale.Fit,
                )
            }
            if (!showImage) Text(
                stringResource(Res.string.pref_cell_defaults_desc),
                style = MaterialTheme.typography.bodyMedium,
            )
            cell.warnings.forEach {
                Text(
                    it,
                    color = appColors().fgError,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            @Composable
            fun PaddingField(value: String, update: (String) -> Unit, label: String) {
                NumericPreferenceField(
                    value, update, label, enabled,
                    isError = value.toLongOrNull()?.let { it < 0 } != false,
                    errorText = stringResource(Res.string.nonnegative_integer_required),
                )
            }
            PaddingField(top, { top = it }, stringResource(Res.string.pref_cell_padding_top))
            PaddingField(bottom, { bottom = it }, stringResource(Res.string.pref_cell_padding_bottom))
            PaddingField(left, { left = it }, stringResource(Res.string.pref_cell_padding_left))
            PaddingField(right, { right = it }, stringResource(Res.string.pref_cell_padding_right))
            ArgbPreferenceField(
                background,
                { background = it },
                stringResource(Res.string.cell_background_argb),
                enabled,
            )
            Spacer(Modifier.height(8.dp))
            SizeLimitModePreference(mode, { mode = it }, enabled)
            if (mode != ProjectTable.LimitMode.NONE) NumericPreferenceField(
                limit, { limit = it },
                stringResource(Res.string.pref_cell_size_limit_value), enabled,
                isError = limitValue == null || limitValue <= 0,
                errorText = stringResource(Res.string.positive_integer_required),
            )
            if (showImage) {
                Spacer(Modifier.height(8.dp))
                val source = cell.sourceSize
                Text(
                    if (source == null) stringResource(Res.string.cell_source_dimensions_unavailable)
                    else stringResource(
                        Res.string.cell_source_dimensions,
                        source.width.toString(),
                        source.height.toString(),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                val dimensions =
                    if (source != null && (mode == ProjectTable.LimitMode.NONE || limitValue != null && limitValue > 0)) {
                        runCatching {
                            TableLayout.imageSize(
                                source.width,
                                source.height,
                                ProjectTable.SizeLimit(mode, limitValue),
                            )
                        }.getOrNull()
                    } else null
                Text(
                    if (dimensions == null) stringResource(Res.string.cell_limited_dimensions_unavailable)
                    else stringResource(
                        Res.string.cell_limited_dimensions,
                        dimensions.first.toString(),
                        dimensions.second.toString(),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = enabled && valid,
                onClick = {
                    onConfirm(
                        initial.copy(
                            padding = ProjectTable.Padding(
                                left = padding[0]!!,
                                top = padding[1]!!,
                                right = padding[2]!!,
                                bottom = padding[3]!!,
                            ),
                            backgroundArgb = color!!,
                            sizeLimit = ProjectTable.SizeLimit(
                                mode,
                                when (mode) {
                                    ProjectTable.LimitMode.NONE -> null
                                    else -> limitValue
                                },
                            ),
                        ),
                    )
                },
            ) { Text(stringResource(Res.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.cancel))
            }
        },
    )
}
