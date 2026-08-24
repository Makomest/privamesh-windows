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
            val image = scene.render()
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

        state.open(AppState.Panel.WALLET)
        render("wallet") { MainScreen(state) }

        state.open(AppState.Panel.ABOUT)
        render("about") { MainScreen(state) }

        state.setNickname("Roni")
        state.open(AppState.Panel.PROFILE)
        render("profile") { MainScreen(state) }

        state.open(AppState.Panel.PASSCODE)
        render("passcode") { MainScreen(state) }

        // With a passcode already set, the panel also offers the duress code.
        val locked2 = readyState().also { it.setPasscode("1234") }
        locked2.open(AppState.Panel.PASSCODE)
        render("passcode-duress", height = 900) { MainScreen(locked2) }

        val locked = readyState().also { it.setPasscode("135790") }
        render("lock") { LockScreen(locked) }
    }
}
