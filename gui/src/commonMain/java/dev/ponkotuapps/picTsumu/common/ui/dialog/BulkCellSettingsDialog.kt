package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.ponkotuapps.picTsumu.common.model.ImageSettingsPatch
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.bulk_cell_settings
import dev.ponkotuapps.picTsumu.common.resources.bulk_cell_settings_desc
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
import dev.ponkotuapps.picTsumu.common.resources.cell_vertical_align
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.LocalDialogEditingEnabled
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceColorArgb
import dev.ponkotuapps.picTsumu.common.ui.rememberDialogState
import dev.ponkotuapps.picTsumu.common.util.parseArgbValue
import org.jetbrains.compose.resources.stringResource

/** 選択対象がある場合だけ一括設定フォームを表示し、確定時に取得済みスナップショットを渡す。 */
@Composable
internal fun BulkCellSettingsDialog(
    request: Pair<Set<ProjectTable.Point>, ProjectTable>,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Set<ProjectTable.Point>, ImageSettingsPatch, ProjectTable) -> Unit,
) {
    val (points, snapshot) = request
    BulkCellSettingsDialog(points.size, enabled, onDismiss) { patch ->
        onConfirm(points, patch, snapshot)
        onDismiss()
    }
}

@Composable
internal fun BulkCellSettingsDialog(
    count: Int,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (ImageSettingsPatch) -> Unit,
) {
    val checked = rememberDialogState("checked") { mutableStateListOf(false, false, false, false, false, false) }
    var background by rememberDialogState("background") { mutableStateOf("00000000") }
    var allowUpscale by rememberDialogState("allowUpscale") { mutableStateOf(true) }
    var allowDownscale by rememberDialogState("allowDownscale") { mutableStateOf(true) }
    var scale by rememberDialogState("scale") { mutableStateOf(10) }
    var horizontal by rememberDialogState("horizontal") { mutableStateOf(5) }
    var vertical by rememberDialogState("vertical") { mutableStateOf(5) }
    val color = parseArgbValue(background)
    val valid = checked.any { it } && (!checked[0] || color != null)
    ScrollableSettingsDialog(
        onDismissRequest = onDismiss,
        scrollTag = "bulk-cell-settings-scroll",
        content = {
            SettingsDialogHeading(stringResource(Res.string.bulk_cell_settings))
            Text(
                stringResource(Res.string.bulk_cell_settings_desc, count.toString()),
                style = MaterialTheme.typography.bodyMedium
            )
            @Composable
            fun CheckedField(index: Int, content: @Composable (Boolean) -> Unit) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked[index], { checked[index] = it }, enabled = enabled)
                    Column(Modifier.weight(1f)) { content(enabled && checked[index]) }
                }
            }
            CheckedField(0) { active ->
                PreferenceColorArgb(
                    enabled = active,
                    label = stringResource(Res.string.cell_background_argb),
                    draft = background,
                    validate = checked[0],
                    onChange = { background = it },
                )
            }
            CheckedField(1) { active ->
                ResizePermissionField(Res.string.cell_allow_upscale, allowUpscale, { allowUpscale = it }, active)
            }
            CheckedField(2) { active ->
                ResizePermissionField(Res.string.cell_allow_downscale, allowDownscale, { allowDownscale = it }, active)
            }
            CheckedField(3) { active ->
                RatioField(
                    Res.string.cell_scale,
                    Res.string.cell_cover,
                    Res.string.cell_contain,
                    scale,
                    { scale = it },
                    active
                )
            }
            CheckedField(4) { active ->
                RatioField(
                    Res.string.cell_vertical_align,
                    Res.string.cell_align_top,
                    Res.string.cell_align_bottom,
                    vertical,
                    { vertical = it },
                    active
                )
            }
            CheckedField(5) { active ->
                RatioField(
                    Res.string.cell_horizontal_align,
                    Res.string.cell_align_left,
                    Res.string.cell_align_right,
                    horizontal,
                    { horizontal = it },
                    active
                )
            }
        },
        footer = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
            TextButton(enabled = enabled && valid, onClick = {
                onConfirm(
                    ImageSettingsPatch(
                        backgroundArgb = color.takeIf { checked[0] },
                        allowUpscale = allowUpscale.takeIf { checked[1] },
                        allowDownscale = allowDownscale.takeIf { checked[2] },
                        scaleRatio = scale.takeIf { checked[3] },
                        verticalAlign = vertical.takeIf { checked[4] },
                        horizontalAlign = horizontal.takeIf { checked[5] },
                    )
                )
            }) { Text(stringResource(Res.string.ok)) }
        },
    )
}

internal suspend fun ContentRegistry.editBulkCells(
    request: Pair<Set<ProjectTable.Point>, ProjectTable>,
    enabled: Boolean,
): ImageSettingsPatch? = await { finish ->
    BulkCellSettingsDialog(
        request = request,
        enabled = enabled && LocalDialogEditingEnabled.current,
        onConfirm = { _, patch, _ -> finish(patch) },
        onDismiss = { finish(null) },
    )
}
