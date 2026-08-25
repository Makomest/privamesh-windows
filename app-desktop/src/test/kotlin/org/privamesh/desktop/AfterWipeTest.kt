package org.privamesh.desktop

import org.privamesh.desktop.data.DesktopAccount
import org.privamesh.desktop.data.DesktopStore
import org.privamesh.desktop.data.InMemoryChain
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * What the app can still do after a duress wipe.
 *
 * The wipe closes the SQLite driver and deletes the directory. Everything the
 * window does afterwards - creating an account, restoring one, adding a contact -
 * goes through that same store, so if it is not usable again the app is a dead
 * window that looks like a fresh install.
 */
class AfterWipeTest {

    @Test
    fun `an account can be created again on the same window`() {
        val store = DesktopStore(createTempDirectory("privamesh-after-wipe"))
        val account = requireNotNull(DesktopAccount.create(store.secrets))
        val chain = InMemoryChain().also { it.fund(account.address, 1_000_000) }

        val app = AppState(store, testScope(), chain, noUpdateCheck())
        app.start()
        waitFor("the app to open") { app.screen is AppState.Screen.Main }
        app.setPasscode("1234")
        app.setDuressPasscode("9999", "1234")

        app.lock()
        app.unlock("9999")
        waitFor("the wipe") { app.screen is AppState.Screen.Welcome }

        // This is what someone does next: start over.
        app.createAccount()
        waitFor("a new phrase") { app.screen is AppState.Screen.ShowPhrase }
        app.phraseAcknowledged()
        waitFor("the new account") { app.screen is AppState.Screen.Main }

        assertTrue(app.contacts.isEmpty())

        // And it has to be a genuinely new identity, not the wiped one.
        assertTrue(app.account != null)
        assertTrue(
            app.account?.address != account.address,
            "the wiped account came back: the new one has the same address",
        )
    }

    @Test
    fun `a contact can be added after the wipe`() {
        val store = DesktopStore(createTempDirectory("privamesh-after-wipe-2"))
        val account = requireNotNull(DesktopAccount.create(store.secrets))
        val chain = InMemoryChain().also { it.fund(account.address, 1_000_000) }

        val app = AppState(store, testScope(), chain, noUpdateCheck())
        app.start()
        waitFor("the app to open") { app.screen is AppState.Screen.Main }
        app.setPasscode("1234")
        app.setDuressPasscode("9999", "1234")
        app.lock()
        app.unlock("9999")
        waitFor("the wipe") { app.screen is AppState.Screen.Welcome }

        app.createAccount()
        waitFor("a new phrase") { app.screen is AppState.Screen.ShowPhrase }
        app.phraseAcknowledged()
        waitFor("the new account") { app.screen is AppState.Screen.Main }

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

        waitFor("the contact") { app.contacts.isNotEmpty() }
        assertEquals(peer.address, app.contacts.single().id)
    }
}
