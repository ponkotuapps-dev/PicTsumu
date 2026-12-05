package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toString
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.nonnegative_integer_required
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.output_background_argb
import dev.ponkotuapps.picTsumu.common.resources.output_frame_bottom
import dev.ponkotuapps.picTsumu.common.resources.output_frame_color_argb
import dev.ponkotuapps.picTsumu.common.resources.output_frame_left
import dev.ponkotuapps.picTsumu.common.resources.output_frame_right
import dev.ponkotuapps.picTsumu.common.resources.output_frame_top
import dev.ponkotuapps.picTsumu.common.resources.output_horizontal_gap
import dev.ponkotuapps.picTsumu.common.resources.output_inner_frame
import dev.ponkotuapps.picTsumu.common.resources.output_layout
import dev.ponkotuapps.picTsumu.common.resources.output_layout_empty_cells
import dev.ponkotuapps.picTsumu.common.resources.output_layout_gaps
import dev.ponkotuapps.picTsumu.common.resources.output_layout_overall
import dev.ponkotuapps.picTsumu.common.resources.output_outer_frame
import dev.ponkotuapps.picTsumu.common.resources.output_size_limit
import dev.ponkotuapps.picTsumu.common.resources.output_size_limit_value
import dev.ponkotuapps.picTsumu.common.resources.output_vertical_gap
import dev.ponkotuapps.picTsumu.common.resources.positive_integer_required
import dev.ponkotuapps.picTsumu.common.resources.pref_empty_column_width
import dev.ponkotuapps.picTsumu.common.resources.pref_empty_row_height
import dev.ponkotuapps.picTsumu.common.resources.pref_empty_size_desc
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.LocalDialogEditingEnabled
import dev.ponkotuapps.picTsumu.common.ui.preference.ArgbPreferenceField
import dev.ponkotuapps.picTsumu.common.ui.preference.NumericPreferenceField
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceHeading
import dev.ponkotuapps.picTsumu.common.ui.preference.SizeLimitModePreference
import dev.ponkotuapps.picTsumu.common.ui.rememberDialogState
import org.jetbrains.compose.resources.stringResource

