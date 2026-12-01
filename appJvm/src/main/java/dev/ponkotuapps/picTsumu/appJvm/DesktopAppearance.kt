package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.pref.AppLanguage
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.DesktopUiScale
import java.util.Locale
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.json.Json

/** 選択された言語をJVMロケールに変換し、Systemは起動時の既定値を復元する。 */
internal fun AppLanguage.desktopLocale(systemLocale: Locale): Locale = when (this) {
    AppLanguage.System -> systemLocale
    AppLanguage.English -> Locale.ENGLISH
    AppLanguage.Japanese -> Locale.JAPANESE
}

/** AWT初期化前に設定するプロパティ値。Systemなら外部指定を上書きしない。 */
internal fun DesktopUiScale.java2dScale(): String? = percent?.let { (it / 100).toString() }

/** DI・Compose初期化前に、保存済み倍率だけを読み取る。通常の設定ロードは後で行う。 */
internal fun startupDesktopUiScale(preferencesDirectory: Path): DesktopUiScale {
    val path = preferencesDirectory.resolve(JvmPrefStoreFactory.prefFileName(AppPref.STORE_NAME))
    val value = runCatching { Json.decodeFromString<StoreMap>(Files.readString(path))["desktopUiScale"] }.getOrNull()
    return DesktopUiScale.entries.firstOrNull { it.name == value } ?: DesktopUiScale.System
}
