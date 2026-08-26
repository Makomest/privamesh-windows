package org.privamesh.desktop.data

import org.privamesh.chain.Keypair
import org.privamesh.messaging.ChainMemo
import org.privamesh.messaging.ChainReader
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The end-to-end path, without a node.
 *
 * [InMemoryChain] stands in for Solana: submitting records a memo at its destination
 * address, scanning reads memos back. That is all the protocol asks of a chain,
 * so everything above it runs for real - X3DH, the ratchet, stealth addressing,
 * storage, and the fee check.
 *
 * These are the tests that would catch the desktop drifting away from the phones,
 * because both sides here run the same shared engine the iOS client is verified
 * against.
 */
class MessengerTest {

    private val rootA = createTempDirectory("privamesh-a")
    private val rootB = createTempDirectory("privamesh-b")
    private val storeA = DesktopStore(rootA)
    private val storeB = DesktopStore(rootB)
    private val chain = InMemoryChain()

    private lateinit var alice: DesktopAccount
    private lateinit var bob: DesktopAccount

    @AfterTest fun cleanup() {
        runCatching { storeA.close() }
        runCatching { storeB.close() }
        rootA.toFile().deleteRecursively()
        rootB.toFile().deleteRecursively()
    }

    /** Two desktops, each with its own phrase - the model this client ships with. */
    private fun pair(): Pair<DesktopMessenger, DesktopMessenger> {
        alice = requireNotNull(DesktopAccount.create(storeA.secrets))
        bob = requireNotNull(DesktopAccount.create(storeB.secrets))

        addContact(storeA, peer = bob, owner = alice.address)
        addContact(storeB, peer = alice, owner = bob.address)

        chain.fund(alice.address, 1_000_000)
        chain.fund(bob.address, 1_000_000)

        return DesktopMessenger(storeA, alice, chain, chain) to
            DesktopMessenger(storeB, bob, chain, chain)
    }

    @Test
    fun `a first message reaches the other desktop`() {
        val (aliceApp, bobApp) = pair()

        val sent = aliceApp.send(bob.address, "hey, does this thing work")
        assertTrue(sent is DesktopMessenger.SendResult.Sent, "send failed: $sent")

        assertEquals(1, bobApp.receive().stored, "the message did not arrive")

        val inbox = storeB.db.schemaQueries.messagesFor(alice.address).executeAsList()
        // Read through the vault: bodies are sealed on disk now, which is the
        // whole point of LocalVault.
        assertEquals("hey, does this thing work", storeB.vault.readBody(inbox.single().body))
        assertEquals(0L, inbox.single().isOutgoing)
        assertEquals(0L, inbox.single().isRead, "an arrival starts unread")
    }

    @Test
    fun `a reply comes back on the other stealth chain`() {
        val (aliceApp, bobApp) = pair()

        aliceApp.send(bob.address, "first")
        bobApp.receive()

        val replied = bobApp.send(alice.address, "second")
        assertTrue(replied is DesktopMessenger.SendResult.Sent, "reply failed: $replied")

        assertEquals(1, aliceApp.receive().stored)
        val received = storeA.db.schemaQueries.messagesFor(bob.address).executeAsList()
            .filter { it.isOutgoing == 0L }
        assertEquals("second", storeA.vault.readBody(received.single().body))
    }

    @Test
    fun `several messages arrive and keep their order`() {
        val (aliceApp, bobApp) = pair()

        listOf("one", "two", "three").forEach { aliceApp.send(bob.address, it) }

        assertEquals(3, bobApp.receive().stored)
        val bodies = storeB.db.schemaQueries.messagesFor(alice.address).executeAsList()
            .map { storeB.vault.readBody(it.body) }
        assertEquals(listOf("one", "two", "three"), bodies)
    }

    /** A poll returns the same transactions again; a re-scan must not duplicate. */
    @Test
    fun `scanning twice stores nothing new`() {
        val (aliceApp, bobApp) = pair()

        aliceApp.send(bob.address, "once")
        assertEquals(1, bobApp.receive().stored)
        assertEquals(0, bobApp.receive().stored, "a re-scan must not duplicate")
    }

    /** Catching up after being away is the normal case, not an edge case. */
    @Test
    fun `a desktop that was closed catches up on everything`() {
        val (aliceApp, bobApp) = pair()

        repeat(5) { aliceApp.send(bob.address, "while you were out $it") }

        assertEquals(5, bobApp.receive().stored)
    }

    /** The one failure a desktop user can act on, so it must be named, and nothing
     *  may be recorded as sent. */
    @Test
    fun `an empty fee wallet reports out of funds and stores nothing`() {
        val (aliceApp, _) = pair()
        chain.fund(alice.address, 0)

        val result = aliceApp.send(bob.address, "this cannot be paid for")

        assertEquals(DesktopMessenger.SendResult.OutOfFunds, result)
        assertTrue(
            storeA.db.schemaQueries.messagesFor(bob.address).executeAsList().isEmpty(),
            "a message that was never paid for must not appear as sent",
        )
    }

    @Test
    fun `sending to someone who is not a contact says exactly that`() {
        val (aliceApp, _) = pair()
        val result = aliceApp.send("NotAContactAddress", "hello?")
        assertTrue(result is DesktopMessenger.SendResult.NoSuchContact)
    }

    /** Ciphertext on the chain, never the words. */
    @Test
    fun `the plaintext never appears on chain`() {
        val (aliceApp, _) = pair()
        val secret = "meet me at the usual place"

        aliceApp.send(bob.address, secret)

        assertTrue(
            chain.everything().none { it.contains(secret) },
            "plaintext leaked into a memo",
        )
    }

    // MARK: - Helpers

    private fun addContact(store: DesktopStore, peer: DesktopAccount, owner: String) {
        store.db.schemaQueries.upsertContact(
            id = peer.address,
            displayName = "peer",
            prekeyBundleBase64 = peer.identity.prekeyBundle().base64Encoded,
            sessionData = null, myEphemeralKeyData = null, isSessionEstablished = 0L,
            stealthRoot = null, isInitiator = 0L, sendIndex = 0L, recvIndex = 0L, isSelf = 0L,
            profileData = null, ownerAddress = owner, myNote = "", isMuted = 0L,
            isFavourite = 0L, inCircle = 0L, isBlocked = 0L, isVerified = 0L, verifiedAt = null,
            knownIdentityKey = null, keyChangedAt = null, disappearSeconds = 0L,
            paymentAddress = "", consumedInitDigests = null,
            createdAt = System.currentTimeMillis(),
        )
    }

    /**
     * Solana, reduced to what the protocol actually uses: memos land at an address
     * and can be read back from it.
     */
}
