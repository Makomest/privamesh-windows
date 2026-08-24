package org.privamesh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The panels that open over the main window: adding someone, verifying them, and
 * topping up the wallet that pays for messages.
 *
 * Drawn as overlays rather than separate windows. A second window on a desktop
 * gets lost behind the first one, and every task here is short.
 */

/** Adding a contact from an invite link, and handing out your own. */
@Composable
fun AddContactPanel(state: AppState, onClose: () -> Unit) {
    var input by remember { mutableStateOf("") }

    OverlayPanel(title = "Add a contact", onClose = onClose) {
        Text(
            "Paste the invite link they sent you.",
            color = Orbit.label2,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(14.dp))

        Box(
            Modifier
                .fillMaxWidth()
                .height(76.dp)
                .background(Orbit.panel, RoundedCornerShape(12.dp))
                .border(0.75.dp, Orbit.hairline, RoundedCornerShape(12.dp))
                .padding(12.dp),
        ) {
            if (input.isEmpty()) {
                Text("https://privamesh.org/i/...", color = Orbit.label3, fontSize = 13.sp)
            }
            BasicTextField(
                value = input,
                onValueChange = { input = it; state.notice = null },
                textStyle = TextStyle(color = Orbit.label, fontSize = 13.sp, fontFamily = FontFamily.Monospace),
                cursorBrush = SolidColor(Orbit.label),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        state.notice?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, color = Orbit.label, fontSize = 12.sp, lineHeight = 18.sp)
        }

        Spacer(Modifier.height(14.dp))
        // Always enabled, and it says what is missing. A button that silently
        // does nothing is the defect that got the iOS build rejected twice.
        PrimaryButton("Add") {
            if (input.isBlank()) state.notice = "Paste the invite link they sent you first."
            else state.addContact(input)
        }

        Spacer(Modifier.height(20.dp))
        PanelDivider()
        Spacer(Modifier.height(20.dp))

        Text("Or add them from a QR", color = Orbit.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            "A desktop has no camera pointed at their phone, so take a screenshot " +
                "of their code, copy it, and paste it here.",
            color = Orbit.label2,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )
        Spacer(Modifier.height(10.dp))
        GhostButton("Read QR from clipboard") { state.addContactFromImage() }
        Spacer(Modifier.height(8.dp))
        GhostButton("Read QR from a file...") { state.pickQrFile() }

        Spacer(Modifier.height(24.dp))
        PanelDivider()
        Spacer(Modifier.height(20.dp))

        Text("Your invite link", color = Orbit.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            "Send this to someone so they can add you. It carries your public key, " +
                "nothing secret.",
            color = Orbit.label2,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )
        Spacer(Modifier.height(10.dp))

        val link = state.myInviteLink
        // Shown short. The link carries a whole prekey bundle, so printed in full
        // it is several hundred characters and buries the rest of the screen.
        SelectableBlock(link?.let { shortened(it) } ?: "Not available yet", monospace = true)
        if (link != null) {
            Spacer(Modifier.height(10.dp))
            GhostButton("Copy link") { state.copyToClipboard(link) }
        }
    }
}

/**
 * Comparing safety numbers.
 *
 * The wallet signature on a bundle proves the registry did not swap a key. It
 * says nothing about whether the person you added is who you think, and only the
 * two humans can settle that.
 */
