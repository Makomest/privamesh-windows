package org.privamesh.desktop

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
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

        state.panel?.let { panel ->
            when (panel) {
                AppState.Panel.ADD_CONTACT -> AddContactPanel(state, state::closePanel)
                AppState.Panel.SAFETY_NUMBER -> SafetyNumberPanel(state, state::closePanel)
                AppState.Panel.SETTINGS -> SettingsPanel(state, state::closePanel)
                AppState.Panel.BIG_QR -> BigQrPanel(state, state::closePanel)
            }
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
            EmptyState(
                icon = Icon.PERSON,
                title = "No conversations yet",
                detail = "Add someone with their invite link or QR.",
                action = "Add a contact",
                onAction = { state.open(AppState.Panel.ADD_CONTACT) },
            )
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(state.contacts, key = { it.id }) { contact ->
                    ContactRow(
                        contact = contact,
                        summary = state.summaries[contact.id],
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
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // The whole identity block is the way into settings, which is where
            // people look for it - not behind a gear in a corner.
            HeaderIdentity(state)

            IconButton(Icon.PLUS, "Add a contact") { state.open(AppState.Panel.ADD_CONTACT) }
            // Only shown when there is a passcode to unlock with. A lock button
            // that locks the window with no way back in would be a trap.
            if (state.canLock) {
                Spacer(Modifier.width(8.dp))
                IconButton(Icon.LOCK, "Lock PrivaMesh") { state.lock() }
            }
        }

        Spacer(Modifier.height(8.dp))
        // The balance is also the way in to the wallet: someone who reads "out of
        // funds" is already looking for where to top up.
        BalanceRow(state)
    }
}

@Composable
private fun RowScope.HeaderIdentity(state: AppState) {
    val feedback = rememberFeedback(pressScale = 0.99f)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .weight(1f)
            .background(
                Color.White.copy(alpha = 0.04f * feedback.lift),
                RoundedCornerShape(12.dp),
            )
            .clickable(
                interactionSource = feedback.interactionSource,
                indication = null,
            ) { state.openSettings() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Avatar(state.myNickname.ifBlank { state.account?.address.orEmpty() }, size = 32.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                state.myNickname.ifBlank {
                    state.account?.address?.let { it.take(6) + "…" + it.takeLast(4) } ?: ""
                },
                color = Orbit.label,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text("Settings", color = Orbit.label3, fontSize = 11.sp)
        }
        Icon(
            Icon.CHEVRON_RIGHT,
            size = 13.dp,
            tint = Orbit.label3.copy(alpha = 0.5f + 0.5f * feedback.lift),
        )
    }
}

@Composable
private fun BalanceRow(state: AppState) {
    val feedback = rememberFeedback(pressScale = 0.99f)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Color.White.copy(alpha = 0.04f * feedback.lift),
                RoundedCornerShape(10.dp),
            )
            .clickable(
                interactionSource = feedback.interactionSource,
                indication = null,
            ) { state.openSettings(SettingsPage.WALLET) }
            .padding(horizontal = 8.dp, vertical = 7.dp),
    ) {
        Icon(Icon.WALLET, size = 14.dp, tint = Orbit.label3)
        Spacer(Modifier.width(9.dp))
        BalanceLine(state.balance)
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
        TextAction("Download", emphasis = true, onClick = onDownload)
        Spacer(Modifier.width(4.dp))
        TextAction("Later", onClick = onDismiss)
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
private fun ContactRow(
    contact: Contact,
    summary: AppState.ConversationSummary?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val feedback = rememberFeedback(pressScale = 0.995f)
    val fill by animateColorAsState(
        targetValue = when {
            selected -> Orbit.panel
            feedback.isHovered -> Color.White.copy(alpha = 0.04f)
            else -> Color.Transparent
        },
        animationSpec = Motion.touchSpec(),
        label = "row",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(fill)
            .clickable(
                interactionSource = feedback.interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Avatar(contact.displayName)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    contact.displayName.ifBlank { org.privamesh.messaging.Nicknames.generate(contact.id) },
                    color = Orbit.label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (contact.isVerified != 0L) {
                    Spacer(Modifier.width(6.dp))
                    VerifiedMark()
                }
                Spacer(Modifier.weight(1f))
                summary?.at?.let {
                    Text(clock(it), color = Orbit.label3, fontSize = 10.sp)
                }
            }

            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val line = when {
                    contact.keyChangedAt != null -> "Key changed - verify again"
                    summary?.preview.isNullOrBlank() -> "No messages yet"
                    // "You: " is how anyone reading a list knows which way the
                    // last line went without opening the chat.
                    summary.outgoing -> "You: ${summary.preview}"
                    else -> summary.preview
                }
                Text(
                    line,
                    color = if (contact.keyChangedAt != null) Orbit.label2 else Orbit.label3,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                summary?.unread?.let { unread ->
                    if (unread > 0) {
                        Spacer(Modifier.width(8.dp))
                        CountBadge(unread)
                    }
                }
            }
        }
    }
}

/**
 * What a pane shows when it has nothing in it.
 *
 * A line of grey text in the middle of a black rectangle reads as a screen that
 * failed to load. An icon, a sentence and, where there is one, the action that
 * fills the space, reads as a state.
 */
