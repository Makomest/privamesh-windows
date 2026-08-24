package org.privamesh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.privamesh.desktop.data.FeeWallet
import org.privamesh.desktop.data.UpdateCheck
import org.privamesh.desktop.db.Contact
import org.privamesh.desktop.db.Message
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The landscape shell: conversations on the left, the open one on the right.
 *
 * The phone layout does not transfer - a single column in a 16:9 window wastes
 * most of the screen. Below [SINGLE_PANE_WIDTH] the split stops fitting and one
 * pane is shown at a time, which is also what a narrow window on a laptop becomes.
 */
@Composable
fun MainScreen(state: AppState) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Orbit.bg0)) {
        OrbitBackground()

        val wide = maxWidth >= SINGLE_PANE_WIDTH
        val selected = state.contacts.firstOrNull { it.id == state.selectedContactId }

        Column(Modifier.fillMaxSize()) {
            (state.update as? UpdateCheck.Result.Available)?.let { available ->
                UpdateBar(
                    version = available.version,
                    onDownload = { state.openInBrowser(available.downloadUrl) },
                    onDismiss = state::dismissUpdate,
                )
            }

            Row(Modifier.fillMaxWidth().weight(1f)) {
                if (wide || selected == null) {
                    ContactsPane(
                        state = state,
                        modifier = if (wide) Modifier.width(320.dp) else Modifier.fillMaxWidth(),
                    )
                }
                if (wide) {
                    Box(Modifier.width(1.dp).fillMaxHeight().background(Orbit.hairline))
                }
                if (wide || selected != null) {
                    ConversationPane(state, selected, Modifier.weight(1f))
                }
            }
        }

        when (state.panel) {
            AppState.Panel.ADD_CONTACT -> AddContactPanel(state, state::closePanel)
            AppState.Panel.SAFETY_NUMBER -> SafetyNumberPanel(state, state::closePanel)
            AppState.Panel.WALLET -> WalletPanel(state, state::closePanel)
            AppState.Panel.ABOUT -> AboutPanel(state, state::closePanel)
            AppState.Panel.PROFILE -> ProfilePanel(state, state::closePanel)
            AppState.Panel.PASSCODE -> PasscodePanel(state, state::closePanel)
            AppState.Panel.BIG_QR -> BigQrPanel(state, state::closePanel)
            null -> Unit
        }
    }
}

val SINGLE_PANE_WIDTH = 900.dp

// MARK: - Left pane

@Composable
private fun ContactsPane(state: AppState, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxHeight().background(Orbit.bg1)) {
        AccountHeader(state)
        Box(Modifier.fillMaxWidth().height(1.dp).background(Orbit.hairline))

        if (state.contacts.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    "No conversations yet.\nAdd someone with an invite link.",
                    color = Orbit.label3,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(state.contacts, key = { it.id }) { contact ->
                    ContactRow(
                        contact = contact,
                        selected = contact.id == state.selectedContactId,
                        onClick = { state.select(contact.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountHeader(state: AppState) {
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).clickable { state.open(AppState.Panel.PROFILE) },
            ) {
                Text("PrivaMesh", color = Orbit.label3, fontSize = 11.sp)
                Spacer(Modifier.height(2.dp))
                Text(
                    state.myNickname.ifBlank {
                        state.account?.address?.let { it.take(6) + "…" + it.takeLast(6) } ?: ""
                    },
                    color = Orbit.label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            IconAction("+", "Add a contact") { state.open(AppState.Panel.ADD_CONTACT) }
            Spacer(Modifier.width(8.dp))
            IconAction("i", "About PrivaMesh") { state.open(AppState.Panel.ABOUT) }
            // Only shown when there is a passcode to unlock with. A lock button
            // that locks the window with no way back in would be a trap.
            if (state.canLock) {
                Spacer(Modifier.width(8.dp))
                IconAction("\u23FB", "Lock PrivaMesh") { state.lock() }
            }
        }
        Spacer(Modifier.height(10.dp))
        // The balance is also the way in to the wallet: someone who reads "out of
        // funds" is already looking for where to top up.
        Box(Modifier.clickable { state.open(AppState.Panel.WALLET) }) {
            BalanceLine(state.balance)
        }
    }
}

/**
 * A published newer build.
 *
 * A link, not an installer: this app never replaces its own binary, so there is
 * nothing here that could be made to install something else.
 */
@Composable
private fun UpdateBar(version: String, onDownload: () -> Unit, onDismiss: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Orbit.panel).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Version $version is available", color = Orbit.label, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(
            "Download",
            color = Orbit.label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickable(onClick = onDownload).padding(8.dp),
        )
        Text(
            "Later",
            color = Orbit.label3,
            fontSize = 12.sp,
            modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp),
        )
    }
}

