package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.input_scale_dimensions
import dev.ponkotuapps.picTsumu.common.resources.input_scale_label
import dev.ponkotuapps.picTsumu.common.resources.input_scale_min
import dev.ponkotuapps.picTsumu.common.resources.input_scale_no_down
import dev.ponkotuapps.picTsumu.common.resources.input_scale_no_up
import dev.ponkotuapps.picTsumu.common.resources.input_scale_ratio
import dev.ponkotuapps.picTsumu.common.resources.input_scale_size_unavailable
import dev.ponkotuapps.picTsumu.common.resources.nonnegative_integer_required
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.output_background_argb
import dev.ponkotuapps.picTsumu.common.resources.output_dimensions_invalid
import dev.ponkotuapps.picTsumu.common.resources.output_dimensions_pending
import dev.ponkotuapps.picTsumu.common.resources.output_divider_color
import dev.ponkotuapps.picTsumu.common.resources.output_divider_horizontal
import dev.ponkotuapps.picTsumu.common.resources.output_divider_thickness
import dev.ponkotuapps.picTsumu.common.resources.output_divider_vertical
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
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_area_fixed
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_area_within
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_input_image
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_long_fixed
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_long_within
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_short_fixed
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_short_within
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.LocalDialogEditingEnabled
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceColorArgb
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceNumberField
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceSection
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceSpinner
import dev.ponkotuapps.picTsumu.common.ui.rememberDialogState
import dev.ponkotuapps.picTsumu.common.ui.save.rememberOutputDimensions
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import dev.ponkotuapps.picTsumu.common.util.argbHex
import dev.ponkotuapps.picTsumu.common.util.parseArgbValue
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private const val BOTTOM_OFFSET = 3
private const val INNER_FRAME_OFFSET = 4
private const val INNER_TOP_INDEX = INNER_FRAME_OFFSET + 1
private const val INNER_RIGHT_INDEX = INNER_FRAME_OFFSET + 2
private const val INNER_BOTTOM_INDEX = INNER_FRAME_OFFSET + BOTTOM_OFFSET
private const val HORIZONTAL_GAP_INDEX = INNER_BOTTOM_INDEX + 1
private const val VERTICAL_GAP_INDEX = HORIZONTAL_GAP_INDEX + 1
private const val IMAGE_PADDING_INDEX = VERTICAL_GAP_INDEX + 1
private const val VERTICAL_DIVIDER_INDEX = IMAGE_PADDING_INDEX + 4
private const val HORIZONTAL_DIVIDER_INDEX = VERTICAL_DIVIDER_INDEX + 1
private const val VERTICAL_DIVIDER_COLOR_INDEX = 3
private const val HORIZONTAL_DIVIDER_COLOR_INDEX = 4

/** Edit the whole-output background, frames, gaps and size limit as one transaction. */
@Composable
internal fun OutputLayoutDialog(
    table: ProjectTable,
    enabled: Boolean,
    onDismiss: () -> Unit,
    emptyColumnWidth: Long? = null,
    emptyRowHeight: Long? = null,
    onConfirm: (ProjectTable.OutputSettings, Long, Long) -> Unit,
) {
    val output = table.output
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
            output.verticalDivider.thickness.toString(),
            output.horizontalDivider.thickness.toString(),
        )
    }
    val colors = rememberDialogState("colors", output) {
        mutableStateListOf(
            output.backgroundArgb.argbHex(),
            output.outerFrameArgb.argbHex(),
            output.innerFrameArgb.argbHex(),
            output.verticalDivider.argb.argbHex(),
            output.horizontalDivider.argb.argbHex(),
        )
    }
    var mode by rememberDialogState("mode", output) { mutableStateOf(output.sizeLimit.mode) }
    var limit by rememberDialogState("limit", output) { mutableStateOf(output.sizeLimit.value?.toString().orEmpty()) }
    var inputRatio by rememberDialogState("inputRatio", output) { mutableStateOf(output.sizeLimit.inputRatio) }
    val numbers = dimensions.map { it.toLongOrNull() }
    val argbs = colors.map { value ->
        parseArgbValue(value)
    }
    val limitValue = limit.toLongOrNull()
    val valid = validWidth && validHeight && numbers.all { it != null && it >= 0 } && argbs.all { it != null } &&
        (mode == ProjectTable.LimitMode.INPUT_IMAGE || (limitValue != null && limitValue > 0))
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
                if (mode == ProjectTable.LimitMode.INPUT_IMAGE) {
                    val draftTable = if (valid) {
                        table.copy(output = updatedOutputLayout(output, numbers, argbs, mode, limitValue, inputRatio))
                    } else {
                        null
                    }
                    InputScaleField(
                        value = inputRatio,
                        onChange = { inputRatio = it },
                        enabled = enabled,
                        table = draftTable,
                        emptyRow = height ?: 0,
                        emptyColumn = width ?: 0,
                    )
                } else {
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
            @Composable
            fun DividerSection(title: String, colorIndex: Int, thicknessIndex: Int) {
                PreferenceSection(title) {
                    Dimension(thicknessIndex, stringResource(Res.string.output_divider_thickness, title))
                    ColorField(colorIndex, stringResource(Res.string.output_divider_color, title))
                }
            }
            DividerSection(
                stringResource(Res.string.output_divider_vertical),
                VERTICAL_DIVIDER_COLOR_INDEX,
                VERTICAL_DIVIDER_INDEX,
            )
            DividerSection(
                stringResource(Res.string.output_divider_horizontal),
                HORIZONTAL_DIVIDER_COLOR_INDEX,
                HORIZONTAL_DIVIDER_INDEX,
            )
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
                    val updated = updatedOutputLayout(output, numbers, argbs, mode, limitValue, inputRatio)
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
    inputRatio: Int,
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
        verticalDivider = ProjectTable.Divider(
            requireNotNull(numbers[VERTICAL_DIVIDER_INDEX]),
            requireNotNull(argbs[VERTICAL_DIVIDER_COLOR_INDEX]),
        ),
        horizontalDivider = ProjectTable.Divider(
            requireNotNull(numbers[HORIZONTAL_DIVIDER_INDEX]),
            requireNotNull(argbs[HORIZONTAL_DIVIDER_COLOR_INDEX]),
        ),
        horizontalGap = requireNotNull(numbers[HORIZONTAL_GAP_INDEX]),
        verticalGap = requireNotNull(numbers[VERTICAL_GAP_INDEX]),
        backgroundArgb = requireNotNull(argbs[0]),
        outerFrameArgb = requireNotNull(argbs[1]),
        innerFrameArgb = requireNotNull(argbs[2]),
        sizeLimit = ProjectTable.SizeLimit(
            mode,
            if (mode == ProjectTable.LimitMode.INPUT_IMAGE) null else limitValue,
            inputRatio,
        ),
    ).also { it.validate() }