@Composable
private fun EmptyState(
    icon: Icon,
    title: String,
    detail: String,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, size = 26.dp, tint = Orbit.label3.copy(alpha = 0.5f))
            Spacer(Modifier.height(14.dp))
            Text(title, color = Orbit.label2, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Text(
                detail,
                color = Orbit.label3,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 260.dp),
            )
            if (action != null && onAction != null) {
                Spacer(Modifier.height(18.dp))
                GhostButton(action, icon = Icon.PLUS, onClick = onAction)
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
        modifier = Modifier.size(14.dp).background(Orbit.label, CircleShape),
    ) {
        Icon(Icon.CHECK, size = 9.dp, tint = Orbit.ink)
    }
}

@Composable
private fun Avatar(name: String, size: androidx.compose.ui.unit.Dp = 34.dp) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .background(Orbit.panel, CircleShape)
            .border(0.75.dp, Orbit.hairline, CircleShape),
    ) {
        Text(
            name.take(1).uppercase().ifBlank { "?" },
            color = Orbit.label2,
            fontSize = (size.value * 0.42f).sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/**
 * A word that acts as a button, used in the thin bars where a pill would be too
 * heavy. It still has to react to the pointer, or it reads as a label.
 */
@Composable
private fun TextAction(label: String, emphasis: Boolean = false, onClick: () -> Unit) {
    val feedback = rememberFeedback()

    Text(
        label,
        color = if (emphasis) Orbit.label else Orbit.label3.copy(alpha = 0.75f + 0.25f * feedback.lift),
        fontSize = 12.sp,
        fontWeight = if (emphasis) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier
            .background(
                Color.White.copy(alpha = 0.06f * feedback.lift),
                RoundedCornerShape(8.dp),
            )
            .clickable(
                interactionSource = feedback.interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

// MARK: - Right pane

@Composable
private fun ConversationPane(state: AppState, contact: Contact?, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxHeight()) {
        if (contact == null) {
            EmptyState(
                icon = Icon.SEND,
                title = "Pick a conversation",
                detail = "Messages here go out as Solana transactions this machine pays for.",
            )
            return@Column
        }

        ConversationHeader(contact) { state.open(AppState.Panel.SAFETY_NUMBER) }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Orbit.hairline))

        if (state.messages.isEmpty()) {
            Box(Modifier.weight(1f)) {
                EmptyState(
                    icon = Icon.SHIELD,
                    title = "No messages yet",
                    detail = "Say something. It is encrypted on this machine before it " +
                        "goes anywhere, and only they can read it.",
                )
            }
        } else {
            MessageList(state.messages, Modifier.weight(1f))
        }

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
        IconButton(Icon.SHIELD, "Verify contact", onClick = onVerify)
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
        Icon(Icon.WARNING, size = 16.dp, tint = Orbit.label)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("This contact's key changed", color = Orbit.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text("Compare safety numbers before continuing", color = Orbit.label2, fontSize = 11.sp)
        }
        TextAction("Verify", emphasis = true, onClick = onVerify)
        Spacer(Modifier.width(4.dp))
        // Dismissing only stops the banner. It does not mark anyone verified,
        // because nobody but the user can say that.
        TextAction("Dismiss", onClick = onDismiss)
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
        Box(
            Modifier
                .weight(1f)
                .background(Orbit.panel, RoundedCornerShape(14.dp))
                .border(0.75.dp, Orbit.hairline, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (draft.isEmpty()) {
                Text("Message", color = Orbit.label3, fontSize = 14.sp)
            }
            BasicTextField(
                value = draft,
                onValueChange = { if (it.length <= MAX_MESSAGE_CHARS) draft = it },
                textStyle = TextStyle(color = Orbit.label, fontSize = 14.sp),
                cursorBrush = SolidColor(Orbit.label),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Message" },
            )
            // Only once it matters: a counter on an empty box is noise, but a
            // message cut off at the padding limit without warning is worse.
            if (draft.length > MAX_MESSAGE_CHARS - 60) {
                Text(
                    "${MAX_MESSAGE_CHARS - draft.length}",
                    color = Orbit.label3,
                    fontSize = 10.sp,
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
            }
        }
        Spacer(Modifier.width(10.dp))

        val ready = draft.isNotBlank()
        val feedback = rememberFeedback(ready)
        val fill by animateColorAsState(
            targetValue = if (ready) Color.White.copy(alpha = 0.88f + 0.12f * feedback.lift) else Orbit.panel,
            animationSpec = Motion.touchSpec(),
            label = "send",
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .scale(feedback.scale)
                .background(fill, CircleShape)
                .clickable(
                    enabled = ready,
                    interactionSource = feedback.interactionSource,
                    indication = null,
                ) { submit() }
                .semantics { contentDescription = "Send" },
        ) {
            Icon(Icon.SEND, size = 16.dp, tint = if (ready) Orbit.ink else Orbit.label3)
        }
    }
}

/**
 * A message is padded into fixed buckets before encryption, and the largest one
 * a memo can carry is 512 bytes. Cutting the draft here keeps the limit visible
 * to the user instead of failing at send time.
 */
private const val MAX_MESSAGE_CHARS = 350

// The clock follows the machine's locale on purpose: unlike a balance, a time
// of day is meant to look the way this user expects.
private val clockFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

private fun clock(epochMillis: Long): String = clockFormat.format(Date(epochMillis))
