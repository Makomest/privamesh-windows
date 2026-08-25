package org.privamesh.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The lock screen.
 *
 * Deliberately offers no way past itself. There is no "forgot passcode": the
 * account is the recovery phrase, and anyone holding that can restore it on a
 * fresh install - which is exactly the door an attacker would want here too.
 */
@Composable
fun LockScreen(state: AppState) {
    var passcode by remember { mutableStateOf("") }
    val waiting = state.lockoutSecondsLeft > 0

    fun submit() {
        state.unlock(passcode)
        passcode = ""
    }

    // Clear whatever was typed the moment a cooldown starts, so nobody sits
    // pressing Unlock against a field the app is ignoring.
    LaunchedEffect(waiting) { if (waiting) passcode = "" }

    OrbitBackground {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.align(Alignment.Center).padding(40.dp),
        ) {
            Icon(Icon.LOCK, size = 26.dp, tint = Orbit.label2)
            Spacer(Modifier.height(16.dp))
            Text("PrivaMesh", color = Orbit.label, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                if (waiting) "Too many attempts" else "Enter your passcode",
                color = Orbit.label2,
                fontSize = 13.sp,
            )

            Spacer(Modifier.height(24.dp))
            Column(Modifier.width(260.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                DigitsBox(passcode, enabled = !waiting, onSubmit = ::submit) { passcode = it }

                if (waiting) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Try again in ${countdown(state.lockoutSecondsLeft)}",
                        color = Orbit.label,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                state.lockNotice?.takeIf { !waiting }?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, color = Orbit.label, fontSize = 12.sp)
                }

                Spacer(Modifier.height(18.dp))
                PrimaryButton("Unlock", enabled = !waiting, fillWidth = true) { submit() }
            }

            Spacer(Modifier.height(24.dp))
            Text(
                "There is no way to reset this. Your recovery phrase is the only\n" +
                    "way back into this account.",
                color = Orbit.label3,
                fontSize = 11.sp,
                lineHeight = 17.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

/** mm:ss while a cooldown is long, plain seconds while it is short. */
private fun countdown(seconds: Long): String =
    if (seconds < 60) "$seconds s"
    else String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)

/**
 * Ask for an image file holding a QR.
 *
 * AWT's file dialog rather than Swing's chooser: on Windows it is the native
 * picker people already know, and this is the one place the app has to borrow a
 * dialog from the platform.
 */
fun AppState.pickQrFile() {
    val dialog = java.awt.FileDialog(null as java.awt.Frame?, "Pick an image with a QR code", java.awt.FileDialog.LOAD)
    dialog.isVisible = true
    val directory = dialog.directory
    val file = dialog.file
    if (directory != null && file != null) {
        addContactFromImage(java.io.File(directory, file))
    }
}
