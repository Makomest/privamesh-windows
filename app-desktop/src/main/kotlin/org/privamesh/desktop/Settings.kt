package org.privamesh.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.privamesh.desktop.data.AutoLock
import org.privamesh.desktop.data.FeeWallet

/**
 * Settings, as one panel with sections rather than four unrelated overlays.
 *
 * Everything to do with this account lives behind a single door: who you are,
 * the card people add, the locks on the app, the wallet that pays, and what the
 * build is. Before this, the passcode lived inside the profile and the duress
 * code lived inside the passcode screen, which meant the most important setting
 * in the app was three unmarked steps deep.
 */

/** Which page of settings is showing. */
enum class SettingsPage {
    ROOT,
    PROFILE,
    CARD,
    SECURITY,
    PASSCODE,
    DURESS,
    WALLET,
    ABOUT,
}

@Composable
fun SettingsPanel(state: AppState, onClose: () -> Unit) {
    val page = state.settingsPage

    OverlayPanel(
        title = title(page),
        onClose = onClose,
        onBack = if (page == SettingsPage.ROOT) null else { { state.settingsBack() } },
    ) {
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                // Forward slides in from the right, back from the left: the panel
                // is a stack, and the motion is what says which way you moved.
                val forward = targetState.ordinal > initialState.ordinal
                val width = if (forward) 40 else -40
                (slideInHorizontally(Motion.panelSpec()) { width } + fadeIn(Motion.panelSpec()))
                    .togetherWith(
                        slideOutHorizontally(Motion.panelSpec()) { -width } + fadeOut(Motion.panelSpec()),
                    )
            },
            label = "settings",
        ) { current ->
            Column {
                when (current) {
                    SettingsPage.ROOT -> RootPage(state)
                    SettingsPage.PROFILE -> ProfilePage(state)
                    SettingsPage.CARD -> CardPage(state)
                    SettingsPage.SECURITY -> SecurityPage(state)
                    SettingsPage.PASSCODE -> PasscodePage(state)
                    SettingsPage.DURESS -> DuressPage(state)
                    SettingsPage.WALLET -> WalletPage(state)
                    SettingsPage.ABOUT -> AboutPage(state)
                }
            }
        }
    }
}

/** Long enough to cover typing, short enough that closing the panel keeps it. */
private const val SAVE_DELAY_MILLIS = 400L

private fun title(page: SettingsPage): String = when (page) {
    SettingsPage.ROOT -> "Settings"
    SettingsPage.PROFILE -> "Profile"
    SettingsPage.CARD -> "Your card"
    SettingsPage.SECURITY -> "Security"
    SettingsPage.PASSCODE -> "Passcode"
    SettingsPage.DURESS -> "Duress code"
    SettingsPage.WALLET -> "Fee wallet"
    SettingsPage.ABOUT -> "About"
}

// MARK: - Root

@Composable
private fun RootPage(state: AppState) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(46.dp)
                .background(Orbit.panel, CircleShape)
                .border(0.75.dp, Orbit.hairline, CircleShape),
        ) {
            Text(
                state.myNickname.take(1).uppercase().ifBlank { "?" },
                color = Orbit.label,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(
                state.myNickname.ifBlank { "No name set" },
                color = if (state.myNickname.isBlank()) Orbit.label3 else Orbit.label,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                state.account?.address?.let { shortened(it, keep = 10) } ?: "",
                color = Orbit.label3,
                fontSize = 11.sp,
            )
        }
    }

    Spacer(Modifier.height(16.dp))

    SettingsRow(Icon.PERSON, "Profile", "The name people see") {
        state.openSettings(SettingsPage.PROFILE)
    }
    SettingsRow(Icon.QR, "Your card", "QR and invite link for adding you") {
        state.openSettings(SettingsPage.CARD)
    }
    SettingsRow(
        icon = Icon.LOCK,
        title = "Security",
        subtitle = if (state.isPasscodeSet) "Passcode on, locks after ${state.autoLockAfter.label.lowercase()}"
        else "No passcode on this app",
    ) { state.openSettings(SettingsPage.SECURITY) }
    SettingsRow(
        icon = Icon.WALLET,
        title = "Fee wallet",
        subtitle = "Pays for the messages you send",
        value = balanceValue(state.balance),
    ) { state.openSettings(SettingsPage.WALLET) }
    SettingsRow(Icon.INFO, "About", "Version ${state.version}") {
        state.openSettings(SettingsPage.ABOUT)
    }
}