@Composable
fun SafetyNumberPanel(state: AppState, onClose: () -> Unit) {
    val contact = state.selectedContact
    val digits = state.safetyNumber

    OverlayPanel(title = "Verify contact", onClose = onClose) {
        if (contact == null || digits == null) {
            Text(
                "The number appears once this contact has a stored key.",
                color = Orbit.label2,
                fontSize = 13.sp,
            )
            return@OverlayPanel
        }

        Text("Your shared number", color = Orbit.label2, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        SelectableBlock(org.privamesh.crypto.SafetyNumber.formatted(digits), monospace = true, large = true)

        Spacer(Modifier.height(16.dp))
        Text(
            "Compare it with them in person or by voice, not through this chat. " +
                "If both sides see the same number, nobody is in the middle.",
            color = Orbit.label2,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )

        Spacer(Modifier.height(20.dp))

        // Marking someone verified is a statement the user makes. Nothing in the
        // app may set it on their behalf, or the mark stops meaning anything.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable { state.setVerified(contact.isVerified == 0L) },
        ) {
            Checkbox(checked = contact.isVerified != 0L) {
                state.setVerified(contact.isVerified == 0L)
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Mark as verified", color = Orbit.label, fontSize = 13.sp)
                Text(
                    "Set by hand, once the numbers matched",
                    color = Orbit.label3,
                    fontSize = 11.sp,
                )
            }
        }

        if (contact.keyChangedAt != null) {
            Spacer(Modifier.height(20.dp))
            Text(
                "This contact's key changed. Either they set up a new device, or " +
                    "someone else is now on the other end.",
                color = Orbit.label,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
        }
    }
}

/**
 * Topping up the wallet that pays for messages.
 *
 * The funding warning is the important part of this screen: sending SOL from an
 * exchange account in the user's own name links that identity to every message
 * this wallet ever pays for.
 */
@Composable
fun WalletPanel(state: AppState, onClose: () -> Unit) {
    OverlayPanel(title = "Fee wallet", onClose = onClose) {
        Text(
            "Each message is a Solana transaction, and this desktop pays for its " +
                "own. Nothing of ours sits in the path.",
            color = Orbit.label2,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )

        Spacer(Modifier.height(18.dp))
        Text("Your address", color = Orbit.label2, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        SelectableBlock(state.account?.address ?: "", monospace = true)

        state.account?.address?.let { address ->
            Spacer(Modifier.height(10.dp))
            GhostButton("Copy address") { state.copyToClipboard(address) }
        }

        Spacer(Modifier.height(22.dp))
        PanelDivider()
        Spacer(Modifier.height(18.dp))

        Text("Before you fund it", color = Orbit.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            "This wallet pays for your messages, so whatever funds it is linked on " +
                "chain to everything it pays for. Sending from an exchange account " +
                "in your own name ties that identity to your messages. Fund it from " +
                "a source that is not tied to you if that matters.",
            color = Orbit.label2,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )

        Spacer(Modifier.height(18.dp))
        Text(
            "About 0.0008 SOL per message, so 0.05 SOL covers roughly 60 messages.",
            color = Orbit.label3,
            fontSize = 12.sp,
        )
    }
}

/**
 * What this build is, and the one request it makes to us.
 *
 * The update check is the only thing in this client that talks to a server we
 * run, so the switch for it lives on a screen that says exactly what it sends.
 */
@Composable
fun AboutPanel(state: AppState, onClose: () -> Unit) {
    OverlayPanel(title = "About", onClose = onClose) {
        Text("PrivaMesh for Windows", color = Orbit.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text("Version ${state.version}", color = Orbit.label2, fontSize = 12.sp)

        Spacer(Modifier.height(22.dp))
        PanelDivider()
        Spacer(Modifier.height(18.dp))

        Text("Update checks", color = Orbit.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Once per launch this app asks privamesh.org whether a newer version " +
                "exists. That request carries nothing about you or your account, " +
                "but it does reveal your IP address and that PrivaMesh is running. " +
                "Nothing is ever downloaded or installed on its own.",
            color = Orbit.label2,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )

        Spacer(Modifier.height(14.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable { state.setUpdateChecks(!state.updateChecksEnabled) },
        ) {
            Checkbox(checked = state.updateChecksEnabled) {
                state.setUpdateChecks(!state.updateChecksEnabled)
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Check for updates", color = Orbit.label, fontSize = 13.sp)
                Text(
                    if (state.updateChecksEnabled) "One request per launch"
                    else "No request is made",
                    color = Orbit.label3,
                    fontSize = 11.sp,
                )
            }
        }

        Spacer(Modifier.height(22.dp))
        PanelDivider()
        Spacer(Modifier.height(18.dp))

        Text(
            "Your messages go out as Solana transactions paid for by this machine. " +
                "There is no message server, and no account of yours on ours.",
            color = Orbit.label2,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )
    }
}

/** Head and tail of a long link, enough to tell two of them apart. */
private fun shortened(link: String, keep: Int = 28): String =
    if (link.length <= keep * 2) link else link.take(keep) + "..." + link.takeLast(keep / 2)

// MARK: - Pieces

@Composable
fun OverlayPanel(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Orbit.bg0.copy(alpha = 0.72f)).clickable(onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(560.dp)
                .heightIn(max = 720.dp)
                .background(Orbit.bg1, RoundedCornerShape(16.dp))
                .border(0.75.dp, Orbit.hairline, RoundedCornerShape(16.dp))
                // Swallow clicks inside the panel so they do not close it.
                .clickable(enabled = false) {}
                .padding(24.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = Orbit.label, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(
                    "✕",
                    color = Orbit.label3,
                    fontSize = 15.sp,
                    modifier = Modifier.clickable(onClick = onClose).padding(4.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            content()
        }
    }
}

@Composable
fun PanelDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Orbit.hairline))
}

/** A block of text the user needs to read or copy, not edit. */
@Composable
private fun SelectableBlock(text: String, monospace: Boolean = false, large: Boolean = false) {
    Text(
        text,
        color = Orbit.label,
        fontSize = if (large) 17.sp else 12.sp,
        lineHeight = if (large) 26.sp else 18.sp,
        fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
        modifier = Modifier
            .fillMaxWidth()
            .background(Orbit.panel, RoundedCornerShape(10.dp))
            .border(0.75.dp, Orbit.hairline, RoundedCornerShape(10.dp))
            .padding(12.dp),
    )
}
