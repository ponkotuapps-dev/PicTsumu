package dev.ponkotuapps.picTsumu.common.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.AppTheme

/** アプリの画面配色。画像の画素やユーザー指定色とは独立する。 */
sealed interface AppColors {
    // / プラットフォームにテーマがライト系かダーク系か伝えるのに使われる
    val isDark: Boolean

    val transparent: Color

    // fg* は前景色、bg* は背景色。同じ接尾辞を持つ色は対になる。
    val fgMain: Color
    val bgMain: Color

    /** Switch のON状態などを識別できる彩度を確保する。 */
    val fgAccent: Color
    val bgAccent: Color
    val fgAccentSecondary: Color
    val bgAccentSecondary: Color
    val fgDestination: Color
    val bgDestination: Color
    val fgSelection: Color
    val bgSelection: Color
    val fgError: Color
    val bgError: Color

    /** SnackBarなど、通常とは明暗が逆転した背景で使われるアクセント色。 */
    val fgInverseAccent: Color

    /** 通常の背景上で、主情報より強調度を抑えた文字・アイコンに使う前景色 */
    val fgTextSub: Color

    val fgBorder: Color

    // 淡い強調背景とダイアログの背景。
    val bgAccentSubtle: Color
    val bgAccentSecondarySubtle: Color
    val bgDestinationSubtle: Color
    val bgErrorSubtle: Color
    val bgDialog: Color

    /** 汎用コンテナの背景色5段階。LowestからHighestの順。 */
    val bgSurfaceContainers: Array<Color>

    // ツールバー
    val bgToolbarNormal: Color
    val bgToolbarMultiSelect: Color
    val bgToolbarDestinationSelect: Color

    // プレビューグリッド
    val bgPreviewTile1: Color
    val bgPreviewTile2: Color

    // テーマの明暗に関係なく使われる色
    val fixed: AppColorsFixed
}

/**
 * material のFixed カラーに該当する色集合。
 */
sealed interface AppColorsFixed {
    // 明/暗の2要素。アクセントカラー
    val fgAccents: Array<Color>

    // fgAccentと対になる色
    val bgAccent: Color
    val bgAccentVariant: Color

    // 明/暗の2要素。補助アクセント。アクセントより目立たない色
    val fgAccentSecondaries: Array<Color>

    // fgAccentSecondaryと対になる色
    val bgAccentSecondary: Color
    val bgAccentSecondaryVariant: Color

    // 明/暗の2要素 。対照的なアクセント
    val fgTertiaries: Array<Color>

    // fgTertiary と対になる色
    val bgTertiary: Color
    val bgTertiaryVariant: Color
}

@Suppress("MagicNumber") // Literal ARGB palette values.
object AppColorFixedHighContrast : AppColorsFixed {
    override val fgAccents = arrayOf(
        Color(0xFF005ABF),
        Color(0xFF003F84),
    )
    override val bgAccent = Color(0xFFFFFFFF)
    override val bgAccentVariant = Color(0xFFE2E8F0)

    override val fgAccentSecondaries = arrayOf(
        Color(0xFFA34500),
        Color(0xFF783600),
    )
    override val bgAccentSecondary = Color(0xFFFFFFFF)
    override val bgAccentSecondaryVariant = Color(0xFFF5E3D5)

    override val fgTertiaries = arrayOf(
        Color(0xFF4545C2),
        Color(0xFF3434A0),
    )
    override val bgTertiary = Color(0xFFFFFFFF)
    override val bgTertiaryVariant = Color(0xFFE4E4FF)
}

@Suppress("MagicNumber") // Literal ARGB palette values.
object AppColorsLightHighContrast : AppColors {
    override val isDark = false
    override val fixed = AppColorFixedHighContrast
    override val transparent = Color.Transparent

    override val bgMain = Color.White
    override val bgDialog = Color(0xFFEEEEEE)

    override val bgSurfaceContainers = arrayOf(
        Color(0xFFFFFFFF),
        Color(0xFFFAFAFA),
        Color(0xFFF4F4F4),
        Color(0xFFEEEEEE),
        Color(0xFFD0D0D0),
    )

    override val fgMain = Color.Black
    override val fgBorder = Color(0xff808080)

