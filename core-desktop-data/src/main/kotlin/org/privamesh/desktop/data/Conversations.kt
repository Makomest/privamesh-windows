package org.privamesh.desktop.data

import org.privamesh.desktop.db.Contact
import org.privamesh.messaging.SessionState

/**
 * Translation between the stored row and the session the shared engine works
 * with. Kept in one place so the mapping cannot drift field by field: a session
 * that loses its stealth root or its indexes stops being able to talk.
 */
object Conversations {

    /**
     * Read a stored session back.
     *
     * The ratchet, the ephemeral key and the stealth root are sealed on disk: the
     * ratchet is not merely a record of the conversation, it decrypts what comes
     * next on that chain, and the database file used to hold all three in the
     * clear for any process running as this user.
     */
    fun sessionState(store: DesktopStore, contact: Contact): SessionState = SessionState(
        contactAddress = contact.id,
        prekeyBundleBase64 = contact.prekeyBundleBase64,
        ratchetJson = contact.sessionData?.let { store.vault.openText(it) },
        myEphemeralPrivate = contact.myEphemeralKeyData?.let { store.vault.open(it) },
        stealthRoot = contact.stealthRoot?.let { store.vault.open(it) },
        isInitiator = contact.isInitiator != 0L,
        sendIndex = contact.sendIndex.toInt(),
        recvIndex = contact.recvIndex.toInt(),
    )

    /**
     * Persist a session after it advanced.
     *
     * Ratchet state is written on every message, which is exactly why it must be
     * one statement: a crash between two writes would leave a session that can
     * encrypt but not decrypt.
     */
    fun save(store: DesktopStore, state: SessionState) {
        store.db.schemaQueries.saveSession(
            sessionData = state.ratchetJson?.let { store.vault.sealText(it) },
            myEphemeralKeyData = state.myEphemeralPrivate?.let { store.vault.seal(it) },
            stealthRoot = state.stealthRoot?.let { store.vault.seal(it) },
            isInitiator = if (state.isInitiator) 1L else 0L,
            sendIndex = state.sendIndex.toLong(),
            recvIndex = state.recvIndex.toLong(),
            isSessionEstablished = if (state.isEstablished) 1L else 0L,
            id = state.contactAddress,
        )
    }
}
