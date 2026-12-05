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
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import dev.ponkotuapps.picTsumu.common.resources.cell_defaults_title
import dev.ponkotuapps.picTsumu.common.resources.cell_limited_dimensions
import dev.ponkotuapps.picTsumu.common.resources.cell_limited_dimensions_unavailable
import dev.ponkotuapps.picTsumu.common.resources.cell_section_color
import dev.ponkotuapps.picTsumu.common.resources.cell_section_padding
import dev.ponkotuapps.picTsumu.common.resources.cell_section_size_limit
import dev.ponkotuapps.picTsumu.common.resources.cell_settings
import dev.ponkotuapps.picTsumu.common.resources.cell_source_dimensions
import dev.ponkotuapps.picTsumu.common.resources.cell_source_dimensions_unavailable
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
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.LocalDialogEditingEnabled
import dev.ponkotuapps.picTsumu.common.ui.preference.ArgbPreferenceField
import dev.ponkotuapps.picTsumu.common.ui.preference.NumericPreferenceField
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceHeading
import dev.ponkotuapps.picTsumu.common.ui.preference.SizeLimitModePreference
import dev.ponkotuapps.picTsumu.common.ui.rememberDialogState
import dev.ponkotuapps.picTsumu.common.ui.table.rememberThumbnail
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import dev.ponkotuapps.picTsumu.common.util.argbHex
import dev.ponkotuapps.picTsumu.common.util.parseArgbValue
import org.jetbrains.compose.resources.stringResource

private const val MAX_CELL_PREVIEW_ZOOM = 5f

/** 編集対象がある場合だけサムネイルを読み込み、セル設定フォームを表示する。 */
@Composable
internal fun CellSettingsDialog(
    request: Pair<ProjectTable.Cell, ProjectTable>,
    onLoadThumbnail: (String) -> ImageBitmap?,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int, ProjectTable.ImageSettings, ProjectTable) -> Unit,
) {
    val (cell, snapshot) = request
    val thumbnail = rememberThumbnail(cell.imageFile, onLoadThumbnail)
    CellSettingsDialog(cell, thumbnail, enabled = enabled, onDismiss = onDismiss) { settings ->
        onConfirm(cell.x, cell.y, settings, snapshot)
        onDismiss()
    }
}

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
    var left by rememberDialogState("left", cell) { mutableStateOf(initial.padding.left.toString()) }
    var top by rememberDialogState("top", cell) { mutableStateOf(initial.padding.top.toString()) }
    var right by rememberDialogState("right", cell) { mutableStateOf(initial.padding.right.toString()) }
    var bottom by rememberDialogState("bottom", cell) { mutableStateOf(initial.padding.bottom.toString()) }
    var background by rememberDialogState("background", cell) {
        mutableStateOf(
            initial.backgroundArgb.argbHex(),
        )
    }
    var mode by rememberDialogState("mode", cell) { mutableStateOf(initial.sizeLimit.mode) }
    var limit by rememberDialogState("limit", cell) { mutableStateOf(initial.sizeLimit.value?.toString().orEmpty()) }
    val zoom = rememberDialogState("zoom", cell) { mutableFloatStateOf(1f) }
    val padding = listOf(left, top, right, bottom).map { it.toLongOrNull() }
    val color = parseArgbValue(background)
    val limitValue = limit.toLongOrNull()
    val validatedSettings = if (
        padding.all { it != null && it >= 0 } &&
        color != null &&
        (mode == ProjectTable.LimitMode.NONE || (limitValue != null && limitValue > 0))
    ) {
        val values = padding.filterNotNull()
        initial.copy(
            padding = ProjectTable.Padding(
                left = values[0],
                top = values[1],
                right = values[2],
                bottom = values[3],
            ),
            backgroundArgb = color,
            sizeLimit = ProjectTable.SizeLimit(
                mode,
                if (mode == ProjectTable.LimitMode.NONE) null else limitValue,
            ),
        )
    } else {
        null
    }
    ScrollableSettingsDialog(
        scrollTag = "cell-settings-scroll",
        onDismissRequest = onDismiss,
        content = {
            SettingsDialogHeading(
                stringResource(
                    if (showImage) Res.string.cell_settings else Res.string.cell_defaults_title,
                ),
            )
            if (showImage) CellSettingsPreview(cell.imageFile, image, zoom)
            if (!showImage) {
                Text(
                    stringResource(Res.string.pref_cell_defaults_desc),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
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
                    value,
                    update,
                    label,
                    enabled,
                    isError = value.toLongOrNull()?.let { it < 0 } != false,
                    errorText = stringResource(Res.string.nonnegative_integer_required),
                )
            }

            @Composable
            fun BackgroundField() {
                ArgbPreferenceField(
                    background,
                    { background = it },
                    stringResource(Res.string.cell_background_argb),
                    enabled,
                )
            }

            @Composable
            fun SizeLimitFields() {
                SizeLimitModePreference(mode, { mode = it }, enabled)
                if (mode != ProjectTable.LimitMode.NONE) {
                    NumericPreferenceField(
                        limit,
                        { limit = it },
                        stringResource(Res.string.pref_cell_size_limit_value),
                        enabled,
                        isError = limitValue == null || limitValue <= 0,
                        errorText = stringResource(Res.string.positive_integer_required),
                    )
                }
            }
            if (showImage) {
                PaddingField(top, { top = it }, stringResource(Res.string.pref_cell_padding_top))
                PaddingField(bottom, { bottom = it }, stringResource(Res.string.pref_cell_padding_bottom))
                PaddingField(left, { left = it }, stringResource(Res.string.pref_cell_padding_left))
                PaddingField(right, { right = it }, stringResource(Res.string.pref_cell_padding_right))
                BackgroundField()
                Spacer(Modifier.height(8.dp))
                SizeLimitFields()
            } else {
                PreferenceHeading(stringResource(Res.string.cell_section_size_limit)) { SizeLimitFields() }
                PreferenceHeading(stringResource(Res.string.cell_section_color)) { BackgroundField() }
                PreferenceHeading(stringResource(Res.string.cell_section_padding)) {
                    PaddingField(left, { left = it }, stringResource(Res.string.pref_cell_padding_left))
                    PaddingField(right, { right = it }, stringResource(Res.string.pref_cell_padding_right))
                    PaddingField(top, { top = it }, stringResource(Res.string.pref_cell_padding_top))
                    PaddingField(bottom, { bottom = it }, stringResource(Res.string.pref_cell_padding_bottom))
                }
            }
            if (showImage) CellSizeSummary(cell, mode, limitValue)
        },
        footer = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
            TextButton(
                enabled = enabled && validatedSettings != null,
                onClick = { validatedSettings?.let(onConfirm) },
            ) { Text(stringResource(Res.string.ok)) }
        },
    )
}

