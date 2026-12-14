package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.cell_color_invalid
import dev.ponkotuapps.picTsumu.common.resources.choose_argb_color
import dev.ponkotuapps.picTsumu.common.resources.color_alpha
import dev.ponkotuapps.picTsumu.common.resources.color_argb_hex
import dev.ponkotuapps.picTsumu.common.resources.color_blue
import dev.ponkotuapps.picTsumu.common.resources.color_chroma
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
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.rememberDialogState
import dev.ponkotuapps.picTsumu.common.util.argbHex
import dev.ponkotuapps.picTsumu.common.util.parseArgb
import org.jetbrains.compose.resources.stringResource

private val pickerSpaces = listOf(Srgb, Okhsl, Oklch, Hsv, Cmyk)

/** anyColorPickerの色空間選択・アルファ編集に、既存の8桁ARGB直接編集を接続する。 */
@Composable
internal fun ArgbPickerDialog(
    parsed: Color?,
    label: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    // 透明黒や未設定値から色を選ぶときは、見える色から編集を始める。
    val initial = if (parsed == null || parsed.toArgb() == 0) {
        Color.hsv(hue = 0f, saturation = 0.5f, value = 0.5f, alpha = 1f)
    } else {
        parsed
    }
    var invalidInput by rememberDialogState("invalidInput") { mutableStateOf<String?>(null) }
    ProvideColorPickerStrings(LocalizedPickerStrings) {
        ColorPickerDialog(
            initialColor = initial,
            onColorSelected = {
                onConfirm(it.argbHex())
                onDismiss()
            },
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
                        onRestoreOriginal = {
                            state.revert()
                            invalidInput = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = state.isModified || invalidInput != null,
                    )
                    OutlinedTextField(
                        value = invalidInput ?: current.argbHex(),
                        onValueChange = { input ->
                            val inputArgb = parseArgb(input)
                            invalidInput = if (inputArgb == null) input else null
                            if (inputArgb != null) state.pickerState.value = inputArgb.toColorValue()
                        },
                        label = { Text(stringResource(Res.string.color_argb_hex)) },
                        isError = invalidInput != null,
                        supportingText = if (invalidInput != null) {
                            { Text(stringResource(Res.string.cell_color_invalid)) }
                        } else {
                            null
                        },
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

internal suspend fun ContentRegistry.pickArgb(
    parsed: Color?,
    label: String,
    enabled: () -> Boolean,
): String? = await { finish ->
    val active = enabled()
    LaunchedEffect(active) { if (!active) finish(null) }
    if (active) {
        ArgbPickerDialog(
            parsed = parsed,
            label = label,
            onConfirm = finish,
            onDismiss = { finish(null) },
        )
    }
}
