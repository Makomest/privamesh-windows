package org.privamesh.desktop

import org.privamesh.desktop.data.DesktopAccount
import org.privamesh.desktop.data.DesktopStore
import org.privamesh.desktop.data.InMemoryChain
import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The duress code: a second passcode that destroys the account instead of
 * opening it.
 *
 * The test that matters is the last one. Everything else here is behaviour; that
 * one is the promise - after the code is entered there is nothing left on disk,
 * because someone entered it with a person standing over their shoulder.
 */
class DuressTest {

    private fun freshStore(): Pair<DesktopStore, DesktopAccount> {
        val store = DesktopStore(createTempDirectory("privamesh-duress"))
        val account = requireNotNull(DesktopAccount.create(store.secrets))
        return store to account
    }

    private fun appOver(store: DesktopStore, chain: InMemoryChain): AppState =
        AppState(store, testScope(), chain, noUpdateCheck())

    @Test
    fun `it cannot be set without a passcode`() {
        val state = readyState()
        assertFalse(state.setDuressPasscode("9999", "1234"))
        assertFalse(state.isDuressSet)
        assertEquals("Set a passcode first.", state.notice)
    }

    @Test
    fun `it cannot be the passcode itself`() {
        val state = readyState()
        assertTrue(state.setPasscode("1234"))

        assertFalse(state.setDuressPasscode("1234", "1234"))
        assertFalse(state.isDuressSet)
    }

    @Test
    fun `setting it needs the current passcode`() {
        val state = readyState()
        assertTrue(state.setPasscode("1234"))

        assertFalse(state.setDuressPasscode("9999", "0000"))
        assertFalse(state.isDuressSet)

        assertTrue(state.setDuressPasscode("9999", "1234"))
        assertTrue(state.isDuressSet)
    }

    /** Four digits, as asked for. Three is not a code. */
    @Test
    fun `four digits is the floor for both codes`() {
        val state = readyState()
        assertFalse(state.setPasscode("123"))
        assertTrue(state.setPasscode("1234"))
        assertFalse(state.setDuressPasscode("999", "1234"))
        assertTrue(state.setDuressPasscode("9999", "1234"))
    }

    @Test
    fun `the normal passcode still just unlocks`() {
        val (store, account) = freshStore()
        val chain = InMemoryChain().also { it.fund(account.address, 1_000_000) }
        appOver(store, chain).also {
            it.setPasscode("1234")
            it.setDuressPasscode("9999", "1234")
        }

        val reopened = appOver(store, chain)
        reopened.start()
        waitFor("the lock screen") { reopened.screen is AppState.Screen.Locked }

        reopened.unlock("1234")
        waitFor("the unlock") { reopened.screen is AppState.Screen.Main }
        assertEquals(account.address, reopened.account?.address)
    }

    /**
     * The promise, checked against the filesystem.
     *
     * Not "the app forgot" - the directory itself has to be gone. A wipe that
     * leaves a SQLite file behind leaves the messages behind: deleted rows sit in
     * free pages until something overwrites them.
     */
    @Test
    fun `the duress code erases the account from the disk`() {
        val (store, account) = freshStore()
        val root = store.root
        val chain = InMemoryChain().also { it.fund(account.address, 1_000_000) }

        appOver(store, chain).also {
            it.setPasscode("1234")
            it.setDuressPasscode("9999", "1234")
        }

        // Put something in the store worth destroying.
        val peer = peerAccount()
        val running = appOver(store, chain)
        running.start()
        waitFor("the lock screen") { running.screen is AppState.Screen.Locked }
        running.unlock("1234")
        waitFor("the unlock") { running.screen is AppState.Screen.Main }
        running.addContact(
            requireNotNull(
                org.privamesh.crypto.InviteLink.url(
                    org.privamesh.crypto.ContactCard(
                        address = peer.address,
                        bundle = peer.identity.prekeyBundle().base64Encoded,
                    ),
                ),
            ),
        )
        waitFor("the contact") { running.contacts.isNotEmpty() }
        assertTrue(Files.exists(root.resolve("privamesh.db")))

        // Reopen, and enter the other code.
        val reopened = appOver(store, chain)
        reopened.start()
        waitFor("the lock screen") { reopened.screen is AppState.Screen.Locked }
        reopened.unlock("9999")

        // What is left has to look like a fresh install, with no hint of a wipe.
        waitFor("the wipe") { reopened.screen is AppState.Screen.Welcome }
        assertNull(reopened.account)
        assertTrue(reopened.contacts.isEmpty())
        assertNull(reopened.notice, "a notice would announce that something happened")
        assertNull(reopened.lockNotice)

        assertFalse(Files.exists(root), "the account directory survived: $root")
        assertNull(DesktopAccount.load(DesktopStore(root).secrets), "the phrase is still readable")
    }
}
