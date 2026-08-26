package org.privamesh.desktop.data

import org.privamesh.chain.Keypair
import org.privamesh.chain.MemoTransactionBuilder
import org.privamesh.chain.PublicKey
import org.privamesh.chain.SolanaRpcClient
import org.privamesh.messaging.ChainMemo
import org.privamesh.messaging.ChainReader
import org.privamesh.messaging.ChatPayload
import org.privamesh.messaging.InboxScanner
import org.privamesh.messaging.SessionEngine
import java.util.UUID

/**
 * Sending and receiving, wired to the desktop's own storage and wallet.
 *
 * Everything cryptographic happens in the shared engine. What lives here is the
 * part that differs on a PC: the user pays for their own transactions, so running
 * out of funds is a real, actionable outcome and gets its own result rather than
 * being flattened into "error".
 */
class DesktopMessenger(
    private val store: DesktopStore,
    private val account: DesktopAccount,
    private val transport: Transport,
    private val chain: ChainReader,
    private val engine: SessionEngine = SessionEngine(account.identity),
) {

    /**
     * Putting a memo at an address, and knowing whether we can afford to.
     *
     * This is the seam between the protocol and Solana. It is an interface because
     * everything above it - X3DH, the ratchet, stealth addressing, storage, the fee
     * check - is then testable without a node. A serialized transaction cannot be
     * read back without a parser, and a test should not have to reverse one.
     */
    interface Transport {
        /** Submit one message and return its signature. */
        fun submit(destinationAddress: String, memoBase64: String, signer: Keypair): String

        /** Lamports available to pay fees with. */
        fun balanceLamports(address: String): Long
    }

    // MARK: - Sending

    sealed interface SendResult {
        data class Sent(val signature: String, val messageId: String) : SendResult

        /** The fee wallet cannot cover another message. Named separately because it
         *  is the one failure the user can actually do something about. */
        data object OutOfFunds : SendResult
        data class NoSuchContact(val contactId: String) : SendResult
        data class Failed(val reason: String) : SendResult
    }

    fun send(contactId: String, text: String): SendResult {
        val q = store.db.schemaQueries
        val contact = q.contactById(contactId).executeAsOneOrNull()
            ?: return SendResult.NoSuchContact(contactId)

        // Funds first: building a transaction we cannot pay for wastes the user's
        // time and risks leaving a message that looks half-sent.
        val balance = runCatching { transport.balanceLamports(account.address) }.getOrNull()
        if (balance != null && balance < FEE_FLOOR_LAMPORTS) return SendResult.OutOfFunds

        val state = Conversations.sessionState(store, contact)
        val outgoing = runCatching { engine.encrypt(ChatPayload.text(text), state) }
            .getOrElse { return SendResult.Failed("could not encrypt: ${it.message}") }

        val signature = runCatching {
            transport.submit(outgoing.destinationAddress, outgoing.memoBase64, account.feeWallet)
        }.getOrElse { return SendResult.Failed(it.message ?: "send failed") }

        // Only now may the session advance. Committing the new ratchet before the
        // transaction lands would leave us unable to re-send a message the
        // recipient never received.
        Conversations.save(store, outgoing.newState)

        val id = UUID.randomUUID().toString()
        q.insertMessage(
            id = id, contactId = contactId, body = storedBody(text), photoKey = null,
            isOutgoing = 1L, sentAt = System.currentTimeMillis(), status = "sent",
            isRead = 1L, kind = "text", feeLamports = null, deliverySeconds = null,
        )
        return SendResult.Sent(signature, id)
    }

    // MARK: - Receiving

    data class ScanSummary(val stored: Int, val scannedContacts: Int)

    /**
     * Poll every established conversation and store whatever decrypts.
     *
     * A desktop has no Doze and no background execution limits, so this can simply
     * run on a timer while the window is open. The compromise Android had to make
     * does not apply here.
     */
    fun receive(): ScanSummary {
        val q = store.db.schemaQueries
        val scanner = InboxScanner(engine, chain)
        var stored = 0
        var scanned = 0

        // A first message lands on the real address, not on a stealth chain: the
        // sender cannot derive one until the session exists. Skipping this step
        // means every conversation someone else starts is invisible.
        stored += acceptSessionInits(scanner)

        for (contact in q.establishedContacts(account.address).executeAsList()) {
            scanned++
            val state = Conversations.sessionState(store, contact)
            val seen = q.messagesFor(contact.id).executeAsList().map { it.id }.toSet()

            val result = runCatching { scanner.scan(state, seen) }.getOrNull() ?: continue

            for (message in result.messages) {
                // The chain hands back the same transaction again on the next poll.
                // The primary key makes a repeat insert a no-op, but counting it
                // would report arrivals that never happened.
                if (q.messageExists(message.signature).executeAsOne() > 0) continue

                q.insertMessage(
                    id = message.signature,
                    contactId = contact.id,
                    body = storedBody(message.payload.body),
                    photoKey = message.payload.photoKey,
                    isOutgoing = 0L,
                    // Block time is in seconds and can be absent on a very fresh
                    // transaction; falling back to now keeps ordering sane.
                    sentAt = message.blockTimeSeconds?.times(1000) ?: System.currentTimeMillis(),
                    status = "received",
                    isRead = 0L,
                    kind = message.payload.kind.name.lowercase(),
                    feeLamports = null,
                    deliverySeconds = null,
                )
                stored++
            }
            Conversations.save(store, result.newState)
        }
        return ScanSummary(stored, scanned)
    }

    /**
     * Pick up conversations that someone else started.
     *
     * The envelope carries the sender's messaging identity key, and on the
     * sponsored path that is the ONLY thing identifying them - the transaction
     * says nothing, which is the point. So a contact is matched by that key, and
     * a message from someone not in the address book is ignored rather than
     * turned into a stranger's chat.
     */
    private fun acceptSessionInits(scanner: InboxScanner): Int {
        val q = store.db.schemaQueries
        val known = q.contactsForOwner(account.address).executeAsList()
        val seen = known.flatMap { q.messagesFor(it.id).executeAsList() }.map { it.id }.toSet()

        val byIdentityKey = known.mapNotNull { contact ->
            val bundle = runCatching {
                org.privamesh.crypto.PrekeyBundle.fromBase64(contact.prekeyBundleBase64)
            }.getOrNull() ?: return@mapNotNull null
            bundle.dhIdentityKey.toList() to contact.id
        }.toMap()

        val accepted = runCatching {
            scanner.scanOwnAddress(account.address, seen) { identityKey ->
                byIdentityKey[identityKey.toList()] ?: UNKNOWN_SENDER
            }
        }.getOrNull().orEmpty()

        var stored = 0
        for (opening in accepted) {
            val message = opening.message
            val state = opening.state
            if (state.contactAddress == UNKNOWN_SENDER) continue
            if (q.messageExists(message.signature).executeAsOne() > 0) continue

            // An opener we have already accepted is ignored, whatever transaction
            // carries it. A session-init decrypts every time it is seen, so a copy
            // in a new transaction otherwise arrives as a fresh message from a
            // trusted contact - same identity key, so no key-change warning - and
            // rolls the live session back to it.
            val digest = opening.digest
            val contact = q.contactById(state.contactAddress).executeAsOneOrNull()
            if (digest != null && contact != null && contact.hasConsumedInit(digest)) continue

            Conversations.save(store, state)
            if (digest != null) {
                q.noteConsumedInit(
                    consumedInitDigests = withConsumedInit(contact?.consumedInitDigests, digest),
                    id = state.contactAddress,
                )
            }
            q.insertMessage(
                id = message.signature,
                contactId = state.contactAddress,
                body = storedBody(message.payload.body),
                photoKey = message.payload.photoKey,
                isOutgoing = 0L,
                sentAt = message.blockTimeSeconds?.times(1000) ?: System.currentTimeMillis(),
                status = "received",
                isRead = 0L,
                kind = message.payload.kind.name.lowercase(),
                feeLamports = null,
                deliverySeconds = null,
            )
            stored++
        }
        return stored
    }

    /**
     * Message text as it goes into the database.
     *
     * Sealed and then base64'd, because the column is TEXT. The file is ordinary
     * SQLite sitting in %APPDATA%: anything running as this user can open it, and
     * the messages were the first thing in there.
     */
    private fun storedBody(text: String): String =
        java.util.Base64.getEncoder().encodeToString(store.vault.sealText(text))

    /** True when this opener has already been accepted from this contact. */
    private fun org.privamesh.desktop.db.Contact.hasConsumedInit(digest: ByteArray): Boolean {
        val stored = consumedInitDigests ?: return false
        var offset = 0
        while (offset + DIGEST_BYTES <= stored.size) {
            if (stored.copyOfRange(offset, offset + DIGEST_BYTES).contentEquals(digest)) return true
            offset += DIGEST_BYTES
        }
        return false
    }

    /** The record with [digest] appended; the oldest entries fall off the front. */
    private fun withConsumedInit(stored: ByteArray?, digest: ByteArray): ByteArray {
        val appended = (stored ?: ByteArray(0)) + digest
        val maxBytes = MAX_CONSUMED_INITS * DIGEST_BYTES
        return if (appended.size > maxBytes) {
            appended.copyOfRange(appended.size - maxBytes, appended.size)
        } else {
            appended
        }
    }

    private companion object {
        const val DIGEST_BYTES = 32

        /** Enough for a contact who re-initialises now and then; a kilobyte a row. */
        const val MAX_CONSUMED_INITS = 32

        /** Two signatures plus the priority fee: what one message actually costs. */
        /** Shared with Android: the send path and the balance display must agree. */
        const val FEE_FLOOR_LAMPORTS = org.privamesh.chain.FeeWallet.LAMPORTS_PER_MESSAGE

        /** Marks a session init from someone who is not in the address book. */
        const val UNKNOWN_SENDER = ""
    }
}