private fun balanceValue(balance: FeeWallet.Balance): String = when (balance) {
    is FeeWallet.Balance.Unknown -> "--"
    is FeeWallet.Balance.Known -> "${balance.messagesLeft} left"
}

// MARK: - Profile

@Composable
private fun ProfilePage(state: AppState) {
    var nickname by remember { mutableStateOf(state.myNickname) }
    var bio by remember { mutableStateOf(state.myBio) }

    // Saved after a pause, not on every keystroke.
    //
    // Each save writes to the preference store and flushes it, which is a
    // synchronous disk write on the thread drawing the screen. Doing that per
    // character makes typing a name stutter, and it is the sort of thing that
    // only shows up on a slow disk - or in a test that hangs.
    LaunchedEffect(nickname) {
        delay(SAVE_DELAY_MILLIS)
        state.setNickname(nickname)
    }
    LaunchedEffect(bio) {
        delay(SAVE_DELAY_MILLIS)
        state.setBio(bio)
    }

    FieldLabel("Name")
    InputBox(nickname, "What people see when you write to them") {
        nickname = it.take(32)
    }

    Spacer(Modifier.height(16.dp))
    FieldLabel("About")
    InputBox(bio, "One line, optional", height = 64.dp) {
        bio = it.take(140)
    }

    Spacer(Modifier.height(10.dp))
    Explain(
        "A name is not proof of anything. Anyone can pick any name, so compare " +
            "safety numbers before you trust who you are talking to.",
        dim = true,
    )

    PanelDivider()
    SectionTitle("Your address")
    ReadOnlyBlock(state.account?.address.orEmpty())
    Spacer(Modifier.height(12.dp))
    GhostButton("Copy address", icon = Icon.COPY, fillWidth = true) {
        state.account?.address?.let(state::copyToClipboard)
    }
}

// MARK: - Card

@Composable
private fun CardPage(state: AppState) {
    Explain("Anything here is public. It carries your keys and your name, nothing secret.")

    Spacer(Modifier.height(18.dp))
    state.myQrPayload?.let { payload ->
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            // Bigger than it needs to be on this screen, because a card with a
            // post-quantum key is a 169-module code and a phone camera needs
            // pixels per module, not a tidy square.
            QrCodeView(payload, size = 280.dp)
        }
        Spacer(Modifier.height(12.dp))
        GhostButton("Show it full size", icon = Icon.QR, fillWidth = true) {
            state.open(AppState.Panel.BIG_QR)
        }
        Spacer(Modifier.height(10.dp))
        Explain(
            "Your key includes a post-quantum part, so this is a dense code. If a " +
                "phone struggles with it, open it full size or send the link instead - " +
                "the link always works.",
            dim = true,
        )
    }

    PanelDivider()
    SectionTitle("Be findable by name")
    Explain(
        "Your handle is ${state.myNickname}, derived from your address - the same " +
            "one every PrivaMesh client shows for you. Publishing writes it to a " +
            "public registry on Solana so someone can find you by typing it. It " +
            "costs one message and cannot be taken back.",
    )
    Spacer(Modifier.height(10.dp))
    Explain(
        "It also costs privacy, and the amount is specific. The record ties your " +
            "handle to your public key, and that same key appears in the clear in " +
            "the first message of every conversation you start. Anyone reading the " +
            "chain can then see that you began a conversation with a particular " +
            "person - not what you said, but who and when. Without a published " +
            "record, the same first message names nobody.",
        dim = true,
    )
    state.publishState?.let {
        Spacer(Modifier.height(10.dp))
        Explain(it)
    }
    Spacer(Modifier.height(12.dp))
    GhostButton("Publish my handle", icon = Icon.SEARCH, fillWidth = true) { state.publishHandle() }

    PanelDivider()
    SectionTitle("Invite link")
    state.myInviteLink?.let { link ->
        ReadOnlyBlock(shortened(link))
        Spacer(Modifier.height(12.dp))
        GhostButton("Copy invite link", icon = Icon.COPY, fillWidth = true) {
            state.copyToClipboard(link)
        }
    }
}

// MARK: - Security

