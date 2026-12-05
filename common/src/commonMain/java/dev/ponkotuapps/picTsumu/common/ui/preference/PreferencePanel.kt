package dev.ponkotuapps.picTsumu.common.ui.preference

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.ui.dragVerticalScroll
import dev.ponkotuapps.picTsumu.common.ui.icon.PlayArrowIcon
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import me.zhanghai.compose.preference.Preference
import me.zhanghai.compose.preference.ProvidePreferenceTheme
import me.zhanghai.compose.preference.preferenceTheme

/** 設定行の実際の利用可能幅を、内部のスピナーへ伝える。 */
internal val LocalPreferencePanelWidth = compositionLocalOf { Dp.Infinity }

/** 外部の値とイベントだけを利用する設定UI。スクロールは呼び出し元が管理する。 */
@Composable
internal fun PreferencePanel(
    modifier: Modifier = Modifier.fillMaxWidth(),
    backgroundColor: Color = appColors().bgMain,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier = modifier.background(backgroundColor)) {
        CompositionLocalProvider(LocalPreferencePanelWidth provides maxWidth) {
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
}

/** 設定・特殊タブで、最大500dpの中央配置と全幅スクロールを共有する。 */
@Composable
internal fun PreferenceTab(
    scrollTag: String,
    contentTag: String,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().dragVerticalScroll().testTag(scrollTag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PreferencePanel(
            Modifier.widthIn(max = 500.dp).fillMaxWidth().testTag(contentTag).padding(16.dp),
            content = content,
        )
    }
}

/** セクションの読み上げ可能な見出しと区切り線を共通化する。 */
@Composable
internal fun PreferenceHeading(
    title: String,
    content: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        HorizontalDivider(Modifier.weight(1f))
    }
    content()
}

/** 読み取り専用の情報行。 */
@Composable
internal fun PreferenceInfo(title: String, subtitle: String? = null) {
    Preference(
        title = { Text(title) },
        summary = subtitle?.let { { Text(it) } },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    )
}

/** アイコンのないクリック可能な設定行。 */
@Composable
internal fun PreferenceButton(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    enabled: Boolean,
    subtitleRenderer: @Composable (AnnotatedString) -> Unit,
) {
    Preference(
        title = { Text(title) },
        summary = { subtitleRenderer(AnnotatedString(subtitle)) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        enabled = enabled,
        onClick = onClick
    )
}

/** 操作項目は通常の設定行と同じ体裁で、先頭のplay_arrowだけで情報行と区別する。 */
@Composable
internal fun PreferenceAction(
    title: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    subtitle: String? = null,
    subtitleRenderer: @Composable (AnnotatedString) -> Unit = { Text(it) },
) {
    Preference(
        title = { Text(title) },
        summary = subtitle?.let { { subtitleRenderer(AnnotatedString(it)) } },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        onClick = onClick,
        enabled = enabled,
        icon = {
            Icon(
                PlayArrowIcon,
                contentDescription = null,
                modifier = Modifier.testTag("preference-action-icon")
            )
        },
    )
}

/** プラットフォーム固有の設定項目も共通の表示スタイルに接続する。 */
@Composable
fun SettingsInfoRow(title: String, subtitle: String? = null) {
    PreferencePanel {
        PreferenceInfo(title = title, subtitle = subtitle)
    }
}

@Composable
fun SettingsActionRow(title: String, enabled: Boolean, onClick: () -> Unit) {
    PreferencePanel {
        PreferenceAction(
            title = title,
            enabled = enabled,
            onClick = onClick,
        )
    }
}
