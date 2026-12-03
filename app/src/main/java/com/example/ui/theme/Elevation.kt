package com.example.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Semantic elevation tiers calibrated for warm paper surfaces.
 * Avoids harsh cool-gray Android defaults in favor of warm diffused book-leaf shadows.
 */
enum class PaperElevationLevel {
    Flat,
    Subtle,
    Resting,
    Raised,
    Floating
}

@Immutable
data class PaperShadowSpec(
    val elevation: Dp,
    val cornerRadius: Dp,
    val ambientColor: Color,
    val spotColor: Color,
    val diffuseLayers: Int,
    val baseAlpha: Float,
    val offsetY: Dp,
    val spread: Dp
)

@Immutable
data class MoWuPaperElevation(
    val flat: PaperShadowSpec,
    val subtle: PaperShadowSpec,
    val resting: PaperShadowSpec,
    val raised: PaperShadowSpec,
    val floating: PaperShadowSpec
) {
    fun specFor(level: PaperElevationLevel): PaperShadowSpec = when (level) {
        PaperElevationLevel.Flat -> flat
        PaperElevationLevel.Subtle -> subtle
        PaperElevationLevel.Resting -> resting
        PaperElevationLevel.Raised -> raised
        PaperElevationLevel.Floating -> floating
    }
}

val LightMoWuPaperElevation = MoWuPaperElevation(
    flat = PaperShadowSpec(
        elevation = 0.dp,
        cornerRadius = 16.dp,
        ambientColor = Color.Transparent,
        spotColor = Color.Transparent,
        diffuseLayers = 0,
        baseAlpha = 0f,
        offsetY = 0.dp,
        spread = 0.dp
    ),
    subtle = PaperShadowSpec(
        elevation = 2.dp,
        cornerRadius = 16.dp,
        ambientColor = PaperShadowAmbientLight.copy(alpha = 0.14f),
        spotColor = PaperShadowSpotLight.copy(alpha = 0.10f),
        diffuseLayers = 2,
        baseAlpha = 0.045f,
        offsetY = 1.5.dp,
        spread = 1.5.dp
    ),
    resting = PaperShadowSpec(
        elevation = 5.dp,
        cornerRadius = 16.dp,
        ambientColor = PaperShadowAmbientLight.copy(alpha = 0.18f),
        spotColor = PaperShadowSpotLight.copy(alpha = 0.14f),
        diffuseLayers = 3,
        baseAlpha = 0.055f,
        offsetY = 2.5.dp,
        spread = 3.dp
    ),
    raised = PaperShadowSpec(
        elevation = 10.dp,
        cornerRadius = 18.dp,
        ambientColor = PaperShadowAmbientLight.copy(alpha = 0.24f),
        spotColor = PaperShadowSpotLight.copy(alpha = 0.18f),
        diffuseLayers = 4,
        baseAlpha = 0.065f,
        offsetY = 4.dp,
        spread = 5.dp
    ),
    floating = PaperShadowSpec(
        elevation = 14.dp,
        cornerRadius = 20.dp,
        ambientColor = PaperShadowAmbientLight.copy(alpha = 0.28f),
        spotColor = PaperShadowSpotLight.copy(alpha = 0.22f),
        diffuseLayers = 4,
        baseAlpha = 0.075f,
        offsetY = 6.dp,
        spread = 6.5.dp
    )
)

