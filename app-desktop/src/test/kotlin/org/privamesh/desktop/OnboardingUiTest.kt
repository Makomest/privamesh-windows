package org.privamesh.desktop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import org.privamesh.chain.Bip39
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The onboarding screens, driven headlessly.
 *
 * Screenshots need a real window, which means stealing focus from whoever is at
 * the machine. These run without one and stay in the repository as a regression,
 * which is the better trade for checking that a screen says what it should.
 */
@OptIn(ExperimentalTestApi::class)
class OnboardingUiTest {

    @Test
    fun `the phrase screen shows all twelve words and gates continuing`() = runComposeUiTest {
        val words = Bip39.generate()
        var continued = false

        setContent {
            PrivaMeshTheme { PhraseScreen(words) { continued = true } }
        }

        // Every word has to be on screen: a phrase that is partly shown is a lost
        // account waiting to happen.
        //
        // Counted rather than matched one-to-one, because a BIP-39 phrase can
        // legitimately repeat a word and then two nodes carry the same text.
        words.distinct().forEach { word ->
            assertTrue(
                onAllNodesWithText(word).fetchSemanticsNodes().isNotEmpty(),
                "the phrase screen does not show \"$word\"",
            )
        }

        // Continuing is blocked until the user says they wrote it down.
        onNodeWithText("Continue").performClick()
        assertTrue(!continued, "Continue must not work before the phrase is acknowledged")

        onNodeWithText("I have written the phrase down").performClick()
        onNodeWithText("Continue").performClick()
        assertTrue(continued, "Continue should work once acknowledged")
    }

    @Test
    fun `the phrase screen offers no way to copy the words`() = runComposeUiTest {
        setContent { PrivaMeshTheme { PhraseScreen(Bip39.generate()) {} } }

        // The clipboard is readable by anything running on the machine, and this
        // is the whole account. Writing it down by hand is the point of the screen.
        listOf("Copy", "Copy phrase", "Copy to clipboard").forEach {
            onNodeWithText(it).assertDoesNotExist()
        }
    }

    @Test
    fun `welcome says the desktop is a separate identity`() = runComposeUiTest {
        val state = AppState(inMemoryStore(), testScope())
        setContent { PrivaMeshTheme { WelcomeScreen(state) } }

        onNodeWithText("Create an account").assertIsDisplayed()
        onNodeWithText("I have a recovery phrase").assertIsDisplayed()

        // Someone arriving from the iOS app will otherwise expect their
        // conversations to appear and think the app is broken when they do not.
        onNodeWithText(
            "This desktop gets its own identity and its own recovery phrase.\n" +
                "Conversations from your phone stay on your phone.",
        ).assertIsDisplayed()
    }

    @Test
    fun `restoring a bad phrase names the problem instead of failing silently`() = runComposeUiTest {
        val state = AppState(inMemoryStore(), testScope())
        setContent { PrivaMeshTheme { RestoreScreen(state) } }

        // Twelve real words whose checksum does not add up: the case that would
        // otherwise derive a valid but DIFFERENT account and leave the user
        // staring at an empty one.
        onNodeWithText("Type or paste your 12 words, separated by spaces.").assertIsDisplayed()
        enterPhrase(List(12) { "abandon" }.joinToString(" "))
        onNodeWithText("Restore").performClick()
        waitForIdle()

        assertTrue(
            state.notice?.contains("not valid") == true,
            "expected a message naming the problem, got: ${state.notice}",
        )
    }

    private fun androidx.compose.ui.test.ComposeUiTest.enterPhrase(text: String) {
        onNodeWithText("").performTextInput(text)
    }
}
