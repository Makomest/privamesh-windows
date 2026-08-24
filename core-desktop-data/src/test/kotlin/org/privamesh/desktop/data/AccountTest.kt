package org.privamesh.desktop.data

import org.privamesh.chain.Bip39
import org.privamesh.crypto.SecretRead
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The desktop account is a separate identity with its own phrase. What matters
 * here is that it is created once, restored exactly, and never quietly replaced -
 * a phrase written over another is an account destroyed.
 */
class AccountTest {

    private val root = createTempDirectory("privamesh-account")
    private val secrets = DevSecretStore(root)

    @AfterTest fun cleanup() { root.toFile().deleteRecursively() }

    @Test
    fun `a fresh machine has no account`() {
        assertFalse(DesktopAccount.exists(secrets))
        assertTrue(DesktopAccount.readState(secrets) is SecretRead.Missing)
        assertNull(DesktopAccount.load(secrets))
    }

    @Test
    fun `creating an account produces a usable identity`() {
        val account = assertNotNull(DesktopAccount.create(secrets))

        assertEquals(12, account.phrase.size)
        assertTrue(Bip39.isValid(account.phrase))
        assertTrue(account.address.isNotBlank())
        assertEquals(32, account.identity.prekeyBundle().dhIdentityKey.size)
        // Fees are paid from the same phrase, so a restore brings the funds back.
        assertEquals(account.address, org.privamesh.chain.WalletDerivation.address(account.phrase))
    }

    @Test
    fun `the account survives a restart`() {
        val created = assertNotNull(DesktopAccount.create(secrets))
        val loaded = assertNotNull(DesktopAccount.load(secrets), "account did not persist")

        assertEquals(created.phrase, loaded.phrase)
        assertEquals(created.address, loaded.address)
    }

    /** The guard that stops one careless call from destroying someone's account. */
    @Test
    fun `creating twice does not overwrite`() {
        val first = assertNotNull(DesktopAccount.create(secrets))
        val second = DesktopAccount.create(secrets)

        assertNull(second, "a second create must refuse")
        assertEquals(first.phrase, assertNotNull(DesktopAccount.load(secrets)).phrase)
    }

    @Test
    fun `restore accepts a valid phrase and reproduces the address`() {
        val original = assertNotNull(DesktopAccount.create(secrets))
        val phrase = original.phrase

        val other = DevSecretStore(root.resolve("second"))
        val result = DesktopAccount.restore(phrase, other)

        val restored = assertNotNull((result as? DesktopAccount.Restore.Restored)?.account)
        assertEquals(original.address, restored.address, "same phrase must give the same account")
    }

    /** A mistyped phrase derives a valid but DIFFERENT wallet, so the checksum has
     *  to be checked before anything is stored - otherwise the user just sees an
     *  empty account and no explanation. */
    @Test
    fun `restore rejects a phrase that fails its checksum`() {
        val broken = List(12) { "abandon" }   // valid words, invalid checksum
        val result = DesktopAccount.restore(broken, secrets)

        assertTrue(result is DesktopAccount.Restore.Invalid)
        assertTrue(DesktopAccount.readState(secrets) is SecretRead.Missing, "nothing may be stored")
    }

    @Test
    fun `restore refuses to overwrite an existing account`() {
        val existing = assertNotNull(DesktopAccount.create(secrets))
        val otherPhrase = Bip39.generate()

        val result = DesktopAccount.restore(otherPhrase, secrets)

        assertEquals(DesktopAccount.Restore.WouldOverwrite, result)
        assertEquals(existing.phrase, assertNotNull(DesktopAccount.load(secrets)).phrase)
    }

    @Test
    fun `wipe removes the account`() {
        DesktopAccount.create(secrets)
        DesktopAccount.wipe(secrets)

        assertFalse(DesktopAccount.exists(secrets))
        assertNull(DesktopAccount.load(secrets))
    }

    // MARK: - Fee wallet arithmetic

    @Test
    fun `balance turns lamports into messages left`() {
        val known = FeeWallet.Balance.Known(lamports = 1_060_000, messagesLeft = 100)

        assertEquals(100L, known.messagesLeft)
        assertTrue(known.isLow, "100 messages left should warn")
        assertFalse(known.isEmpty)
        assertEquals(0.00106, known.sol, 1e-9)
    }

    @Test
    fun `an empty wallet reads as empty, a full one is quiet`() {
        assertTrue(FeeWallet.Balance.Known(0, 0).isEmpty)
        assertFalse(FeeWallet.Balance.Known(0, 0).isLow, "empty is its own state, not 'low'")

        val plenty = FeeWallet.Balance.Known(1_000_000_000, 94_339)
        assertFalse(plenty.isLow)
        assertFalse(plenty.isEmpty)
    }
}
