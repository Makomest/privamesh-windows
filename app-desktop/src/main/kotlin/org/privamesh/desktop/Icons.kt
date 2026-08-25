package org.privamesh.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The icons, drawn rather than typed.
 *
 * They used to be characters - "+", "i", a power symbol, an emoji shield. Text
 * glyphs come from whatever font the platform picks, so they arrive at different
 * optical weights, sit off-centre in their box, and an emoji lands in full colour
 * on a design that spends none. Drawing them keeps one stroke weight across the
 * whole app and puts every shape on the same grid.
 *
 * Each icon is defined on a 24x24 grid and scaled to whatever size it is asked
 * for, so the same shape stays true at 14 dp in a row and 20 dp in a button.
 */
enum class Icon {
    PLUS,
    INFO,
    LOCK,
    CHECK,
    SHIELD,
    SEND,
    CLOSE,
    COPY,
    QR,
    WALLET,
    CHEVRON_RIGHT,
    CHEVRON_LEFT,
    PERSON,
    KEY,
    SEARCH,
    WARNING,
}

@Composable
fun Icon(
    icon: Icon,
    size: Dp = 18.dp,
    tint: Color = Orbit.label,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.size(size)) { drawIcon(icon, tint) }
}

/**
 * Paint one icon into the current draw scope.
 *
 * The stroke scales with the icon so a large one does not look hairline and a
 * small one does not turn into a blob.
 */
fun DrawScope.drawIcon(icon: Icon, tint: Color) {
    val unit = size.minDimension / 24f
    val stroke = Stroke(
        width = 2f * unit,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
    )

    fun at(x: Float, y: Float) = Offset(x * unit, y * unit)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        drawLine(tint, at(x1, y1), at(x2, y2), stroke.width, stroke.cap)

    fun path(block: Path.() -> Unit) = drawPath(Path().apply(block), tint, style = stroke)

    when (icon) {
        Icon.PLUS -> {
            line(12f, 6f, 12f, 18f)
            line(6f, 12f, 18f, 12f)
        }

        Icon.INFO -> {
            drawCircle(tint, radius = 9f * unit, center = at(12f, 12f), style = stroke)
            // The dot of the "i" is filled: a stroked circle that small closes up.
            drawCircle(tint, radius = 1.1f * unit, center = at(12f, 7.6f))
            line(12f, 11f, 12f, 16.5f)
        }

        Icon.LOCK -> {
            drawRoundRect(
                color = tint,
                topLeft = at(5f, 11f),
                size = Size(14f * unit, 9f * unit),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.5f * unit, 2.5f * unit),
                style = stroke,
            )
            // The shackle, drawn as an arc so it meets the body cleanly.
            drawArc(
                color = tint,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = at(8f, 4f),
                size = Size(8f * unit, 8f * unit),
                style = stroke,
            )
            line(8f, 8f, 8f, 11f)
            line(16f, 8f, 16f, 11f)
        }

        Icon.CHECK -> path {
            moveTo(5f * unit, 12.5f * unit)
            lineTo(10f * unit, 17.5f * unit)
            lineTo(19f * unit, 6.5f * unit)
        }

        Icon.SHIELD -> {
            path {
                moveTo(12f * unit, 3f * unit)
                lineTo(20f * unit, 6.5f * unit)
                lineTo(20f * unit, 12f * unit)
                // The point at the bottom is what makes a shield read as a shield
                // at 14 dp rather than as a rounded box.
                cubicTo(
                    20f * unit, 17f * unit,
                    16.5f * unit, 20f * unit,
                    12f * unit, 21.5f * unit,
                )
                cubicTo(
                    7.5f * unit, 20f * unit,
                    4f * unit, 17f * unit,
                    4f * unit, 12f * unit,
                )
                lineTo(4f * unit, 6.5f * unit)
                close()
            }
            path {
                moveTo(8.5f * unit, 12f * unit)
                lineTo(11f * unit, 14.5f * unit)
                lineTo(15.5f * unit, 9.5f * unit)
            }
        }

        // Filled, not stroked: this one sits inside a small circular button, and
        // a hollow outline at that size reads as a smudge.
        Icon.SEND -> drawPath(
            Path().apply {
                moveTo(5f * unit, 4.5f * unit)
                lineTo(20f * unit, 12f * unit)
                lineTo(5f * unit, 19.5f * unit)
                lineTo(8f * unit, 12f * unit)
                close()
            },
            tint,
        )

        Icon.CLOSE -> {
            line(6.5f, 6.5f, 17.5f, 17.5f)
            line(17.5f, 6.5f, 6.5f, 17.5f)
        }

        Icon.COPY -> {
            drawRoundRect(
                color = tint,
                topLeft = at(9f, 3f),
                size = Size(12f * unit, 14f * unit),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.5f * unit, 2.5f * unit),
                style = stroke,
            )
            path {
                // The sheet behind, open on two sides so the two do not merge.
                moveTo(15f * unit, 20f * unit)
                lineTo(5.5f * unit, 20f * unit)
                lineTo(3f * unit, 17.5f * unit)
                lineTo(3f * unit, 7f * unit)
            }
        }

        Icon.QR -> {
            listOf(at(4f, 4f), at(14f, 4f), at(4f, 14f)).forEach { corner ->
                drawRoundRect(
                    color = tint,
                    topLeft = corner,
                    size = Size(6f * unit, 6f * unit),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.5f * unit, 1.5f * unit),
                    style = stroke,
                )
            }
            // Loose modules, which is what tells a QR from three boxes.
            drawRect(tint, at(14f, 14f), Size(2.5f * unit, 2.5f * unit))
            drawRect(tint, at(17.5f, 17.5f), Size(2.5f * unit, 2.5f * unit))
        }

        Icon.WALLET -> {
            drawRoundRect(
                color = tint,
                topLeft = at(3f, 6f),
                size = Size(18f * unit, 13f * unit),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * unit, 3f * unit),
                style = stroke,
            )
            line(3f, 10.5f, 21f, 10.5f)
            drawCircle(tint, radius = 1.2f * unit, center = at(16.5f, 14.5f))
        }

        Icon.CHEVRON_RIGHT -> path {
            moveTo(10f * unit, 6f * unit)
            lineTo(16f * unit, 12f * unit)
            lineTo(10f * unit, 18f * unit)
        }

        Icon.CHEVRON_LEFT -> path {
            moveTo(14f * unit, 6f * unit)
            lineTo(8f * unit, 12f * unit)
            lineTo(14f * unit, 18f * unit)
        }

        Icon.PERSON -> {
            drawCircle(tint, radius = 4f * unit, center = at(12f, 8f), style = stroke)
            drawArc(
                color = tint,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = at(4f, 14f),
                size = Size(16f * unit, 14f * unit),
                style = stroke,
            )
        }

        Icon.KEY -> {
            drawCircle(tint, radius = 4f * unit, center = at(8f, 16f), style = stroke)
            line(11f, 13f, 20f, 4f)
            line(17f, 7f, 19.5f, 9.5f)
        }

        Icon.SEARCH -> {
            drawCircle(tint, radius = 6.5f * unit, center = at(10.5f, 10.5f), style = stroke)
            line(15.5f, 15.5f, 20f, 20f)
        }

        Icon.WARNING -> {
            path {
                moveTo(12f * unit, 4f * unit)
                lineTo(21f * unit, 19.5f * unit)
                lineTo(3f * unit, 19.5f * unit)
                close()
            }
            line(12f, 10f, 12f, 14f)
            drawCircle(tint, radius = 1.1f * unit, center = at(12f, 17f))
        }
    }
}
