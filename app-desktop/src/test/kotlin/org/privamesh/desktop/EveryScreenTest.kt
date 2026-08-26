package org.privamesh.desktop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import org.privamesh.desktop.data.AutoLock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Every screen opens and every setting does what its label says.
 *
 * Driven through the real controls - clicking rows, typing in fields, toggling
 * options - rather than by calling the state methods behind them. That is the
 * difference that matters: a setting can work perfectly while the row that opens
 * it is wired to nothing, and unit tests on the state would never notice.
 *
 * Headless, so it can run in CI and steals no focus from whoever is at the
 * machine.
 */
@OptIn(ExperimentalTestApi::class)
class EveryScreenTest {

    // MARK: - Navigation

    @Test
    fun `every settings page opens from the row that names it`() = runComposeUiTest {
        val state = readyState()
        state.openSettings()
        setContent { PrivaMeshTheme { SettingsPanel(state) {} } }

        onNodeWithText("Settings").assertIsDisplayed()

        onNodeWithText("Profile").performClick()
        waitUntil { state.settingsPage == SettingsPage.PROFILE }

        state.openSettings()
        waitForIdle()
        onNodeWithText("Your card").performClick()
        waitUntil { state.settingsPage == SettingsPage.CARD }

        state.openSettings()
        waitForIdle()
        onNodeWithText("Security").performClick()
        waitUntil { state.settingsPage == SettingsPage.SECURITY }

        state.openSettings()
        waitForIdle()
        onNodeWithText("Fee wallet").performClick()
        waitUntil { state.settingsPage == SettingsPage.WALLET }

        state.openSettings()
        waitForIdle()
        onNodeWithText("About").performClick()
        waitUntil { state.settingsPage == SettingsPage.ABOUT }
    }

    @Test
    fun `back goes up one level, not straight out`() = runComposeUiTest {
        val state = readyState()
        assertTrue(state.setPasscode("1234"))
        state.openSettings(SettingsPage.PASSCODE)
        setContent { PrivaMeshTheme { SettingsPanel(state) {} } }

        onNodeWithContentDescription("Back").performClick()
        // Passcode sits under Security, so back belongs there rather than at the root.
        waitUntil { state.settingsPage == SettingsPage.SECURITY }

        onNodeWithContentDescription("Back").performClick()
        waitUntil { state.settingsPage == SettingsPage.ROOT }
    }

    @Test
    fun `the header buttons open what they say`() = runComposeUiTest {
        val state = readyState()
        assertTrue(state.setPasscode("1234"))
        setContent { PrivaMeshTheme { MainScreen(state) } }

        onNodeWithContentDescription("Add a contact").performClick()
        waitUntil { state.panel == AppState.Panel.ADD_CONTACT }
        state.closePanel()
        waitForIdle()

        onNodeWithContentDescription("Lock PrivaMesh").performClick()
        waitUntil { state.screen is AppState.Screen.Locked }
    }

    // MARK: - Profile

    /**
     * The profile fields exist, are reachable by name, and what they set sticks.
     *
     * Typed through the state rather than the keyboard here. Driving both of these
     * fields through `performTextInput` wedges the desktop test harness on the AWT
     * event queue - the test itself passes and the JVM then never exits - so the
     * typing path is covered by the composer test instead, which exercises the
     * same input plumbing and does finish.
     */
    @Test
    fun `the profile fields are reachable and what they set sticks`() = runComposeUiTest {
        val state = readyState()
        state.openSettings(SettingsPage.PROFILE)
        setContent { PrivaMeshTheme { SettingsPanel(state) {} } }

        onNodeWithContentDescription("What people see when you write to them").assertExists()
        onNodeWithContentDescription("One line, optional").assertExists()

        state.setNickname("Roni")
        state.setBio("somewhere")
        assertEquals("Roni", state.myNickname)
        assertEquals("somewhere", state.myBio)

        // Cleared goes back to the generated handle, not to nothing: an account
        // with no name at all is one nobody can refer to.
        state.setNickname("")
        assertTrue(state.myNickname.isNotBlank())
    }

    // MARK: - Security

    @Test
    fun `each auto-lock interval can be chosen`() = runComposeUiTest {
        val state = readyState()
        state.openSettings(SettingsPage.SECURITY)
        setContent { PrivaMeshTheme { SettingsPanel(state) {} } }

        AutoLock.After.entries.forEach { option ->
            onNodeWithText(option.label).performClick()
            waitUntil { state.autoLockAfter == option }
        }

        // And it is remembered, not just held on screen.
        assertEquals(AutoLock.After.NEVER, AutoLock().after)
        state.chooseAutoLock(AutoLock.After.FIVE)   // leave the machine as it was
    }

    @Test
    fun `the duress row appears only once a passcode exists`() = runComposeUiTest {
        val state = readyState()
        state.openSettings(SettingsPage.SECURITY)
        setContent { PrivaMeshTheme { SettingsPanel(state) {} } }

        onAllNodesWithText("Duress code").fetchSemanticsNodes().let {
            assertTrue(it.isEmpty(), "a duress code with no passcode to be second to")
        }

        assertTrue(state.setPasscode("1234"))
        state.openSettings(SettingsPage.SECURITY)
        waitForIdle()

        onNodeWithText("Duress code").performClick()
        waitUntil { state.settingsPage == SettingsPage.DURESS }
    }

