package org.privamesh.desktop.data

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.client.j2se.BufferedImageLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.awt.image.BufferedImage

/**
 * QR in both directions.
 *
 * Showing one is the easy half: a phone points at the desktop screen and picks up
 * a contact card. Reading one is the half a PC makes awkward - there is rarely a
 * camera aimed at the other person's phone - so this reads from an image instead:
 * a screenshot on the clipboard, or a saved photo.
 */
object QrCode {

    /** A square matrix of on/off modules, which the UI draws in its own style. */
    data class Matrix(val size: Int, private val bits: BooleanArray) {
        operator fun get(row: Int, column: Int): Boolean = bits[row * size + column]
    }

    /**
     * Encode [text], or null if it does not fit in a QR at all.
     *
     * The correction level is chosen by size rather than fixed. A PrivaMesh card
     * carrying a post-quantum bundle is a few kilobytes, which only fits at the
     * lowest level; forcing the level iOS uses for short payloads would simply
     * fail to encode. More correction is used whenever the payload leaves room
     * for it, because these are scanned off a screen at an angle.
     */
    fun encode(text: String): Matrix? {
        for (level in listOf(ErrorCorrectionLevel.H, ErrorCorrectionLevel.M, ErrorCorrectionLevel.L)) {
            val matrix = runCatching {
                QRCodeWriter().encode(
                    text,
                    BarcodeFormat.QR_CODE,
                    0, 0,
                    mapOf(
                        EncodeHintType.ERROR_CORRECTION to level,
                        // Zero, because the UI draws its own quiet zone at the
                        // scale it is rendering.
                        EncodeHintType.MARGIN to 0,
                        EncodeHintType.CHARACTER_SET to "UTF-8",
                    ),
                )
            }.getOrNull() ?: continue

            val size = matrix.width
            val bits = BooleanArray(size * size)
            for (row in 0 until size) {
                for (column in 0 until size) {
                    bits[row * size + column] = matrix.get(column, row)
                }
            }
            return Matrix(size, bits)
        }
        return null
    }

    /** Read a QR out of an image, or null if there is none in it. */
    fun decode(image: BufferedImage): String? = runCatching {
        val bitmap = BinaryBitmap(HybridBinarizer(BufferedImageLuminanceSource(image)))
        MultiFormatReader().decode(
            bitmap,
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                // A photo of a screen is never as clean as a generated image.
                DecodeHintType.TRY_HARDER to true,
            ),
        ).text
    }.getOrNull()
}
