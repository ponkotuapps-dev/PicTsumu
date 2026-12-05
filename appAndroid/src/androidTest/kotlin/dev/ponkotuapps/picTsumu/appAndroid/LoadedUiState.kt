@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

/** ロード済みの場合だけ Activity の共有編集状態を返す。 */
internal val MainActivity.loadedUiState
    get() = viewModel.uiState.takeIf { it.isLoaded }
