package com.flashlink.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flashlink.app.data.AppRepository
import com.flashlink.app.data.ThemeMode

/**
 * The Black Spider theme — pure monochrome.
 *
 * Light: white paper with black ink, grey halftone.
 * Dark: near-black night with pale blue-grey ink.
 * No colour anywhere except the recording light (functional red).
 */
object SpiderPalette {
    // Light
    val PaperWhite = Color(0xFFFFFFFF)
    val InkBlack = Color(0xFF0D0D0D)
    val Grey900 = Color(0xFF1A1A1A)
    val Grey700 = Color(0xFF4A4A4A)
    val Grey500 = Color(0xFF9E9E9E)
    val Grey300 = Color(0xFFE0E0E0)
    val Grey100 = Color(0xFFF5F5F5)
    val Halftone = Color(0xFFBDBDBD)

    // Dark
    val NightBlack = Color(0xFF101015)
    val NightSurface = Color(0xFF1A1A22)
    val NightEdge = Color(0xFF2A2A36)
    val InkPale = Color(0xFFC6D2EC)   // pale blue-grey for lines
    val InkMid = Color(0xFF9AA8C0)
    val InkDim = Color(0xFF6B7A9A)
    val HalftoneDark = Color(0xFF4A5672)

    // Recording (unchanged — functional signal)
    val RecordingRed = Color(0xFFD32F2F)
    val RecordingRedLight = Color(0xFFFF5252)
}

/** The light scheme: white paper, black ink. */
private val LightColors = lightColorScheme(
    primary = SpiderPalette.InkBlack,
    onPrimary = SpiderPalette.PaperWhite,
    primaryContainer = SpiderPalette.Grey300,
    onPrimaryContainer = SpiderPalette.InkBlack,
    secondary = SpiderPalette.Grey700,
    onSecondary = SpiderPalette.PaperWhite,
    secondaryContainer = SpiderPalette.Grey100,
    onSecondaryContainer = SpiderPalette.InkBlack,
    tertiary = SpiderPalette.Grey500,
    onTertiary = SpiderPalette.PaperWhite,
    tertiaryContainer = SpiderPalette.Grey300,
    onTertiaryContainer = SpiderPalette.InkBlack,
    error = SpiderPalette.RecordingRed,
    onError = SpiderPalette.PaperWhite,
    errorContainer = Color(0xFFFFEBEE),
    onErrorContainer = Color(0xFFB71C1C),
    background = SpiderPalette.PaperWhite,
    onBackground = SpiderPalette.InkBlack,
    surface = SpiderPalette.PaperWhite,
    onSurface = SpiderPalette.InkBlack,
    surfaceVariant = SpiderPalette.Grey100,
    onSurfaceVariant = SpiderPalette.Grey700,
    surfaceContainerLowest = SpiderPalette.PaperWhite,
    surfaceContainerLow = SpiderPalette.Grey100,
    surfaceContainer = Color(0xFFEEEEEE),
    surfaceContainerHigh = Color(0xFFE8E8E8),
    surfaceContainerHighest = Color(0xFFE0E0E0),
    surfaceBright = SpiderPalette.Grey100,
    surfaceDim = SpiderPalette.Grey300,
    outline = SpiderPalette.Grey500,
    outlineVariant = SpiderPalette.Grey300,
    inverseSurface = SpiderPalette.NightBlack,
    inverseOnSurface = SpiderPalette.InkPale,
    scrim = Color(0xFF000000),
)

/** The dark scheme: near-black night, pale blue-grey ink. */
private val DarkColors = darkColorScheme(
    primary = SpiderPalette.InkPale,
    onPrimary = SpiderPalette.NightBlack,
    primaryContainer = SpiderPalette.Grey900,
    onPrimaryContainer = SpiderPalette.InkPale,
    secondary = SpiderPalette.InkMid,
    onSecondary = SpiderPalette.NightBlack,
    secondaryContainer = SpiderPalette.NightEdge,
    onSecondaryContainer = SpiderPalette.InkPale,
    tertiary = SpiderPalette.InkDim,
    onTertiary = SpiderPalette.NightBlack,
    tertiaryContainer = SpiderPalette.NightEdge,
    onTertiaryContainer = SpiderPalette.InkMid,
    error = SpiderPalette.RecordingRedLight,
    onError = SpiderPalette.NightBlack,
    errorContainer = Color(0xFF7F0000),
    onErrorContainer = Color(0xFFFFDAD6),
    background = SpiderPalette.NightBlack,
    onBackground = SpiderPalette.InkPale,
    surface = SpiderPalette.NightBlack,
    onSurface = SpiderPalette.InkPale,
    surfaceVariant = SpiderPalette.NightEdge,
    onSurfaceVariant = SpiderPalette.InkMid,
    surfaceContainerLowest = Color(0xFF0A0A0E),
    surfaceContainerLow = SpiderPalette.NightSurface,
    surfaceContainer = SpiderPalette.NightSurface,
    surfaceContainerHigh = SpiderPalette.NightEdge,
    surfaceContainerHighest = Color(0xFF2E2E3E),
    surfaceBright = SpiderPalette.NightEdge,
    surfaceDim = Color(0xFF0D0D12),
    outline = SpiderPalette.InkDim,
    outlineVariant = SpiderPalette.HalftoneDark,
    inverseSurface = SpiderPalette.PaperWhite,
    inverseOnSurface = SpiderPalette.InkBlack,
    scrim = Color(0xFF000000),
)