/** A small square affordance, used where a full button would crowd the row. */
@Composable
private fun IconAction(glyph: String, label: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(30.dp)
            .background(Orbit.panel, CircleShape)
            .border(0.75.dp, Orbit.hairline, CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
    ) {
        Text(glyph, color = Orbit.label, fontSize = 15.sp)
    }
}

/**
 * The balance, in the terms the user cares about.
 *
 * An unreachable node says so rather than showing zero: telling someone they are
 * out of funds when the network is merely down sends them to top up an account
 * that is already full.
 */
@Composable
private fun BalanceLine(balance: FeeWallet.Balance) {
    val (text, emphasis) = when (balance) {
        is FeeWallet.Balance.Unknown -> "Balance unavailable" to Orbit.label3
        is FeeWallet.Balance.Known -> when {
            balance.isEmpty -> "Out of funds - top up to send" to Orbit.label
            balance.isLow -> "${balance.messagesLeft} messages left - top up soon" to Orbit.label
            else -> "${balance.messagesLeft} messages left" to Orbit.label2
        }
    }
    Text(text, color = emphasis, fontSize = 12.sp)
}

@Composable
private fun ContactRow(contact: Contact, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) Orbit.panel else Orbit.bg1)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Avatar(contact.displayName)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    contact.displayName.ifBlank { contact.id.take(8) },
                    color = Orbit.label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                if (contact.isVerified != 0L) {
                    Spacer(Modifier.width(6.dp))
                    VerifiedMark()
                }
            }
            if (contact.keyChangedAt != null) {
                Text("Key changed - verify again", color = Orbit.label2, fontSize = 11.sp)
            }
        }
    }
}

/**
 * The mark for a contact whose safety number the user compared by hand.
 *
 * Drawn, not an emoji: the platform renders emoji in full colour, and the whole
 * design spends no colour at all - attention is a white fill and nothing else.
 */
@Composable
private fun VerifiedMark() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(13.dp).background(Orbit.label, CircleShape),
    ) {
        Text("✓", color = Orbit.ink, fontSize = 8.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Avatar(name: String) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(34.dp)
            .background(Orbit.panel, CircleShape)
            .border(0.75.dp, Orbit.hairline, CircleShape),
    ) {
        Text(
            name.take(1).uppercase().ifBlank { "?" },
            color = Orbit.label2,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

// MARK: - Right pane

@Composable
private fun ConversationPane(state: AppState, contact: Contact?, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxHeight()) {
        if (contact == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Pick a conversation", color = Orbit.label3, fontSize = 14.sp)
            }
            return@Column
        }

        ConversationHeader(contact) { state.open(AppState.Panel.SAFETY_NUMBER) }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Orbit.hairline))

        MessageList(state.messages, Modifier.weight(1f))

        state.notice?.let { NoticeBar(it) }
        if (contact.keyChangedAt != null) {
            KeyChangeBar(
                onVerify = { state.open(AppState.Panel.SAFETY_NUMBER) },
                onDismiss = state::acknowledgeKeyChange,
            )
        }

        Composer(onSend = state::send)
    }
}

