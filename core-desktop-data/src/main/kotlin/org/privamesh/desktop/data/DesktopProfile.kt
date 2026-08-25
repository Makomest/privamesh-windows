package org.privamesh.desktop.data

import org.privamesh.crypto.ProfileSnapshot
import java.util.prefs.Preferences

/**
 * The name and one-line bio someone chooses for themselves.
 *
 * Kept per account address, because one machine can hold a different account
 * after a restore and the previous owner's name must not carry over onto it.
 *
 * None of this is verified by anything, and it must never be treated as identity:
 * anyone can call themselves anything. The safety number is the only thing that
 * says who is on the other end.
 */
class DesktopProfile(
    private val address: String,
    private val prefs: Preferences = Preferences.userRoot().node("org/privamesh/desktop/profile"),
) {
    // Every read and write is guarded. The preference store is a shared, external
    // thing that can be locked, full or unavailable, and a display name is never
    // worth failing to open someone's account over.
    var nickname: String
        get() = runCatching { prefs.get(key(NICKNAME), "") }.getOrDefault("").take(MAX_NICKNAME)
        set(value) {
            runCatching {
                prefs.put(key(NICKNAME), value.trim().take(MAX_NICKNAME))
                prefs.flush()
            }
        }

    var bio: String
        get() = runCatching { prefs.get(key(BIO), "") }.getOrDefault("").take(MAX_BIO)
        set(value) {
            runCatching {
                prefs.put(key(BIO), value.trim().take(MAX_BIO))
                prefs.flush()
            }
        }

    /** What other people see, or null when nothing has been set. */
    fun snapshot(): ProfileSnapshot? {
        val nickname = nickname
        val bio = bio
        return if (nickname.isBlank() && bio.isBlank()) null
        else ProfileSnapshot(nickname = nickname, bio = bio)
    }

    /**
     * The name to show when none was chosen.
     *
     * The generated handle from the shared core, which is what iOS and Android
     * derive from the same address. Showing the first eight characters of a base58
     * address instead meant the same account looked like a different person on
     * every client, and nobody could find anyone by name.
     */
    fun displayName(): String =
        nickname.ifBlank { org.privamesh.messaging.Nicknames.generate(address) }

    /**
     * Forget this account's name and bio.
     *
     * Preferences live outside the app directory, so wiping the account folder
     * would otherwise leave the name behind for anyone who looks - which is
     * exactly what someone using the duress code is trying to avoid.
     */
    fun clear() {
        runCatching {
            prefs.remove(key(NICKNAME))
            prefs.remove(key(BIO))
            prefs.flush()
        }
    }

    private fun key(field: String) = "$address.$field"

    private companion object {
        const val NICKNAME = "nickname"
        const val BIO = "bio"

        /** Enough for a name, short enough that a card stays a card. Every byte
         *  here rides in the QR, which is already near what a QR can hold. */
        const val MAX_NICKNAME = 32
        const val MAX_BIO = 140
    }
}
