package dev.ponkotuapps.picTsumu.common.ui.preference

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import me.zhanghai.compose.preference.ProvidePreferenceTheme
import me.zhanghai.compose.preference.preferenceTheme

/** 設定行の実際の利用可能幅を、内部のスピナーへ伝える。 */
internal val LocalPreferencePanelWidth = compositionLocalOf { Dp.Infinity }

/**
 * 画面・ダイアログの一まとまりの設定内容を囲むパネル。個別の設定行やサブセクションには置かない。
 * - fillMaxWidth と background
 * - preferenceTheme(padding,spacing)
 */
@Composable
internal fun PreferencePanel(
    @Suppress("ModifierParameter")
    modifier: Modifier = Modifier.fillMaxWidth(),
    backgroundColor: Color = appColors().bgMain,
    content: @Composable ColumnScope.() -> Unit,
) = BoxWithConstraints(
    modifier = modifier.background(backgroundColor),
) {
    CompositionLocalProvider(
        LocalPreferencePanelWidth provides maxWidth,
    ) {
        val appColors = appColors()
        ProvidePreferenceTheme(
            preferenceTheme(
                padding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                horizontalSpacing = 8.dp,
                iconContainerMinWidth = 32.dp,
                titleColor = appColors.fgMain,
                summaryColor = appColors.fgTextSub,
                iconColor = appColors.fgMain,
            ),
        ) {
            Column(Modifier.fillMaxWidth()) { content() }
        }
    }
}
