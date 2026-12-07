package com.maik.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp

/* ---- hand-drawn glyphs, so no icon dependency is needed ---- */

@Composable
internal fun ArrowUp(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val s = w * 0.12f
        drawLine(tint, Offset(w / 2, w * 0.88f), Offset(w / 2, w * 0.12f), s, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.16f, w * 0.46f), Offset(w / 2, w * 0.12f), s, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.84f, w * 0.46f), Offset(w / 2, w * 0.12f), s, StrokeCap.Round)
    }
}

@Composable
internal fun StopSquare(tint: Color, side: androidx.compose.ui.unit.Dp = 16.dp) {
    Canvas(Modifier.size(side)) {
        val w = size.width
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.14f, w * 0.14f),
            size = Size(w * 0.72f, w * 0.72f),
            cornerRadius = CornerRadius(w * 0.16f)
        )
    }
}

@Composable
internal fun ChevronLeft(tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val s = w * 0.13f
        drawLine(tint, Offset(w * 0.66f, w * 0.1f), Offset(w * 0.3f, w * 0.5f), s, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.3f, w * 0.5f), Offset(w * 0.66f, w * 0.9f), s, StrokeCap.Round)
    }
}

@Composable
internal fun Plus(tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val s = w * 0.13f
        drawLine(tint, Offset(w / 2, w * 0.12f), Offset(w / 2, w * 0.88f), s, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.12f, w / 2), Offset(w * 0.88f, w / 2), s, StrokeCap.Round)
    }
}

/** A cross for closing or clearing; drawn so it matches the other glyphs' weight. */
@Composable
internal fun Close(tint: Color) {
    Canvas(Modifier.size(16.dp)) {
        val w = size.width
        val s = w * 0.12f
        drawLine(tint, Offset(w * 0.2f, w * 0.2f), Offset(w * 0.8f, w * 0.8f), s, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.8f, w * 0.2f), Offset(w * 0.2f, w * 0.8f), s, StrokeCap.Round)
    }
}

@Composable
internal fun Sliders(tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val s = w * 0.13f
        listOf(0.24f, 0.5f, 0.76f).forEachIndexed { i, y ->
            drawLine(tint, Offset(w * 0.1f, w * y), Offset(w * 0.9f, w * y), s, StrokeCap.Round)
            val knob = if (i % 2 == 0) 0.68f else 0.34f
            drawCircle(tint, radius = w * 0.11f, center = Offset(w * knob, w * y))
        }
    }
}

@Composable
internal fun Magnifier(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val s = w * 0.11f
        drawCircle(tint, radius = w * 0.3f, center = Offset(w * 0.42f, w * 0.42f), style = androidx.compose.ui.graphics.drawscope.Stroke(s))
        drawLine(tint, Offset(w * 0.64f, w * 0.64f), Offset(w * 0.88f, w * 0.88f), s, StrokeCap.Round)
    }
}

@Composable
internal fun ChevronVertical(tint: Color, up: Boolean) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val s = w * 0.13f
        val tip = if (up) w * 0.3f else w * 0.7f
        val base = if (up) w * 0.66f else w * 0.34f
        drawLine(tint, Offset(w * 0.1f, base), Offset(w * 0.5f, tip), s, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.5f, tip), Offset(w * 0.9f, base), s, StrokeCap.Round)
    }
}

@Composable
internal fun Microphone(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val s = w * 0.1f
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.36f, w * 0.08f),
            size = Size(w * 0.28f, w * 0.5f),
            cornerRadius = CornerRadius(w * 0.14f)
        )
        drawArc(
            color = tint,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.22f, w * 0.26f),
            size = Size(w * 0.56f, w * 0.48f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(s, cap = StrokeCap.Round)
        )
        drawLine(tint, Offset(w * 0.5f, w * 0.74f), Offset(w * 0.5f, w * 0.9f), s, StrokeCap.Round)
    }
}

/* The reply actions share one 20 dp box and one stroke weight, so the three icons
   under an answer read as a set rather than as three borrowed pictures. */

/** Two overlapping sheets: copy. */
@Composable
internal fun CopyGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.09f)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.34f, w * 0.34f),
            size = Size(w * 0.52f, w * 0.52f),
            cornerRadius = CornerRadius(w * 0.1f),
            style = stroke
        )
        // The sheet behind shows only its top and left edges, as if covered.
        drawLine(tint, Offset(w * 0.14f, w * 0.62f), Offset(w * 0.14f, w * 0.24f), w * 0.09f, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.24f, w * 0.14f), Offset(w * 0.62f, w * 0.14f), w * 0.09f, StrokeCap.Round)
        drawArc(
            color = tint,
            startAngle = 180f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(w * 0.14f, w * 0.14f),
            size = Size(w * 0.2f, w * 0.2f),
            style = stroke
        )
    }
}

