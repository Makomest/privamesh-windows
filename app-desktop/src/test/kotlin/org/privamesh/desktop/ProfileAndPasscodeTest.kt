package org.privamesh.desktop

import org.privamesh.crypto.ContactCard
import org.privamesh.desktop.data.QrCode
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The profile, the passcode and adding someone from a QR.
 *
 * The passcode tests matter most: the failure that has to be impossible is the
 * app deciding no passcode is set when the store merely could not answer, and
 * then offering to create one over the top of the real one.
 */
class ProfileAndPasscodeTest {

    private companion object {
        /** A valid BIP-39 phrase, so the card it produces is the same every run. */
        val FIXED_PHRASE = "legal winner thank year wave sausage worth useful legal winner thank yellow"
    }

    // MARK: - Profile

    @Test
    fun `a chosen name rides in the card other people add`() {
        val state = readyState()
        state.setNickname("Roni")

        val card = assertNotNull(ContactCard.fromQRPayload(assertNotNull(state.myQrPayload)))
        assertEquals("Roni", card.profile?.nickname)
        assertEquals(state.account?.address, card.address)
    }

    @Test
    fun `the card carries nothing secret`() {
        val state = readyState()
        state.setNickname("Roni")
        state.setBio("somewhere")

        val payload = assertNotNull(state.myQrPayload)
        val phrase = state.account?.phrase.orEmpty()
        assertTrue(phrase.isNotEmpty(), "this test needs a real account")

        val json = assertNotNull(ContactCard.fromQRPayload(payload)).toJson()
        phrase.forEach { word ->
            // A card is published to whoever scans it. The phrase is the account.
            assertFalse(json.contains(word), "the recovery phrase word \"$word\" is in the card")
        }
    }

    @Test
    fun `a name is trimmed rather than allowed to bloat the card`() {
        val state = readyState()
        state.setNickname(" ".repeat(3) + "x".repeat(100))
        assertEquals(32, state.myNickname.length)
    }

    // MARK: - QR

    /**
     * Reading a card off a picture of a QR.
     *
     * The peer is restored from a fixed phrase rather than generated. A card with
     * a post-quantum bundle is a 169-module code, and at that size ZXing fails to
     * read a small fraction of perfectly rendered images - with a random card
     * this test fails a few times in a hundred with nothing to act on.
     */
    @Test
    fun `a contact can be added from a picture of their QR`() {
        val state = readyState()
        val peer = readyState(phrase = FIXED_PHRASE)
        peer.setNickname("Sam")

        val image = render(assertNotNull(QrCode.encode(assertNotNull(peer.myQrPayload))))
        val file = File.createTempFile("privamesh-qr", ".png").also { ImageIO.write(image, "png", it) }

        state.addContactFromImage(file)
        waitFor("the scanned contact") { state.contacts.isNotEmpty() }

        assertEquals(peer.account?.address, state.contacts.single().id)
        assertEquals("Sam", state.contacts.single().displayName)
        file.delete()
    }

    @Test
    fun `a picture with no QR in it says so instead of failing quietly`() {
        val state = readyState()
        val blank = BufferedImage(120, 120, BufferedImage.TYPE_INT_RGB)
        val file = File.createTempFile("privamesh-blank", ".png").also { ImageIO.write(blank, "png", it) }

        state.addContactFromImage(file)
        waitFor("the complaint") { state.notice != null }

        assertTrue(state.contacts.isEmpty())
        assertEquals("No QR code found in that image.", state.notice)
        file.delete()
    }

    // MARK: - Passcode

    @Test
    fun `an account with no passcode opens straight into the chats`() {
        val state = readyState()
        assertFalse(state.isPasscodeSet)
        assertTrue(state.screen is AppState.Screen.Main)
    }

    @Test
    fun `a passcode has to be repeated correctly and long enough`() {
        val state = readyState()

        assertFalse(state.setPasscode("123"), "three digits is not a passcode")
        assertFalse(state.isPasscodeSet)

        assertTrue(state.setPasscode("135790"))
        assertTrue(state.isPasscodeSet)
    }

    @Test
    fun `changing it requires the current one`() {
        val state = readyState()
        assertTrue(state.setPasscode("135790"))

        assertFalse(state.setPasscode("246802", current = "000000"))
        assertFalse(state.setPasscode("246802", current = null))
        assertTrue(state.setPasscode("246802", current = "135790"))

        assertFalse(state.removePasscode("135790"), "the old one must not still work")
        assertTrue(state.removePasscode("246802"))
        assertFalse(state.isPasscodeSet)
    }

    @Test
    fun `a wrong passcode at the lock screen does not open anything`() {
        val store = inMemoryStore()
        val chain = org.privamesh.desktop.data.InMemoryChain()
        val account = requireNotNull(org.privamesh.desktop.data.DesktopAccount.create(store.secrets))
        chain.fund(account.address, 1_000_000)

        // Set the passcode, then start over as if the app had been reopened.
        AppState(store, testScope(), chain, noUpdateCheck()).also { it.setPasscode("135790") }

        val reopened = AppState(store, testScope(), chain, noUpdateCheck())
        reopened.start()
        waitFor("the lock screen") { reopened.screen is AppState.Screen.Locked }

        reopened.unlock("000000")
        waitFor("the refusal") { reopened.lockNotice != null }
        assertTrue(reopened.screen is AppState.Screen.Locked, "a wrong passcode must not let anyone in")
        assertNull(reopened.account, "no account may be loaded while locked")

        reopened.unlock("135790")
        waitFor("the unlock") { reopened.screen is AppState.Screen.Main }
        assertEquals(account.address, reopened.account?.address)
    }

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
}
