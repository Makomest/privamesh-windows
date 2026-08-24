package org.privamesh.desktop.data

import org.privamesh.chain.Bip39
import org.privamesh.chain.Keypair
import org.privamesh.chain.WalletDerivation
import org.privamesh.crypto.CryptoIdentity
import org.privamesh.crypto.SecretRead
import org.privamesh.crypto.SecretStore

/**
 * The desktop's own account.
 *
 * A desktop install is a SEPARATE identity with its own recovery phrase, not a
 * second window onto the phone's account. That is a deliberate choice: the
 * protocol keeps ratchet state on the device, so two devices sharing one identity
 * would overwrite each other's sessions and lose messages without saying a word.
 * Real multi-device means publishing several keys per account and encrypting to
 * all of them - a protocol change across every client, not a desktop feature.
 *
 * So: contacts see the desktop as a different person, and the user is told that
 * plainly during setup rather than discovering it when a conversation splits.
 */
class DesktopAccount private constructor(
    val phrase: List<String>,
    private val secrets: SecretStore,
) {
    /** Messaging keys, derived deterministically - the phrase is the only backup. */
    val identity: CryptoIdentity by lazy { CryptoIdentity.derive(phrase) }

    /** The Solana account this identity is reachable at. */
    val address: String by lazy { WalletDerivation.address(phrase) }

    /**
     * The key that signs message transactions and pays their fee.
     *
     * Derived from the same phrase, so a restore brings the funds back with the
     * account. It is a hot key by nature - it signs on every send - which is
     * exactly why nothing else of value should ever live at this address.
     */
    val feeWallet: Keypair by lazy { WalletDerivation.keypair(phrase) }

    companion object {
        private const val KEY_PHRASE = "recovery-phrase"

        /** Whether this machine already has an account set up. */
        fun exists(secrets: SecretStore): Boolean =
            secrets.read(KEY_PHRASE) is SecretRead.Found

        /**
         * Load the stored account.
         *
         * Returns null when there is none. An UNREADABLE store also returns null,
         * but the caller must not treat that as "no account" and offer to create
         * one over it - [readState] is there to tell the two apart.
         */
        fun load(secrets: SecretStore): DesktopAccount? {
            val read = secrets.read(KEY_PHRASE)
            if (read !is SecretRead.Found) return null
            val phrase = String(read.value, Charsets.UTF_8).trim().split(" ")
            if (!Bip39.isValid(phrase)) return null
            return DesktopAccount(phrase, secrets)
        }

        /** Missing, present, or present-but-unreadable. */
        fun readState(secrets: SecretStore): SecretRead = secrets.read(KEY_PHRASE)

        /**
         * Create a new account. Refuses to overwrite an existing one unless asked:
         * a phrase written over another is an account destroyed.
         */
        fun create(secrets: SecretStore, replaceExisting: Boolean = false): DesktopAccount? {
            if (!replaceExisting && readState(secrets) !is SecretRead.Missing) return null
            val phrase = Bip39.generate()
            return store(phrase, secrets, replaceExisting = true)
        }

        /** Restore from a phrase the user typed. Validates the checksum first. */
        fun restore(phrase: List<String>, secrets: SecretStore, replaceExisting: Boolean = false): Restore {
            val normalized = Bip39.normalize(phrase)
            when (val validation = Bip39.validate(normalized)) {
                is Bip39.Validation.Valid -> Unit
                else -> return Restore.Invalid(validation)
            }
            if (!replaceExisting && readState(secrets) !is SecretRead.Missing) {
                return Restore.WouldOverwrite
            }
            val account = store(normalized, secrets, replaceExisting = true)
                ?: return Restore.StorageFailed
            return Restore.Restored(account)
        }

        private fun store(phrase: List<String>, secrets: SecretStore, replaceExisting: Boolean): DesktopAccount? {
            val ok = secrets.write(KEY_PHRASE, phrase.joinToString(" ").toByteArray(Charsets.UTF_8))
            return if (ok) DesktopAccount(phrase, secrets) else null
        }

        /** Remove the account from this machine. */
        fun wipe(secrets: SecretStore) = secrets.delete(KEY_PHRASE)
    }

    /** Outcome of a restore, so the UI can say what went wrong instead of "error". */
    sealed interface Restore {
        data class Restored(val account: DesktopAccount) : Restore
        /** The checksum failed, and the validation says which word is wrong. */
        data class Invalid(val validation: Bip39.Validation) : Restore
        data object WouldOverwrite : Restore
        data object StorageFailed : Restore
    }
}