/**
 * The type of the app.
 *
 * Headlines are heavy, spaced, and italic where the reference uses comic lettering.
 */
private val SpiderTypography = Typography().run {
    copy(
        displaySmall = displaySmall.copy(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.sp,
            fontStyle = FontStyle.Italic,
        ),
        headlineMedium = headlineMedium.copy(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.8.sp,
            fontStyle = FontStyle.Italic,
        ),
        headlineSmall = headlineSmall.copy(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.6.sp,
            fontStyle = FontStyle.Italic,
        ),
        titleLarge = titleLarge.copy(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.4.sp,
            fontStyle = FontStyle.Italic,
        ),
        titleMedium = titleMedium.copy(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.3.sp,
            fontStyle = FontStyle.Italic,
        ),
        titleSmall = titleSmall.copy(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.4.sp,
        ),
        labelLarge = labelLarge.copy(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
        ),
        labelSmall = labelSmall.copy(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
        ),
        bodyLarge = bodyLarge.copy(lineHeight = 22.sp),
        bodyMedium = bodyMedium.copy(lineHeight = 19.sp),
    )
}

/** Comic label style: white, black outline, thick black underline (applied in composables). */
val SpiderComicLabel = TextStyle(
    fontFamily = FontFamily.Default,
    fontWeight = FontWeight.Black,
    letterSpacing = 1.4.sp,
    fontSize = 13.sp,
    fontStyle = FontStyle.Italic,
)

/** Small badge style. */
val SpiderBadge = TextStyle(
    fontFamily = FontFamily.Default,
    fontWeight = FontWeight.Black,
    letterSpacing = 1.2.sp,
    fontSize = 11.sp,
    fontStyle = FontStyle.Normal,
)

/**
 * Whether the dark scheme is in use.
 */
val LocalSpiderDark: ProvidableCompositionLocal<Boolean> = staticCompositionLocalOf { false }

@Composable
fun FlashLinkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    androidx.compose.runtime.CompositionLocalProvider(LocalSpiderDark provides darkTheme) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = SpiderTypography,
            content = content,
        )
    }
}

/**
 * The theme of the app and the widget, following the choice in Settings.
 */
@Composable
fun FlashLinkThemeWithPreference(
    repository: AppRepository,
    content: @Composable () -> Unit,
) {
    val mode by repository.themeMode.collectAsStateWithLifecycle()
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    FlashLinkTheme(darkTheme = dark, content = content)
}

/** Corner radius used across the app. */
val SpiderCornerRadius = 18.dp

/** @deprecated Kept for binary compatibility during transition. */
@Deprecated("Use SpiderPalette / SpiderTypography / SpiderCornerRadius instead", ReplaceWith("SpiderPalette"))
object NinjaPalette {
    val KonohaOrange = SpiderPalette.InkBlack
    val KonohaOrangeLight = SpiderPalette.Grey500
    val KonohaOrangeDeep = SpiderPalette.Grey700
    val ScrollPaper = SpiderPalette.PaperWhite
    val ScrollEdge = SpiderPalette.Grey300
    val InkBrown = SpiderPalette.InkBlack
    val NightBlue = SpiderPalette.NightBlack
    val NightSurface = SpiderPalette.NightSurface
    val NightEdge = SpiderPalette.NightEdge
    val SteelBlue = SpiderPalette.Grey700
    val SteelLight = SpiderPalette.Grey500
    val LeafGreen = SpiderPalette.Grey500
    val LeafLight = SpiderPalette.Grey300
    val AkatsukiRed = SpiderPalette.RecordingRed
    val RecordingRed = SpiderPalette.RecordingRed
    val RecordingRedLight = SpiderPalette.RecordingRedLight
    val SunGold = SpiderPalette.Grey500
}

/** @deprecated */
@Deprecated("Use LocalSpiderDark instead")
val LocalNinjaDark: ProvidableCompositionLocal<Boolean> = LocalSpiderDark

/** @deprecated */
@Deprecated("Use FlashLinkTheme instead")
@Composable
fun NinjaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) = FlashLinkTheme(darkTheme, content)

/** @deprecated */
@Deprecated("Use FlashLinkThemeWithPreference instead")
@Composable
fun NinjaThemeWithPreference(
    repository: AppRepository,
    content: @Composable () -> Unit,
) = FlashLinkThemeWithPreference(repository, content)

/** @deprecated */
@Deprecated("Use SpiderCornerRadius instead")
val NinjaCornerRadius = SpiderCornerRadius