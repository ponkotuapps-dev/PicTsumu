package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.*
import org.jetbrains.compose.resources.stringResource

/** Edit the whole-output background, frames, gaps and size limit as one transaction. */
@Composable
internal fun OutputLayoutDialog(output: ProjectTable.OutputSettings, enabled: Boolean, onDismiss: () -> Unit, onConfirm: (ProjectTable.OutputSettings) -> Unit) {
    val dimensions = remember(output) { mutableStateListOf(
        output.outer.left.toString(), output.outer.top.toString(), output.outer.right.toString(), output.outer.bottom.toString(),
        output.innerFrame.left.toString(), output.innerFrame.top.toString(), output.innerFrame.right.toString(), output.innerFrame.bottom.toString(),
        output.horizontalGap.toString(), output.verticalGap.toString(),
    ) }
    val colors = remember(output) { mutableStateListOf(output.backgroundArgb.toString(16).uppercase().padStart(8, '0'),
        output.outerFrameArgb.toString(16).uppercase().padStart(8, '0'), output.innerFrameArgb.toString(16).uppercase().padStart(8, '0')) }
    var mode by remember(output) { mutableStateOf(output.sizeLimit.mode) }
    var limit by remember(output) { mutableStateOf(output.sizeLimit.value?.toString() ?: "") }
    var menu by remember { mutableStateOf(false) }
    val numbers = dimensions.map { it.toLongOrNull() }
    val argbs = colors.map { value -> value.takeIf { it.length == 8 && it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' } }?.toLongOrNull(16) }
    val limitValue = limit.toLongOrNull()
    val valid = numbers.all { it != null && it >= 0 } && argbs.all { it != null } &&
        (mode == ProjectTable.LimitMode.NONE || (limitValue != null && limitValue > 0))
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(Res.string.output_layout)) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                val dimensionLabels = listOf(Res.string.output_frame_left, Res.string.output_frame_top, Res.string.output_frame_right, Res.string.output_frame_bottom)
                @Composable fun Dimension(index: Int, label: String) {
                    val invalid = numbers[index] == null || numbers[index]!! < 0
                    OutlinedTextField(dimensions[index], { dimensions[index] = it }, label = { Text(label) },
                        enabled = enabled, isError = invalid, supportingText = { if (invalid) Text(stringResource(Res.string.nonnegative_integer_required)) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true)
                }
                @Composable fun ColorField(index: Int, label: String) {
                    OutlinedTextField(colors[index], { colors[index] = it }, label = { Text(label) }, enabled = enabled, isError = argbs[index] == null,
                        supportingText = { if (argbs[index] == null) Text(stringResource(Res.string.cell_color_invalid)) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true)
                }
                ColorField(0, stringResource(Res.string.output_background_argb))
                Text(stringResource(Res.string.output_outer_frame), style = MaterialTheme.typography.titleSmall)
                dimensionLabels.forEachIndexed { index, label -> Dimension(index, stringResource(label)) }
                ColorField(1, stringResource(Res.string.output_frame_color_argb))
                Text(stringResource(Res.string.output_inner_frame), style = MaterialTheme.typography.titleSmall)
                dimensionLabels.forEachIndexed { index, label -> Dimension(index + 4, stringResource(label)) }
                ColorField(2, stringResource(Res.string.output_frame_color_argb))
                Dimension(8, stringResource(Res.string.output_horizontal_gap))
                Dimension(9, stringResource(Res.string.output_vertical_gap))
                Spacer(Modifier.height(8.dp))
                Text(stringResource(Res.string.output_size_limit), style = MaterialTheme.typography.titleSmall)
                Box {
                    TextButton(onClick = { menu = true }, enabled = enabled) { Text(limitModeName(mode)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        ProjectTable.LimitMode.entries.forEach { option ->
                            DropdownMenuItem(text = { Text(limitModeName(option)) }, enabled = enabled, onClick = { mode = option; menu = false })
                        }
                    }
                }
                if (mode != ProjectTable.LimitMode.NONE) OutlinedTextField(limit, { limit = it },
                    label = { Text(stringResource(Res.string.output_size_limit_value)) }, enabled = enabled, isError = limitValue == null || limitValue <= 0,
                    supportingText = { if (limitValue == null || limitValue <= 0) Text(stringResource(Res.string.positive_integer_required)) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
            }
        },
        confirmButton = { TextButton(enabled = valid && enabled, onClick = {
            onConfirm(output.copy(
                outer = ProjectTable.Padding(numbers[0]!!, numbers[1]!!, numbers[2]!!, numbers[3]!!),
                innerFrame = ProjectTable.Padding(numbers[4]!!, numbers[5]!!, numbers[6]!!, numbers[7]!!),
                horizontalGap = numbers[8]!!, verticalGap = numbers[9]!!,
                backgroundArgb = argbs[0]!!, outerFrameArgb = argbs[1]!!, innerFrameArgb = argbs[2]!!,
                sizeLimit = ProjectTable.SizeLimit(mode, if (mode == ProjectTable.LimitMode.NONE) null else limitValue),
            ).also { it.validate() })
        }) { Text(stringResource(Res.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } })
}
