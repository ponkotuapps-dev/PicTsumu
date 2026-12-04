package dev.ponkotuapps.picTsumu.common.ui.preference

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toString
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import codes.side.color.Cmyk
import codes.side.color.ColorChannel
import codes.side.color.Hsv
import codes.side.color.Okhsl
import codes.side.color.Oklch
import codes.side.color.Srgb
import codes.side.color.compose.toColorValue
import codes.side.colorpicker.foundation.ColorPickerStrings
import codes.side.colorpicker.foundation.ProvideColorPickerStrings
import codes.side.colorpicker.material3.ColorComparison
import codes.side.colorpicker.material3.ColorPickerDialog
import codes.side.colorpicker.material3.ColorSwatch
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.cell_color_invalid
import dev.ponkotuapps.picTsumu.common.resources.choose_argb_color
import dev.ponkotuapps.picTsumu.common.resources.color_alpha
import dev.ponkotuapps.picTsumu.common.resources.color_argb_hex
import dev.ponkotuapps.picTsumu.common.resources.color_blue
import dev.ponkotuapps.picTsumu.common.resources.color_chroma
import dev.ponkotuapps.picTsumu.common.resources.color_clear
import dev.ponkotuapps.picTsumu.common.resources.color_cyan
import dev.ponkotuapps.picTsumu.common.resources.color_green
import dev.ponkotuapps.picTsumu.common.resources.color_hue
import dev.ponkotuapps.picTsumu.common.resources.color_key
import dev.ponkotuapps.picTsumu.common.resources.color_lightness
import dev.ponkotuapps.picTsumu.common.resources.color_magenta
import dev.ponkotuapps.picTsumu.common.resources.color_new
import dev.ponkotuapps.picTsumu.common.resources.color_original
import dev.ponkotuapps.picTsumu.common.resources.color_red
import dev.ponkotuapps.picTsumu.common.resources.color_restore
import dev.ponkotuapps.picTsumu.common.resources.color_saturation
import dev.ponkotuapps.picTsumu.common.resources.color_select
import dev.ponkotuapps.picTsumu.common.resources.color_value
import dev.ponkotuapps.picTsumu.common.resources.color_yellow
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import org.jetbrains.compose.resources.stringResource

private val pickerSpaces = listOf(Srgb, Okhsl, Oklch, Hsv, Cmyk)

private fun parseArgb(value: String): Color? = value.takeIf {
    it.length == 8 && it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' }
}?.toLongOrNull(16)?.let { Color(it.toInt()) }

private fun Color.argbHex(): String = (toArgb().toLong() and 0xffffffffL).toString(16).uppercase().padStart(8, '0')

/** 色見本と選択・クリア操作を表示する。変更は親ダイアログのドラフトにのみ反映する。 */
@Composable
internal fun ArgbPreferenceField(
    draft: String, onChange: (String) -> Unit, label: String, enabled: Boolean,
    modifier: Modifier = Modifier.fillMaxWidth(), validate: Boolean = true,
) {
    val parsed = parseArgb(draft)
    val appColors = appColors()
    val color = parsed ?: appColors.transparent
    var picking by remember { mutableStateOf(false) }
    Column(modifier) {
        // 狭い画面でも操作ボタンを切り詰めず、必要なときだけ見出しと操作を折り返す。
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, Modifier.weight(1f).widthIn(min = 90.dp), style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                ColorSwatch(
                    color,
                    Modifier.size(32.dp).testTag("argb-sample"),
                    contentDescription = "#${color.argbHex()}",
                )
                TextButton(
                    onClick = { picking = true },
                    enabled = enabled,
                    modifier = Modifier.testTag("argb-select"),
                ) {
                    Text(stringResource(Res.string.color_select))
                }
                TextButton(
                    onClick = { onChange("00000000") },
                    enabled = enabled,
                    modifier = Modifier.testTag("argb-clear"),
                ) {
                    Text(stringResource(Res.string.color_clear))
                }
            }
        }
        if (validate && parsed == null) {
            Text(
                text = stringResource(Res.string.cell_color_invalid),
                color = appColors.fgError,
            )
        }
    }
    if (picking && enabled) {
        ArgbPickerDialog(color, label, onConfirm = { onChange(it); picking = false }, onDismiss = { picking = false })
    }
    LaunchedEffect(enabled) { if (!enabled) picking = false }
}

