package org.privamesh.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.privamesh.desktop.data.QrCode

/**
 * A QR someone else's phone can scan off this screen.
 *
 * Drawn white-on-black-background but with the code itself dark on white: a
 * scanner needs that contrast and that polarity, and no amount of design taste
 * is worth a code that will not read. The rounded modules match the phone app.
 */
@Composable
fun QrCodeView(payload: String, size: Dp = 240.dp) {
    // Encoding a card-sized payload is milliseconds of work, but it is still work
    // that must not happen inside a frame.
    val matrix by produceState<QrCode.Matrix?>(initialValue = null, payload) {
        value = withContext(Dispatchers.Default) { QrCode.encode(payload) }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .background(Color.White, RoundedCornerShape(14.dp))
            .padding(12.dp),
    ) {
        val current = matrix
        if (current == null) {
            Text("...", color = Color(0xFF888888), fontSize = 13.sp)
            return@Box
        }

        Canvas(Modifier.size(size - 24.dp)) {
            val side = this.size.width
            val cell = side / current.size
            // Slightly under a full cell, so modules read as dots rather than a
            // solid mass, and rounded by the same fraction the phones use.
            val dot = cell * 0.92f
            val radius = CornerRadius(dot * 0.3f, dot * 0.3f)

            for (row in 0 until current.size) {
                for (column in 0 until current.size) {
                    if (!current[row, column]) continue
                    drawRoundRect(
                        color = QR_INK,
                        topLeft = Offset(
                            column * cell + (cell - dot) / 2f,
                            row * cell + (cell - dot) / 2f,
                        ),
                        size = Size(dot, dot),
                        cornerRadius = radius,
                    )
                }
            }
        }
    }
}

/** Near-black rather than pure black: identical to scan, softer to look at. */
private val QR_INK = Color(0xFF111111)