    override val bgError = Color.White
    override val fgError = Color(0xFF8D0000)

    override val bgSelection = Color(0xFFCDFFD5)
    override val fgSelection = Color(0xFF00FF48)

    // Switch ON の色に使われるので、それなりの彩度があるべき
    override val fgAccent = Color(0xFF0064CB)
    override val bgAccent = Color.White
    override val fgAccentSecondary = Color(0xFFA34B00)
    override val bgAccentSecondary = Color(0xFFFFFFFF)
    override val bgAccentSecondarySubtle = Color(0xFFFFE1CA)
    override val fgInverseAccent = Color(0xFF1F90FF)

    override val fgDestination = Color(0xFF3434A0)
    override val bgDestination = Color.White

    override val bgToolbarNormal = Color(0xFFD0D0D0)
    override val bgToolbarMultiSelect = Color(0xFFA4FFA4)
    override val bgToolbarDestinationSelect = Color(0xFF9B9BFF)

    override val fgTextSub = Color(0xFF595959)
    override val bgErrorSubtle = Color(0xFFFFA2A2)
    override val bgAccentSubtle = Color(0xFFD9EBFF)
    override val bgDestinationSubtle = Color(0xFFE1E1FF)

    override val bgPreviewTile1 = Color(0xFFD0D0D0)
    override val bgPreviewTile2 = Color(0xFF8B8B8B)
}

@Suppress("MagicNumber") // Literal ARGB palette values.
object AppColorsDarkHighContrast : AppColors {
    override val isDark = true
    override val fixed = AppColorFixedHighContrast
    override val transparent = Color.Transparent
    override val fgAccent = Color(0xFF0081FF)
    override val fgInverseAccent = Color(0xFF005AC1)
    override val bgAccent = Color.Black
    override val fgAccentSecondary = Color(0xFFFFAA62)
    override val bgAccentSecondary = Color(0xFF000000)
    override val bgAccentSecondarySubtle = Color(0xFF4D2D15)
    override val fgTextSub = Color(0xFFB6B6B6)
    override val fgDestination = Color(0xFFB8B8FF)
    override val bgDestination = Color.Black
    override val bgError = Color.Black
    override val bgMain = Color.Black
    override val bgAccentSubtle = Color(0xFF102D4C)
    override val bgDestinationSubtle = Color(0xFF2A2A61)
    override val bgDialog = Color(0xFF343434)

    override val bgSurfaceContainers = arrayOf(
        Color(0xFF000000),
        Color(0xFF191919),
        Color(0xFF262626),
        Color(0xFF343434),
        Color(0xFF3E3E3E),
    )
    override val bgSelection = Color(0xFF254E25)
    override val bgErrorSubtle = Color(0xFF402222)
    override val fgMain = Color.White
    override val fgBorder = Color(0xff808080)
    override val fgSelection = Color(0xFF00FF62)
    override val fgError: Color = Color(0xFFFF0000)
    override val bgToolbarNormal = Color(0xFF3E3E3E)
    override val bgToolbarMultiSelect = Color(0xFF005800)
    override val bgToolbarDestinationSelect = Color(0xFF000061)
    override val bgPreviewTile1 = Color(0xFF343434)
    override val bgPreviewTile2 = Color(0xFF717171)
}

@Suppress("MagicNumber") // Literal ARGB palette values.
object AppColorsFixedChic : AppColorsFixed {
    override val fgAccents = arrayOf(
        Color(0xFF3B6185),
        Color(0xFF2C4862),
    )
    override val bgAccent = Color(0xFFF0F4F9)
    override val bgAccentVariant = Color(0xFFDCE4EC)

    override val fgAccentSecondaries = arrayOf(
        Color(0xFF88532F),
        Color(0xFF67432C),
    )
    override val bgAccentSecondary = Color(0xFFFFF6EF)
    override val bgAccentSecondaryVariant = Color(0xFFF0DECE)

    override val fgTertiaries = arrayOf(
        Color(0xFF4C6074),
        Color(0xFF35495D),
    )
    override val bgTertiary = Color(0xFFF0F4F7)
    override val bgTertiaryVariant = Color(0xFFD8E1E8)
}

