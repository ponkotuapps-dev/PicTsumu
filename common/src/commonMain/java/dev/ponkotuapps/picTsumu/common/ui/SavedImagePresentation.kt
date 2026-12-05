package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable

/** 保存済み画像の表示文言と、その画像に応じたプラットフォーム固有の操作。 */
data class SavedImagePresentation(
    val message: UiText? = null,
    val actionMessage: String? = null,
    val actions: @Composable ColumnScope.() -> Unit = {},
)
