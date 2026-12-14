package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.ui.dragVerticalScroll
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferencePanel
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors

/** Material 3 ダイアログのスクロール内容全体に設定テーマを提供し、任意のフッターだけを固定する。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScrollableSettingsDialog(
    onDismissRequest: () -> Unit,
    scrollTag: String,
    footer: (@Composable FlowRowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = BasicAlertDialog(onDismissRequest = onDismissRequest) {
    Surface(
        modifier = Modifier.testTag("scrollable-settings-dialog"),
        shape = AlertDialogDefaults.shape,
        color = AlertDialogDefaults.containerColor,
        tonalElevation = AlertDialogDefaults.TonalElevation,
    ) {
        Column {
            CompositionLocalProvider(LocalContentColor provides AlertDialogDefaults.textContentColor) {
                ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
                    // 全幅をスクロール領域にし、余白はコンテンツ内に設ける。
                    Column(
                        Modifier.weight(1f, fill = false)
                            .fillMaxWidth()
                            .heightIn(max = 520.dp)
                            .dragVerticalScroll()
                            .testTag(scrollTag)
                            .padding(24.dp),
                    ) {
                        // 背景はダイアログの Surface が担当する。
                        PreferencePanel(
                            backgroundColor = appColors().transparent,
                            content = content
                        )
                    }
                }
            }
            if (footer != null) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth()
                        .testTag("scrollable-settings-footer")
                        .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = footer,
                )
            }
        }
    }
}

/** 呼び出し側がスクロール内容の中に配置するダイアログ見出し。 */
@Composable
internal fun SettingsDialogHeading(title: String) {
    Text(
        title,
        modifier = Modifier.padding(bottom = 16.dp).semantics { heading() },
        color = AlertDialogDefaults.titleContentColor,
        style = MaterialTheme.typography.headlineSmall,
    )
}
