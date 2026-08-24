package org.privamesh.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.privamesh.chain.Bip39
import org.privamesh.crypto.ContactCard
import org.privamesh.crypto.InviteLink
import org.privamesh.crypto.SafetyNumber
import org.privamesh.chain.SolanaRpcClient
import org.privamesh.desktop.data.DesktopAccount
import org.privamesh.desktop.data.DesktopMessenger
import org.privamesh.desktop.data.DemoSeed
import org.privamesh.desktop.data.DesktopStore
import org.privamesh.desktop.data.SecretStores
import org.privamesh.desktop.data.FeeWallet
import org.privamesh.desktop.data.DesktopChain
import org.privamesh.desktop.data.SolanaChain
import org.privamesh.desktop.data.UpdateCheck
import org.privamesh.desktop.db.Contact
import org.privamesh.desktop.db.Message

/**
 * Everything the window needs to draw, in one observable place.
 *
 * Deliberately not a general-purpose architecture: a desktop messenger has one
 * window, one account and one selected conversation, and pretending otherwise
 * buys nothing. Anything that touches disk or the network runs off the UI thread;
 * the state it produces is read on it.
 */
class AppState(
    private val store: DesktopStore,
    private val scope: CoroutineScope,
    /** Solana in the shipped app, an in-memory chain under test. */
    private val chain: DesktopChain = SolanaChain(SolanaRpcClient(SolanaRpcClient.defaultEndpoints)),
    private val updates: UpdateCheck = UpdateCheck(),
) {
    /** Which screen the window is on. */
    sealed interface Screen {
        data object Loading : Screen
        /** No account on this machine yet. */
        data object Welcome : Screen
        /** A phrase was just generated and has to be written down before continuing. */
        data class ShowPhrase(val words: List<String>) : Screen
        data object Restore : Screen
        data object Main : Screen
    }

    var screen by mutableStateOf<Screen>(Screen.Loading)
        private set

    var account by mutableStateOf<DesktopAccount?>(null)
        private set

    var contacts by mutableStateOf<List<Contact>>(emptyList())
        private set

    var selectedContactId by mutableStateOf<String?>(null)
        private set

    var messages by mutableStateOf<List<Message>>(emptyList())
        private set

    var balance by mutableStateOf<FeeWallet.Balance>(FeeWallet.Balance.Unknown)
        private set

    /** Set when something the user did could not be done, cleared when they act again. */
    var notice by mutableStateOf<String?>(null)

    /** Which overlay is open, if any. */
    enum class Panel { ADD_CONTACT, SAFETY_NUMBER, WALLET, ABOUT }

    var panel by mutableStateOf<Panel?>(null)
        private set

    fun open(panel: Panel) { this.panel = panel; notice = null }
    fun closePanel() { panel = null }

    /** The contact whose conversation is open. */
    val selectedContact: Contact?
        get() = contacts.firstOrNull { it.id == selectedContactId }

    /** My own invite link, for handing to someone. Carries the public bundle only. */
    val myInviteLink: String?
        get() {
            val account = account ?: return null
            val card = ContactCard(
                address = account.address,
                bundle = account.identity.prekeyBundle().base64Encoded,
            )
            return InviteLink.url(card)
        }

    /** The 60 digits to compare with the open contact, or null if they have no key. */
    val safetyNumber: String?
        get() {
            val account = account ?: return null
            val contact = selectedContact ?: return null
            return SafetyNumber.digits(
                myBundleBase64 = account.identity.prekeyBundle().base64Encoded,
                myAddress = account.address,
                theirBundleBase64 = contact.prekeyBundleBase64,
                theirAddress = contact.id,
            )
        }

    /** A newer build, if one is published and the user left the check on. */
    var update by mutableStateOf<UpdateCheck.Result>(UpdateCheck.Result.Unknown)
        private set

    /** Whether this build asks privamesh.org about newer ones. */
    var updateChecksEnabled by mutableStateOf(updates.enabled)
        private set

    val version: String get() = UpdateCheck.installedVersion()

    private var messenger: DesktopMessenger? = null
    private var wallet: FeeWallet? = null

    // MARK: - Startup

    fun start() {
        scope.launch {
            // Screenshot/layout aid: --demo sets up an account with one populated
            // conversation. It refuses a store that already has contacts, so it
            // cannot land on top of a real account.
            if (demoRequested) withContext(Dispatchers.IO) { seedDemo() }

            val existing = withContext(Dispatchers.IO) { DesktopAccount.load(store.secrets) }
            if (existing == null) {
                screen = Screen.Welcome
            } else {
                adopt(existing)
            }
        }
    }

    private suspend fun adopt(account: DesktopAccount) {
        this.account = account
        messenger = DesktopMessenger(store, account, chain, chain)
        wallet = FeeWallet(chain, account.address)
        screen = Screen.Main
        refreshContacts()
        refreshBalance()
        startPolling()
        checkForUpdates()
        // In demo mode open the seeded conversation, so a screenshot shows the
        // layout with something in it rather than the empty-right-pane state.
        if (demoRequested) contacts.firstOrNull()?.let { select(it.id) }
    }

    // MARK: - Account

    fun createAccount() {
        scope.launch {
            val created = withContext(Dispatchers.IO) { DesktopAccount.create(store.secrets) }
            if (created == null) {
                notice = "Could not create an account on this machine."
                return@launch
            }
            // The phrase is shown once, before anything else happens: it is the
            // only copy, and there is no way to recover it later.
            screen = Screen.ShowPhrase(created.phrase)
        }
    }

    /** Called after the user confirms they wrote the phrase down. */
    fun phraseAcknowledged() {
        scope.launch {
            val account = withContext(Dispatchers.IO) { DesktopAccount.load(store.secrets) } ?: return@launch
            adopt(account)
        }
    }

    fun beginRestore() { screen = Screen.Restore; notice = null }
    fun backToWelcome() { screen = Screen.Welcome; notice = null }

    fun restore(input: String) {
        scope.launch {
            val words = Bip39.normalize(input)
            val result = withContext(Dispatchers.IO) { DesktopAccount.restore(words, store.secrets) }
            when (result) {
                is DesktopAccount.Restore.Restored -> adopt(result.account)
                // A mistyped word derives a valid but DIFFERENT account, so say
                // which word is wrong instead of leaving someone in an empty one.
                is DesktopAccount.Restore.Invalid -> notice = describe(result.validation)
                DesktopAccount.Restore.WouldOverwrite ->
                    notice = "This machine already has an account. Reset it first."
                DesktopAccount.Restore.StorageFailed ->
                    notice = "Could not save the phrase on this machine."
            }
        }
    }

    private fun describe(validation: Bip39.Validation): String = when (validation) {
        is Bip39.Validation.Valid -> ""
        is Bip39.Validation.WrongLength -> "A recovery phrase is 12 or 24 words; this one has ${validation.count}."
        is Bip39.Validation.UnknownWord ->
            "Word ${validation.position + 1} is not from the BIP-39 list: \"${validation.word}\""
        is Bip39.Validation.BadChecksum ->
            "That phrase is not valid. One of the words is wrong, or two are swapped."
    }

    // MARK: - Conversations

    fun select(contactId: String?) {
        selectedContactId = contactId
        scope.launch { refreshMessages() }
        if (contactId != null) {
            scope.launch(Dispatchers.IO) { store.db.schemaQueries.markRead(contactId) }
        }
    }

    fun send(text: String) {
        val contactId = selectedContactId ?: return
        val messenger = messenger ?: return
        if (text.isBlank()) return

        scope.launch {
            val result = withContext(Dispatchers.IO) { messenger.send(contactId, text.trim()) }
            when (result) {
                is DesktopMessenger.SendResult.Sent -> notice = null
                // The one failure the user can act on, so it is worded as an action.
                DesktopMessenger.SendResult.OutOfFunds ->
                    notice = "Out of funds. Top up your fee wallet to keep sending."
                is DesktopMessenger.SendResult.NoSuchContact ->
                    notice = "That contact is no longer here."
                is DesktopMessenger.SendResult.Failed ->
                    notice = "Could not send: ${result.reason}"
            }
            refreshMessages()
            refreshContacts()
            refreshBalance()
        }
    }

    /**
     * Add someone from an invite link.
     *
     * The link carries a published bundle, so it is checked before anything is
     * stored: a malformed one would otherwise become a contact that can never
     * receive a message.
     */
    fun addContact(link: String) {
        val ownerAddress = account?.address ?: return
        val card = InviteLink.card(link.trim()) ?: ContactCard.fromQRPayload(link.trim())
        if (card == null) {
            notice = "That does not look like a PrivaMesh invite link."
            return
        }
        if (!card.hasValidAddress) {
            notice = "That link carries an address Solana would not accept."
            return
        }
        if (card.address == ownerAddress) {
            notice = "That is your own link."
            return
        }

        scope.launch {
            withContext(Dispatchers.IO) {
                store.db.schemaQueries.upsertContact(
                    id = card.address,
                    displayName = card.profile?.nickname?.takeIf { it.isNotBlank() }
                        ?: card.address.take(8),
                    prekeyBundleBase64 = card.bundle,
                    sessionData = null, myEphemeralKeyData = null, isSessionEstablished = 0L,
                    stealthRoot = null, isInitiator = 0L, sendIndex = 0L, recvIndex = 0L,
                    isSelf = 0L, profileData = null, ownerAddress = ownerAddress,
                    myNote = "", isMuted = 0L, isFavourite = 0L, inCircle = 0L, isBlocked = 0L,
                    isVerified = 0L, verifiedAt = null, knownIdentityKey = null,
                    keyChangedAt = null, disappearSeconds = 0L, paymentAddress = "",
                    createdAt = System.currentTimeMillis(),
                )
            }
            refreshContacts()
            notice = null
            panel = null
            select(card.address)
        }
    }

    /** Mark the open contact verified, or take the mark off. Manual only. */
    fun setVerified(verified: Boolean) {
        val contactId = selectedContactId ?: return
        scope.launch {
            withContext(Dispatchers.IO) {
                store.db.schemaQueries.setVerified(
                    isVerified = if (verified) 1L else 0L,
                    verifiedAt = if (verified) System.currentTimeMillis() else null,
                    id = contactId,
                )
            }
            refreshContacts()
        }
    }

    /** Acknowledge a key change so the banner stops. */
    fun acknowledgeKeyChange() {
        val contactId = selectedContactId ?: return
        scope.launch {
            withContext(Dispatchers.IO) { store.db.schemaQueries.acknowledgeKeyChange(contactId) }
            refreshContacts()
        }
    }

    // MARK: - Updates

    /**
     * Ask once per launch, quietly.
     *
     * Nothing is downloaded here. The result is a link the user can choose to
     * follow, because a messenger that replaces its own binary is a messenger
     * that can be made to replace its own binary.
     */
    private fun checkForUpdates() {
        scope.launch {
            update = withContext(Dispatchers.IO) { updates.check() }
        }
    }

    fun setUpdateChecks(enabled: Boolean) {
        updates.enabled = enabled
        updateChecksEnabled = enabled
        if (!enabled) update = UpdateCheck.Result.Unknown else checkForUpdates()
    }

    fun dismissUpdate() { update = UpdateCheck.Result.Unknown }

    /** Hand a URL to the system browser. Nothing is opened inside the app. */
    fun openInBrowser(url: String) {
        runCatching {
            java.awt.Desktop.getDesktop().browse(java.net.URI(url))
        }.onFailure { notice = "Could not open $url" }
    }

    fun copyToClipboard(text: String) {
        runCatching {
            java.awt.Toolkit.getDefaultToolkit().systemClipboard
                .setContents(java.awt.datatransfer.StringSelection(text), null)
        }
    }

    // MARK: - Refresh

    private suspend fun refreshContacts() {
        val address = account?.address ?: return
        contacts = withContext(Dispatchers.IO) {
            store.db.schemaQueries.contactsForOwner(address).executeAsList()
        }
    }

    private suspend fun refreshMessages() {
        val contactId = selectedContactId
        messages = if (contactId == null) emptyList() else withContext(Dispatchers.IO) {
            store.db.schemaQueries.messagesFor(contactId).executeAsList()
        }
    }

    private suspend fun refreshBalance() {
        val wallet = wallet ?: return
        balance = withContext(Dispatchers.IO) { wallet.balance() }
    }

    /**
     * Poll while the window is open.
     *
     * A desktop has no Doze and no background execution limits, so this is the
     * straightforward loop iOS uses rather than the compromise Android needs.
     */
    private fun startPolling() {
        scope.launch {
            while (isActive) {
                val messenger = messenger ?: break
                val summary = withContext(Dispatchers.IO) { runCatching { messenger.receive() }.getOrNull() }
                if (summary != null && summary.stored > 0) {
                    refreshContacts()
                    refreshMessages()
                }
                delay(POLL_INTERVAL_MILLIS)
            }
        }
    }

    private fun seedDemo() {
        val account = DesktopAccount.load(store.secrets) ?: DesktopAccount.create(store.secrets) ?: return
        val peer = DesktopAccount.create(SecretStores.forThisPlatform(store.root.resolve("demo-peer")))
            ?: DesktopAccount.load(SecretStores.forThisPlatform(store.root.resolve("demo-peer"))) ?: return
        DemoSeed.populate(store, account.address, peer)
    }

    private companion object {
        const val POLL_INTERVAL_MILLIS = 8_000L

        val demoRequested: Boolean
            get() = System.getProperty("privamesh.demo") == "true"
    }
}
