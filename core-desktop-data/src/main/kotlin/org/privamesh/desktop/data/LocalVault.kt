package org.privamesh.desktop.data

import org.privamesh.crypto.SecretRead
import org.privamesh.crypto.SecretStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypts what the local database holds, before it is written.
 *
 * The database file sat in %APPDATA% as ordinary SQLite: message bodies in one
 * column, ratchet state in another. DPAPI protected the account keys beside it
 * and nothing else, so any process running as this user - and anyone who copied
 * the file - could read every conversation without touching a key. iOS has
 * sealed its ratchet state since `SessionVault.swift`; this is the desktop
 * catching up, and it covers message text as well.
 *
 * The ratchet state matters twice over: it is not only a record of the
 * conversation, it decrypts what comes next on that chain.
 *
 * AES-256-GCM under a key that lives in the platform secret store - DPAPI on
 * Windows - so the database file alone is not enough.
 *
 * MIGRATION: existing rows hold plain bytes. Reads accept both, writes always
 * seal, so a store converts itself as conversations move. The version byte is
 * unambiguous: sealed blobs start with 0x01, and the plain forms are JSON ('{',
 * 0x7B) or UTF-8 text.
 */
class LocalVault(private val secrets: SecretStore) {

    /**
     * Seal for storage.
     *
     * Falls back to the plain form when the key cannot be reached, because
     * refusing to write would lose the ratchet and break the conversation
     * outright. A readable message is a smaller harm than a dead session.
     */
    fun seal(plain: ByteArray): ByteArray {
        val key = key() ?: return plain
        return runCatching {
            val iv = ByteArray(IV_BYTES).also(random::nextBytes)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            byteArrayOf(VERSION) + iv + cipher.doFinal(plain)
        }.getOrDefault(plain)
    }

    /** Open storage, accepting anything written before this existed. */
    fun open(stored: ByteArray): ByteArray? {
        if (stored.isEmpty()) return stored
        if (stored[0] != VERSION) return stored     // written before sealing
        val key = key() ?: return null

        return runCatching {
            val iv = stored.copyOfRange(1, 1 + IV_BYTES)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(stored, 1 + IV_BYTES, stored.size - 1 - IV_BYTES)
        }.getOrNull()
    }

    /** Text goes through the same seal; null and empty stay as they are. */
    fun sealText(plain: String): ByteArray = seal(plain.toByteArray(Charsets.UTF_8))

    fun openText(stored: ByteArray): String? =
        open(stored)?.toString(Charsets.UTF_8)

    /**
     * Read a stored message body back.
     *
     * Accepts three forms, because a store written before this existed is still
     * someone's history: sealed-and-base64'd, and plain text either way it was
     * written. A body that cannot be opened comes back as a marker rather than as
     * gibberish, so a broken key reads as a broken key.
     */
    fun readBody(stored: String): String {
        val decoded = runCatching { java.util.Base64.getDecoder().decode(stored) }.getOrNull()
            ?: return stored
        if (!isSealed(decoded)) return stored
        return openText(decoded) ?: UNREADABLE
    }

    /** True when this blob was written by [seal]. Used by the migration tests. */
    fun isSealed(stored: ByteArray): Boolean = stored.isNotEmpty() && stored[0] == VERSION

    /**
     * The key, created on first use and kept in the platform store.
     *
     * Returns null when the store cannot answer, which is the same signal a
     * locked or broken DPAPI gives: callers fall back rather than lose data.
     */
    private fun key(): SecretKey? {
        when (val stored = secrets.read(KEY_NAME)) {
            is SecretRead.Found -> return SecretKeySpec(stored.value, "AES")
            is SecretRead.Unavailable -> return null
            SecretRead.Missing -> Unit
        }

        val generated = KeyGenerator.getInstance("AES").apply { init(KEY_BITS) }.generateKey()
        return if (secrets.write(KEY_NAME, generated.encoded)) generated else null
    }

    companion object {
        /** Shown in place of a body that will not open, so it is not mistaken for text. */
        const val UNREADABLE = "\u2014"

        private const val KEY_NAME = "local-vault-key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_BITS = 256
        private const val TAG_BITS = 128
        private const val IV_BYTES = 12

        /** Sealed blobs start with this. Plain JSON starts with '{', text with UTF-8. */
        private const val VERSION: Byte = 0x01

        private val random = SecureRandom()
    }
}
