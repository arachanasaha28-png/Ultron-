package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R

@Composable
fun UltronHudBackdrop(
    showGrid: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val bgColor = MaterialTheme.colorScheme.background
    val primaryGlow = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(color = bgColor)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(primaryGlow, Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.08f),
                        radius = size.maxDimension * 0.65f
                    )
                )
                if (showGrid) {
                    val step = 36.dp.toPx()
                    var x = 0f
                    while (x <= size.width) {
                        drawLine(
                            color = gridColor,
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = 0.75f
                        )
                        x += step
                    }
                    var y = 0f
                    while (y <= size.height) {
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 0.75f
                        )
                        y += step
                    }
                }
            },
        content = content
    )
}

@Composable
fun UltronCorePulseRing(
    isActive: Boolean,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "core_pulse")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isActive) 1800 else 6500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_rotation"
    )
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.65f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isActive) 700 else 2000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ring_pulse"
    )

    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 2.dp.toPx()
            drawArc(
                color = primary.copy(alpha = if (isActive) pulse else 0.45f),
                startAngle = rotation,
                sweepAngle = 210f,
                useCenter = false,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            drawArc(
                color = tertiary.copy(alpha = if (isActive) 0.85f else 0.25f),
                startAngle = -rotation * 1.4f,
                sweepAngle = 110f,
                useCenter = false,
                style = Stroke(width = strokePx * 0.75f, cap = StrokeCap.Round)
            )
        }
        Image(
            painter = painterResource(id = R.drawable.img_ultron_avatar_1797090197569),
            contentDescription = stringResource(R.string.cd_ultron_avatar),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size - 8.dp)
                .clip(CircleShape)
                .border(1.dp, primary.copy(alpha = 0.55f), CircleShape)
        )
    }
}

fun Modifier.tacticalCornerBrackets(
    color: Color,
    cornerLength: Dp = 10.dp,
    strokeWidth: Dp = 1.5.dp
): Modifier = this.drawBehind {
    val len = cornerLength.toPx()
    val stroke = strokeWidth.toPx()
    val w = size.width
    val h = size.height

    // Top-left
    drawLine(color, Offset(0f, 0f), Offset(len, 0f), stroke)
    drawLine(color, Offset(0f, 0f), Offset(0f, len), stroke)
    // Top-right
    drawLine(color, Offset(w - len, 0f), Offset(w, 0f), stroke)
    drawLine(color, Offset(w, 0f), Offset(w, len), stroke)
    // Bottom-left
    drawLine(color, Offset(0f, h - len), Offset(0f, h), stroke)
    drawLine(color, Offset(0f, h), Offset(len, h), stroke)
    // Bottom-right
    drawLine(color, Offset(w - len, h), Offset(w, h), stroke)
    drawLine(color, Offset(w, h - len), Offset(w, h), stroke)
}