/**
 * The real transport: assembles a self-paid Solana transaction and submits it.
 *
 * Self-paid is the whole difference from the phones, where the relay signs as fee
 * payer. Here the user's own wallet pays, so nothing of ours sits in the path.
 */
class SolanaTransport(private val rpc: SolanaRpcClient) : DesktopMessenger.Transport {

    override fun submit(destinationAddress: String, memoBase64: String, signer: Keypair): String {
        val tx = MemoTransactionBuilder.buildSelfPaidMessage(
            recipient = PublicKey.fromBase58(destinationAddress),
            memoBase64 = memoBase64,
            blockhash = rpc.latestBlockhash(),
            signer = signer,
            computeUnitLimit = COMPUTE_UNIT_LIMIT,
        )
        return rpc.sendTransaction(tx.serializeBase64())
    }

    override fun balanceLamports(address: String): Long = rpc.balanceLamports(address)

    private companion object {
        /** A 512-byte padding bucket exceeds the default compute budget and fails
         *  with "Program failed to complete" without this. Same value as on iOS. */
        const val COMPUTE_UNIT_LIMIT = 600_000u
    }
}

/** Reads memos through the shared RPC client, for [DesktopMessenger.receive]. */
class SolanaChainReader(private val rpc: SolanaRpcClient) : ChainReader {
    override fun memosAt(address: String, limit: Int): List<ChainMemo> =
        rpc.signaturesForAddress(address, limit).mapNotNull { tx ->
            val memo = tx.memo ?: return@mapNotNull null
            ChainMemo(
                signature = tx.signature,
                memo = memo,
                blockTimeSeconds = tx.blockTime,
            )
        }
}