/** Edit the whole-output background, frames, gaps and size limit as one transaction. */
@Composable
internal fun OutputLayoutDialog(
    output: ProjectTable.OutputSettings,
    enabled: Boolean,
    onDismiss: () -> Unit,
    emptyColumnWidth: Long? = null,
    emptyRowHeight: Long? = null,
    onConfirm: (ProjectTable.OutputSettings, Long, Long) -> Unit,
) {
    var widthDraft by rememberDialogState("widthDraft", emptyColumnWidth) {
        mutableStateOf((emptyColumnWidth ?: 0L).toString())
    }
    var heightDraft by rememberDialogState("heightDraft", emptyRowHeight) {
        mutableStateOf((emptyRowHeight ?: 0L).toString())
    }
    val width = widthDraft.toLongOrNull()
    val height = heightDraft.toLongOrNull()
    val validWidth = width != null && width >= 0
    val validHeight = height != null && height >= 0
    val dimensions = rememberDialogState("dimensions", output) {
        mutableStateListOf(
            output.outer.left.toString(),
            output.outer.top.toString(),
            output.outer.right.toString(),
            output.outer.bottom.toString(),
            output.innerFrame.left.toString(),
            output.innerFrame.top.toString(),
            output.innerFrame.right.toString(),
            output.innerFrame.bottom.toString(),
            output.horizontalGap.toString(),
            output.verticalGap.toString(),
        )
    }
    val colors = rememberDialogState("colors", output) {
        mutableStateListOf(
            output.backgroundArgb.toString(16).uppercase().padStart(8, '0'),
            output.outerFrameArgb.toString(16).uppercase().padStart(8, '0'),
            output.innerFrameArgb.toString(16).uppercase().padStart(8, '0'),
        )
    }
    var mode by rememberDialogState("mode", output) { mutableStateOf(output.sizeLimit.mode) }
    var limit by rememberDialogState("limit", output) { mutableStateOf(output.sizeLimit.value?.toString() ?: "") }
    val numbers = dimensions.map { it.toLongOrNull() }
    val argbs = colors.map { value ->
        value.takeIf { it.length == 8 && it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' } }
            ?.toLongOrNull(16)
    }
    val limitValue = limit.toLongOrNull()
    val valid = validWidth && validHeight && numbers.all { it != null && it >= 0 } && argbs.all { it != null } &&
        (mode == ProjectTable.LimitMode.NONE || (limitValue != null && limitValue > 0))
    ScrollableSettingsDialog(
        onDismissRequest = onDismiss,
        scrollTag = "output-layout-scroll",
        content = {
            SettingsDialogHeading(stringResource(Res.string.output_layout))
            @Composable
            fun Dimension(index: Int, label: String) {
                val invalid = numbers[index] == null || numbers[index]!! < 0
                NumericPreferenceField(
                    dimensions[index], { dimensions[index] = it }, label, enabled,
                    isError = invalid, errorText = stringResource(Res.string.nonnegative_integer_required),
                )
            }

            @Composable
            fun ColorField(index: Int, label: String) {
                ArgbPreferenceField(colors[index], { colors[index] = it }, label, enabled)
            }
            PreferenceHeading(stringResource(Res.string.output_layout_overall)) {
                SizeLimitModePreference(
                    mode, { mode = it }, enabled,
                    title = stringResource(Res.string.output_size_limit),
                )
                if (mode != ProjectTable.LimitMode.NONE) NumericPreferenceField(
                    limit, { limit = it },
                    stringResource(Res.string.output_size_limit_value), enabled,
                    isError = limitValue == null || limitValue <= 0,
                    errorText = stringResource(Res.string.positive_integer_required),
                )
                ColorField(0, stringResource(Res.string.output_background_argb))
            }
            @Composable
            fun FrameSection(title: String, colorIndex: Int, dimensionOffset: Int) {
                PreferenceHeading(title) {
                    ColorField(colorIndex, stringResource(Res.string.output_frame_color_argb, title))
                    Dimension(dimensionOffset, stringResource(Res.string.output_frame_left, title))
                    Dimension(dimensionOffset + 2, stringResource(Res.string.output_frame_right, title))
                    Dimension(dimensionOffset + 1, stringResource(Res.string.output_frame_top, title))
                    Dimension(dimensionOffset + 3, stringResource(Res.string.output_frame_bottom, title))
                }
            }
            FrameSection(stringResource(Res.string.output_outer_frame), 1, 0)
            FrameSection(stringResource(Res.string.output_inner_frame), 2, 4)
            PreferenceHeading(stringResource(Res.string.output_layout_gaps)) {
                Dimension(8, stringResource(Res.string.output_horizontal_gap))
                Dimension(9, stringResource(Res.string.output_vertical_gap))
            }
            if (emptyColumnWidth != null && emptyRowHeight != null) {
                PreferenceHeading(stringResource(Res.string.output_layout_empty_cells)) {
                    NumericPreferenceField(
                        widthDraft, { widthDraft = it }, stringResource(Res.string.pref_empty_column_width), enabled,
                        isError = !validWidth, errorText = stringResource(Res.string.nonnegative_integer_required),
                        modifier = Modifier.fillMaxWidth().testTag("empty-cell-min-width"),
                    )
                    NumericPreferenceField(
                        heightDraft, { heightDraft = it }, stringResource(Res.string.pref_empty_row_height), enabled,
                        isError = !validHeight, errorText = stringResource(Res.string.nonnegative_integer_required),
                        modifier = Modifier.fillMaxWidth().testTag("empty-cell-min-height"),
                        help = stringResource(Res.string.pref_empty_size_desc),
                    )
                }
            }
        },
        footer = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
            TextButton(
                enabled = valid && enabled,
                onClick = {
                    val updated = output.copy(
                        outer = ProjectTable.Padding(numbers[0]!!, numbers[1]!!, numbers[2]!!, numbers[3]!!),
                        innerFrame = ProjectTable.Padding(numbers[4]!!, numbers[5]!!, numbers[6]!!, numbers[7]!!),
                        horizontalGap = numbers[8]!!, verticalGap = numbers[9]!!,
                        backgroundArgb = argbs[0]!!, outerFrameArgb = argbs[1]!!, innerFrameArgb = argbs[2]!!,
                        sizeLimit = ProjectTable.SizeLimit(
                            mode,
                            if (mode == ProjectTable.LimitMode.NONE) null else limitValue,
                        ),
                    ).also { it.validate() }
                    onConfirm(updated, width!!, height!!)
                    onDismiss()
                },
            ) { Text(stringResource(Res.string.ok)) }
        },
    )
}

internal suspend fun ContentRegistry.editOutputLayout(
    output: ProjectTable.OutputSettings,
    enabled: Boolean,
    emptyColumnWidth: Long?,
    emptyRowHeight: Long?,
): Triple<ProjectTable.OutputSettings, Long, Long>? = await { finish ->
    OutputLayoutDialog(
        output = output,
        enabled = enabled && LocalDialogEditingEnabled.current,
        onDismiss = { finish(null) },
        emptyColumnWidth = emptyColumnWidth,
        emptyRowHeight = emptyRowHeight,
        onConfirm = { value, width, height ->
            finish(Triple(value, width, height))
        },
    )
}
