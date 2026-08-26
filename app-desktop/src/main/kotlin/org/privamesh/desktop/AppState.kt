package org.privamesh.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.privamesh.chain.Bip39
import org.privamesh.crypto.ContactCard
import org.privamesh.crypto.InviteLink
import org.privamesh.crypto.PasscodeVault
import org.privamesh.crypto.SafetyNumber
import org.privamesh.messaging.Nicknames
import org.privamesh.chain.SolanaRpcClient
import org.privamesh.desktop.data.DesktopAccount
import org.privamesh.desktop.data.DesktopMessenger
import org.privamesh.desktop.data.DesktopDirectory
import org.privamesh.desktop.data.DesktopProfile
import org.privamesh.desktop.data.QrCode
import org.privamesh.desktop.data.DemoSeed
import org.privamesh.desktop.data.DesktopStore
import org.privamesh.desktop.data.SecretStores
import org.privamesh.desktop.data.FeeWallet
import org.privamesh.desktop.data.AutoLock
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
        /** An account exists and is locked behind a passcode. */
        data object Locked : Screen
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

    /**
     * The last line and the unread count for each conversation.
     *
     * Kept beside the contacts rather than inside them: a contact row without a
     * preview is a list of addresses, which is not a messenger.
     */
    var summaries by mutableStateOf<Map<String, ConversationSummary>>(emptyMap())
        private set

    data class ConversationSummary(
        val preview: String,
        val outgoing: Boolean,
        val at: Long?,
        val unread: Long,
    )

    var balance by mutableStateOf<FeeWallet.Balance>(FeeWallet.Balance.Unknown)
        private set

    /** Set when something the user did could not be done, cleared when they act again. */
    var notice by mutableStateOf<String?>(null)

    /** Which overlay is open, if any. */
    enum class Panel { ADD_CONTACT, SAFETY_NUMBER, SETTINGS, BIG_QR }

    var panel by mutableStateOf<Panel?>(null)
        private set

    fun open(panel: Panel) { this.panel = panel; notice = null }
    fun closePanel() { panel = null }

    /**
     * Which page of settings is showing, as a small stack.
     *
     * Settings is one panel with pages rather than four unrelated overlays: the
     * passcode used to live inside the profile and the duress code inside the
     * passcode screen, which put the most consequential setting in the app three
     * unmarked steps deep.
     */
    var settingsPage by mutableStateOf(SettingsPage.ROOT)
        private set

    fun openSettings(page: SettingsPage = SettingsPage.ROOT) {
        settingsPage = page
        notice = null
        panel = Panel.SETTINGS
    }

    fun settingsBack() {
        notice = null
        settingsPage = when (settingsPage) {
            SettingsPage.PASSCODE, SettingsPage.DURESS -> SettingsPage.SECURITY
            else -> SettingsPage.ROOT
        }
    }

    /** Said when someone presses Add with an empty box, instead of doing nothing. */
    fun noteMissingInvite() {
        notice = "Paste the invite link they sent you first."
    }

    /** The same, for the restore screen. */
    fun noteMissingPhrase() {
        notice = "Type or paste your 12 words first."
    }

    /** The contact whose conversation is open. */
    val selectedContact: Contact?
        get() = contacts.firstOrNull { it.id == selectedContactId }

    /**
     * The card other people add: address, public bundle, and a chosen name.
     *
     * The bundle is signed by the wallet that owns the address, exactly as iOS
     * does it. Without that signature a scanner has no way to tell a real card
     * from one someone swapped the keys in, and the registry rejects it outright.
     */
    private val myCard: ContactCard?
        get() {
            val account = account ?: return null
            val bundle = runCatching {
                account.identity.prekeyBundle().walletSigned(account.address, account.feeWallet.seed)
            }.getOrElse { account.identity.prekeyBundle() }

            return ContactCard(
                address = account.address,
                bundle = bundle.base64Encoded,
                profile = profile?.snapshot(),
            )
        }

    /** The custom-scheme form, which opens the app directly when it is installed. */
    val myAppLink: String?
        get() = myCard?.let { InviteLink.appUrl(it) }

    /** The card as the app accepts it pasted: base64, the same string a QR carries. */
    val myCardCode: String?
        get() = myCard?.qrPayload

    /** My own invite link, for handing to someone. Carries the public bundle only. */
    val myInviteLink: String?
        get() = myCard?.let { InviteLink.url(it) }

    /** The same card as a QR, for a phone to scan off this screen. */
    val myQrPayload: String?
        get() = myCard?.qrPayload

    /**
     * What this account calls itself. Not verified by anything, and never identity.
     *
     * Empty until an account is adopted, then the generated handle unless the user
     * typed their own - the same one the phones derive from this address.
     */
    var myNickname by mutableStateOf("")
        private set

    var myBio by mutableStateOf("")
        private set

    private var profile: DesktopProfile? = null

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

    /** The app passcode. Shared with the phones' logic, storage is this machine's. */
    private val passcodes = PasscodeVault(store.secrets, store.attempts)

    /**
     * Whether a passcode is set, as Compose state rather than a live query.
     *
     * These were plain getters onto the vault. Nothing recomposed when they
     * changed, so setting a passcode left the Security page showing "Set a
     * passcode" and no duress row until something else happened to redraw the
     * screen - which reads as "it did not work".
     */
    var isPasscodeSet by mutableStateOf(passcodes.isPasscodeSet)
        private set

    var isDuressSet by mutableStateOf(passcodes.isDuressSet)
        private set

    /** Re-read both after anything that could have changed them. */
    private fun refreshLockState() {
        isPasscodeSet = passcodes.isPasscodeSet
        isDuressSet = passcodes.isDuressSet
    }

    /** Set while the lock screen is refusing attempts. */
    var lockNotice by mutableStateOf<String?>(null)
        private set

    /**
     * Seconds left in the guessing cooldown, counted down while the lock screen
     * is up.
     *
     * Shown rather than hidden: a passcode box that silently ignores what you
     * type reads as a broken app, and the person waiting has no idea whether to
     * try again in five seconds or five minutes.
     */
    var lockoutSecondsLeft by mutableStateOf(0L)
        private set

    private var pendingAccount: DesktopAccount? = null

    /** How long the window may sit untouched before it locks itself. */
    val autoLock = AutoLock()

    var autoLockAfter by mutableStateOf(autoLock.after)
        private set

    /** Set by the window on every keystroke and mouse event. */
    @Volatile
    private var lastInputAt: Long = System.currentTimeMillis()

    /**
     * The long-lived loops, held so they are replaced rather than stacked.
     *
     * Every unlock adopts the account again, and locking and unlocking is an
     * ordinary thing to do several times a day. Starting a fresh loop each time
     * left the app with a pile of them: more RPC traffic than anyone asked for,
     * and two pollers decrypting the same arrival at once - a race over ratchet
     * state, not a performance problem.
     */
    private var pollJob: Job? = null
    private var idleJob: Job? = null
    private var lockoutJob: Job? = null

    /** Looking someone up by handle, and being findable by one. */
    private var directory: DesktopDirectory? = null

    /** What a registry search is doing right now, for the add-contact panel. */
    var searchState by mutableStateOf<SearchState>(SearchState.Idle)
        private set

    sealed interface SearchState {
        data object Idle : SearchState
        data object Searching : SearchState
        data class Found(val handle: String, val address: String) : SearchState
        data class NotFound(val query: String) : SearchState
    }

    /** Whether this account's handle is published where a phone can find it. */
    var publishState by mutableStateOf<String?>(null)
        private set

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
            when {
                existing == null -> screen = Screen.Welcome
                // isPasscodeSet answers YES when the store cannot be read, so an
                // unreadable store locks the app rather than opening it.
                passcodes.isPasscodeSet -> {
                    pendingAccount = existing
                    screen = Screen.Locked
                    startLockoutTicker()
                }
                else -> adopt(existing)
            }
        }
    }

    private suspend fun adopt(account: DesktopAccount) {
        this.account = account
        profile = DesktopProfile(account.address).also {
            myNickname = it.displayName()
            myBio = it.bio
        }
        messenger = DesktopMessenger(store, account, chain, chain)
        wallet = FeeWallet(chain, account.address)
        directory = DesktopDirectory(account, chain)
        screen = Screen.Main
        refreshContacts()
        refreshBalance()
        startPolling()
        startIdleWatch()
        checkForUpdates()
        noteUserInput()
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

    // MARK: - Locking

    /**
     * Lock the window now.
     *
     * Everything on screen goes with it. Leaving the conversation list behind a
     * lock screen would defeat the point: the messages are what someone walking
     * past would read.
     */
    fun lock() {
        val account = account ?: return
        if (!passcodes.isPasscodeSet) {
            notice = "Set a passcode first, or there is nothing to unlock with."
            return
        }

        pendingAccount = account
        this.account = null
        messenger = null
        wallet = null
        pollJob?.cancel()
        pollJob = null
        idleJob?.cancel()
        idleJob = null
        contacts = emptyList()
        messages = emptyList()
        selectedContactId = null
        panel = null
        lockNotice = null
        screen = Screen.Locked
        startLockoutTicker()
    }

    /** True when locking is possible at all, which is what the button reflects. */
    val canLock: Boolean get() = screen is Screen.Main && isPasscodeSet

    fun noteUserInput() {
        lastInputAt = System.currentTimeMillis()
    }

    fun chooseAutoLock(after: AutoLock.After) {
        autoLock.after = after
        autoLockAfter = after
        noteUserInput()
    }

    /**
     * Lock the window after a spell of no keyboard or mouse input.
     *
     * A desktop gets walked away from in a way a phone does not, so this is the
     * case that actually protects someone: the machine is unlocked, the app is
     * open, and its owner is in another room.
     */
    private fun startIdleWatch() {
        idleJob?.cancel()
        idleJob = scope.launch {
            while (isActive) {
                delay(IDLE_CHECK_MILLIS)
                if (screen !is Screen.Main || !passcodes.isPasscodeSet) continue
                if (autoLock.shouldLock(System.currentTimeMillis() - lastInputAt)) lock()
            }
        }
    }

    // MARK: - Lock screen

    /**
     * Try a passcode.
     *
     * Every outcome the vault distinguishes is kept distinct here. Collapsing
     * "cannot read the store" into "wrong passcode" would burn attempts and start
     * a cooldown for someone whose passcode is perfectly correct.
     */
    fun unlock(passcode: String) {
        if (lockoutSecondsLeft > 0) return
        if (passcode.isEmpty()) {
            lockNotice = "Enter your passcode."
            return
        }
        scope.launch {
            when (val result = withContext(Dispatchers.IO) { passcodes.verify(passcode) }) {
                PasscodeVault.Verification.Correct -> {
                    lockNotice = null
                    val account = pendingAccount
                    if (account == null) {
                        // Nothing to open. Reload rather than sit on a lock screen
                        // that accepts the passcode and then does nothing.
                        start()
                    } else {
                        // Anything thrown in here used to leave the window on the
                        // lock screen with no message: the right passcode, entered
                        // correctly, simply had no effect and there was no way to
                        // tell why.
                        runCatching { adopt(account) }
                            .onSuccess { pendingAccount = null }
                            .onFailure { failure ->
                                lockNotice = "Could not open the account: " +
                                    (failure.message ?: failure::class.simpleName ?: "unknown error")
                            }
                    }
                }
                // The duress code. No warning, no confirmation, no message
                // afterwards: the point is that the screen that follows is
                // indistinguishable from a machine where PrivaMesh was just
                // installed.
                PasscodeVault.Verification.Duress -> withContext(Dispatchers.IO) { destroyAccount() }
                is PasscodeVault.Verification.Incorrect -> {
                    lockoutSecondsLeft = ceilSeconds(result.lockoutRemainingMillis)
                    lockNotice = if (result.lockoutRemainingMillis > 0) null else "Wrong passcode."
                }
                PasscodeVault.Verification.LockedOut ->
                    lockoutSecondsLeft = ceilSeconds(passcodes.lockoutRemainingMillis)
                is PasscodeVault.Verification.Unavailable ->
                    lockNotice = "Cannot check the passcode right now: ${result.reason}"
                PasscodeVault.Verification.NotSet -> pendingAccount?.let { adopt(it) }
            }
        }
    }

    private fun ceilSeconds(millis: Long): Long =
        if (millis <= 0) 0 else (millis + 999) / 1000

    /**
     * Tick the cooldown down while the lock screen is up.
     *
     * Reads the vault rather than counting on its own, so a clock change or a
     * restart cannot shorten the wait: the deadline is what is stored.
     */
    private fun startLockoutTicker() {
        lockoutJob?.cancel()
        lockoutJob = scope.launch {
            while (isActive && screen is Screen.Locked) {
                val remaining = ceilSeconds(passcodes.lockoutRemainingMillis)
                if (remaining != lockoutSecondsLeft) {
                    lockoutSecondsLeft = remaining
                    if (remaining == 0L) lockNotice = null
                }
                delay(250)
            }
            lockoutSecondsLeft = 0
        }
    }

    /**
     * Erase the account from this machine.
     *
     * Everything local goes: the database, the keys, the passcode and the duress
     * code, the profile, the counters. What it cannot do is reach the chain -
     * the ciphertext of past messages stays there for good. Without the keys it
     * stays unreadable, but the fact that an address sent messages is public and
     * permanent, and no button here changes that.
     */
    private fun destroyAccount() {
        pollJob?.cancel()
        pollJob = null
        idleJob?.cancel()
        idleJob = null
        lockoutJob?.cancel()
        lockoutJob = null
        messenger = null
        wallet = null
        account?.let { runCatching { DesktopProfile(it.address).clear() } }
        account = null
        pendingAccount = null
        contacts = emptyList()
        messages = emptyList()
        selectedContactId = null
        myNickname = ""
        myBio = ""
        balance = FeeWallet.Balance.Unknown
        panel = null
        notice = null
        lockNotice = null

        runCatching { store.wipe() }
        refreshLockState()

        // Straight to the first-run screen, as if nothing had ever been here.
        screen = Screen.Welcome
    }

    /**
     * Set, change or remove the passcode.
     *
     * [current] is required whenever one is already set: without it, anyone who
     * walks up to an unlocked window could replace the passcode with their own.
     */
    fun setPasscode(new: String, current: String? = null): Boolean {
        val alreadySet = passcodes.isPasscodeSet
        if (alreadySet) {
            // confirms, not verify: this is a screen inside an already unlocked
            // window, and burning throttle attempts here lets someone lock
            // themselves out of their own account by mistyping in settings.
            if (!passcodes.confirms(current.orEmpty())) {
                notice = "That is not your current passcode."
                return false
            }
        }
        if (new.length < MIN_PASSCODE) {
            notice = "A passcode is at least $MIN_PASSCODE digits."
            return false
        }
        val stored = passcodes.setPasscode(new, length = new.length, replaceExisting = alreadySet)
        notice = if (stored) null else "Could not save the passcode on this machine."
        refreshLockState()
        return stored
    }

    fun removePasscode(current: String): Boolean {
        if (!passcodes.confirms(current)) {
            notice = "That is not your current passcode."
            return false
        }
        passcodes.wipe()
        notice = null
        refreshLockState()
        return true
    }

    /**
     * Set the code that wipes this account.
     *
     * Requires the real passcode, and refuses one that matches it: a code that
     * both unlocks and wipes would resolve as "unlock", leaving someone believing
     * they have a way out that does nothing.
     */
    fun setDuressPasscode(duress: String, currentPasscode: String): Boolean {
        if (!passcodes.isPasscodeSet) {
            notice = "Set a passcode first."
            return false
        }
        if (duress.length < MIN_PASSCODE) {
            notice = "A duress code is at least $MIN_PASSCODE digits."
            return false
        }
        val stored = passcodes.setDuressPasscode(duress, currentPasscode)
        refreshLockState()
        notice = when {
            stored -> null
            duress == currentPasscode -> "The duress code has to be different from your passcode."
            else -> "That is not your current passcode."
        }
        return stored
    }

    fun removeDuressPasscode(currentPasscode: String): Boolean {
        val removed = passcodes.removeDuressPasscode(currentPasscode)
        refreshLockState()
        notice = if (removed) null else "That is not your current passcode."
        return removed
    }

    // MARK: - Profile

    fun setNickname(value: String) {
        val profile = profile ?: return
        profile.nickname = value
        // Back to the generated handle when the field is cleared, rather than to
        // nothing: an account with no name at all is one nobody can refer to.
        myNickname = profile.displayName()
    }

    fun setBio(value: String) {
        val profile = profile ?: return
        profile.bio = value
        myBio = profile.bio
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
                val queries = store.db.schemaQueries
                val existing = queries.contactById(card.address).executeAsOneOrNull()

                if (existing != null) {
                    // Already known. Only the published parts are refreshed: the row
                    // also holds the ratchet, and overwriting that resets the
                    // session - messages stop decrypting on one side and nothing
                    // says why. People re-scan a QR for all sorts of ordinary
                    // reasons.
                    queries.refreshPublishedCard(
                        prekeyBundleBase64 = card.bundle,
                        displayName = card.profile?.nickname?.takeIf { it.isNotBlank() }
                            ?: existing.displayName,
                        id = card.address,
                    )
                } else {
                    queries.upsertContact(
                        id = card.address,
                        displayName = card.profile?.nickname?.takeIf { it.isNotBlank() }
                            // The same generated handle iOS and Android show for
                            // this address, so one person is one name everywhere.
                            ?: org.privamesh.messaging.Nicknames.generate(card.address),
                        prekeyBundleBase64 = card.bundle,
                        sessionData = null, myEphemeralKeyData = null, isSessionEstablished = 0L,
                        stealthRoot = null, isInitiator = 0L, sendIndex = 0L, recvIndex = 0L,
                        isSelf = 0L, profileData = null, ownerAddress = ownerAddress,
                        myNote = "", isMuted = 0L, isFavourite = 0L, inCircle = 0L, isBlocked = 0L,
                        isVerified = 0L, verifiedAt = null, knownIdentityKey = null,
                        keyChangedAt = null, disappearSeconds = 0L, paymentAddress = "",
                        consumedInitDigests = null,
                        createdAt = System.currentTimeMillis(),
                    )
                }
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

    /**
     * Add someone from a QR that is on the clipboard or in a file.
     *
     * A desktop rarely has a camera pointed at the other person's phone, so the
     * realistic path is a screenshot or a photo: copy the image, or pick the file.
     */
    /**
     * Look someone up by the handle they published.
     *
     * The registry is a public chain address, so this is a read of Solana rather
     * than a request to us. It only finds people who published - the handle is
     * derived from an address and is the same everywhere, but nothing is written
     * anywhere until someone chooses to publish it.
     */
    fun search(query: String) {
        val directory = directory ?: return
        if (query.isBlank()) {
            notice = "Type a handle to look for."
            return
        }

        searchState = SearchState.Searching
        scope.launch {
            val card = withContext(Dispatchers.IO) { runCatching { directory.find(query) }.getOrNull() }
            searchState = if (card == null) {
                SearchState.NotFound(query.trim())
            } else {
                addContact(card.qrPayload)
                SearchState.Found(query.trim(), card.address)
            }
        }
    }

    fun clearSearch() {
        searchState = SearchState.Idle
    }

    /**
     * Publish this account's handle so someone on a phone can find it.
     *
     * Costs one transaction and is permanent, so it is never automatic: the
     * registry is public, and a handle published there ties that name to this
     * address for good.
     */
    fun publishHandle() {
        val directory = directory ?: return
        publishState = "Publishing..."
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { directory.publish(myNickname.ifBlank { Nicknames.generate(account?.address.orEmpty()) }) }
            }
            publishState = result.fold(
                onSuccess = { inner ->
                    inner.fold(
                        onSuccess = { "Published. People can find you by name now." },
                        onFailure = { "Could not publish: ${it.message ?: "unknown error"}" },
                    )
                },
                onFailure = { "Could not publish: ${it.message ?: "unknown error"}" },
            )
            refreshBalance()
        }
    }

    fun addContactFromImage(file: java.io.File? = null) {
        scope.launch {
            val payload = withContext(Dispatchers.IO) {
                val image = if (file != null) {
                    runCatching { javax.imageio.ImageIO.read(file) }.getOrNull()
                } else {
                    clipboardImage()
                }
                image?.let { QrCode.decode(it) }
            }
            when {
                payload == null && file == null ->
                    notice = "No image on the clipboard. Copy a screenshot of the QR first."
                payload == null ->
                    notice = "No QR code found in that image."
                else -> addContact(payload)
            }
        }
    }

    private fun clipboardImage(): java.awt.image.BufferedImage? = runCatching {
        val clipboard = java.awt.Toolkit.getDefaultToolkit().systemClipboard
        clipboard.getData(java.awt.datatransfer.DataFlavor.imageFlavor) as? java.awt.Image
    }.getOrNull()?.let { image ->
        val width = image.getWidth(null)
        val height = image.getHeight(null)
        if (width <= 0 || height <= 0) return@let null
        java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB).also {
            val g = it.createGraphics()
            g.drawImage(image, 0, 0, null)
            g.dispose()
        }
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
        val (rows, summaryRows) = withContext(Dispatchers.IO) {
            store.db.schemaQueries.contactsForOwner(address).executeAsList() to
                store.db.schemaQueries.conversationSummaries(address).executeAsList()
        }
        contacts = rows
        summaries = summaryRows.associate { row ->
            row.contactId to ConversationSummary(
                preview = row.lastBody?.let { store.vault.readBody(it) }.orEmpty(),
                outgoing = (row.lastOutgoing ?: 0L) != 0L,
                at = row.lastAt,
                unread = row.unread,
            )
        }
    }

    private suspend fun refreshMessages() {
        val contactId = selectedContactId
        messages = if (contactId == null) emptyList() else withContext(Dispatchers.IO) {
            // Bodies are sealed on disk, so they are opened on the way to the
            // screen rather than left as base64 in front of the user.
            store.db.schemaQueries.messagesFor(contactId).executeAsList()
                .map { it.copy(body = store.vault.readBody(it.body)) }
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
        pollJob?.cancel()
        pollJob = scope.launch {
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

        /** Often enough that "1 minute" means about a minute, idle enough to cost
         *  nothing. */
        const val IDLE_CHECK_MILLIS = 5_000L

        /**
         * Four digits, which is 10 000 combinations.
         *
         * That is only defensible because guessing is throttled: six free tries,
         * then a cooldown that doubles up to an hour. It is a lock against a
         * person at the keyboard, not against someone with a copy of the disk -
         * and the screen says so.
         */
        const val MIN_PASSCODE = 4

        val demoRequested: Boolean
            get() = System.getProperty("privamesh.demo") == "true"
    }
}
