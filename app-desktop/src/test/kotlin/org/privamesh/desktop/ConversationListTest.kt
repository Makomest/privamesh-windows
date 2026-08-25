package org.privamesh.desktop

import org.privamesh.crypto.ContactCard
import org.privamesh.crypto.InviteLink
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The conversation list: last line, time, unread count.
 *
 * The first case here is the one that crashed. A contact with no messages yet
 * makes every "last message" column null, and SQLDelight types a scalar subquery
 * as non-null - so adding a contact threw while mapping the row, and the only
 * symptom was that adding someone silently did nothing.
 */
class ConversationListTest {

    private fun AppState.addPeer(peer: org.privamesh.desktop.data.DesktopAccount) {
        addContact(
            requireNotNull(
                InviteLink.url(
                    ContactCard(
                        address = peer.address,
                        bundle = peer.identity.prekeyBundle().base64Encoded,
                    ),
                ),
            ),
        )
    }

    @Test
    fun `a contact with no messages still appears`() {
        val state = readyState()
        state.addPeer(peerAccount())

        waitFor("the contact") { state.contacts.isNotEmpty() }

        val summary = state.summaries[state.contacts.single().id]
        assertNotNull(summary, "every contact needs a summary, even an empty one")
        assertEquals("", summary.preview)
        assertNull(summary.at)
        assertEquals(0L, summary.unread)
    }

    @Test
    fun `the last line and its direction are recorded`() {
        val chain = org.privamesh.desktop.data.InMemoryChain()
        val state = readyState(chain)
        state.addPeer(peerAccount())
        waitFor("the contact") { state.contacts.isNotEmpty() }

        state.send("hey, does this thing work")
        waitFor("the message") { state.summaries.values.any { it.preview.isNotBlank() } }

        val summary = requireNotNull(state.summaries[state.contacts.single().id])
        assertEquals("hey, does this thing work", summary.preview)
        assertTrue(summary.outgoing, "the list has to say which way the last line went")
        assertNotNull(summary.at)
    }

    /** Two contacts, one conversation: the other must not borrow its preview. */
    @Test
    fun `each conversation keeps its own last line`() {
        val state = readyState()
        val talkative = peerAccount()
        val silent = peerAccount()

        state.addPeer(talkative)
        waitFor("the first contact") { state.contacts.isNotEmpty() }
        state.addPeer(silent)
        waitFor("both contacts") { state.contacts.size == 2 }

        state.select(talkative.address)
        state.send("only here")
        waitFor("the message") { state.summaries[talkative.address]?.preview?.isNotBlank() == true }

        assertEquals("only here", state.summaries[talkative.address]?.preview)
        assertEquals("", state.summaries[silent.address]?.preview)
    }

    /**
     * Adding the same person twice must not throw the conversation away.
     *
     * People re-scan a QR or paste a link again for all sorts of reasons. The
     * contact row holds the ratchet state, so overwriting it resets the session:
     * messages stop decrypting on one side, and nothing says why.
     */
    @Test
    fun `adding the same contact again keeps the session`() {
        val chain = org.privamesh.desktop.data.InMemoryChain()
        val state = readyState(chain)
        val peer = peerAccount()

        state.addPeer(peer)
        waitFor("the contact") { state.contacts.isNotEmpty() }
        state.send("first")
        waitFor("the message") { state.messages.isNotEmpty() }

        val before = requireNotNull(state.contacts.single())
        assertTrue(before.isSessionEstablished != 0L, "this test needs a live session")

        // The same link, a second time.
        state.addPeer(peer)
        Thread.sleep(200)

        val after = state.contacts.single()
        assertEquals(1, state.contacts.size, "the contact was duplicated")
        assertTrue(after.isSessionEstablished != 0L, "re-adding wiped the session")
        assertContentEquals(before.sessionData, after.sessionData, "the ratchet state was reset")
        assertContentEquals(before.stealthRoot, after.stealthRoot)

        // And the conversation is still there.
        state.select(peer.address)
        waitFor("the messages") { state.messages.isNotEmpty() }
    }
}
