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
import dev.ponkotuapps.picTsumu.common.resources.cell_background_argb
import dev.ponkotuapps.picTsumu.common.resources.nonnegative_integer_required
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.positive_integer_required
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_bottom
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_left
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_right
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_top
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_size_limit_value
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.LocalDialogEditingEnabled
import dev.ponkotuapps.picTsumu.common.ui.preference.ArgbPreferenceField
import dev.ponkotuapps.picTsumu.common.ui.preference.NumericPreferenceField
import dev.ponkotuapps.picTsumu.common.ui.preference.SizeLimitModePreference
import dev.ponkotuapps.picTsumu.common.ui.rememberDialogState
import dev.ponkotuapps.picTsumu.common.util.parseArgbValue
import org.jetbrains.compose.resources.stringResource

private const val BOTTOM_PADDING_INDEX = 3
private const val BACKGROUND_INDEX = 4
private const val SIZE_LIMIT_INDEX = 5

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
    val values = rememberDialogState("values") { mutableStateListOf("0", "0", "0", "0", "00000000", "") }
    var mode by rememberDialogState("mode") { mutableStateOf(ProjectTable.LimitMode.NONE) }
    val padding = values.take(BACKGROUND_INDEX).map { it.toLongOrNull() }
    val color = parseArgbValue(values[BACKGROUND_INDEX])
    val limit = values[SIZE_LIMIT_INDEX].toLongOrNull()
    val valid = checked.any { it } &&
        (0 until BACKGROUND_INDEX).all {
            !checked[it] || (padding[it] != null && padding[it]!! >= 0)
        } &&
        (!checked[BACKGROUND_INDEX] || color != null) &&
        (!checked[SIZE_LIMIT_INDEX] || mode == ProjectTable.LimitMode.NONE || (limit != null && limit > 0))
    val labels = listOf(
        Res.string.pref_cell_padding_left,
        Res.string.pref_cell_padding_top,
        Res.string.pref_cell_padding_right,
        Res.string.pref_cell_padding_bottom,
        Res.string.cell_background_argb,
    )
    ScrollableSettingsDialog(
        onDismissRequest = onDismiss,
        scrollTag = "bulk-cell-settings-scroll",
        content = {
            SettingsDialogHeading(stringResource(Res.string.bulk_cell_settings))
            Text(
                stringResource(
                    Res.string.bulk_cell_settings_desc,
                    count.toString(),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            labels.forEachIndexed { index, label ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = checked[index],
                        enabled = enabled,
                        onCheckedChange = { checked[index] = it },
                    )
                    val invalid = when (index) {
                        BACKGROUND_INDEX -> color == null
                        else -> padding[index] == null || padding[index]!! < 0
                    }
                    when (index) {
                        BACKGROUND_INDEX -> ArgbPreferenceField(
                            draft = values[index],
                            onChange = { values[index] = it },
                            label = stringResource(label),
                            enabled = enabled && checked[index],
                            modifier = Modifier.weight(1f),
                            validate = checked[index],
                        )

                        else -> NumericPreferenceField(
                            value = values[index],
                            onValueChange = { values[index] = it },
                            label = stringResource(label),
                            enabled = enabled && checked[index],
                            isError = checked[index] && invalid,
                            errorText = stringResource(Res.string.nonnegative_integer_required),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = checked[SIZE_LIMIT_INDEX],
                    enabled = enabled,
                    onCheckedChange = { checked[SIZE_LIMIT_INDEX] = it },
                )
                Column {
                    SizeLimitModePreference(
                        mode = mode,
                        onChange = { mode = it },
                        enabled = enabled && checked[SIZE_LIMIT_INDEX],
                    )
                    if (mode != ProjectTable.LimitMode.NONE) {
                        NumericPreferenceField(
                            value = values[SIZE_LIMIT_INDEX],
                            onValueChange = { values[SIZE_LIMIT_INDEX] = it },
                            label = stringResource(Res.string.pref_cell_size_limit_value),
                            enabled = enabled && checked[SIZE_LIMIT_INDEX],
                            isError = checked[SIZE_LIMIT_INDEX] && (limit == null || limit <= 0),
                            errorText = stringResource(Res.string.positive_integer_required),
                        )
                    }
                }
            }
        },
        footer = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
            TextButton(
                enabled = enabled && valid,
                onClick = {
                    onConfirm(
                        bulkCellPatch(checked, padding, color, mode, limit),
                    )
                },
            ) {
                Text(stringResource(Res.string.ok))
            }
        },
    )
}

/** Apply only the checked fields. */
private fun bulkCellPatch(
    checked: List<Boolean>,
    padding: List<Long?>,
    color: Long?,
    mode: ProjectTable.LimitMode,
    limit: Long?,
): ImageSettingsPatch =
    ImageSettingsPatch(
        left = padding[0].takeIf { checked[0] },
        top = padding[1].takeIf { checked[1] },
        right = padding[2].takeIf { checked[2] },
        bottom = padding[BOTTOM_PADDING_INDEX].takeIf { checked[BOTTOM_PADDING_INDEX] },
        backgroundArgb = color.takeIf { checked[BACKGROUND_INDEX] },
        sizeLimit = when {
            checked[SIZE_LIMIT_INDEX] -> ProjectTable.SizeLimit(
                mode,
                when (mode) {
                    ProjectTable.LimitMode.NONE -> null
                    else -> limit
                },
            )

            else -> null
        },
    )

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