/** Pinch zoom remains inside the image; single-pointer dragging is handled by the dialog scroll. */
@Composable
private fun CellSettingsPreview(imageFile: String, image: ImageBitmap?, zoomState: MutableFloatState) {
    var zoom by zoomState
    Box(
        Modifier
            .fillMaxWidth()
            .height(160.dp)
            .clipToBounds()
            .pointerInput(imageFile) {
                // 単指・マウスドラッグを親の縦スクロールに任せ、複数指のピンチだけを消費する。
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.any { it.isConsumed }) break
                        if (event.changes.count { it.pressed } > 1) {
                            zoom = (zoom * event.calculateZoom()).coerceIn(1f, MAX_CELL_PREVIEW_ZOOM)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(
                image,
                contentDescription = stringResource(Res.string.image),
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                },
                contentScale = ContentScale.Fit,
            )
        }
    }
}

/** Show original and limited dimensions without changing the draft. */
@Composable
private fun CellSizeSummary(cell: ProjectTable.Cell, mode: ProjectTable.LimitMode, limitValue: Long?) {
    Spacer(Modifier.height(8.dp))
    val source = cell.sourceSize
    Text(
        if (source == null) {
            stringResource(Res.string.cell_source_dimensions_unavailable)
        } else {
            stringResource(
                Res.string.cell_source_dimensions,
                source.width.toString(),
                source.height.toString(),
            )
        },
        style = MaterialTheme.typography.bodySmall,
    )
    val dimensions = if (
        source != null &&
        (mode == ProjectTable.LimitMode.NONE || limitValue != null && limitValue > 0)
    ) {
        runCatching {
            TableLayout.imageSize(
                source.width,
                source.height,
                ProjectTable.SizeLimit(mode, limitValue),
            )
        }.getOrNull()
    } else {
        null
    }
    Text(
        if (dimensions == null) {
            stringResource(Res.string.cell_limited_dimensions_unavailable)
        } else {
            stringResource(
                Res.string.cell_limited_dimensions,
                dimensions.first.toString(),
                dimensions.second.toString(),
            )
        },
        style = MaterialTheme.typography.bodySmall,
    )
}

internal suspend fun ContentRegistry.editCell(
    request: Pair<ProjectTable.Cell, ProjectTable>,
    onLoadThumbnail: (String) -> ImageBitmap?,
    enabled: Boolean,
): ProjectTable.ImageSettings? = await { finish ->
    CellSettingsDialog(
        request = request,
        onLoadThumbnail = onLoadThumbnail,
        enabled = enabled && LocalDialogEditingEnabled.current,
        onDismiss = { finish(null) },
        onConfirm = { _, _, settings, _ -> finish(settings) },
    )
}
