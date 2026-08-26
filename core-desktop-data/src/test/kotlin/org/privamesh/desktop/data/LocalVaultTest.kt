package org.privamesh.desktop.data

import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * What the database file gives up to anyone who opens it.
 *
 * Found while auditing the desktop against the iOS client: iOS has sealed its
 * ratchet state since SessionVault, while this side wrote message text and
 * ratchet state into ordinary SQLite in %APPDATA%. DPAPI covered the account
 * keys sitting next to it and nothing else, so any process running as this user,
 * or anyone who copied the file, had the conversations.
 */
class LocalVaultTest {

    private val root = createTempDirectory("privamesh-vault")
    private val store = DesktopStore(root)

    @AfterTest fun cleanup() {
        runCatching { store.close() }
        root.toFile().deleteRecursively()
    }

    @Test
    fun `sealed data round trips`() {
        val vault = store.vault
        val plain = "meet me by the north entrance at seven".toByteArray()

        val sealed = vault.seal(plain)
        assertTrue(vault.isSealed(sealed))
        assertFalse(sealed.contentEquals(plain))
        assertContentEquals(plain, vault.open(sealed))
    }

    /** Two seals of one message differ, or the ciphertext leaks repetition. */
    @Test
    fun `the same text seals differently every time`() {
        val vault = store.vault
        val first = vault.sealText("yes")
        val second = vault.sealText("yes")

        assertFalse(first.contentEquals(second), "a fixed nonce would show repeated messages")
        assertEquals("yes", vault.openText(first))
        assertEquals("yes", vault.openText(second))
    }

    /** Anything written before this existed still has to open. */
    @Test
    fun `plain values written by an older build are still readable`() {
        val vault = store.vault
        val legacyJson = """{"rootKey":"abc"}""".toByteArray()

        assertFalse(vault.isSealed(legacyJson))
        assertContentEquals(legacyJson, vault.open(legacyJson))
        assertEquals("plain body", vault.readBody("plain body"))
    }

    /**
     * The promise, checked against the file.
     *
     * A message goes in through the same path the app uses, then the database is
     * read as bytes. Neither the text nor the ratchet may be in there.
     */
    @Test
    fun `no message text or ratchet state is readable in the database file`() {
        val account = requireNotNull(DesktopAccount.create(store.secrets))
        val peer = DesktopAccount.create(SecretStores.forThisPlatform(root.resolve("peer")))
            ?: error("could not make a peer")
        val chain = InMemoryChain().also { it.fund(account.address, 1_000_000) }

        store.db.schemaQueries.upsertContact(
            id = peer.address,
            displayName = "Peer",
            prekeyBundleBase64 = peer.identity.prekeyBundle().base64Encoded,
            sessionData = null, myEphemeralKeyData = null, isSessionEstablished = 0L,
            stealthRoot = null, isInitiator = 0L, sendIndex = 0L, recvIndex = 0L,
            isSelf = 0L, profileData = null, ownerAddress = account.address,
            myNote = "", isMuted = 0L, isFavourite = 0L, inCircle = 0L, isBlocked = 0L,
            isVerified = 0L, verifiedAt = null, knownIdentityKey = null,
            keyChangedAt = null, disappearSeconds = 0L, paymentAddress = "",
            consumedInitDigests = null,
            createdAt = System.currentTimeMillis(),
        )

        val secret = "the sentence that must not be in the file"
        val messenger = DesktopMessenger(store, account, chain, chain)
        assertTrue(messenger.send(peer.address, secret) is DesktopMessenger.SendResult.Sent)

        // Close so everything is flushed out of the write-ahead log.
        store.close()

        val bytes = root.resolve("privamesh.db").toFile().readBytes()
        assertFalse(bytes.containsText(secret), "the message text is in the database file")
        // The ratchet is not merely a record of the conversation: it decrypts what
        // comes next on that chain.
        assertFalse(bytes.containsText("rootKey"), "ratchet state is in the database file in the clear")
        assertFalse(bytes.containsText("chainKey"), "ratchet state is in the database file in the clear")
    }

    private fun ByteArray.containsText(needle: String): Boolean {
        val target = needle.toByteArray(Charsets.UTF_8)
        if (target.isEmpty() || target.size > size) return false
        outer@ for (start in 0..size - target.size) {
            for (offset in target.indices) {
                if (this[start + offset] != target[offset]) continue@outer
            }
            return true
        }
        return false
    }
}