@Composable
private fun ConversationHeader(contact: Contact, onVerify: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Avatar(contact.displayName)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                contact.displayName.ifBlank { contact.id.take(8) },
                color = Orbit.label,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                if (contact.isVerified != 0L) "end-to-end encrypted, verified"
                else "end-to-end encrypted",
                color = Orbit.label3,
                fontSize = 11.sp,
            )
        }
        Spacer(Modifier.weight(1f))
        IconAction("✓", "Verify contact", onVerify)
    }
}

@Composable
private fun MessageList(messages: List<Message>, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()

    // Follow the conversation as it grows, the way every messenger does.
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(20.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        items(messages, key = { it.id }) { message ->
            when (message.kind) {
                "system" -> SystemNotice(message)
                else -> Bubble(message)
            }
        }
    }
}

@Composable
private fun Bubble(message: Message) {
    val outgoing = message.isOutgoing != 0L
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            horizontalAlignment = if (outgoing) Alignment.End else Alignment.Start,
            modifier = Modifier
                .widthIn(max = 520.dp)
                .background(
                    // The same two fills as the phones: 0.16 for mine, 0.075 for theirs.
                    if (outgoing) Orbit.hairline else Orbit.panel,
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (outgoing) 18.dp else 4.dp,
                        bottomEnd = if (outgoing) 4.dp else 18.dp,
                    ),
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(message.body, color = Orbit.label, fontSize = 14.sp, lineHeight = 20.sp)
            Spacer(Modifier.height(3.dp))
            Text(clock(message.sentAt), color = Orbit.label3, fontSize = 10.sp)
        }
    }
}

/** Something the app is saying, not a message from anyone: centred, not a bubble. */
@Composable
private fun SystemNotice(message: Message) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        Text(
            message.body,
            color = Orbit.label2,
            fontSize = 12.sp,
            modifier = Modifier
                .background(Orbit.panel, RoundedCornerShape(14.dp))
                .border(0.75.dp, Orbit.hairline, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 9.dp),
        )
    }
}

@Composable
private fun NoticeBar(text: String) {
    Row(
        Modifier.fillMaxWidth().background(Orbit.panel).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = Orbit.label, fontSize = 12.sp)
    }
}

@Composable
private fun KeyChangeBar(onVerify: () -> Unit, onDismiss: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Orbit.panel).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("This contact's key changed", color = Orbit.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text("Compare safety numbers before continuing", color = Orbit.label2, fontSize = 11.sp)
        }
        Text(
            "Verify",
            color = Orbit.label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickable(onClick = onVerify).padding(8.dp),
        )
        // Dismissing only stops the banner. It does not mark anyone verified,
        // because nobody but the user can say that.
        Text(
            "Dismiss",
            color = Orbit.label3,
            fontSize = 12.sp,
            modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp),
        )
    }
}

@Composable
private fun Composer(onSend: (String) -> Unit) {
    var draft by remember { mutableStateOf("") }

    fun submit() {
        val text = draft.trim()
        if (text.isEmpty()) return
        onSend(text)
        draft = ""
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(16.dp),
    ) {
        BasicTextField(
            value = draft,
            onValueChange = { if (it.length <= MAX_MESSAGE_CHARS) draft = it },
            textStyle = TextStyle(color = Orbit.label, fontSize = 14.sp),
            cursorBrush = SolidColor(Orbit.label),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { submit() }),
            modifier = Modifier
                .weight(1f)
                .background(Orbit.panel, RoundedCornerShape(14.dp))
                .border(0.75.dp, Orbit.hairline, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .background(if (draft.isBlank()) Orbit.panel else Orbit.label, CircleShape)
                .clickable(enabled = draft.isNotBlank()) { submit() },
        ) {
            Text("➤", color = if (draft.isBlank()) Orbit.label3 else Orbit.ink, fontSize = 15.sp)
        }
    }
}

/**
 * A message is padded into fixed buckets before encryption, and the largest one
 * a memo can carry is 512 bytes. Cutting the draft here keeps the limit visible
 * to the user instead of failing at send time.
 */
private const val MAX_MESSAGE_CHARS = 350

private val clockFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

private fun clock(epochMillis: Long): String = clockFormat.format(Date(epochMillis))