@Composable
private fun SecurityPage(state: AppState) {
    Explain(
        "A passcode stops someone who sits down at this machine while you are " +
            "signed in. It does not encrypt your account: Windows already seals " +
            "your keys to this user, and a passcode cannot add to that.",
    )

    Spacer(Modifier.height(18.dp))
    SettingsRow(
        icon = Icon.KEY,
        title = if (state.isPasscodeSet) "Change passcode" else "Set a passcode",
        subtitle = if (state.isPasscodeSet) "On" else "Anyone who can use this Windows account can open the app",
    ) { state.openSettings(SettingsPage.PASSCODE) }

    if (state.isPasscodeSet) {
        SettingsRow(
            icon = Icon.WARNING,
            title = "Duress code",
            subtitle = "A second code that erases this account",
            value = if (state.isDuressSet) "On" else "Off",
        ) { state.openSettings(SettingsPage.DURESS) }
    }

    PanelDivider()
    SectionTitle("Lock automatically")
    Explain(
        "After this long with no typing or mouse movement, PrivaMesh locks itself " +
            "and clears the conversation off the screen.",
    )
    Spacer(Modifier.height(12.dp))

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AutoLock.After.entries.forEach { option ->
            val selected = state.autoLockAfter == option
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                    ) { state.chooseAutoLock(option) }
                    .padding(vertical = 7.dp),
            ) {
                RadioDot(selected) { state.chooseAutoLock(option) }
                Spacer(Modifier.width(12.dp))
                Text(option.label, color = if (selected) Orbit.label else Orbit.label2, fontSize = 13.sp)
            }
        }
    }

    if (!state.isPasscodeSet) {
        Spacer(Modifier.height(10.dp))
        Explain("Locking needs a passcode: without one there is nothing to unlock with.", dim = true)
    }
}

// MARK: - Passcode

@Composable
private fun PasscodePage(state: AppState) {
    val alreadySet = state.isPasscodeSet
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<String?>(null) }

    Explain(
        "Four digits is 10 000 combinations. That holds up only because guessing " +
            "is slowed down: six tries, then a wait that doubles each time. Longer " +
            "is better.",
    )

    Spacer(Modifier.height(18.dp))
    if (alreadySet) {
        FieldLabel("Current passcode")
        DigitsBox(current) { current = it }
        Spacer(Modifier.height(14.dp))
    }

    FieldLabel("New passcode")
    DigitsBox(next) { next = it }
    Spacer(Modifier.height(14.dp))
    FieldLabel("Repeat it")
    DigitsBox(confirm) { confirm = it }

    (result ?: state.notice)?.let {
        Spacer(Modifier.height(12.dp))
        Explain(it)
    }

    Spacer(Modifier.height(18.dp))
    PrimaryButton("Save", fillWidth = true) {
        result = when {
            next != confirm -> "Those two do not match."
            next.length < 4 -> "A passcode is at least 4 digits."
            state.setPasscode(next, current.ifBlank { null }) -> {
                current = ""; next = ""; confirm = ""
                "Saved."
            }
            else -> null
        }
    }

    if (alreadySet) {
        Spacer(Modifier.height(10.dp))
        GhostButton("Remove passcode", fillWidth = true) {
            result = if (state.removePasscode(current)) "Removed." else null
        }
    }
}

// MARK: - Duress

/**
 * The second code: the one that destroys the account instead of opening it.
 *
 * For the situation where someone is made to unlock the app. The page is blunt
 * about the three things it cannot do, because a safety feature believed to do
 * more than it does is worse than none.
 */
@Composable
private fun DuressPage(state: AppState) {
    var duress by remember { mutableStateOf("") }
    var passcode by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<String?>(null) }

    Explain(
        "A second code that wipes this account instead of unlocking it. Everything " +
            "on this machine goes - messages, contacts, keys, both codes - and what " +
            "is left looks like PrivaMesh was just installed.",
    )

    Spacer(Modifier.height(16.dp))
    Column(
        Modifier
            .fillMaxWidth()
            .background(Orbit.panel, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("What it cannot do", color = Orbit.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        limitation("It cannot erase the chain. Messages you already sent stay there for good. Without your keys nobody can read them, but the fact that your address sent messages is public and permanent.")
        limitation("It cannot reach a copy. If someone imaged this disk earlier, wiping now does not touch it.")
        limitation("It cannot be undone. Your recovery phrase brings the account back, but the conversations on this machine are gone.")
    }

    Spacer(Modifier.height(20.dp))
    if (state.isDuressSet) {
        Explain("A duress code is set.")
        Spacer(Modifier.height(14.dp))
    }

    FieldLabel(if (state.isDuressSet) "New duress code" else "Duress code")
    DigitsBox(duress) { duress = it }
    Spacer(Modifier.height(14.dp))
    FieldLabel("Your passcode, to confirm")
    DigitsBox(passcode) { passcode = it }

    (result ?: state.notice)?.let {
        Spacer(Modifier.height(12.dp))
        Explain(it)
    }

    Spacer(Modifier.height(18.dp))
    PrimaryButton(
        if (state.isDuressSet) "Replace duress code" else "Set duress code",
        fillWidth = true,
    ) {
        result = if (state.setDuressPasscode(duress, passcode)) {
            duress = ""; passcode = ""
            "Saved. Entering it at the lock screen erases this account."
        } else {
            null
        }
    }

    if (state.isDuressSet) {
        Spacer(Modifier.height(10.dp))
        GhostButton("Remove duress code", fillWidth = true) {
            result = if (state.removeDuressPasscode(passcode)) {
                passcode = ""
                "Removed."
            } else {
                null
            }
        }
    }
}

@Composable
private fun limitation(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .padding(top = 6.dp)
                .size(3.dp)
                .background(Orbit.label3, CircleShape),
        )
        Spacer(Modifier.width(10.dp))
        Text(text, color = Orbit.label2, fontSize = 11.sp, lineHeight = 17.sp)
    }
}

