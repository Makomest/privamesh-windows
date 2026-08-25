package org.privamesh.desktop

import org.privamesh.desktop.data.AutoLock
import org.privamesh.desktop.data.DesktopAccount
import org.privamesh.desktop.data.DesktopStore
import org.privamesh.desktop.data.InMemoryChain
import java.util.prefs.Preferences
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Locking the window: by hand, and after a spell of no input.
 *
 * The point of both is the same and it is not the passcode prompt - it is that
 * nothing readable is left on the screen. A desktop gets walked away from in a
 * way a phone does not.
 */
class LockingTest {

    private fun scratchPrefs(): Preferences =
        Preferences.userRoot().node("org/privamesh/desktop/test-${System.nanoTime()}")

    // MARK: - The setting

    @Test
    fun `auto lock defaults to a real interval, not off`() {
        val autoLock = AutoLock(scratchPrefs())
        // A default of "never" means the people who most need this never find it.
        assertEquals(AutoLock.After.FIVE, autoLock.after)
        assertTrue(autoLock.isEnabled)
    }

    @Test
    fun `the chosen interval is remembered`() {
        val prefs = scratchPrefs()
        AutoLock(prefs).after = AutoLock.After.FIFTEEN
        assertEquals(AutoLock.After.FIFTEEN, AutoLock(prefs).after)
    }

    @Test
    fun `it fires only once the idle time is past`() {
        val autoLock = AutoLock(scratchPrefs()).apply { after = AutoLock.After.ONE }

        assertFalse(autoLock.shouldLock(30_000))
        assertTrue(autoLock.shouldLock(60_000))
        assertTrue(autoLock.shouldLock(600_000))
    }

    @Test
    fun `never means never, however long the machine sits`() {
        val autoLock = AutoLock(scratchPrefs()).apply { after = AutoLock.After.NEVER }

        assertFalse(autoLock.isEnabled)
        assertFalse(autoLock.shouldLock(Long.MAX_VALUE))
    }

    // MARK: - Locking the window

    /**
     * Locking has to clear the screen, not just cover it.
     *
     * A lock screen with the conversation list still loaded behind it protects
     * nothing the moment anything goes wrong with the overlay.
     */
    @Test
    fun `locking clears the account and everything on screen`() {
        val store = DesktopStore(createTempDirectory("privamesh-lock"))
        val account = requireNotNull(DesktopAccount.create(store.secrets))
        val chain = InMemoryChain().also { it.fund(account.address, 1_000_000) }

        val app = AppState(store, testScope(), chain, noUpdateCheck())
        app.start()
        waitFor("the app to open") { app.screen is AppState.Screen.Main }
        assertTrue(app.setPasscode("1234"))

        val peer = peerAccount()
        app.addContact(
            requireNotNull(
                org.privamesh.crypto.InviteLink.url(
                    org.privamesh.crypto.ContactCard(
                        address = peer.address,
                        bundle = peer.identity.prekeyBundle().base64Encoded,
                    ),
                ),
            ),
        )
        waitFor("a contact to show") { app.contacts.isNotEmpty() }

        app.lock()

        assertTrue(app.screen is AppState.Screen.Locked)
        assertNull(app.account, "the account must not stay loaded behind the lock screen")
        assertTrue(app.contacts.isEmpty(), "the conversation list is what someone would read")
        assertTrue(app.messages.isEmpty())
        assertNull(app.selectedContactId)

        // And the passcode still gets back in.
        app.unlock("1234")
        waitFor("the unlock") { app.screen is AppState.Screen.Main }
        waitFor("the contacts to come back") { app.contacts.isNotEmpty() }
    }

    /**
     * With no passcode, locking is refused rather than done.
     *
     * A lock screen nobody can pass is not security, it is a lost account.
     */
    @Test
    fun `locking without a passcode is refused and explained`() {
        val app = readyState()
        assertFalse(app.canLock)

        app.lock()

        assertTrue(app.screen is AppState.Screen.Main)
        assertEquals("Set a passcode first, or there is nothing to unlock with.", app.notice)
    }

    @Test
    fun `the lock button appears only once a passcode exists`() {
        val app = readyState()
        assertFalse(app.canLock)

        assertTrue(app.setPasscode("1234"))
        assertTrue(app.canLock)

        app.lock()
        // Nothing to lock while already locked.
        assertFalse(app.canLock)
    }

    /** The duress code works from a hand-locked window too, not just a fresh start. */
    @Test
    fun `the duress code still wipes after locking by hand`() {
        val store = DesktopStore(createTempDirectory("privamesh-lock-duress"))
        val account = requireNotNull(DesktopAccount.create(store.secrets))
        val chain = InMemoryChain().also { it.fund(account.address, 1_000_000) }

        val app = AppState(store, testScope(), chain, noUpdateCheck())
        app.start()
        waitFor("the app to open") { app.screen is AppState.Screen.Main }
        assertTrue(app.setPasscode("1234"))
        assertTrue(app.setDuressPasscode("9999", "1234"))

        app.lock()
        app.unlock("9999")

        waitFor("the wipe") { app.screen is AppState.Screen.Welcome }
        // The directory comes back empty, because the window keeps using this
        // store for whatever happens next. The account is what must be gone.
        assertNull(DesktopAccount.load(store.secrets), "the phrase survived the wipe")
    }
}
