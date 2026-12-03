package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ConversationSource
import com.example.ui.theme.LocalMoWuColors
import com.example.ui.theme.MoWuTheme
import com.example.ui.theme.PaperElevationLevel
import com.example.ui.theme.softPaperShadow

@Composable
fun PaperCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MoWuTheme.colors.cardElevated,
    borderColor: Color = MoWuTheme.colors.hairlineBorder,
    elevationLevel: PaperElevationLevel = PaperElevationLevel.Resting,
    cornerRadius: Dp = 16.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val topHighlightColor = MoWuTheme.colors.cardTopHighlight
    val cardModifier = modifier.softPaperShadow(
        level = elevationLevel,
        cornerRadius = cornerRadius,
        shape = shape
    )
    val innerRimModifier = Modifier.drawWithContent {
        drawContent()
        val inset = 12.dp.toPx()
        if (size.width > inset * 2f) {
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        topHighlightColor.copy(alpha = 0.85f),
                        Color.Transparent
                    )
                ),
                start = Offset(inset, 1.dp.toPx()),
                end = Offset(size.width - inset, 1.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
        }
    }

    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = cardModifier,
            shape = shape,
            color = containerColor,
            border = BorderStroke(0.9.dp, borderColor.copy(alpha = 0.85f)),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Column(modifier = innerRimModifier, content = content)
        }
    } else {
        Surface(
            modifier = cardModifier,
            shape = shape,
            color = containerColor,
            border = BorderStroke(0.9.dp, borderColor.copy(alpha = 0.85f)),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Column(modifier = innerRimModifier, content = content)
        }
    }
}

@Composable
fun VermilionSealBadge(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary
) {
    Box(
        modifier = modifier
            .border(1.2.dp, color, RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.08f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun SourcePill(
    source: ConversationSource,
    modifier: Modifier = Modifier
) {
    val ext = LocalMoWuColors.current
    val tint = when (source) {
        ConversationSource.CHATGPT -> ext.chatGptBadge
        ConversationSource.DEEPSEEK -> ext.deepSeekBadge
        ConversationSource.OTHER -> ext.genericBadge
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(tint.copy(alpha = 0.12f))
            .border(0.8.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = source.label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun ScholarlySectionHeader(
    indexLabel: String,
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = indexLabel,
            style = MoWuTheme.editorialTypography.folioIndex,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            style = MoWuTheme.editorialTypography.chapterHeading,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            trailing()
        }
    }
    Spacer(Modifier.height(6.dp))
    HorizontalDivider(color = LocalMoWuColors.current.hairlineBorder, thickness = 0.8.dp)
}

@Composable
fun MasteryProgressRing(
    progress: Float,
    centerLabel: String,
    centerSubLabel: String,
    modifier: Modifier = Modifier,
    ringSize: Dp = 84.dp,
    activeColor: Color = MaterialTheme.colorScheme.secondary,
    trackColor: Color = LocalMoWuColors.current.hairlineBorder
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier.size(ringSize),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val strokePx = 7.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            drawArc(
                color = activeColor,
                startAngle = -90f,
                sweepAngle = 360f * clamped,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerLabel,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = centerSubLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun EmptyStudyState(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    PaperCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_scroll),
                contentDescription = title,
                modifier = Modifier
                    .fillMaxWidth(0.68f)
                    .height(148.dp)
                    .clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Crop
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
fun ErrorRecoveryCard(
    message: String,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    PaperCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
        borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = "错误提示",
                tint = MaterialTheme.colorScheme.error
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            if (onRetry != null) {
                OutlinedButton(onClick = onRetry) {
                    Text("重试")
                }
            }
        }
    }
}

/**
 * Compact interactive specimen demonstrating the active "温暖纸质书卷感" Compose Theme:
 * creamy background palette swatches, Noto Serif SC typography hierarchy, and soft card shadow depth.
 */
@Composable
fun WarmPaperThemeSpecimenCard(
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val swatches = listOf(
        "纸底" to MaterialTheme.colorScheme.background,
        "卡面" to MoWuTheme.colors.cardElevated,
        "朱砂" to MaterialTheme.colorScheme.primary,
        "松烟" to MaterialTheme.colorScheme.secondary,
        "赭石" to MaterialTheme.colorScheme.tertiary
    )

    PaperCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        elevationLevel = PaperElevationLevel.Subtle,
        cornerRadius = 14.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isDarkTheme) "松烟墨夜 · 书卷主题样本" else "乳白宣纸 · 书卷主题样本",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                VermilionSealBadge(text = "思源宋体")
            }

            // Softly elevated inner paper leaf preview
            PaperCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = MoWuTheme.colors.cardElevated,
                elevationLevel = PaperElevationLevel.Raised,
                cornerRadius = 12.dp
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "温故知新 · 书卷长明",
                        style = MoWuTheme.editorialTypography.chapterHeading,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "以乳白纸面、典雅衬线排印与柔和暖棕漫射阴影，营造静心深读的纸质书卷氛围。",
                        style = MoWuTheme.editorialTypography.readingPassage,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Palette Swatches Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                swatches.forEach { (label, swatchColor) ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(swatchColor)
                                .border(
                                    width = 0.8.dp,
                                    color = MoWuTheme.colors.hairlineBorder,
                                    shape = RoundedCornerShape(8.dp)
                                )
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

