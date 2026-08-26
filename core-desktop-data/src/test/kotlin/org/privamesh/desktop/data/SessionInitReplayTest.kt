package org.privamesh.desktop.data

import org.privamesh.messaging.ChainMemo
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Replaying a session opener, end to end.
 *
 * Reported against the iOS client by Mudit (mudit.raj32@gmail.com) on 25 August
 * 2026; the same receive path is here and on Android.
 *
 * A session-init carries everything needed to derive the shared secret, so it
 * decrypts every time it is seen. Replay detection was the transaction signature,
 * and a copy of the same memo in a new transaction has a new signature - so an
 * old message reappeared as newly received from a trusted contact, with the
 * original identity key so nothing warned, and the reconstructed ratchet replaced
 * the live session.
 */
class SessionInitReplayTest {

    private val rootA = createTempDirectory("privamesh-replay-a")
    private val rootB = createTempDirectory("privamesh-replay-b")
    private val storeA = DesktopStore(rootA)
    private val storeB = DesktopStore(rootB)
    private val chain = InMemoryChain()

    @AfterTest fun cleanup() {
        runCatching { storeA.close() }
        runCatching { storeB.close() }
        rootA.toFile().deleteRecursively()
        rootB.toFile().deleteRecursively()
    }

    @Test
    fun `a copied opener is not accepted a second time`() {
        val alice = requireNotNull(DesktopAccount.create(storeA.secrets))
        val bob = requireNotNull(DesktopAccount.create(storeB.secrets))
        chain.fund(alice.address, 1_000_000)
        chain.fund(bob.address, 1_000_000)

        addContact(storeA, peer = bob, owner = alice.address)
        addContact(storeB, peer = alice, owner = bob.address)

        val aliceApp = DesktopMessenger(storeA, alice, chain, chain)
        val bobApp = DesktopMessenger(storeB, bob, chain, chain)

        // Alice opens the conversation, Bob receives it.
        assertTrue(aliceApp.send(bob.address, "meet me by the north entrance at seven")
            is DesktopMessenger.SendResult.Sent)
        assertEquals(1, bobApp.receive().stored)

        val afterFirst = storeB.db.schemaQueries.contactById(alice.address).executeAsOne()
        val messagesAfterFirst = storeB.db.schemaQueries.messagesFor(alice.address).executeAsList()
        assertEquals(1, messagesAfterFirst.size)

        // The attacker copies the public opener into their own transaction. Same
        // bytes, new signature, unrelated fee payer - which is all a replay is.
        val opener = chain.memosAt(bob.address, limit = 10).single()
        chain.injectMemo(bob.address, ChainMemo(signature = "replayed-tx", memo = opener.memo, blockTimeSeconds = 9_999_999))

        val summary = bobApp.receive()

        assertEquals(0, summary.stored, "the replayed opener was stored as a new message")
        val messages = storeB.db.schemaQueries.messagesFor(alice.address).executeAsList()
        assertEquals(1, messages.size, "the old message appeared twice")

        // And the live session is untouched: accepting the replay would roll the
        // ratchet back, which is what stops later genuine messages decrypting.
        //
        // Compared after opening, not as stored bytes: every seal uses a fresh
        // nonce, so identical state is identical only once decrypted.
        val afterReplay = storeB.db.schemaQueries.contactById(alice.address).executeAsOne()
        assertContentEquals(
            afterFirst.sessionData?.let { storeB.vault.open(it) },
            afterReplay.sessionData?.let { storeB.vault.open(it) },
            "the ratchet was replaced",
        )
        assertContentEquals(
            afterFirst.stealthRoot?.let { storeB.vault.open(it) },
            afterReplay.stealthRoot?.let { storeB.vault.open(it) },
        )
    }

    /** The conversation still works afterwards, which is the other half of the fix. */
    @Test
    fun `a genuine later message still arrives after a replay attempt`() {
        val alice = requireNotNull(DesktopAccount.create(storeA.secrets))
        val bob = requireNotNull(DesktopAccount.create(storeB.secrets))
        chain.fund(alice.address, 1_000_000)
        chain.fund(bob.address, 1_000_000)

        addContact(storeA, peer = bob, owner = alice.address)
        addContact(storeB, peer = alice, owner = bob.address)

        val aliceApp = DesktopMessenger(storeA, alice, chain, chain)
        val bobApp = DesktopMessenger(storeB, bob, chain, chain)

        aliceApp.send(bob.address, "first")
        bobApp.receive()

        val opener = chain.memosAt(bob.address, limit = 10).single()
        chain.injectMemo(bob.address, ChainMemo("replayed-tx", opener.memo, 9_999_999))
        bobApp.receive()

        aliceApp.send(bob.address, "second")
        assertEquals(1, bobApp.receive().stored, "the replay broke the live session")

        val bodies = storeB.db.schemaQueries.messagesFor(alice.address).executeAsList()
            .map { storeB.vault.readBody(it.body) }
        assertEquals(listOf("first", "second"), bodies)
    }

    private fun addContact(store: DesktopStore, peer: DesktopAccount, owner: String) {
        store.db.schemaQueries.upsertContact(
            id = peer.address,
            displayName = peer.address.take(8),
            prekeyBundleBase64 = peer.identity.prekeyBundle().base64Encoded,
            sessionData = null, myEphemeralKeyData = null, isSessionEstablished = 0L,
            stealthRoot = null, isInitiator = 0L, sendIndex = 0L, recvIndex = 0L,
            isSelf = 0L, profileData = null, ownerAddress = owner,
            myNote = "", isMuted = 0L, isFavourite = 0L, inCircle = 0L, isBlocked = 0L,
            isVerified = 0L, verifiedAt = null, knownIdentityKey = null,
            keyChangedAt = null, disappearSeconds = 0L, paymentAddress = "",
            consumedInitDigests = null,
            createdAt = System.currentTimeMillis(),
        )
    }
}