/** A loudspeaker with two sound waves: read aloud. */
@Composable
internal fun SpeakerGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val s = w * 0.09f
        val body = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.1f, w * 0.38f)
            lineTo(w * 0.26f, w * 0.38f)
            lineTo(w * 0.48f, w * 0.18f)
            lineTo(w * 0.48f, w * 0.82f)
            lineTo(w * 0.26f, w * 0.62f)
            lineTo(w * 0.1f, w * 0.62f)
            close()
        }
        drawPath(
            body,
            tint,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                s,
                join = androidx.compose.ui.graphics.StrokeJoin.Round
            )
        )
        listOf(0.16f, 0.3f).forEach { r ->
            drawArc(
                color = tint,
                startAngle = -50f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = Offset(w * (0.5f - r), w * (0.5f - r)),
                size = Size(w * r * 2, w * r * 2),
                style = androidx.compose.ui.graphics.drawscope.Stroke(s, cap = StrokeCap.Round)
            )
        }
    }
}

/** A circular arrow: ask again. */
@Composable
internal fun RetryGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val s = w * 0.09f
        drawArc(
            color = tint,
            startAngle = -60f,
            sweepAngle = 300f,
            useCenter = false,
            topLeft = Offset(w * 0.17f, w * 0.17f),
            size = Size(w * 0.66f, w * 0.66f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(s, cap = StrokeCap.Round)
        )
        // The arrow head sits on the open end of the arc (one o'clock) and points along
        // it towards the gap. Its two wings run back along the arc, 45 degrees either side.
        val tip = Offset(w * (0.5f + 0.33f * 0.5f), w * (0.5f - 0.33f * 0.866f))
        val wing = w * 0.22f
        drawLine(tint, tip, tip + Offset(wing * 0.259f, wing * 0.966f), s, StrokeCap.Round)
        drawLine(tint, tip, tip + Offset(wing * 0.966f, -wing * 0.259f), s, StrokeCap.Round)
    }
}

/** Text lines with an arrow running on from the last one: continue the answer. */
@Composable
internal fun ContinueGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val s = w * 0.09f
        drawLine(tint, Offset(w * 0.12f, w * 0.24f), Offset(w * 0.88f, w * 0.24f), s, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.12f, w * 0.46f), Offset(w * 0.88f, w * 0.46f), s, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.12f, w * 0.72f), Offset(w * 0.86f, w * 0.72f), s, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.74f, w * 0.62f), Offset(w * 0.86f, w * 0.72f), s, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.86f, w * 0.72f), Offset(w * 0.74f, w * 0.82f), s, StrokeCap.Round)
    }
}

@Composable
internal fun CameraGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        val s = w * 0.09f
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.1f, w * 0.28f),
            size = Size(w * 0.8f, w * 0.56f),
            cornerRadius = CornerRadius(w * 0.12f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(s)
        )
        drawLine(tint, Offset(w * 0.36f, w * 0.18f), Offset(w * 0.64f, w * 0.18f), s, StrokeCap.Round)
        drawCircle(tint, radius = w * 0.13f, center = Offset(w * 0.5f, w * 0.56f), style = androidx.compose.ui.graphics.drawscope.Stroke(s))
    }
}

/** A light bulb: think it through. */
@Composable
internal fun BulbGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val s = w * 0.09f
        // The glass: most of a circle, open at the bottom where it meets the cap.
        drawArc(
            color = tint,
            startAngle = 125f,
            sweepAngle = 290f,
            useCenter = false,
            topLeft = Offset(w * 0.22f, w * 0.1f),
            size = Size(w * 0.56f, w * 0.56f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(s, cap = StrokeCap.Round)
        )
        drawLine(tint, Offset(w * 0.34f, w * 0.61f), Offset(w * 0.4f, w * 0.74f), s, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.66f, w * 0.61f), Offset(w * 0.6f, w * 0.74f), s, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.4f, w * 0.75f), Offset(w * 0.6f, w * 0.75f), s, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.44f, w * 0.89f), Offset(w * 0.56f, w * 0.89f), s, StrokeCap.Round)
    }
}
