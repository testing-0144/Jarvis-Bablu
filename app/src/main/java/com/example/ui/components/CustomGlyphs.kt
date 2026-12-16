package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun CrescentGlyph(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp
) {
    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "Masjid mode crescent" }
    ) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.68f, h * 0.16f)
            cubicTo(
                w * 0.42f, h * 0.22f,
                w * 0.42f, h * 0.78f,
                w * 0.68f, h * 0.84f
            )
            cubicTo(
                w * 0.34f, h * 0.92f,
                w * 0.16f, h * 0.66f,
                w * 0.18f, h * 0.46f
            )
            cubicTo(
                w * 0.20f, h * 0.24f,
                w * 0.42f, h * 0.10f,
                w * 0.68f, h * 0.16f
            )
            close()
        }
        drawPath(path = path, color = tint)
        drawCircle(
            color = tint,
            radius = w * 0.055f,
            center = Offset(w * 0.76f, h * 0.30f)
        )
    }
}

@Composable
fun WhatsAppGlyph(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp
) {
    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "WhatsApp" }
    ) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.10f
        drawCircle(
            color = tint,
            radius = w * 0.36f,
            center = Offset(w * 0.52f, h * 0.48f),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        val tail = Path().apply {
            moveTo(w * 0.28f, h * 0.74f)
            lineTo(w * 0.16f, h * 0.88f)
            lineTo(w * 0.36f, h * 0.80f)
        }
        drawPath(tail, color = tint, style = Stroke(width = stroke, cap = StrokeCap.Round))
        val handset = Path().apply {
            moveTo(w * 0.40f, h * 0.36f)
            quadraticTo(w * 0.44f, h * 0.56f, w * 0.64f, h * 0.60f)
        }
        drawPath(handset, color = tint, style = Stroke(width = stroke * 1.1f, cap = StrokeCap.Round))
    }
}
