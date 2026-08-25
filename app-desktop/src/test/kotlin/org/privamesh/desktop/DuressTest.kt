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
        running.send("the sentence that must not survive")
        waitFor("the message") { running.messages.isNotEmpty() }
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

        // The directory itself comes back, empty, because the window keeps using
        // this store for whatever the user does next. What must not come back is
        // anything that was in it.
        assertNull(DesktopAccount.load(store.secrets), "the phrase is still readable")
        assertTrue(
            store.db.schemaQueries.contactsForOwner(account.address).executeAsList().isEmpty(),
            "the contacts survived the wipe",
        )

        val needle = "the sentence that must not survive".toByteArray()
        val survivors = root.toFile().walkTopDown()
            .filter { it.isFile }
            .filter { file -> runCatching { file.readBytes().containsSequence(needle) }.getOrDefault(false) }
            .map { it.path }
            .toList()
        assertTrue(survivors.isEmpty(), "a message survived in: $survivors")
    }

    // MARK: - Cooldown

    /**
     * Guessing gets slower, and the lock screen says by how much.
     *
     * The count is what the UI puts in front of someone waiting. A box that
     * silently ignores what is typed reads as a broken app, and they have no way
     * to tell five seconds from five minutes.
     */
    @Test
    fun `repeated wrong codes start a visible cooldown`() {
        val (store, account) = freshStore()
        val chain = InMemoryChain().also { it.fund(account.address, 1_000_000) }
        appOver(store, chain).also { it.setPasscode("1234") }

        val app = appOver(store, chain)
        app.start()
        waitFor("the lock screen") { app.screen is AppState.Screen.Locked }

        // Spaced out, because each attempt is dispatched rather than run inline.
        // Two overlapping guesses count as two failures, and this test would then
        // be measuring its own race instead of the throttle.
        repeat(7) {
            app.unlock("0000")
            Thread.sleep(120)
        }

        waitFor("the cooldown") { app.lockoutSecondsLeft > 0 }
        assertTrue(app.screen is AppState.Screen.Locked)

        // While it is counting down, even the right passcode is not looked at:
        // that is what makes offline guessing expensive.
        app.unlock("1234")
        Thread.sleep(300)
        assertTrue(app.screen is AppState.Screen.Locked, "the cooldown must hold")
        assertTrue(app.lockoutSecondsLeft > 0, "the wait must still be running")
    }

    /** The cooldown is stored, so closing the app does not shorten it. */
    @Test
    fun `the cooldown survives a restart`() {
        val (store, account) = freshStore()
        val chain = InMemoryChain().also { it.fund(account.address, 1_000_000) }
        appOver(store, chain).also { it.setPasscode("1234") }

        val first = appOver(store, chain)
        first.start()
        waitFor("the lock screen") { first.screen is AppState.Screen.Locked }
        repeat(7) { first.unlock("0000"); Thread.sleep(60) }
        waitFor("the cooldown") { first.lockoutSecondsLeft > 0 }

        val reopened = appOver(store, chain)
        reopened.start()
        waitFor("the lock screen again") { reopened.screen is AppState.Screen.Locked }
        waitFor("the cooldown to still be there") { reopened.lockoutSecondsLeft > 0 }
    }

    /**
     * The duress code is not a way around the cooldown either.
     *
     * If it were, someone could hammer the lock screen and then wipe - and more
     * to the point, an attacker who guessed wrong five times could not be handed
     * a shortcut the real owner does not have.
     */
    @Test
    fun `the cooldown applies to the duress code too`() {
        val (store, account) = freshStore()
        val chain = InMemoryChain().also { it.fund(account.address, 1_000_000) }
        appOver(store, chain).also {
            it.setPasscode("1234")
            it.setDuressPasscode("9999", "1234")
        }

        val app = appOver(store, chain)
        app.start()
        waitFor("the lock screen") { app.screen is AppState.Screen.Locked }
        repeat(7) { app.unlock("0000"); Thread.sleep(60) }
        waitFor("the cooldown") { app.lockoutSecondsLeft > 0 }

        app.unlock("9999")
        Thread.sleep(250)
        assertTrue(app.screen is AppState.Screen.Locked, "the wipe must not run during a cooldown")
        assertTrue(java.nio.file.Files.exists(store.root), "nothing should have been erased")
    }

    /**
     * Mistyping inside settings must not lock the app.
     *
     * The throttle exists to make guessing expensive at the lock screen. Applying
     * it to the "confirm it is you" field in settings means someone who fumbles
     * their own passcode a few times, while already inside the app, is locked out
     * of their account for an hour.
     */
    @Test
    fun `wrong passcodes in settings do not start a cooldown`() {
        val state = readyState()
        assertTrue(state.setPasscode("1234"))

        repeat(8) {
            assertFalse(state.setPasscode("5678", current = "0000"))
            assertFalse(state.setDuressPasscode("9999", "0000"))
        }

        // Nothing was counted, so the lock screen still opens on the first try.
        state.lock()
        waitFor("locked") { state.screen is AppState.Screen.Locked }
        assertEquals(0L, state.lockoutSecondsLeft, "settings mistakes started a cooldown")

        state.unlock("1234")
        waitFor("unlocked") { state.screen is AppState.Screen.Main }
    }

    /**
     * The duress code is not a passcode, so it cannot authorise settings changes.
     *
     * Otherwise it would unlock the very screen where it can be removed.
     */
    @Test
    fun `the duress code cannot confirm changes in settings`() {
        val state = readyState()
        assertTrue(state.setPasscode("1234"))
        assertTrue(state.setDuressPasscode("9999", "1234"))

        assertFalse(state.setPasscode("5678", current = "9999"))
        assertFalse(state.removePasscode("9999"))
        assertFalse(state.removeDuressPasscode("9999"))

        assertTrue(state.isPasscodeSet)
        assertTrue(state.isDuressSet)
    }
}

/** Naive substring search over bytes: enough for a "did this text survive" check. */
private fun ByteArray.containsSequence(needle: ByteArray): Boolean {
    if (needle.isEmpty() || needle.size > size) return false
    outer@ for (start in 0..size - needle.size) {
        for (offset in needle.indices) {
            if (this[start + offset] != needle[offset]) continue@outer
        }
        return true
    }
    return false
}
