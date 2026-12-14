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
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.cell_align_bottom
import dev.ponkotuapps.picTsumu.common.resources.cell_align_left
import dev.ponkotuapps.picTsumu.common.resources.cell_align_right
import dev.ponkotuapps.picTsumu.common.resources.cell_align_top
import dev.ponkotuapps.picTsumu.common.resources.cell_allow_downscale
import dev.ponkotuapps.picTsumu.common.resources.cell_allow_upscale
import dev.ponkotuapps.picTsumu.common.resources.cell_background_argb
import dev.ponkotuapps.picTsumu.common.resources.cell_contain
import dev.ponkotuapps.picTsumu.common.resources.cell_cover
import dev.ponkotuapps.picTsumu.common.resources.cell_horizontal_align
import dev.ponkotuapps.picTsumu.common.resources.cell_scale
import dev.ponkotuapps.picTsumu.common.resources.cell_settings
import dev.ponkotuapps.picTsumu.common.resources.cell_settings_default
import dev.ponkotuapps.picTsumu.common.resources.cell_source_dimensions
import dev.ponkotuapps.picTsumu.common.resources.cell_source_dimensions_unavailable
import dev.ponkotuapps.picTsumu.common.resources.cell_vertical_align
import dev.ponkotuapps.picTsumu.common.resources.image
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_defaults_desc
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.LocalDialogEditingEnabled
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceColorArgb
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
    var background by rememberDialogState("background", cell) { mutableStateOf(initial.backgroundArgb.argbHex()) }
    var allowUpscale by rememberDialogState("allowUpscale", cell) { mutableStateOf(initial.allowUpscale) }
    var allowDownscale by rememberDialogState("allowDownscale", cell) { mutableStateOf(initial.allowDownscale) }
    var scale by rememberDialogState("scale", cell) { mutableStateOf(initial.scaleRatio) }
    var horizontal by rememberDialogState("horizontal", cell) { mutableStateOf(initial.horizontalAlign) }
    var vertical by rememberDialogState("vertical", cell) { mutableStateOf(initial.verticalAlign) }
    val zoom = rememberDialogState("zoom", cell) { mutableFloatStateOf(1f) }
    val validatedSettings = parseArgbValue(background)?.let {
        initial.copy(
            backgroundArgb = it,
            allowUpscale = allowUpscale,
            allowDownscale = allowDownscale,
            scaleRatio = scale,
            horizontalAlign = horizontal,
            verticalAlign = vertical,
        )
    }
    ScrollableSettingsDialog(
        scrollTag = "cell-settings-scroll",
        onDismissRequest = onDismiss,
        content = {
            SettingsDialogHeading(
                stringResource(
                    when {
                        showImage -> Res.string.cell_settings
                        else -> Res.string.cell_settings_default
                    },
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
            PreferenceColorArgb(
                enabled = enabled,
                label = stringResource(Res.string.cell_background_argb),
                draft = background,
                onChange = { background = it },
            )
            ResizePermissionField(Res.string.cell_allow_upscale, allowUpscale, { allowUpscale = it }, enabled)
            ResizePermissionField(Res.string.cell_allow_downscale, allowDownscale, { allowDownscale = it }, enabled)
            RatioField(
                Res.string.cell_scale,
                Res.string.cell_cover,
                Res.string.cell_contain,
                scale,
                { scale = it },
                enabled && (allowUpscale || allowDownscale),
            )
            RatioField(
                Res.string.cell_vertical_align,
                Res.string.cell_align_top,
                Res.string.cell_align_bottom,
                vertical,
                { vertical = it },
                enabled,
            )
            RatioField(
                Res.string.cell_horizontal_align,
                Res.string.cell_align_left,
                Res.string.cell_align_right,
                horizontal,
                { horizontal = it },
                enabled,
            )
            if (showImage) CellSizeSummary(cell)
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

/** 元画像の寸法を表示する。 */
@Composable
private fun CellSizeSummary(cell: ProjectTable.Cell) {
    Spacer(Modifier.height(8.dp))
    val source = cell.sourceSize
    Text(
        if (source == null) {
            stringResource(Res.string.cell_source_dimensions_unavailable)
        } else {
            stringResource(Res.string.cell_source_dimensions, source.width.toString(), source.height.toString())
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