/** 低彩度のチャコールを基調に、操作の役割を穏やかな色差で示す。 */
@Suppress("MagicNumber") // Literal ARGB palette values.
object AppColorsDarkChic : AppColors {
    override val isDark = true
    override val fixed = AppColorsFixedChic
    override val transparent = Color.Transparent
    override val fgAccent = Color(0xFF72ACED)
    override val fgInverseAccent = Color(0xFF315F91)
    override val bgAccent = Color(0xFF1D2631)
    override val fgAccentSecondary = Color(0xFFDDA16B)
    override val bgAccentSecondary = Color(0xFF2E221B)
    override val bgAccentSecondarySubtle = Color(0xFF463326)
    override val fgTextSub = Color(0xFFB4BABD)
    override val fgDestination = Color(0xFFA0B5CA)
    override val bgDestination = Color(0xFF202A35)
    override val bgError = Color(0xFF392426)
    override val bgMain = Color(0xFF22262A)
    override val bgAccentSubtle = Color(0xFF283F56)
    override val bgDestinationSubtle = Color(0xFF303E4C)
    override val bgDialog = Color(0xFF30343A)

    override val bgSurfaceContainers = arrayOf(
        Color(0xFF1B1F23),
        Color(0xFF25292D),
        Color(0xFF292D32),
        Color(0xFF30343A),
        Color(0xFF353A40),
    )
    override val bgSelection = Color(0xFF39483E)
    override val bgErrorSubtle = Color(0xFF503738)
    override val fgMain = Color(0xFFE8E6E2)
    override val fgBorder = Color(0xFF78818A)
    override val fgSelection = Color(0xFFA4B9A6)
    override val fgError = Color(0xFFE4A6A1)
    override val bgToolbarNormal = Color(0xFF353A40)
    override val bgToolbarMultiSelect = Color(0xFF37473C)
    override val bgToolbarDestinationSelect = Color(0xFF354553)

    override val bgPreviewTile1 = Color(0xFF373737)
    override val bgPreviewTile2 = Color(0xFF777777)
}

/** 温かみのあるオフホワイトを基調にしたシックのライト配色。 */
@Suppress("MagicNumber") // Literal ARGB palette values.
object AppColorsLightChic : AppColors {
    override val isDark = false
    override val fixed = AppColorsFixedChic
    override val transparent = Color.Transparent
    override val fgAccent = Color(0xFF315F91)
    override val bgAccent = Color(0xFFEFF4F9)
    override val fgAccentSecondary = Color(0xFF8B4D23)
    override val bgAccentSecondary = Color(0xFFFFF6EF)
    override val bgAccentSecondarySubtle = Color(0xFFF0DECE)
    override val fgInverseAccent = Color(0xFF72ACED)
    override val fgTextSub = Color(0xFF5D6468)
    override val fgDestination = Color(0xFF34485C)
    override val bgDestination = Color(0xFFF0F4F7)
    override val fgError = Color(0xFF843F43)
    override val bgError = Color(0xFFF9EFEF)
    override val fgMain = Color(0xFF292D30)
    override val bgMain = Color(0xFFF7F5F0)
    override val fgBorder = Color(0xFF858B8E)
    override val fgSelection = Color(0xFF42674D)
    override val bgSelection = Color(0xFFDCE8DD)
    override val bgAccentSubtle = Color(0xFFD9E7F5)
    override val bgDestinationSubtle = Color(0xFFE2EAF1)
    override val bgErrorSubtle = Color(0xFFF1DCDD)
    override val bgDialog = Color(0xFFECE9E3)

    override val bgSurfaceContainers = arrayOf(
        Color(0xFFFFFCF7),
        Color(0xFFF7F5F0),
        Color(0xFFF1EEE8),
        Color(0xFFECE9E3),
        Color(0xFFE4E4DF),
    )
    override val bgToolbarNormal = Color(0xFFE4E4DF)
    override val bgToolbarMultiSelect = Color(0xFFD5E2D7)
    override val bgToolbarDestinationSelect = Color(0xFFD0DCE5)
    override val bgPreviewTile1 = Color(0xFFD9D8D3)
    override val bgPreviewTile2 = Color(0xFFAAA9A5)
}

val LocalAppColors = staticCompositionLocalOf<AppColors> { AppColorsLightHighContrast }

@Composable
fun appColors() = LocalAppColors.current

