package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Simple original Orbit Browser mark: a tilted orbit ring with a central core and an orbiting dot.
 */
@Composable
fun OrbitLogo(
    size: Dp = 28.dp,
    ringColor: Color = MaterialTheme.colorScheme.primary,
    dotColor: Color = MaterialTheme.colorScheme.secondary,
    contentDescriptionText: String = "Orbit Browser logo",
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = contentDescriptionText },
    ) {
        val w = this.size.width
        val h = this.size.height
        val center = Offset(w / 2f, h / 2f)
        val strokeWidth = w * 0.11f

        // Center planet dot
        drawCircle(
            color = ringColor,
            radius = w * 0.15f,
            center = center,
        )

        // Tilted orbit ring with orbiting satellite dot
        rotate(degrees = -28f, pivot = center) {
            val ovalW = w * 0.86f
            val ovalH = h * 0.44f
            val topLeft = Offset((w - ovalW) / 2f, (h - ovalH) / 2f)

            drawOval(
                color = ringColor,
                topLeft = topLeft,
                size = Size(ovalW, ovalH),
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )

            // Satellite dot positioned along the upper-right of the ellipse
            val angle = -0.65
            val dotX = center.x + (ovalW / 2f) * cos(angle).toFloat()
            val dotY = center.y + (ovalH / 2f) * sin(angle).toFloat()

            drawCircle(
                color = Color.White,
                radius = w * 0.15f,
                center = Offset(dotX, dotY),
            )
            drawCircle(
                color = dotColor,
                radius = w * 0.115f,
                center = Offset(dotX, dotY),
            )
        }
    }
}
