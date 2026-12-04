package dev.ponkotuapps.picTsumu.common.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.AppTheme

/** アプリの画面配色。画像の画素やユーザー指定色とは独立する。 */
sealed interface AppColors {
    /// プラットフォームにテーマがライト系かダーク系か伝えるのに使われる
    val isDark: Boolean

    val transparent: Color

    val fgAccent: Color

    /** SnackBarなど、通常とは明暗が逆転した背景で使われるアクセント色。 */
    val fgInverseAccent: Color
    val fgOnAccent: Color
    val fgMuted: Color
    val fgDestination: Color
    val fgOnDestination: Color
    val fgOnError: Color

    // bg* :背景
    val bgMain: Color
    val bgAccent: Color
    val bgDialog: Color
    val bgSelection: Color
    val bgError: Color

    // fg* :文字/図柄
    val fgMain: Color
    val fgBorder: Color
    val fgSelection: Color
    val fgError: Color

    // ツールバー
    val bgToolbarNormal: Color
    val bgToolbarMultiSelect: Color
    val bgToolbarDestinationSelect: Color

    // プレビューグリッド
    val bgPreviewTile1: Color
    val bgPreviewTile2: Color

    // Material 3 Fixed：明暗に依存せず使う色役割
    val bgAccentFixed: Color
    val bgAccentFixedDim: Color
    val fgOnAccentFixed: Color
    val fgOnAccentFixedVariant: Color
    val bgDestinationFixed: Color
    val bgDestinationFixedDim: Color
    val fgOnDestinationFixed: Color
    val fgOnDestinationFixedVariant: Color
}

object AppColorsLight : AppColors {
    override val isDark = false
    override val transparent = Color.Transparent
    override val fgAccent = Color(0xFF783C00)
    override val fgInverseAccent = Color(0xFFFFBB73)
    override val fgOnAccent = Color.White
    override val fgMuted = Color(0xFF595959)
    override val fgDestination = Color(0xFF3434A0)
    override val fgOnDestination = Color.White
    override val fgOnError = Color.White
    override val bgMain = Color.White
    override val bgAccent = Color(0xFFFFE1BA)
    override val bgDialog = Color(0xFFEEEEEE)
    override val bgSelection = Color(0xFFCDFFD5)
    override val bgError = Color(0xFFFFA2A2)
    override val fgMain = Color.Black
    override val fgBorder = Color(0xff808080)
    override val fgSelection = Color(0xFF00FF48)
    override val fgError: Color = Color(0xFF8D0000)
    override val bgToolbarNormal = Color(0xFFD0D0D0)
    override val bgToolbarMultiSelect = Color(0xFFA4FFA4)
    override val bgToolbarDestinationSelect = Color(0xFF9B9BFF)

    override val bgPreviewTile1 = Color(0xFFD0D0D0)
    override val bgPreviewTile2 = Color(0xFF8B8B8B)

    override val bgAccentFixed = Color(0xFFFFE1BA)
    override val bgAccentFixedDim = Color(0xFFFFBB73)
    override val fgOnAccentFixed = Color.Black
    override val fgOnAccentFixedVariant = Color(0xFF783C00)
    override val bgDestinationFixed = Color(0xFF9B9BFF)
    override val bgDestinationFixedDim = Color(0xFF9B9BFF)
    override val fgOnDestinationFixed = Color.Black
    override val fgOnDestinationFixedVariant = Color(0xFF3434A0)
}

object AppColorsDark : AppColors {
    override val isDark = true
    override val transparent = Color.Transparent
    override val fgAccent = Color(0xFFFFBB73)
    override val fgInverseAccent = Color(0xFF783C00)
    override val fgOnAccent = Color.Black
    override val fgMuted = Color(0xFFB6B6B6)
    override val fgDestination = Color(0xFFB8B8FF)
    override val fgOnDestination = Color.Black
    override val fgOnError = Color.Black
    override val bgMain = Color.Black
    override val bgAccent = Color(0xFF4D2D0A)
    override val bgDialog = Color(0xFF343434)
    override val bgSelection = Color(0xFF254E25)
    override val bgError = Color(0xFF402222)
    override val fgMain = Color.White
    override val fgBorder = Color(0xff808080)
    override val fgSelection = Color(0xFF00FF62)
    override val fgError: Color = Color(0xFFFF0000)
    override val bgToolbarNormal = Color(0xFF3E3E3E)
    override val bgToolbarMultiSelect = Color(0xFF005800)
    override val bgToolbarDestinationSelect = Color(0xFF000061)
    override val bgPreviewTile1 = Color(0xFF343434)
    override val bgPreviewTile2 = Color(0xFF717171)

    override val bgAccentFixed = Color(0xFFFFE1BA)
    override val bgAccentFixedDim = Color(0xFFFFBB73)
    override val fgOnAccentFixed = Color.Black
    override val fgOnAccentFixedVariant = Color(0xFF783C00)
    override val bgDestinationFixed = Color(0xFF9B9BFF)
    override val bgDestinationFixedDim = Color(0xFF9B9BFF)
    override val fgOnDestinationFixed = Color.Black
    override val fgOnDestinationFixedVariant = Color(0xFF3434A0)
}

