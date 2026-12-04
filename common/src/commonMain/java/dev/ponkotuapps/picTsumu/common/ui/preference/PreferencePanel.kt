package dev.ponkotuapps.picTsumu.common.ui.preference

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.michaelflisar.composepreferences.core.PreferenceInfo
import com.michaelflisar.composepreferences.screen.button.PreferenceButton
import com.michaelflisar.composepreferences.core.PreferenceScreen
import com.michaelflisar.composepreferences.core.PreferenceSection
import com.michaelflisar.composepreferences.core.classes.Dependency
import com.michaelflisar.composepreferences.core.scopes.PreferenceScope
import com.michaelflisar.composepreferences.core.classes.PreferenceSettingsDefaults
import com.michaelflisar.composepreferences.core.scopes.PreferenceGroupScope
import com.michaelflisar.composepreferences.core.scopes.PreferenceSectionScope
import com.michaelflisar.composepreferences.core.styles.DefaultStyle
import dev.ponkotuapps.picTsumu.common.ui.dragVerticalScroll
import dev.ponkotuapps.picTsumu.common.ui.icon.PlayArrowIcon
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors

/** 設定行の実際の利用可能幅を、内部のスピナーへ伝える。 */
internal val LocalPreferencePanelWidth = compositionLocalOf { Dp.Infinity }

/** 外部の値とイベントだけを利用する設定UI。スクロールは呼び出し元が管理する。 */
@Composable
internal fun PreferencePanel(
    modifier: Modifier = Modifier.fillMaxWidth(),
    backgroundColor: Color = appColors().bgMain,
    content: @Composable PreferenceGroupScope.() -> Unit,
) {
    // ComposePreferences 3.0.0 uses labelMedium for trailing values.
    // Match the title size without changing the app-wide Material typography.
    val typography = MaterialTheme.typography
    MaterialTheme(typography = typography.copy(labelMedium = typography.bodyLarge)) {
        BoxWithConstraints(modifier = modifier) {
            CompositionLocalProvider(LocalPreferencePanelWidth provides maxWidth) {
                PreferenceScreen(
                    modifier = Modifier.fillMaxWidth(),
                    scrollable = false,
                    handleBackPress = false,
                    settings = PreferenceSettingsDefaults.settings(
                        toggleBooleanOnItemClick = true,
                        maxLinesValue = Int.MAX_VALUE,
                        animationSpec = null,
                        style = DefaultStyle.create(
                            backgroundColor = backgroundColor,
                            foregroundColor = appColors().fgMain,
                            sectionBackgroundColor = backgroundColor,
                            sectionForegroundColor = appColors().fgMain,
                            innerPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                            outerPadding = PaddingValues(0.dp),
                            titleTextStyle = MaterialTheme.typography.bodyLarge,
                            sectionTitleTextStyle = MaterialTheme.typography.titleLarge,
                        )
                    ),
                    content = content,
                )
            }
        }
    }
}

/** 設定・特殊タブで、最大500dpの中央配置と全幅スクロールを共有する。 */
@Composable
internal fun PreferenceTab(
    scrollTag: String,
    contentTag: String,
    content: @Composable PreferenceGroupScope.() -> Unit,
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
internal fun PreferenceGroupScope.PreferenceHeading(
    title: String,
    content: @Composable PreferenceSectionScope.() -> Unit,
) {
    PreferenceSection(
        title = title,
        titleRenderer = { text ->
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                HorizontalDivider(Modifier.weight(1f))
            }
        },
        content = content,
    )
}

internal fun Boolean.preferenceEnabled(): Dependency = if (this) Dependency.Enabled else Dependency.Disabled

/** 操作項目は通常の設定行と同じ体裁で、先頭のplay_arrowだけで情報行と区別する。 */
@Composable
internal fun PreferenceScope.PreferenceAction(
    title: String,
    onClick: () -> Unit,
    enabled: Dependency = Dependency.Enabled,
    subtitle: String? = null,
    subtitleRenderer: @Composable (AnnotatedString) -> Unit = { Text(it) },
) {
    PreferenceButton(
        title = title, subtitle = subtitle, onClick = onClick, enabled = enabled,
        subtitleRenderer = subtitleRenderer,
        icon = { Icon(PlayArrowIcon, contentDescription = null, modifier = Modifier.testTag("preference-action-icon")) },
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
            title = title, enabled = enabled.preferenceEnabled(), onClick = onClick,
        )
    }
}