internal suspend fun ContentRegistry.editOutputLayout(
    table: ProjectTable,
    enabled: Boolean,
    emptyColumnWidth: Long?,
    emptyRowHeight: Long?,
): Triple<ProjectTable.OutputSettings, Long, Long>? = await { finish ->
    OutputLayoutDialog(
        table = table,
        enabled = enabled && LocalDialogEditingEnabled.current,
        onDismiss = { finish(null) },
        emptyColumnWidth = emptyColumnWidth,
        emptyRowHeight = emptyRowHeight,
        onConfirm = { value, width, height ->
            finish(Triple(value, width, height))
        },
    )
}

@Composable
private fun InputScaleField(
    value: Int,
    onChange: (Int) -> Unit,
    enabled: Boolean,
    table: ProjectTable?,
    emptyRow: Long,
    emptyColumn: Long,
) {
    val min = stringResource(Res.string.input_scale_min)
    val center = stringResource(Res.string.input_scale_no_up)
    val max = stringResource(Res.string.input_scale_no_down)
    val label = when (value) {
        0 -> min
        10 -> center
        20 -> max
        in 1..9 -> stringResource(Res.string.input_scale_ratio, min, 10 - value, value, center)
        else -> stringResource(Res.string.input_scale_ratio, center, 20 - value, value - 10, max)
    }
    val hasImages = table != null && table.cells.isNotEmpty()
    val dimensions = if (hasImages) {
        rememberOutputDimensions(requireNotNull(table), emptyRow, emptyColumn)
    } else {
        null
    }
    val sizeLabel = when {
        !hasImages -> stringResource(Res.string.input_scale_size_unavailable)
        dimensions == null -> stringResource(Res.string.output_dimensions_pending)
        dimensions.isFailure -> stringResource(
            Res.string.output_dimensions_invalid,
            dimensions.exceptionOrNull()?.message.orEmpty(),
        )
        else -> {
            val (width, height) = dimensions.getOrThrow()
            stringResource(Res.string.input_scale_dimensions, width, height)
        }
    }
    val combined = stringResource(Res.string.input_scale_label, label, sizeLabel)
    Text(
        combined,
        modifier = Modifier.fillMaxWidth().testTag("input-scale-label"),
        color = if (dimensions?.isFailure == true) appColors().fgError else LocalContentColor.current,
    )
    Slider(
        modifier = Modifier.fillMaxWidth().testTag("input-scale-slider").semantics { stateDescription = combined },
        value = value.toFloat(),
        onValueChange = { onChange(it.roundToInt()) },
        enabled = enabled,
        valueRange = 0f..20f,
        steps = 19,
    )
}

internal val ProjectTable.LimitMode.textId
    get() = when (this) {
        ProjectTable.LimitMode.INPUT_IMAGE -> Res.string.pref_limit_input_image
        ProjectTable.LimitMode.LONG_WITHIN -> Res.string.pref_limit_long_within
        ProjectTable.LimitMode.LONG_FIXED -> Res.string.pref_limit_long_fixed
        ProjectTable.LimitMode.SHORT_WITHIN -> Res.string.pref_limit_short_within
        ProjectTable.LimitMode.SHORT_FIXED -> Res.string.pref_limit_short_fixed
        ProjectTable.LimitMode.AREA_WITHIN -> Res.string.pref_limit_area_within
        ProjectTable.LimitMode.AREA_FIXED -> Res.string.pref_limit_area_fixed
    }