/** 低彩度のチャコールを基調に、操作の役割を穏やかな色差で示す。 */
object AppColorsChic : AppColors {
    override val isDark = true
    override val transparent = Color.Transparent
    override val fgAccent = Color(0xFFD1B58F)
    override val fgInverseAccent = Color(0xFF735B3D)
    override val fgOnAccent = Color(0xFF29241D)
    override val fgMuted = Color(0xFFB4BABD)
    override val fgDestination = Color(0xFFA0B5CA)
    override val fgOnDestination = Color(0xFF202A35)
    override val fgOnError = Color(0xFF392426)
    override val bgMain = Color(0xFF22262A)
    override val bgAccent = Color(0xFF473D30)
    override val bgDialog = Color(0xFF30343A)
    override val bgSelection = Color(0xFF39483E)
    override val bgError = Color(0xFF503738)
    override val fgMain = Color(0xFFE8E6E2)
    override val fgBorder = Color(0xFF78818A)
    override val fgSelection = Color(0xFFA4B9A6)
    override val fgError = Color(0xFFE4A6A1)
    override val bgToolbarNormal = Color(0xFF353A40)
    override val bgToolbarMultiSelect = Color(0xFF37473C)
    override val bgToolbarDestinationSelect = Color(0xFF354553)

    override val bgPreviewTile1 = Color(0xFF373737)
    override val bgPreviewTile2 = Color(0xFF777777)

    override val bgAccentFixed = Color(0xFFE5D4BC)
    override val bgAccentFixedDim = Color(0xFFD1B58F)
    override val fgOnAccentFixed = Color(0xFF29241D)
    override val fgOnAccentFixedVariant = Color(0xFF5C4932)
    override val bgDestinationFixed = Color(0xFFD0DCE5)
    override val bgDestinationFixedDim = Color(0xFFA0B5CA)
    override val fgOnDestinationFixed = Color(0xFF202A35)
    override val fgOnDestinationFixedVariant = Color(0xFF34485C)
}

val LocalAppColors = staticCompositionLocalOf<AppColors> { AppColorsLight }

@Composable
fun appColors() = LocalAppColors.current

/** 設定とOSのテーマを監視し、プラットフォームの入口で配色を選択する。 */
@Composable
fun selectedAppColors(preferences: AppPref): AppColors {
    val theme by preferences.theme.flow.collectAsState(preferences.theme.value)
    return when (theme) {
        AppTheme.System -> if (isSystemInDarkTheme()) AppColorsDark else AppColorsLight
        AppTheme.Light -> AppColorsLight
        AppTheme.Dark -> AppColorsDark
        AppTheme.Chic -> AppColorsChic
    }
}

/** Material 3 の標準部品にも同じ配色を適用する。 */
fun AppColors.materialColorScheme(): ColorScheme {
    return ColorScheme(
        primary = fgAccent,
        onPrimary = fgOnAccent,
        primaryContainer = bgAccent,
        onPrimaryContainer = fgMain,
        secondary = fgAccent,
        onSecondary = fgOnAccent,
        secondaryContainer = bgAccent,
        onSecondaryContainer = fgMain,
        tertiary = fgDestination,
        onTertiary = fgOnDestination,
        tertiaryContainer = bgToolbarDestinationSelect,
        onTertiaryContainer = fgMain,
        background = bgMain,
        onBackground = fgMain,
        surface = bgMain,
        onSurface = fgMain,
        surfaceVariant = bgDialog,
        onSurfaceVariant = fgMuted,
        surfaceTint = fgAccent,
        inverseSurface = fgMain,
        inverseOnSurface = bgMain,
        error = fgError,
        onError = fgOnError,
        errorContainer = bgError,
        onErrorContainer = fgError,
        outline = fgBorder,
        outlineVariant = fgBorder,
        scrim = Color.Black,
        surfaceBright = bgMain,
        surfaceDim = bgToolbarNormal,
        surfaceContainerLowest = bgMain,
        surfaceContainerLow = bgDialog,
        surfaceContainer = bgDialog,
        surfaceContainerHigh = bgDialog,
        surfaceContainerHighest = bgToolbarNormal,
        inversePrimary = fgInverseAccent,
        // Fixed の色役割もレシーバのテーマ定義から取得する。
        primaryFixed = bgAccentFixed,
        primaryFixedDim = bgAccentFixedDim,
        onPrimaryFixed = fgOnAccentFixed,
        onPrimaryFixedVariant = fgOnAccentFixedVariant,
        secondaryFixed = bgAccentFixed,
        secondaryFixedDim = bgAccentFixedDim,
        onSecondaryFixed = fgOnAccentFixed,
        onSecondaryFixedVariant = fgOnAccentFixedVariant,
        tertiaryFixed = bgDestinationFixed,
        tertiaryFixedDim = bgDestinationFixedDim,
        onTertiaryFixed = fgOnDestinationFixed,
        onTertiaryFixedVariant = fgOnDestinationFixedVariant,
    )
}
