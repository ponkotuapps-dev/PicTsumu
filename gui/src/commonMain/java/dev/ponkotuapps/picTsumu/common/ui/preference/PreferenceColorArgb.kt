package dev.ponkotuapps.picTsumu.common.ui.preference

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import codes.side.colorpicker.material3.ColorSwatch
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cell_color_invalid
import dev.ponkotuapps.picTsumu.common.resources.color_clear
import dev.ponkotuapps.picTsumu.common.resources.color_select
import dev.ponkotuapps.picTsumu.common.ui.dialog.pickArgb
import dev.ponkotuapps.picTsumu.common.ui.dialogRegistry
import dev.ponkotuapps.picTsumu.common.ui.dialogScope
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import dev.ponkotuapps.picTsumu.common.util.argbHex
import dev.ponkotuapps.picTsumu.common.util.parseArgb
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * タイトル、色見本、選択ボタン、クリアボタンのある設定行。
 * 変更は親ダイアログのドラフトにのみ反映する。
 */
@Composable
internal fun PreferenceColorArgb(
    // 有効?
    enabled: Boolean,
    // タイトル
    label: String,
    // 色見本に表示する色
    draft: String,
    // draftのパース失敗時にエラー表示する?
    validate: Boolean = true,
    // 更新
    onChange: (String) -> Unit,
    @Suppress("ModifierParameter")
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val parsed = parseArgb(draft)
    val appColors = appColors()
    val color = parsed ?: appColors.transparent
    val registry = dialogRegistry()
    val dialogScope = dialogScope()
    val currentEnabled = rememberUpdatedState(enabled)
    Column(modifier) {
        // 狭い画面でも操作ボタンを切り詰めず、必要なときだけ見出しと操作を折り返す。
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                modifier = Modifier.weight(1f).widthIn(min = 90.dp),
                style = MaterialTheme.typography.bodyMedium
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                ColorSwatch(
                    color = color,
                    modifier = Modifier.size(32.dp).testTag("argb-sample"),
                    contentDescription = "#${color.argbHex()}",
                )
                TextButton(
                    onClick = {
                        dialogScope.launch {
                            registry.pickArgb(
                                parsed,
                                label
                            ) { currentEnabled.value }?.let(onChange)
                        }
                    },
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
}
