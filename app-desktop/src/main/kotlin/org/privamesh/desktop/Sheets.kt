package org.privamesh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The panels that are not settings: adding someone, verifying them, and the
 * full-window QR.
 *
 * Anything about this account lives in Settings instead, behind one door.
 */

/** Adding a contact from an invite link, and handing out your own. */
@Composable
fun AddContactPanel(state: AppState, onClose: () -> Unit) {
    var input by remember { mutableStateOf("") }

    var handle by remember { mutableStateOf("") }

    OverlayPanel(title = "Add a contact", onClose = onClose) {
        // Search first: it is the only way in that needs nothing from the other
        // person at the moment you do it.
        FieldLabel("Find them by handle")
        InputBox(handle, "SilentFox4821") { handle = it; state.clearSearch() }
        Spacer(Modifier.height(12.dp))
        PrimaryButton("Search", icon = Icon.SEARCH, fillWidth = true) { state.search(handle) }

        when (val search = state.searchState) {
            AppState.SearchState.Idle -> Unit
            AppState.SearchState.Searching -> {
                Spacer(Modifier.height(12.dp))
                Explain("Reading the registry...")
            }
            is AppState.SearchState.Found -> {
                Spacer(Modifier.height(12.dp))
                Explain("Added ${search.handle}.")
            }
            is AppState.SearchState.NotFound -> {
                Spacer(Modifier.height(12.dp))
                Explain(
                    "Nobody has published \"${search.query}\". A handle only becomes " +
                        "searchable once its owner publishes it, which costs them one " +
                        "transaction. Ask them for a link or a QR instead.",
                )
            }
        }

        PanelDivider()
        FieldLabel("Paste their invite link")
        // Takes a link in either form and a pasted card code, because people send
        // whichever one their app gave them.
        InputBox(input, "https://privamesh.org/i/... or a pasted card", height = 72.dp, monospace = true) {
            input = it
        }

        state.notice?.let {
            Spacer(Modifier.height(10.dp))
            Explain(it)
        }

        Spacer(Modifier.height(14.dp))
        // Always enabled, and it says what is missing. A button that silently
        // does nothing is the defect that got the iOS build rejected twice.
        PrimaryButton("Add contact", fillWidth = true) {
            if (input.isBlank()) state.noteMissingInvite() else state.addContact(input)
        }

        PanelDivider()
        SectionTitle("Or read their QR")
        Explain(
            "A desktop has no camera pointed at their phone, so take a screenshot " +
                "of their code, copy it, and read it from here.",
        )
        Spacer(Modifier.height(12.dp))
        GhostButton("Read QR from clipboard", icon = Icon.QR, fillWidth = true) {
            state.addContactFromImage()
        }
        Spacer(Modifier.height(8.dp))
        GhostButton("Read QR from a file", icon = Icon.COPY, fillWidth = true) {
            state.pickQrFile()
        }

        PanelDivider()
        SectionTitle("Your own link")
        Explain("Send this to someone so they can add you. Everything in it is public.")
        Spacer(Modifier.height(10.dp))
        state.myInviteLink?.let { link ->
            ReadOnlyBlock(shortened(link))
            Spacer(Modifier.height(12.dp))
            GhostButton("Copy invite link", icon = Icon.COPY, fillWidth = true) {
                state.copyToClipboard(link)
            }
            Spacer(Modifier.height(8.dp))
            // The card itself, for when a link does not survive the trip: some
            // messengers mangle long URLs, and a phone that has never opened this
            // domain will send the link to a browser rather than to the app.
            state.myCardCode?.let { code ->
                GhostButton("Copy card code", icon = Icon.COPY, fillWidth = true) {
                    state.copyToClipboard(code)
                }
            }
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
            Explain("The number appears once this contact has a stored key.")
            return@OverlayPanel
        }

        FieldLabel("Your shared number")
        ReadOnlyBlock(org.privamesh.crypto.SafetyNumber.formatted(digits), large = true)

        Spacer(Modifier.height(16.dp))
        Explain(
            "Compare it with them in person or by voice, not through this chat. " +
                "If both sides see the same number, nobody is in the middle.",
        )

        Spacer(Modifier.height(20.dp))
        // Marking someone verified is a statement the user makes. Nothing in the
        // app may set it on their behalf, or the mark stops meaning anything.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { state.setVerified(contact.isVerified == 0L) },
        ) {
            Checkbox(checked = contact.isVerified != 0L) {
                state.setVerified(contact.isVerified == 0L)
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Mark as verified", color = Orbit.label, fontSize = 13.sp)
                Text("Set by hand, once the numbers matched", color = Orbit.label3, fontSize = 11.sp)
            }
        }

        if (contact.keyChangedAt != null) {
            PanelDivider()
            SectionTitle("This contact's key changed")
            Explain(
                "Either they set up a new device, or someone else is now on the " +
                    "other end. Compare the number again before you carry on.",
            )
        }
    }
}

/**
 * The QR alone, as large as the window allows.
 *
 * Not a nicety: a card carrying a post-quantum key is a 169-module code, and at
 * the size that fits inside a panel a phone camera has roughly two pixels per
 * module to work with. Scanning that is luck. This gives it the room it needs.
 */
@Composable
fun BigQrPanel(state: AppState, onClose: () -> Unit) {
    val payload = state.myQrPayload

    Box(
        Modifier
            .fillMaxSize()
            .background(Orbit.bg0)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (payload == null) {
                Text("No card yet", color = Orbit.label3, fontSize = 13.sp)
            } else {
                QrCodeView(payload, size = 620.dp)
                Spacer(Modifier.height(18.dp))
                Text(
                    state.myNickname.ifBlank { state.account?.address.orEmpty() },
                    color = Orbit.label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Scan with PrivaMesh on a phone. Click anywhere to close.",
                    color = Orbit.label3,
                    fontSize = 12.sp,
                )
            }
        }
    }
}
