package dev.ponkotuapps.picTsumu.common.ui.settings

import androidx.compose.runtime.Composable

/** 設定タブからプラットフォームへ委譲する操作と設定コンテンツ。 */
data class SettingsScreenCallbacks(
    val loadOssInfo: suspend () -> List<String>,
    val onRefreshTemporaryWork: () -> Unit,
    val onClearTemporaryWork: () -> Unit,
    val platformSettings: @Composable (Boolean) -> Unit = {},
    val appearanceSettings: @Composable (Boolean) -> Unit = {},
)
