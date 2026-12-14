package dev.ponkotuapps.picTsumu.common.ui.preference

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.ui.dragVerticalScroll

/**
 * 設定・特殊・保存タブで、最大500dpの設定領域と全幅スクロールを共有する。
 * beforeContent は保存プレビューなど、同じスクロール内で幅制限を受けない内容。
 */
@Composable
internal fun PreferenceTab(
    scrollTag: String,
    contentTag: String,
    modifier: Modifier = Modifier,
    contentTopPadding: Dp = 16.dp,
    beforeContent: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    Column(
        modifier.fillMaxSize().dragVerticalScroll().testTag(scrollTag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        beforeContent()
        PreferencePanel(
            Modifier.widthIn(max = 500.dp).fillMaxWidth().testTag(contentTag)
                .padding(start = 16.dp, end = 16.dp, top = contentTopPadding, bottom = 16.dp),
        ) { content() }
    }
}
