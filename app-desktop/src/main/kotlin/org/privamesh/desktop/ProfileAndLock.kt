package org.privamesh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Your own card: the name you chose, the address people send to, and the QR a
 * phone scans off this screen.
 *
 * The name is not identity and the screen says so. Anyone can pick any name; the
 * safety number is the only thing that answers who is on the other end.
 */
@Composable
fun ProfilePanel(state: AppState, onClose: () -> Unit) {
    var nickname by remember { mutableStateOf(state.myNickname) }
    var bio by remember { mutableStateOf(state.myBio) }

    OverlayPanel(title = "Your profile", onClose = onClose) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(52.dp)
                    .background(Orbit.panel, CircleShape)
                    .border(0.75.dp, Orbit.hairline, CircleShape),
            ) {
                Text(
                    (nickname.ifBlank { state.account?.address.orEmpty() }).take(1).uppercase(),
                    color = Orbit.label,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    nickname.ifBlank { "No name set" },
                    color = if (nickname.isBlank()) Orbit.label3 else Orbit.label,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text("This desktop", color = Orbit.label3, fontSize = 11.sp)
            }
        }

        Spacer(Modifier.height(20.dp))
        FieldLabel("Name")
        InputBox(
            value = nickname,
            placeholder = "What people see when you write to them",
            onValueChange = { nickname = it.take(32); state.setNickname(nickname) },
        )

        Spacer(Modifier.height(14.dp))
        FieldLabel("About")
        InputBox(
            value = bio,
            placeholder = "One line, optional",
            height = 64.dp,
            onValueChange = { bio = it.take(140); state.setBio(bio) },
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "A name is not proof of anything. Anyone can pick any name, so compare " +
                "safety numbers before you trust who you are talking to.",
            color = Orbit.label3,
            fontSize = 11.sp,
            lineHeight = 16.sp,
        )

        Spacer(Modifier.height(22.dp))
        PanelDivider()
        Spacer(Modifier.height(18.dp))

        FieldLabel("Your address")
        SelectableText(state.account?.address.orEmpty())
        Spacer(Modifier.height(10.dp))
        Row {
            GhostButton("Copy address") { state.account?.address?.let(state::copyToClipboard) }
        }

        Spacer(Modifier.height(22.dp))
        PanelDivider()
        Spacer(Modifier.height(18.dp))

        FieldLabel("Scan this to add me")
        Spacer(Modifier.height(10.dp))
        state.myQrPayload?.let { payload ->
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                QrCodeView(payload)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Point the PrivaMesh app on a phone at this code. It carries your " +
                    "public key and your name, nothing secret.\n\n" +
                    "Your key includes a post-quantum part, which makes this a dense " +
                    "code. If a phone struggles with it, open it full size or send " +
                    "the link instead - the link always works.",
                color = Orbit.label3,
                fontSize = 11.sp,
                lineHeight = 16.sp,
            )
            Spacer(Modifier.height(10.dp))
            GhostButton("Show it full size") { state.open(AppState.Panel.BIG_QR) }
        }

        Spacer(Modifier.height(14.dp))
        state.myInviteLink?.let { link ->
            GhostButton("Copy invite link") { state.copyToClipboard(link) }
        }

        Spacer(Modifier.height(22.dp))
        PanelDivider()
        Spacer(Modifier.height(18.dp))

        FieldLabel("Passcode")
        Spacer(Modifier.height(6.dp))
        Text(
            if (state.isPasscodeSet) "This app asks for a passcode when it starts."
            else "Anyone who can use this Windows account can open this app.",
            color = Orbit.label2,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(10.dp))
        GhostButton(if (state.isPasscodeSet) "Change passcode" else "Set a passcode") {
            state.open(AppState.Panel.PASSCODE)
        }
    }
}

/**
 * Setting, changing or removing the passcode.
 *
 * What it does and does not do is stated plainly. It stops the person who sits
 * down at an unlocked machine. It does not encrypt the account: the keys are
 * sealed by Windows to this user either way, and claiming more than that would
 * be the kind of promise this project exists not to make.
 */
