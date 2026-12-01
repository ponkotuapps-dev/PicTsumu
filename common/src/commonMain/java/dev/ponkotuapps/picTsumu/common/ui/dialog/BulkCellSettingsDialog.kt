package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.ui.preference.ArgbPreferenceField
import dev.ponkotuapps.picTsumu.common.ui.preference.SizeLimitModePreference
import dev.ponkotuapps.picTsumu.common.ui.preference.NumericPreferenceField
import dev.ponkotuapps.picTsumu.common.model.ImageSettingsPatch
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.*
import dev.ponkotuapps.picTsumu.common.ui.dragVerticalScroll
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun BulkCellSettingsDialog(count: Int, enabled: Boolean, onDismiss: () -> Unit, onConfirm: (ImageSettingsPatch) -> Unit) {
    val checked = remember { mutableStateListOf(false, false, false, false, false, false) }
    val values = remember { mutableStateListOf("0", "0", "0", "0", "00000000", "") }
    var mode by remember { mutableStateOf(ProjectTable.LimitMode.NONE) }
    val padding = values.take(4).map { it.toLongOrNull() }
    val color = values[4].takeIf { it.length == 8 && it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' } }?.toLongOrNull(16)
    val limit = values[5].toLongOrNull()
    val valid = checked.any { it } && (0..3).all { !checked[it] || (padding[it] != null && padding[it]!! >= 0) } &&
        (!checked[4] || color != null) && (!checked[5] || mode == ProjectTable.LimitMode.NONE || (limit != null && limit > 0))
    val labels = listOf(Res.string.pref_cell_padding_left, Res.string.pref_cell_padding_top,
        Res.string.pref_cell_padding_right, Res.string.pref_cell_padding_bottom, Res.string.cell_background_argb)
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(Res.string.bulk_cell_settings)) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).dragVerticalScroll().testTag("bulk-cell-settings-scroll").padding(end = 8.dp)) {
                Text(stringResource(Res.string.bulk_cell_settings_desc, count.toString()), style = MaterialTheme.typography.bodyMedium)
                labels.forEachIndexed { index, label ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked[index], enabled = enabled, onCheckedChange = { checked[index] = it })
                        val invalid = if (index == 4) color == null else padding[index] == null || padding[index]!! < 0
                        if (index == 4) ArgbPreferenceField(values[index], { values[index] = it }, stringResource(label),
                            enabled = enabled && checked[index], modifier = Modifier.weight(1f), validate = checked[index])
                        else NumericPreferenceField(values[index], { values[index] = it }, stringResource(label),
                            enabled = enabled && checked[index], isError = checked[index] && invalid,
                            errorText = stringResource(Res.string.nonnegative_integer_required), modifier = Modifier.weight(1f))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked[5], enabled = enabled, onCheckedChange = { checked[5] = it })
                    Column {
                        SizeLimitModePreference(mode, { mode = it }, enabled && checked[5])
                        if (mode != ProjectTable.LimitMode.NONE) NumericPreferenceField(values[5], { values[5] = it },
                            stringResource(Res.string.pref_cell_size_limit_value), enabled && checked[5],
                            isError = checked[5] && (limit == null || limit <= 0),
                            errorText = stringResource(Res.string.positive_integer_required))
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = enabled && valid, onClick = {
            onConfirm(ImageSettingsPatch(left = padding[0].takeIf { checked[0] }, top = padding[1].takeIf { checked[1] },
                right = padding[2].takeIf { checked[2] }, bottom = padding[3].takeIf { checked[3] },
                backgroundArgb = color.takeIf { checked[4] },
                sizeLimit = if (checked[5]) ProjectTable.SizeLimit(mode, if (mode == ProjectTable.LimitMode.NONE) null else limit) else null))
        }) { Text(stringResource(Res.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } })
}
