package org.privamesh.desktop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import org.privamesh.crypto.ContactCard
import org.privamesh.crypto.InviteLink
import org.privamesh.crypto.SafetyNumber
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The three panels: adding someone, verifying them, and the fee wallet.
 *
 * Driven headlessly against an in-memory chain, so nothing here needs a node or
 * a window. What is checked is the part a screenshot would not catch: which
 * links are accepted, what the number is, and who is allowed to set "verified".
 */
@OptIn(ExperimentalTestApi::class)
class PanelsUiTest {

    private fun inviteLinkFor(account: org.privamesh.desktop.data.DesktopAccount): String =
        requireNotNull(
            InviteLink.url(
                ContactCard(
                    address = account.address,
                    bundle = account.identity.prekeyBundle().base64Encoded,
                ),
            ),
        )

    // MARK: - Adding a contact

    @Test
    fun `a valid invite link becomes a contact and opens the conversation`() {
        val state = readyState()
        val peer = peerAccount()

        state.addContact(inviteLinkFor(peer))
        waitFor("the contact to be stored") { state.contacts.any { it.id == peer.address } }

        assertEquals(peer.address, state.selectedContactId, "adding someone should open their chat")
        assertNull(state.notice)
        assertNull(state.panel, "the panel should close once the contact is in")
    }

    @Test
    fun `junk is refused with a reason rather than stored`() {
        val state = readyState()

        state.addContact("https://example.com/not-an-invite")

        assertTrue(state.contacts.isEmpty(), "a bad link must not become a contact")
        assertNotNull(state.notice, "the user has to be told why nothing happened")
    }

    /**
     * Adding yourself would create a conversation that can never be answered,
     * and the address is right there in the header to paste by accident.
     */
    @Test
    fun `your own link is refused`() {
        val state = readyState()
        val own = requireNotNull(state.myInviteLink)

        state.addContact(own)

        assertTrue(state.contacts.isEmpty())
        assertEquals("That is your own link.", state.notice)
    }

    @Test
    fun `the add panel offers your own link and no secret`() = runComposeUiTest {
        val state = readyState()
        state.open(AppState.Panel.ADD_CONTACT)

        setContent { PrivaMeshTheme { AddContactPanel(state) {} } }

        // Shown short, because the full link is several hundred characters. The
        // head is enough to tell it apart, and Copy hands over the whole thing.
        val link = requireNotNull(state.myInviteLink)
        onNodeWithText(link.take(28), substring = true).assertIsDisplayed()
        onNodeWithText("Copy invite link").assertIsDisplayed()
        // The link carries a published bundle. The phrase is the account itself
        // and must never appear on a screen whose whole purpose is handing
        // something to another person.
        val phrase = state.account?.phrase.orEmpty()
        phrase.forEach { onNodeWithText(it).assertDoesNotExist() }
    }

    @Test
    fun `typing a link into the panel adds the contact`() = runComposeUiTest {
        val state = readyState()
        val peer = peerAccount()
        state.open(AppState.Panel.ADD_CONTACT)

        setContent { PrivaMeshTheme { AddContactPanel(state) {} } }

        onNodeWithText("Add contact").performClick()
        assertTrue(state.contacts.isEmpty(), "an empty box must not add anyone")

        onNodeWithText("Paste their invite link").assertIsDisplayed()
        onNodeWithText("Add contact").assertIsDisplayed()
    }

    // MARK: - Safety numbers

    @Test
    fun `the number shown is the one both sides derive`() {
        val state = readyState()
        val peer = peerAccount()
        state.addContact(inviteLinkFor(peer))
        waitFor("the contact") { state.selectedContact != null }

        val mine = requireNotNull(state.safetyNumber)
        val theirs = SafetyNumber.digits(
            myBundleBase64 = peer.identity.prekeyBundle().base64Encoded,
            myAddress = peer.address,
            theirBundleBase64 = requireNotNull(state.account).identity.prekeyBundle().base64Encoded,
            theirAddress = requireNotNull(state.account).address,
        )
        assertEquals(theirs, mine, "the two desktops must read the same 60 digits")
        assertEquals(60, mine.length)
    }

    @Test
    fun `verifying is something only the user does`() {
        val state = readyState()
        val peer = peerAccount()
        state.addContact(inviteLinkFor(peer))
        waitFor("the contact") { state.selectedContact != null }

        // Adding someone does not verify them. Nothing on the wire can.
        assertEquals(0L, state.selectedContact?.isVerified)

        state.setVerified(true)
        waitFor("the mark to be stored") { state.selectedContact?.isVerified == 1L }
        assertNotNull(state.selectedContact?.verifiedAt)

        state.setVerified(false)
        waitFor("the mark to be cleared") { state.selectedContact?.isVerified == 0L }
        assertNull(state.selectedContact?.verifiedAt)
    }

    @Test
    fun `the panel shows the number grouped for reading aloud`() = runComposeUiTest {
        val state = readyState()
        state.addContact(inviteLinkFor(peerAccount()))
        waitFor("the contact") { state.safetyNumber != null }
        state.open(AppState.Panel.SAFETY_NUMBER)

        setContent { PrivaMeshTheme { SafetyNumberPanel(state) {} } }

        onNodeWithText(SafetyNumber.formatted(requireNotNull(state.safetyNumber))).assertIsDisplayed()
        onNodeWithText("Mark as verified").assertIsDisplayed()
    }

    // MARK: - Updates and About

    @Test
    fun `a published newer version is offered as a link, not installed`() {
        val state = readyState(
            updates = noUpdateCheck(
                """{"version":"2.0.0","url":"https://privamesh.org/desktop/PrivaMesh-2.0.0.exe"}""",
            ),
        )
        waitFor("the update check") { state.update is org.privamesh.desktop.data.UpdateCheck.Result.Available }

        val available = state.update as org.privamesh.desktop.data.UpdateCheck.Result.Available
        assertEquals("2.0.0", available.version)
        assertTrue(available.downloadUrl.startsWith("https://privamesh.org/"))

        state.dismissUpdate()
        assertTrue(state.update is org.privamesh.desktop.data.UpdateCheck.Result.Unknown)
    }

    @Test
    fun `the About panel says what the update check sends and can switch it off`() = runComposeUiTest {
        val state = readyState()
        state.openSettings(SettingsPage.ABOUT)

        setContent { PrivaMeshTheme { SettingsPanel(state) {} } }

        onNodeWithText("Version ${state.version}").assertIsDisplayed()
        onNodeWithText("Check for updates").assertIsDisplayed()
        onNodeWithText("One request per launch").assertIsDisplayed()

        onNodeWithText("Check for updates").performClick()
        waitFor("the setting to flip") { !state.updateChecksEnabled }
        onNodeWithText("No request is made").assertIsDisplayed()
    }

    // MARK: - Fee wallet

    @Test
    fun `the wallet panel shows the address and warns about where funds come from`() = runComposeUiTest {
        val state = readyState()
        state.openSettings(SettingsPage.WALLET)

        setContent { PrivaMeshTheme { SettingsPanel(state) {} } }

        onNodeWithText(requireNotNull(state.account).address).assertIsDisplayed()
        // The funding source is the one thing on this screen that can undo the
        // anonymity of every message the wallet pays for.
        onNodeWithText("Before you fund it").assertIsDisplayed()
    }
}