@Composable
fun PasscodePanel(state: AppState, onClose: () -> Unit) {
    val alreadySet = state.isPasscodeSet
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var done by remember { mutableStateOf<String?>(null) }

    OverlayPanel(title = if (alreadySet) "Change passcode" else "Set a passcode", onClose = onClose) {
        Text(
            "A passcode stops someone who sits down at this machine while you are " +
                "signed in. It does not encrypt your account: Windows already seals " +
                "your keys to this user, and a passcode cannot add to that.",
            color = Orbit.label2,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Four digits is 10 000 combinations. That holds up only because guessing " +
                "is slowed down: six tries, then a wait that doubles each time. " +
                "Longer is better.",
            color = Orbit.label3,
            fontSize = 11.sp,
            lineHeight = 16.sp,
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

        (done ?: state.notice)?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = Orbit.label, fontSize = 12.sp)
        }

        Spacer(Modifier.height(18.dp))
        PrimaryButton("Save") {
            done = when {
                next != confirm -> "Those two do not match."
                // The vault checks the length too; saying it here means the user
                // does not have to guess what "could not save" meant.
                next.length < 6 -> "A passcode is at least 6 digits."
                state.setPasscode(next, current.ifBlank { null }) -> "Saved."
                else -> null
            }
            if (done == "Saved.") { current = ""; next = ""; confirm = "" }
        }

        if (alreadySet) {
            Spacer(Modifier.height(10.dp))
            GhostButton("Remove passcode") {
                done = if (state.removePasscode(current)) "Removed." else null
            }

            Spacer(Modifier.height(24.dp))
            PanelDivider()
            Spacer(Modifier.height(20.dp))
            AutoLockSection(state)

            Spacer(Modifier.height(24.dp))
            PanelDivider()
            Spacer(Modifier.height(20.dp))
            DuressSection(state)
        }
    }
}

/**
 * Locking the window after a spell of no input.
 *
 * This is the setting that does the work on a desktop. A phone gets pocketed;
 * a PC gets left unlocked in a room with other people in it, which is the
 * situation the passcode is actually for.
 */
@Composable
private fun AutoLockSection(state: AppState) {
    Text("Lock automatically", color = Orbit.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(6.dp))
    Text(
        "After this long with no typing or mouse movement, PrivaMesh locks itself " +
            "and clears the conversation off the screen.",
        color = Orbit.label2,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    )

    Spacer(Modifier.height(12.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        org.privamesh.desktop.data.AutoLock.After.entries.forEach { option ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable { state.chooseAutoLock(option) },
            ) {
                RadioDot(selected = state.autoLockAfter == option)
                Spacer(Modifier.width(10.dp))
                Text(option.label, color = Orbit.label, fontSize = 13.sp)
            }
        }
    }

    if (state.autoLockAfter == org.privamesh.desktop.data.AutoLock.After.NEVER) {
        Spacer(Modifier.height(10.dp))
        Text(
            "With this off, the app stays open until you lock it yourself.",
            color = Orbit.label3,
            fontSize = 11.sp,
        )
    }
}

/** A round mark for a one-of-several choice; the square one means on or off. */
@Composable
private fun RadioDot(selected: Boolean) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(18.dp)
            .background(Orbit.bg0.copy(alpha = 0.6f), androidx.compose.foundation.shape.CircleShape)
            .border(0.75.dp, if (selected) Orbit.label else Orbit.label3, androidx.compose.foundation.shape.CircleShape),
    ) {
        if (selected) {
            Box(
                Modifier
                    .size(8.dp)
                    .background(Orbit.label, androidx.compose.foundation.shape.CircleShape),
            )
        }
    }
}

/**
 * The second code: the one that destroys the account instead of opening it.
 *
 * For the situation where someone is made to unlock the app - a border, a search,
 * a person standing over them. Entering it wipes everything on this machine and
 * leaves the first-run screen behind, with nothing that says a wipe happened.
 *
 * The screen is blunt about the two things it cannot do, because a safety feature
 * that is believed to do more than it does is worse than none.
 */
