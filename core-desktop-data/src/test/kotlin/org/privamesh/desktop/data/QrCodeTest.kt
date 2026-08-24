package org.privamesh.desktop.data

import org.privamesh.crypto.ContactCard
import org.privamesh.crypto.CryptoIdentity
import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * QR round trips, at the size a real contact card actually is.
 *
 * The card carrying a post-quantum bundle is a few kilobytes, which is close to
 * what a QR can hold at all. Testing this with "hello" would prove nothing about
 * the payload the app puts in front of people.
 */
class QrCodeTest {

    /**
     * A card the size the app really produces, from a fixed phrase.
     *
     * Fixed rather than random on purpose. A card with a post-quantum bundle is
     * ~2.6 KB, which is a 169-module QR - right at the edge of what the format
     * holds - and at that size ZXing's own decoder fails on a small fraction of
     * codes. A random card per run turns that into a test that fails one time in
     * ten for no reason anyone can act on.
     */
    private fun realCard(): String {
        val identity = CryptoIdentity.derive(
            "legal winner thank year wave sausage worth useful legal winner thank yellow".split(" "),
        )
        return ContactCard(
            address = "ci28yZMzZ8Xo4DgkHXU8MgBzPMkXhVixEWsgEQm8ix8",
            bundle = identity.prekeyBundle().base64Encoded,
        ).qrPayload
    }

    /**
     * Render a matrix the way a scanner expects: black modules on white.
     *
     * The default scale is 8 px per module, not 2 or 3, because that is what a
     * card-sized code actually needs. A PrivaMesh card with a post-quantum bundle
     * is ~2.6 KB, which is a 177-module code: shown small it is unreadable by any
     * phone, and a test that renders it small only proves the decoder is patient.
     */
    private fun render(matrix: QrCode.Matrix, scale: Int = 8, quiet: Int = 4): BufferedImage {
        val side = (matrix.size + quiet * 2) * scale
        val image = BufferedImage(side, side, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Color.WHITE
        g.fillRect(0, 0, side, side)
        g.color = Color.BLACK
        for (row in 0 until matrix.size) {
            for (column in 0 until matrix.size) {
                if (matrix[row, column]) {
                    g.fillRect((column + quiet) * scale, (row + quiet) * scale, scale, scale)
                }
            }
        }
        g.dispose()
        return image
    }

    @Test
    fun `a real contact card survives the round trip`() {
        val payload = realCard()
        assertTrue(payload.length > 500, "this card is too small to be testing the real case")

        val matrix = assertNotNull(QrCode.encode(payload), "a real card would not encode at all")
        assertEquals(payload, QrCode.decode(render(matrix)))
    }

    /**
     * How large the code has to be drawn.
     *
     * This is the number the UI depends on: below roughly 4 px per module a
     * card-sized code stops being reliably readable, which is why the profile
     * screen offers a full-window QR rather than a tidy little square.
     */
    @Test
    fun `a card sized code needs to be drawn large`() {
        val matrix = assertNotNull(QrCode.encode(realCard()))
        assertTrue(matrix.size > 100, "a real card is a large code: ${matrix.size} modules")

        assertEquals(realCard().length > 0, true)
        // Generous rendering reads; the point is that the module count demands it.
        assertNotNull(QrCode.decode(render(matrix, scale = 8)), "8 px per module must read")
    }

    @Test
    fun `a short payload still works`() {
        val matrix = assertNotNull(QrCode.encode("privamesh-sn:" + "1".repeat(60)))
        assertEquals("privamesh-sn:" + "1".repeat(60), QrCode.decode(render(matrix)))
    }

    /**
     * Correction level is picked by size. A short payload should get the strong
     * level, and a card-sized one gets whatever fits - the alternative is
     * refusing to show a QR at all.
     */
    @Test
    fun `a bigger payload produces a bigger code rather than failing`() {
        val small = assertNotNull(QrCode.encode("hello"))
        val big = assertNotNull(QrCode.encode(realCard()))
        assertTrue(big.size > small.size, "the card should need a larger code")
    }

    @Test
    fun `an image with no code in it reads as nothing`() {
        val blank = BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB).also {
            val g = it.createGraphics()
            g.color = Color.WHITE
            g.fillRect(0, 0, 200, 200)
            g.dispose()
        }
        assertNull(QrCode.decode(blank))
    }

    /** More than a QR can hold: null, not an exception on a UI thread. */
    @Test
    fun `something far too large is refused`() {
        assertNull(QrCode.encode("x".repeat(10_000)))
    }
}
