package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import dev.ponkotuapps.picTsumu.common.resources.output_image_padding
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
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_bottom
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_left
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_right
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_top
import dev.ponkotuapps.picTsumu.common.resources.pref_empty_column_width
import dev.ponkotuapps.picTsumu.common.resources.pref_empty_row_height
import dev.ponkotuapps.picTsumu.common.resources.pref_empty_size_desc
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.LocalDialogEditingEnabled
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceColorArgb
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceNumberField
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceSection
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceSpinner
import dev.ponkotuapps.picTsumu.common.ui.rememberDialogState
import dev.ponkotuapps.picTsumu.common.util.argbHex
import dev.ponkotuapps.picTsumu.common.util.parseArgbValue
import org.jetbrains.compose.resources.stringResource

private const val BOTTOM_OFFSET = 3
private const val INNER_FRAME_OFFSET = 4
private const val INNER_TOP_INDEX = INNER_FRAME_OFFSET + 1
private const val INNER_RIGHT_INDEX = INNER_FRAME_OFFSET + 2
private const val INNER_BOTTOM_INDEX = INNER_FRAME_OFFSET + BOTTOM_OFFSET
private const val HORIZONTAL_GAP_INDEX = INNER_BOTTOM_INDEX + 1
private const val VERTICAL_GAP_INDEX = HORIZONTAL_GAP_INDEX + 1
private const val IMAGE_PADDING_INDEX = VERTICAL_GAP_INDEX + 1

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
            output.imagePadding.left.toString(),
            output.imagePadding.top.toString(),
            output.imagePadding.right.toString(),
            output.imagePadding.bottom.toString(),
        )
    }
    val colors = rememberDialogState("colors", output) {
        mutableStateListOf(
            output.backgroundArgb.argbHex(),
            output.outerFrameArgb.argbHex(),
            output.innerFrameArgb.argbHex(),
        )
    }
    var mode by rememberDialogState("mode", output) { mutableStateOf(output.sizeLimit.mode) }
    var limit by rememberDialogState("limit", output) { mutableStateOf(output.sizeLimit.value?.toString().orEmpty()) }
    val numbers = dimensions.map { it.toLongOrNull() }
    val argbs = colors.map { value ->
        parseArgbValue(value)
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
                PreferenceNumberField(
                    dimensions[index],
                    { dimensions[index] = it },
                    label,
                    enabled,
                    isError = invalid,
                    errorText = stringResource(Res.string.nonnegative_integer_required),
                )
            }

            @Composable
            fun ColorField(index: Int, label: String) {
                PreferenceColorArgb(
                    enabled = enabled,
                    label = label,
                    draft = colors[index],
                    onChange = { colors[index] = it },
                )
            }
            PreferenceSection(stringResource(Res.string.output_layout_overall)) {
                PreferenceSpinner(
                    value = mode,
                    onValueChange = { mode = it },
                    items = ProjectTable.LimitMode.entries,
                    title = stringResource(Res.string.output_size_limit),
                    enabled = enabled,
                    itemTextProvider = { stringResource(it.textId) },
                )
                if (mode != ProjectTable.LimitMode.NONE) {
                    PreferenceNumberField(
                        limit,
                        { limit = it },
                        stringResource(Res.string.output_size_limit_value),
                        enabled,
                        isError = limitValue == null || limitValue <= 0,
                        errorText = stringResource(Res.string.positive_integer_required),
                    )
                }
                ColorField(0, stringResource(Res.string.output_background_argb))
            }
            @Composable
            fun FrameSection(title: String, colorIndex: Int, dimensionOffset: Int) {
                PreferenceSection(title) {
                    ColorField(colorIndex, stringResource(Res.string.output_frame_color_argb, title))
                    Dimension(dimensionOffset, stringResource(Res.string.output_frame_left, title))
                    Dimension(dimensionOffset + 2, stringResource(Res.string.output_frame_right, title))
                    Dimension(dimensionOffset + 1, stringResource(Res.string.output_frame_top, title))
                    Dimension(dimensionOffset + BOTTOM_OFFSET, stringResource(Res.string.output_frame_bottom, title))
                }
            }
            FrameSection(stringResource(Res.string.output_outer_frame), 1, 0)
            FrameSection(stringResource(Res.string.output_inner_frame), 2, INNER_FRAME_OFFSET)
            PreferenceSection(stringResource(Res.string.output_layout_gaps)) {
                Dimension(HORIZONTAL_GAP_INDEX, stringResource(Res.string.output_horizontal_gap))
                Dimension(VERTICAL_GAP_INDEX, stringResource(Res.string.output_vertical_gap))
            }
            PreferenceSection(stringResource(Res.string.output_image_padding)) {
                Dimension(IMAGE_PADDING_INDEX, stringResource(Res.string.pref_cell_padding_left))
                Dimension(IMAGE_PADDING_INDEX + 2, stringResource(Res.string.pref_cell_padding_right))
                Dimension(IMAGE_PADDING_INDEX + 1, stringResource(Res.string.pref_cell_padding_top))
                Dimension(IMAGE_PADDING_INDEX + 3, stringResource(Res.string.pref_cell_padding_bottom))
            }
            if (emptyColumnWidth != null && emptyRowHeight != null) {
                PreferenceSection(stringResource(Res.string.output_layout_empty_cells)) {
                    PreferenceNumberField(
                        widthDraft,
                        { widthDraft = it },
                        stringResource(Res.string.pref_empty_column_width),
                        enabled,
                        isError = !validWidth,
                        errorText = stringResource(Res.string.nonnegative_integer_required),
                        modifier = Modifier.fillMaxWidth().testTag("empty-cell-min-width"),
                    )
                    PreferenceNumberField(
                        heightDraft,
                        { heightDraft = it },
                        stringResource(Res.string.pref_empty_row_height),
                        enabled,
                        isError = !validHeight,
                        errorText = stringResource(Res.string.nonnegative_integer_required),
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
                    val updated = updatedOutputLayout(output, numbers, argbs, mode, limitValue)
                    onConfirm(updated, width!!, height!!)
                    onDismiss()
                },
            ) { Text(stringResource(Res.string.ok)) }
        },
    )
}