@Composable
private fun DuressSection(state: AppState) {
    var duress by remember { mutableStateOf("") }
    var passcode by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<String?>(null) }

    Text("Duress code", color = Orbit.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
    Text(
        "A second code that wipes this account instead of unlocking it. Everything " +
            "on this machine goes - messages, contacts, keys, both codes - and what " +
            "is left looks like PrivaMesh was just installed.",
        color = Orbit.label2,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    )

    Spacer(Modifier.height(12.dp))
    Text(
        "What it cannot do:\n" +
            "  It cannot erase the chain. Messages you already sent stay there for " +
            "good. Without your keys nobody can read them, but the fact that your " +
            "address sent messages is public and permanent.\n" +
            "  It cannot undo a copy. If someone imaged this disk earlier, wiping " +
            "now does not reach that copy.\n" +
            "  It cannot be undone. Your recovery phrase brings the account back, " +
            "but the conversations on this machine are gone.",
        color = Orbit.label3,
        fontSize = 11.sp,
        lineHeight = 17.sp,
    )

    Spacer(Modifier.height(16.dp))
    if (state.isDuressSet) {
        Text("A duress code is set.", color = Orbit.label, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
    }

    FieldLabel(if (state.isDuressSet) "New duress code" else "Duress code")
    DigitsBox(duress) { duress = it }
    Spacer(Modifier.height(12.dp))
    FieldLabel("Your passcode, to confirm")
    DigitsBox(passcode) { passcode = it }

    (result ?: state.notice)?.let {
        Spacer(Modifier.height(10.dp))
        Text(it, color = Orbit.label, fontSize = 12.sp)
    }

    Spacer(Modifier.height(14.dp))
    PrimaryButton(if (state.isDuressSet) "Replace duress code" else "Set duress code") {
        result = if (state.setDuressPasscode(duress, passcode)) {
            duress = ""; passcode = ""
            "Saved. Entering it at the lock screen erases this account."
        } else {
            null
        }
    }

    if (state.isDuressSet) {
        Spacer(Modifier.height(10.dp))
        GhostButton("Remove duress code") {
            result = if (state.removeDuressPasscode(passcode)) {
                passcode = ""
                "Removed."
            } else {
                null
            }
        }
    }
}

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
            Text("PrivaMesh", color = Orbit.label, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                if (waiting) "Too many attempts" else "Enter your passcode",
                color = Orbit.label2,
                fontSize = 13.sp,
            )

            Spacer(Modifier.height(24.dp))
            Box(Modifier.width(240.dp)) {
                DigitsBox(passcode, enabled = !waiting, onSubmit = ::submit) { passcode = it }
            }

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

            Spacer(Modifier.height(20.dp))
            PrimaryButton("Unlock", enabled = !waiting) { submit() }

            Spacer(Modifier.height(20.dp))
            Text(
                "There is no way to reset this. Your recovery phrase is the only\n" +
                    "way back into this account.",
                color = Orbit.label3,
                fontSize = 11.sp,
                lineHeight = 16.sp,
            )
        }
    }
}

// MARK: - Small pieces

@Composable
private fun FieldLabel(text: String) {
    Text(text, color = Orbit.label2, fontSize = 12.sp)
}

@Composable
private fun InputBox(
    value: String,
    placeholder: String,
    height: Dp = 40.dp,
    onValueChange: (String) -> Unit,
) {
    Spacer(Modifier.height(6.dp))
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = height)
            .background(Orbit.panel, RoundedCornerShape(10.dp))
            .border(0.75.dp, Orbit.hairline, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        if (value.isEmpty()) Text(placeholder, color = Orbit.label3, fontSize = 13.sp)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(color = Orbit.label, fontSize = 13.sp),
            cursorBrush = SolidColor(Orbit.label),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** mm:ss while a cooldown is long, plain seconds while it is short. */
private fun countdown(seconds: Long): String =
    if (seconds < 60) "$seconds s" else "%d:%02d".format(seconds / 60, seconds % 60)

/** Digits only, masked. Anything else typed is dropped rather than rejected later. */
@Composable
private fun DigitsBox(
    value: String,
    enabled: Boolean = true,
    onSubmit: () -> Unit = {},
    onValueChange: (String) -> Unit,
) {
    Spacer(Modifier.height(6.dp))
    BasicTextField(
        value = value,
        enabled = enabled,
        onValueChange = { input -> onValueChange(input.filter { it.isDigit() }.take(12)) },
        textStyle = TextStyle(
            color = if (enabled) Orbit.label else Orbit.label3,
            fontSize = 15.sp,
            fontFamily = FontFamily.Monospace,
        ),
        cursorBrush = SolidColor(Orbit.label),
        visualTransformation = PasswordVisualTransformation('*'),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
        modifier = Modifier
            .fillMaxWidth()
            .background(Orbit.panel, RoundedCornerShape(10.dp))
            .border(0.75.dp, Orbit.hairline, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 12.dp),
    )
}

@Composable
private fun SelectableText(text: String) {
    Spacer(Modifier.height(6.dp))
    Text(
        text,
        color = Orbit.label,
        fontSize = 12.sp,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier
            .fillMaxWidth()
            .background(Orbit.panel, RoundedCornerShape(10.dp))
            .border(0.75.dp, Orbit.hairline, RoundedCornerShape(10.dp))
            .padding(12.dp),
    )
}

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
        Modifier.fillMaxSize().background(Orbit.bg0).clickable(onClick = onClose),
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
                Text("Scan with PrivaMesh on a phone. Click anywhere to close.", color = Orbit.label3, fontSize = 12.sp)
            }
        }
    }
}