val DarkMoWuPaperElevation = MoWuPaperElevation(
    flat = PaperShadowSpec(
        elevation = 0.dp,
        cornerRadius = 16.dp,
        ambientColor = Color.Transparent,
        spotColor = Color.Transparent,
        diffuseLayers = 0,
        baseAlpha = 0f,
        offsetY = 0.dp,
        spread = 0.dp
    ),
    subtle = PaperShadowSpec(
        elevation = 2.dp,
        cornerRadius = 16.dp,
        ambientColor = PaperShadowAmbientDark.copy(alpha = 0.30f),
        spotColor = PaperShadowSpotDark.copy(alpha = 0.28f),
        diffuseLayers = 2,
        baseAlpha = 0.12f,
        offsetY = 1.5.dp,
        spread = 1.5.dp
    ),
    resting = PaperShadowSpec(
        elevation = 6.dp,
        cornerRadius = 16.dp,
        ambientColor = PaperShadowAmbientDark.copy(alpha = 0.42f),
        spotColor = PaperShadowSpotDark.copy(alpha = 0.36f),
        diffuseLayers = 3,
        baseAlpha = 0.16f,
        offsetY = 3.dp,
        spread = 3.dp
    ),
    raised = PaperShadowSpec(
        elevation = 10.dp,
        cornerRadius = 18.dp,
        ambientColor = PaperShadowAmbientDark.copy(alpha = 0.50f),
        spotColor = PaperShadowSpotDark.copy(alpha = 0.45f),
        diffuseLayers = 4,
        baseAlpha = 0.19f,
        offsetY = 4.5.dp,
        spread = 4.5.dp
    ),
    floating = PaperShadowSpec(
        elevation = 14.dp,
        cornerRadius = 20.dp,
        ambientColor = PaperShadowAmbientDark.copy(alpha = 0.58f),
        spotColor = PaperShadowSpotDark.copy(alpha = 0.50f),
        diffuseLayers = 4,
        baseAlpha = 0.22f,
        offsetY = 6.dp,
        spread = 6.dp
    )
)

val LocalMoWuElevation = staticCompositionLocalOf { LightMoWuPaperElevation }

/**
 * Applies a warm, multi-pass diffused book-paper shadow tailored to the active MoWuTheme.
 * Combines hardware-accelerated soft sepia halo passes in drawBehind with native colored
 * Compose elevation so cards lift gently off the creamy parchment background without muddy gray edges.
 */
fun Modifier.softPaperShadow(
    level: PaperElevationLevel = PaperElevationLevel.Resting,
    cornerRadius: Dp = 16.dp,
    shape: RoundedCornerShape = RoundedCornerShape(cornerRadius)
): Modifier = composed {
    val elevationTokens = LocalMoWuElevation.current
    val spec = elevationTokens.specFor(level)

    if (spec.diffuseLayers == 0 || spec.elevation <= 0.dp) {
        this
    } else {
        this
            .drawBehind {
                val baseRadiusPx = cornerRadius.toPx()
                val maxSpreadPx = spec.spread.toPx()
                val baseOffsetYPx = spec.offsetY.toPx()
                val layers = spec.diffuseLayers.coerceAtLeast(1)

                for (i in layers downTo 1) {
                    val fraction = i.toFloat() / layers.toFloat()
                    val layerSpread = maxSpreadPx * fraction
                    val layerOffsetY = baseOffsetYPx * fraction
                    // Inner layers carry slightly higher warmth; outer layers fade seamlessly
                    val layerAlpha = spec.baseAlpha * (1.15f - fraction * 0.72f)
                    val layerRadius = baseRadiusPx + layerSpread * 0.45f

                    drawRoundRect(
                        color = spec.ambientColor.copy(alpha = layerAlpha.coerceIn(0f, 1f)),
                        topLeft = Offset(
                            x = -layerSpread * 0.55f,
                            y = layerOffsetY - layerSpread * 0.22f
                        ),
                        size = Size(
                            width = size.width + layerSpread * 1.1f,
                            height = size.height + layerSpread * 0.85f
                        ),
                        cornerRadius = CornerRadius(layerRadius, layerRadius)
                    )
                }
            }
            .shadow(
                elevation = spec.elevation,
                shape = shape,
                clip = false,
                ambientColor = spec.ambientColor,
                spotColor = spec.spotColor
            )
    }
}

/**
 * Subtle warm parchment vertical illumination wash for page canvases.
 */
@Composable
fun Modifier.warmPaperCanvas(): Modifier {
    val colors = LocalMoWuColors.current
    return this.background(
        Brush.verticalGradient(
            colors = listOf(
                colors.paperCanvasTop,
                colors.paperCanvasMiddle,
                colors.paperCanvasBottom
            )
        )
    )
}
