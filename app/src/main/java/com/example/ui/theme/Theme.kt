package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

val LightMoWuColorScheme = lightColorScheme(
    primary = VermilionSeal,
    onPrimary = Color(0xFFFFFBF7),
    primaryContainer = VermilionContainer,
    onPrimaryContainer = OnVermilionContainer,
    secondary = PineInkGreen,
    onSecondary = Color(0xFFF7FBF9),
    secondaryContainer = PineContainer,
    onSecondaryContainer = OnPineContainer,
    tertiary = OchreAmber,
    onTertiary = Color(0xFFFFFBF5),
    tertiaryContainer = OchreContainer,
    onTertiaryContainer = OnOchreContainer,
    background = CreamPaperBackground,
    onBackground = InkPrimary,
    surface = CreamPaperBackground,
    onSurface = InkPrimary,
    surfaceVariant = CreamPaperFolio,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = CreamPaperLuminous,
    surfaceContainerLow = CreamPaperLinen,
    surfaceContainer = CreamPaperFolio,
    surfaceContainerHigh = CreamPaperDeckle,
    outline = InkMuted,
    outlineVariant = PaperHairline,
    error = ErrorCrimson,
    onError = Color.White,
    errorContainer = ErrorContainerLight,
    onErrorContainer = Color(0xFF410002),
)

val DarkMoWuColorScheme = darkColorScheme(
    primary = NightVermilion,
    onPrimary = Color(0xFF3E0B05),
    primaryContainer = NightVermilionContainer,
    onPrimaryContainer = NightOnVermilionContainer,
    secondary = NightPine,
    onSecondary = Color(0xFF0A281F),
    secondaryContainer = NightPineContainer,
    onSecondaryContainer = NightOnPineContainer,
    tertiary = NightOchre,
    onTertiary = Color(0xFF382003),
    tertiaryContainer = NightOchreContainer,
    onTertiaryContainer = NightOnOchreContainer,
    background = NightBackground,
    onBackground = NightInkPrimary,
    surface = NightSurface,
    onSurface = NightInkPrimary,
    surfaceVariant = NightSurfaceContainer,
    onSurfaceVariant = NightInkSecondary,
    surfaceContainerLowest = NightCardElevated,
    surfaceContainerLow = NightSurfaceLow,
    surfaceContainer = NightSurfaceContainer,
    surfaceContainerHigh = NightSurfaceHigh,
    outline = Color(0xFF7B7265),
    outlineVariant = NightHairline,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

val MoWuShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Immutable
data class MoWuExtendedColors(
    val cardElevated: Color,
    val cardTopHighlight: Color,
    val hairlineBorder: Color,
    val paperCanvasTop: Color,
    val paperCanvasMiddle: Color,
    val paperCanvasBottom: Color,
    val shadowAmbient: Color,
    val shadowSpot: Color,
    val chatGptBadge: Color,
    val deepSeekBadge: Color,
    val genericBadge: Color,
    val codeSurface: Color,
)

private val LightExtendedColors = MoWuExtendedColors(
    cardElevated = CreamPaperLuminous,
    cardTopHighlight = PaperHighlightRim,
    hairlineBorder = PaperHairline,
    paperCanvasTop = Color(0xFFFDF9F1),
    paperCanvasMiddle = CreamPaperBackground,
    paperCanvasBottom = Color(0xFFF5EFE3),
    shadowAmbient = PaperShadowAmbientLight,
    shadowSpot = PaperShadowSpotLight,
    chatGptBadge = ChatGptAccent,
    deepSeekBadge = DeepSeekAccent,
    genericBadge = GenericAccent,
    codeSurface = Color(0xFFEFE8DA),
)

private val DarkExtendedColors = MoWuExtendedColors(
    cardElevated = NightCardElevated,
    cardTopHighlight = NightHighlightRim,
    hairlineBorder = NightHairline,
    paperCanvasTop = Color(0xFF1B1713),
    paperCanvasMiddle = NightBackground,
    paperCanvasBottom = Color(0xFF13110E),
    shadowAmbient = PaperShadowAmbientDark,
    shadowSpot = PaperShadowSpotDark,
    chatGptBadge = Color(0xFF64B9A3),
    deepSeekBadge = Color(0xFF7BA7DE),
    genericBadge = Color(0xFFCBB18B),
    codeSurface = Color(0xFF2B2620),
)

val LocalMoWuColors = staticCompositionLocalOf { LightExtendedColors }

/**
 * Convenience accessor for extended warm-paper theme tokens:
 * - [MoWuTheme.colors]: creamy paper surfaces, warm hairlines, and shadow tints
 * - [MoWuTheme.elevation]: soft multi-layered warm card shadow specs
 * - [MoWuTheme.editorialTypography]: bookish serif display & reading text styles
 */
object MoWuTheme {
    val colors: MoWuExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalMoWuColors.current

    val elevation: MoWuPaperElevation
        @Composable
        @ReadOnlyComposable
        get() = LocalMoWuElevation.current

    val editorialTypography: MoWuEditorialTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalMoWuEditorialTypography.current
}

/**
 * Primary "Warm Scholarly Paper" (温暖纸质书卷感) Compose Theme for MoWu.
 * Pairs a creamy parchment light palette (and warm pine-ink dark mode), bundled
 * Chinese + Latin serif typography, and soft diffused card elevation tokens.
 */
@Composable
fun MoWuTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkMoWuColorScheme else LightMoWuColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors
    val paperElevation = if (darkTheme) DarkMoWuPaperElevation else LightMoWuPaperElevation

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(
        LocalMoWuColors provides extendedColors,
        LocalMoWuElevation provides paperElevation,
        LocalMoWuEditorialTypography provides DefaultMoWuEditorialTypography
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MoWuTypography,
            shapes = MoWuShapes,
            content = content
        )
    }
}

/**
 * Descriptive alias for [MoWuTheme] emphasizing its warm scholarly paper aesthetic.
 */
@Composable
fun WarmPaperTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) = MoWuTheme(darkTheme = darkTheme, content = content)
