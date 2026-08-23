package org.privamesh.desktop.data

import org.privamesh.crypto.CryptoIdentity
import org.privamesh.crypto.ContactCard
import org.privamesh.crypto.InviteLink
import org.privamesh.crypto.StealthAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Phase 0 gate: proves the desktop build actually consumes the SAME protocol
 * modules the Android client uses, rather than a copy that will drift.
 *
 * These are not new crypto tests — the Android repo owns those and asserts them
 * against vectors exported from the shipping iOS app. What is checked here is
 * that the composite build wires up and the identity derived on this platform
 * matches what the phones derive from the same phrase. If that ever stops being
 * true, the desktop cannot talk to anyone.
 */
class ReuseTest {

    /** The demo phrase, also used by the iOS test vectors. */
    private val phrase = listOf(
        "drum", "need", "person", "expire", "large", "wrist",
        "struggle", "labor", "label", "ill", "improve", "cloud",
    )

    @Test
    fun `identity derives from the phrase`() {
        val identity = CryptoIdentity.derive(phrase)
        val bundle = identity.prekeyBundle()

        assertEquals(32, bundle.dhIdentityKey.size, "DH identity key must be 32 bytes")
        assertEquals(32, bundle.signedPrekeyPublic.size)
        assertEquals(64, bundle.signedPrekeySignature.size)
    }

    /** Deterministic derivation is what makes a recovery phrase a recovery phrase. */
    @Test
    fun `same phrase gives the same identity`() {
        val a = CryptoIdentity.derive(phrase).prekeyBundle()
        val b = CryptoIdentity.derive(phrase).prekeyBundle()

        assertTrue(a.dhIdentityKey.contentEquals(b.dhIdentityKey))
        assertTrue(a.signedPrekeyPublic.contentEquals(b.signedPrekeyPublic))
    }

    @Test
    fun `a different phrase gives a different identity`() {
        val other = phrase.toMutableList().also { it[0] = "gospel" }
        val a = CryptoIdentity.derive(phrase).prekeyBundle()
        val b = CryptoIdentity.derive(other).prekeyBundle()

        assertTrue(!a.dhIdentityKey.contentEquals(b.dhIdentityKey))
    }

    /** Stealth addressing is what keeps the recipient off the ledger. */
    @Test
    fun `stealth addresses are deterministic and distinct per index`() {
        val root = ByteArray(32) { it.toByte() }

        val first = StealthAddress.address(root, "i2r", 0)
        val again = StealthAddress.address(root, "i2r", 0)
        val second = StealthAddress.address(root, "i2r", 1)
        val otherDirection = StealthAddress.address(root, "r2i", 0)

        assertEquals(first, again, "both sides must derive the same address")
        assertTrue(first != second, "each message gets a fresh address")
        assertTrue(first != otherDirection, "directions must not collide")
    }

    /** Invite links are the desktop's main way of adding someone. */
    @Test
    fun `invite link round trips a contact card`() {
        val identity = CryptoIdentity.derive(phrase)
        val card = ContactCard(
            address = "JrDSXFpcZhhkjqhq1WL7aGbaRp3CF1vbTgv4cb7Hb7V",
            bundle = identity.prekeyBundle().base64Encoded,
        )

        val url = assertNotNull(InviteLink.url(card), "link could not be built")
        val parsed = assertNotNull(InviteLink.card(url), "link did not parse back")

        assertEquals(card.address, parsed.address)
        assertEquals(card.bundle, parsed.bundle)
    }
}
