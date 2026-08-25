package org.privamesh.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Renders the screens off-screen and writes them to build/screens.
 *
 * Not an assertion about how things look - taste is not testable. It exists so
 * layout work can be reviewed without opening a window on the machine someone is
 * using, and it does catch the class of break that leaves a screen empty.
 */
class ScreenshotTest {

    private val out = File("build/screens").apply { mkdirs() }

    private fun render(name: String, width: Int = 1180, height: Int = 760, content: @androidx.compose.runtime.Composable () -> Unit) {
        ImageComposeScene(width = width, height = height, density = Density(1f)) {
            PrivaMeshTheme { content() }
        }.use { scene ->
            // Advance a few frames before capturing. Panels fade and scale in, so
            // a single frame catches them at zero and the shot comes back empty -
            // which is exactly how the first version of this test "passed" while
            // rendering nothing.
            var frame = 0L
            repeat(12) {
                scene.render(frame)
                frame += 40_000_000L   // 40 ms per frame
            }
            val image = scene.render(frame)
            val data = requireNotNull(image.encodeToData(EncodedImageFormat.PNG)) { "nothing rendered for $name" }
            val file = File(out, "$name.png")
            file.writeBytes(data.bytes)
            // A screen that renders as nothing still produces a valid PNG, and it
            // would be a very small one.
            assertTrue(file.length() > 4_000, "$name rendered almost nothing: ${file.length()} bytes")
        }
    }

    @Test
    fun `the screens render`() {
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
        waitFor("the seeded contact") { state.contacts.isNotEmpty() }

        // A conversation with something in it, so the list and the thread are
        // rendered the way anyone actually sees them.
        state.select(state.contacts.first().id)
        state.send("hey, does this thing work")
        waitFor("the sent message") { state.messages.isNotEmpty() }

        // Built outside the composition: everything here does disk work, and a
        // composable that blocks stalls the frame it is being rendered for.
        val fresh = readyState()
        val phrase = org.privamesh.chain.Bip39.generate()

        render("welcome") { WelcomeScreen(fresh) }
        render("phrase") { PhraseScreen(phrase) {} }
        render("main") { MainScreen(state) }

        state.open(AppState.Panel.ADD_CONTACT)
        render("add-contact") { MainScreen(state) }

        state.open(AppState.Panel.SAFETY_NUMBER)
        render("safety-number") { MainScreen(state) }

        state.setNickname("Roni")
        state.openSettings()
        render("settings") { MainScreen(state) }

        state.openSettings(SettingsPage.PROFILE)
        render("settings-profile") { MainScreen(state) }

        state.openSettings(SettingsPage.CARD)
        render("settings-card", height = 900) { MainScreen(state) }

        state.openSettings(SettingsPage.WALLET)
        render("settings-wallet", height = 900) { MainScreen(state) }

        state.openSettings(SettingsPage.ABOUT)
        render("settings-about") { MainScreen(state) }

        // With a passcode set, security offers the duress code as well.
        val secured = readyState().also { it.setPasscode("1234") }
        secured.openSettings(SettingsPage.SECURITY)
        render("settings-security", height = 900) { MainScreen(secured) }

        secured.openSettings(SettingsPage.DURESS)
        render("settings-duress", height = 900) { MainScreen(secured) }

        val locked = readyState().also { it.setPasscode("135790") }
        render("lock") { LockScreen(locked) }
    }
}