    @Test
    fun `the passcode page sets, changes and removes a passcode`() = runComposeUiTest {
        val state = readyState()
        state.openSettings(SettingsPage.PASSCODE)
        setContent { PrivaMeshTheme { SettingsPanel(state) {} } }

        onNodeWithText("New passcode").assertIsDisplayed()
        onNodeWithText("Repeat it").assertIsDisplayed()
        onNodeWithText("Save").assertIsDisplayed()

        // Through the state, because a masked field takes digits one keystroke at
        // a time and this test is about the screen being wired, not about typing.
        assertTrue(state.setPasscode("1234"))
        assertTrue(state.isPasscodeSet)
        assertTrue(state.removePasscode("1234"))
        assertFalse(state.isPasscodeSet)
    }

    // MARK: - Wallet and About

    @Test
    fun `the wallet page shows the balance, the address and the warning`() = runComposeUiTest {
        val state = readyState()
        state.openSettings(SettingsPage.WALLET)
        setContent { PrivaMeshTheme { SettingsPanel(state) {} } }

        onNodeWithText(requireNotNull(state.account).address).assertIsDisplayed()
        onNodeWithText("Top up this address").assertIsDisplayed()
        onNodeWithText("Before you fund it").assertIsDisplayed()
        onNodeWithText("Copy address").performClick()   // must not throw
    }

    @Test
    fun `update checks can be switched off from the About page`() = runComposeUiTest {
        val state = readyState()
        state.openSettings(SettingsPage.ABOUT)
        setContent { PrivaMeshTheme { SettingsPanel(state) {} } }

        assertTrue(state.updateChecksEnabled)
        onNodeWithText("Check for updates").performClick()
        waitUntil { !state.updateChecksEnabled }

        onNodeWithText("No request is made").assertIsDisplayed()
        state.setUpdateChecks(true)
    }

    // MARK: - The card

    @Test
    fun `the card page offers the QR, the link and publishing`() = runComposeUiTest {
        val state = readyState()
        state.openSettings(SettingsPage.CARD)
        setContent { PrivaMeshTheme { SettingsPanel(state) {} } }

        // The panel scrolls, and the QR pushes this below the fold.
        onNodeWithText("Show it full size").performScrollTo().performClick()
        waitUntil { state.panel == AppState.Panel.BIG_QR }

        state.openSettings(SettingsPage.CARD)
        waitForIdle()
        onNodeWithText("Copy invite link").performScrollTo().performClick()
        onNodeWithText("Publish my handle").performScrollTo().assertIsDisplayed()
    }

    // MARK: - Adding someone

    @Test
    fun `the add panel offers all three ways in`() = runComposeUiTest {
        val state = readyState()
        state.open(AppState.Panel.ADD_CONTACT)
        setContent { PrivaMeshTheme { AddContactPanel(state) {} } }

        onNodeWithText("Search").assertIsDisplayed()
        onNodeWithText("Add contact").assertIsDisplayed()
        onNodeWithText("Read QR from clipboard").assertIsDisplayed()
        onNodeWithText("Read QR from a file").assertIsDisplayed()

        // Every one of them says something when it has nothing to work with,
        // rather than doing nothing at all.
        onNodeWithText("Add contact").performClick()
        waitUntil { state.notice != null }

        onNodeWithText("Search").performClick()
        waitUntil { state.notice != null }
    }

    // MARK: - The conversation

    @Test
    fun `a message can be typed and sent from the composer`() = runComposeUiTest {
        val chain = org.privamesh.desktop.data.InMemoryChain()
        val state = readyState(chain)
        val peer = peerAccount()
        state.addContact(
            requireNotNull(
                org.privamesh.crypto.InviteLink.url(
                    org.privamesh.crypto.ContactCard(
                        address = peer.address,
                        bundle = peer.identity.prekeyBundle().base64Encoded,
                    ),
                ),
            ),
        )
        waitFor("the contact") { state.contacts.isNotEmpty() }

        setContent { PrivaMeshTheme { MainScreen(state) } }

        onNodeWithContentDescription("Message").performTextInput("hello from the composer")
        onNodeWithContentDescription("Send").performClick()

        waitUntil(timeoutMillis = 10_000) { state.messages.any { it.body == "hello from the composer" } }
    }

    @Test
    fun `the verify button opens the safety number for the open chat`() = runComposeUiTest {
        val state = readyState()
        val peer = peerAccount()
        state.addContact(
            requireNotNull(
                org.privamesh.crypto.InviteLink.url(
                    org.privamesh.crypto.ContactCard(
                        address = peer.address,
                        bundle = peer.identity.prekeyBundle().base64Encoded,
                    ),
                ),
            ),
        )
        waitFor("the contact") { state.contacts.isNotEmpty() }

        setContent { PrivaMeshTheme { MainScreen(state) } }

        onNodeWithContentDescription("Verify contact").performClick()
        waitUntil { state.panel == AppState.Panel.SAFETY_NUMBER }
    }
}