/** Construct and validate the confirmed output settings from the current draft. */
private fun updatedOutputLayout(
    output: ProjectTable.OutputSettings,
    numbers: List<Long?>,
    argbs: List<Long?>,
    mode: ProjectTable.LimitMode,
    limitValue: Long?,
): ProjectTable.OutputSettings =
    output.copy(
        outer = ProjectTable.Padding(
            requireNotNull(numbers[0]),
            requireNotNull(numbers[1]),
            requireNotNull(numbers[2]),
            requireNotNull(numbers[BOTTOM_OFFSET]),
        ),
        innerFrame = ProjectTable.Padding(
            requireNotNull(numbers[INNER_FRAME_OFFSET]),
            requireNotNull(numbers[INNER_TOP_INDEX]),
            requireNotNull(numbers[INNER_RIGHT_INDEX]),
            requireNotNull(numbers[INNER_BOTTOM_INDEX]),
        ),
        imagePadding = ProjectTable.Padding(
            requireNotNull(numbers[IMAGE_PADDING_INDEX]),
            requireNotNull(numbers[IMAGE_PADDING_INDEX + 1]),
            requireNotNull(numbers[IMAGE_PADDING_INDEX + 2]),
            requireNotNull(numbers[IMAGE_PADDING_INDEX + 3]),
        ),
        horizontalGap = requireNotNull(numbers[HORIZONTAL_GAP_INDEX]),
        verticalGap = requireNotNull(numbers[VERTICAL_GAP_INDEX]),
        backgroundArgb = requireNotNull(argbs[0]),
        outerFrameArgb = requireNotNull(argbs[1]),
        innerFrameArgb = requireNotNull(argbs[2]),
        sizeLimit = ProjectTable.SizeLimit(
            mode,
            if (mode == ProjectTable.LimitMode.NONE) null else limitValue,
        ),
    ).also { it.validate() }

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
