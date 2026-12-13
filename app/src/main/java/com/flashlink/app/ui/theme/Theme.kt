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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flashlink.app.data.AppRepository
import com.flashlink.app.data.ThemeMode

/**
 * The colours of the village the app is styled after.
 *
 * The orange of a ninja jacket, the deep blue of the night sky and the warm
 * paper of a scroll. The dark scheme swaps the scroll for night sky so the
 * app can be read at night without glare.
 */
object NinjaPalette {
    val KonohaOrange = Color(0xFFE85D04)
    val KonohaOrangeLight = Color(0xFFFFB68A)
    val KonohaOrangeDeep = Color(0xFF8A3C00)
    val ScrollPaper = Color(0xFFFFF6EA)
    val ScrollEdge = Color(0xFFF2E0C9)
    val InkBrown = Color(0xFF1B1A17)
    val NightBlue = Color(0xFF101826)
    val NightSurface = Color(0xFF18233A)
    val NightEdge = Color(0xFF2B3852)
    val SteelBlue = Color(0xFF2E4A73)
    val SteelLight = Color(0xFFAEC6EC)
    val LeafGreen = Color(0xFF3F7D20)
    val LeafLight = Color(0xFFA8D68F)
    val AkatsukiRed = Color(0xFFB3261E)
    val RecordingRed = Color(0xFFD32F2F)
    val RecordingRedLight = Color(0xFFFF5252)
    val SunGold = Color(0xFFFFB300)
}

/** The light scheme: warm scroll paper with the orange of a ninja jacket. */
private val LightColors = lightColorScheme(
    primary = NinjaPalette.KonohaOrange,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDCC7),
    onPrimaryContainer = Color(0xFF3A1600),
    secondary = NinjaPalette.SteelBlue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD8E4F5),
    onSecondaryContainer = Color(0xFF0D1B30),
    tertiary = NinjaPalette.LeafGreen,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC7F0B0),
    onTertiaryContainer = Color(0xFF0C2400),
    error = NinjaPalette.AkatsukiRed,
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = NinjaPalette.ScrollPaper,
    onBackground = NinjaPalette.InkBrown,
    surface = NinjaPalette.ScrollPaper,
    onSurface = NinjaPalette.InkBrown,
    surfaceVariant = NinjaPalette.ScrollEdge,
    onSurfaceVariant = Color(0xFF4E4639),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFBF3),
    surfaceContainer = Color(0xFFFDF3E6),
    surfaceContainerHigh = Color(0xFFF9ECDC),
    surfaceContainerHighest = Color(0xFFF3E4D1),
    surfaceBright = Color(0xFFFFFBF3),
    surfaceDim = Color(0xFFE3D6C4),
    outline = Color(0xFF7A6B57),
    outlineVariant = Color(0xFFD8C6AC),
    inverseSurface = Color(0xFF32302A),
    inverseOnSurface = Color(0xFFF7EFE2),
    scrim = Color(0xFF000000),
)

/** The dark scheme: the same village under a night sky. */
private val DarkColors = darkColorScheme(
    primary = NinjaPalette.KonohaOrangeLight,
    onPrimary = Color(0xFF5A2100),
    primaryContainer = NinjaPalette.KonohaOrangeDeep,
    onPrimaryContainer = Color(0xFFFFDCC7),
    secondary = NinjaPalette.SteelLight,
    onSecondary = Color(0xFF16233A),
    secondaryContainer = Color(0xFF27395C),
    onSecondaryContainer = Color(0xFFD8E4F5),
    tertiary = NinjaPalette.LeafLight,
    onTertiary = Color(0xFF123500),
    tertiaryContainer = Color(0xFF285A12),
    onTertiaryContainer = Color(0xFFC7F0B0),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = NinjaPalette.NightBlue,
    onBackground = Color(0xFFE8E2D7),
    surface = NinjaPalette.NightBlue,
    onSurface = Color(0xFFE8E2D7),
    surfaceVariant = NinjaPalette.NightEdge,
    onSurfaceVariant = Color(0xFFCCC4B4),
    surfaceContainerLowest = Color(0xFF0A101C),
    surfaceContainerLow = Color(0xFF141E31),
    surfaceContainer = Color(0xFF18233A),
    surfaceContainerHigh = Color(0xFF1E2B45),
    surfaceContainerHighest = Color(0xFF263451),
    surfaceBright = Color(0xFF2B3852),
    surfaceDim = Color(0xFF0F1727),
    outline = Color(0xFF958D7E),
    outlineVariant = Color(0xFF4A4438),
    inverseSurface = Color(0xFFE8E2D7),
    inverseOnSurface = Color(0xFF32302A),
    scrim = Color(0xFF000000),
)

/**
 * The type of the app.
 *
 * Headlines are heavy and spaced out, the way a village sign is painted.
 */
private val NinjaTypography = Typography().run {
    copy(
        displaySmall = displaySmall.copy(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.sp,
        ),
        headlineMedium = headlineMedium.copy(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.8.sp,
        ),
        headlineSmall = headlineSmall.copy(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.6.sp,
        ),
        titleLarge = titleLarge.copy(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.4.sp,
        ),
        titleMedium = titleMedium.copy(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.3.sp,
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

/** A small helper for styles that are not part of the Material type scale. */
val NinjaBadge = TextStyle(
    fontFamily = FontFamily.Default,
    fontWeight = FontWeight.Black,
    letterSpacing = 1.2.sp,
    fontSize = 11.sp,
)

/**
 * Whether the dark scheme is in use.
 *
 * The artwork of the theme needs to know which palette is active, because the
 * light and the dark backgrounds are different pictures.
 */
val LocalNinjaDark: ProvidableCompositionLocal<Boolean> = staticCompositionLocalOf { false }

@Composable
fun FlashLinkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    androidx.compose.runtime.CompositionLocalProvider(LocalNinjaDark provides darkTheme) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = NinjaTypography,
            content = content,
        )
    }
}

/**
 * The theme of the app and the widget, following the choice in Settings.
 *
 * The widget is drawn by the launcher, so it cannot read a Compose state. It
 * asks the repository for the same choice instead.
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

/** The corner radius used across the app. */
val NinjaCornerRadius = 18.dp