/** anyColorPickerの色空間選択・アルファ編集に、既存の8桁ARGB直接編集を接続する。 */
@Composable
private fun ArgbPickerDialog(initial: Color, label: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var invalidInput by remember { mutableStateOf<String?>(null) }
    ProvideColorPickerStrings(LocalizedPickerStrings) {
        ColorPickerDialog(
            initialColor = initial,
            onColorSelected = { onConfirm(it.argbHex()) },
            onDismissRequest = onDismiss,
            spaces = pickerSpaces,
            title = { Text(stringResource(Res.string.choose_argb_color, label)) },
            header = {
                val state = dialogState
                val current = state.pickerState.color
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ColorComparison(
                        original = initial,
                        current = current,
                        onRestoreOriginal = { state.revert(); invalidInput = null },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = state.isModified || invalidInput != null,
                    )
                    OutlinedTextField(
                        value = invalidInput ?: current.argbHex(),
                        onValueChange = { input ->
                            val parsed = parseArgb(input)
                            invalidInput = if (parsed == null) input else null
                            if (parsed != null) state.pickerState.value = parsed.toColorValue()
                        },
                        label = { Text(stringResource(Res.string.color_argb_hex)) },
                        isError = invalidInput != null,
                        supportingText = if (invalidInput != null) {
                            { Text(stringResource(Res.string.cell_color_invalid)) }
                        } else null,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("argb-hex"),
                    )
                }
                LaunchedEffect(state.pickerState.value) { invalidInput = null }
            },
            confirmButton = {
                TextButton(
                    enabled = invalidInput == null,
                    onClick = { confirm() },
                ) { Text(stringResource(Res.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { dismiss() }) { Text(stringResource(Res.string.cancel)) }
            },
        )
    }
}

/** ピッカーの可視チャンネル名と主要な操作ラベルをアプリの言語設定に合わせる。 */
private object LocalizedPickerStrings : ColorPickerStrings {
    @Composable
    override fun channelName(channel: ColorChannel): String = when (channel) {
        Srgb.R -> stringResource(Res.string.color_red)
        Srgb.G -> stringResource(Res.string.color_green)
        Srgb.B -> stringResource(Res.string.color_blue)
        Hsv.H, Okhsl.H, Oklch.H -> stringResource(Res.string.color_hue)
        Hsv.S, Okhsl.S -> stringResource(Res.string.color_saturation)
        Hsv.V -> stringResource(Res.string.color_value)
        Okhsl.L, Oklch.L -> stringResource(Res.string.color_lightness)
        Oklch.C -> stringResource(Res.string.color_chroma)
        Cmyk.C -> stringResource(Res.string.color_cyan)
        Cmyk.M -> stringResource(Res.string.color_magenta)
        Cmyk.Y -> stringResource(Res.string.color_yellow)
        Cmyk.K -> stringResource(Res.string.color_key)
        else -> super.channelName(channel)
    }

    @Composable
    override fun channelSpokenName(channel: ColorChannel) = channelName(channel)
    @Composable
    override fun alphaName() = stringResource(Res.string.color_alpha)
    @Composable
    override fun dialogTitle() = stringResource(Res.string.color_select)
    @Composable
    override fun originalColor() = stringResource(Res.string.color_original)
    @Composable
    override fun newColor() = stringResource(Res.string.color_new)
    @Composable
    override fun restoreOriginal() = stringResource(Res.string.color_restore)
}