// MARK: - Wallet

@Composable
private fun WalletPage(state: AppState) {
    // The balance is the reason anyone opens this page, so it comes first and in
    // the terms that matter: how many more messages, not how many lamports.
    Column(
        Modifier
            .fillMaxWidth()
            .background(Orbit.panel, androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .padding(18.dp),
    ) {
        when (val balance = state.balance) {
            is FeeWallet.Balance.Unknown -> {
                Text("Balance unavailable", color = Orbit.label, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Explain("The Solana node did not answer. This is not the same as being out of funds.", dim = true)
            }
            is FeeWallet.Balance.Known -> {
                Text(
                    "${balance.messagesLeft} messages left",
                    color = Orbit.label,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                // Locale.ROOT: a decimal comma here reads as a thousands
                // separator to half the people who see it, and this is money.
                Explain(String.format(java.util.Locale.ROOT, "%.4f SOL", balance.sol), dim = true)
                if (balance.isEmpty || balance.isLow) {
                    Spacer(Modifier.height(10.dp))
                    Explain(
                        if (balance.isEmpty) "Out of funds. Sending will fail until you top up."
                        else "Running low. Top up before it stops.",
                    )
                }
            }
        }
    }

    Spacer(Modifier.height(18.dp))
    Explain(
        "Each message is a Solana transaction, and this desktop pays for its own. " +
            "Nothing of ours sits in the path.",
    )

    PanelDivider()
    SectionTitle("Top up this address")
    ReadOnlyBlock(state.account?.address.orEmpty())
    Spacer(Modifier.height(12.dp))
    GhostButton("Copy address", icon = Icon.COPY, fillWidth = true) {
        state.account?.address?.let(state::copyToClipboard)
    }

    PanelDivider()
    SectionTitle("Before you fund it")
    Explain(
        "This wallet pays for your messages, so whatever funds it is linked on " +
            "chain to everything it pays for. Sending from an exchange account in " +
            "your own name ties that identity to your messages. Fund it from a " +
            "source that is not tied to you if that matters.",
    )
    Spacer(Modifier.height(12.dp))
    Explain("About 0.0008 SOL per message, so 0.05 SOL covers roughly 60 messages.", dim = true)
}

// MARK: - About

@Composable
private fun AboutPage(state: AppState) {
    Text("PrivaMesh for Windows", color = Orbit.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(4.dp))
    Explain("Version ${state.version}", dim = true)

    PanelDivider()
    SectionTitle("Update checks")
    Explain(
        "Once per launch this app asks privamesh.org whether a newer version " +
            "exists. That request carries nothing about you or your account, but it " +
            "does reveal your IP address and that PrivaMesh is running. Nothing is " +
            "ever downloaded or installed on its own.",
    )

    Spacer(Modifier.height(14.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clickable(
            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
            indication = null,
        ) { state.setUpdateChecks(!state.updateChecksEnabled) },
    ) {
        Checkbox(state.updateChecksEnabled) { state.setUpdateChecks(!state.updateChecksEnabled) }
        Spacer(Modifier.width(12.dp))
        Column {
            Text("Check for updates", color = Orbit.label, fontSize = 13.sp)
            Text(
                if (state.updateChecksEnabled) "One request per launch" else "No request is made",
                color = Orbit.label3,
                fontSize = 11.sp,
            )
        }
    }

    PanelDivider()
    Explain(
        "Your messages go out as Solana transactions paid for by this machine. " +
            "There is no message server, and no account of yours on ours.",
    )
}