/** 設定とOSのテーマを監視し、プラットフォームの入口で配色を選択する。 */
@Composable
fun selectedAppColors(preferences: AppPref): AppColors {
    val theme by preferences.theme.state()
    return when (theme) {
        AppTheme.System -> if (isSystemInDarkTheme()) AppColorsDarkHighContrast else AppColorsLightHighContrast
        AppTheme.Light -> AppColorsLightHighContrast
        AppTheme.Dark -> AppColorsDarkHighContrast
        AppTheme.Chic -> AppColorsDarkChic
        AppTheme.LightChic -> AppColorsLightChic
    }
}

/**
 * Material 3 の標準部品にも同じ配色を適用する。
 * primary 等は文字・図柄にも塗りつぶしにも使われるため、
 * onPrimary 等への前景・背景の反転はこの変換に限定する。
 */
fun AppColors.materialColorScheme() = ColorScheme(
    // シャドウはどのテーマでも黒
    scrim = Color.Black,

    // surface / background はウィンドウの何もない部分
    surface = bgMain,
    onSurface = fgMain,
    background = bgMain,
    onBackground = fgMain,
    surfaceBright = bgSurfaceContainers[if (isDark) 4 else 0],
    surfaceDim = bgSurfaceContainers[if (isDark) 0 else 4],

    // 反転
    inverseSurface = fgMain,
    inverseOnSurface = bgMain,

    // 汎用の背景階調はアプリ固有のダイアログ・ツールバー色と独立させる。
    surfaceContainerLowest = bgSurfaceContainers[0],
    surfaceContainerLow = bgSurfaceContainers[1],
    surfaceContainer = bgSurfaceContainers[2],
    surfaceContainerHigh = bgSurfaceContainers[3],
    surfaceContainerHighest = bgSurfaceContainers[4],
    surfaceVariant = bgSurfaceContainers[3],

    // 通常の背景上で、主情報より強調度を抑えた文字・アイコンに使う前景色
    onSurfaceVariant = fgTextSub,

    // surfaceTint は、UI部品の浮き上がり（Tonal Elevation）を背景色の変化で表現するための色
    surfaceTint = fgDestination,

    // エラー
    error = fgError,
    onError = bgError,
    errorContainer = bgErrorSubtle,
    onErrorContainer = fgError,

    // ボーダー
    outline = fgBorder,
    outlineVariant = fgBorder,

    // primary
    primary = fgAccent,
    onPrimary = bgAccent,
    inversePrimary = fgInverseAccent,

    // primaryContainer
    primaryContainer = bgAccentSubtle,
    onPrimaryContainer = fgMain,

    // secondary
    secondary = fgAccentSecondary,
    onSecondary = bgAccentSecondary,

    // secondaryContainer
    secondaryContainer = bgAccentSecondarySubtle,
    onSecondaryContainer = fgMain,

    // tertiary
    tertiary = fgDestination,
    onTertiary = bgDestination,

    // tertiaryContainer
    tertiaryContainer = bgDestinationSubtle,
    onTertiaryContainer = fgMain,

    // ===============================
    // fixed 系は AppColorsFixed から読む

    // 主要アクセント
    primaryFixed = fixed.fgAccents[0],
    primaryFixedDim = fixed.fgAccents[1],
    onPrimaryFixed = fixed.bgAccent,
    // Compose Material 3 1.9.0のソースを調べた限り、標準UIコンポーネントがこの色を直接使用している箇所はない。
    onPrimaryFixedVariant = fixed.bgAccentVariant,

    // 	補助アクセント
    secondaryFixed = fixed.fgAccentSecondaries[0],
    secondaryFixedDim = fixed.fgAccentSecondaries[1],
    onSecondaryFixed = fixed.bgAccentSecondary,
    onSecondaryFixedVariant = fixed.bgAccentSecondaryVariant,

    // 	対照的なアクセント PrimaryやSecondaryとは異なる意味を強調したい場合に使う
    tertiaryFixed = fixed.fgTertiaries[0],
    tertiaryFixedDim = fixed.fgTertiaries[1],
    onTertiaryFixed = fixed.bgTertiary,
    onTertiaryFixedVariant = fixed.bgTertiaryVariant,
)
