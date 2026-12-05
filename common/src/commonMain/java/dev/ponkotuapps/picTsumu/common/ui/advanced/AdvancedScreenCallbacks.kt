package dev.ponkotuapps.picTsumu.common.ui.advanced

/** 特殊タブのアーカイブ操作をプラットフォームへ委譲するコールバック集合。 */
data class AdvancedScreenCallbacks(
    val onExport: () -> Unit,
    val onImport: () -> Unit,
)
