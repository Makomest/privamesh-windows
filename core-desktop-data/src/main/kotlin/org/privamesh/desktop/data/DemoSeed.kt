package org.privamesh.desktop.data

/**
 * Fills a store with one realistic conversation.
 *
 * For screenshots and for looking at the layout with something in it. Guarded by
 * a launch flag and never reached in a normal run - but it writes to the same
 * database the user's account uses, so it refuses to touch a store that already
 * has contacts in it.
 */
object DemoSeed {

    private val script = listOf(
        // text to outgoing, minutes ago
        Triple("hey, did you get home ok yesterday?", false, 196),
        Triple("yeah, ended up walking. it was warmer than i thought", true, 192),
        Triple("nice. also i finally moved off the group chat", false, 180),
        Triple("this one?", true, 176),
        Triple("yep. no phone number, nothing on a server", false, 172),
        Triple("took me a day to stop looking for account settings", false, 170),
        Triple("ha. there aren't any, that's the point", true, 166),
        Triple("anyway, thursday still good for dinner?", false, 24),
        Triple("thursday works. 7?", true, 20),
        Triple("7 is perfect. i'll book it", false, 16),
    )

    fun populate(store: DesktopStore, ownerAddress: String, peer: DesktopAccount) {
        val q = store.db.schemaQueries
        if (q.contactsForOwner(ownerAddress).executeAsList().isNotEmpty()) return

        val now = System.currentTimeMillis()
        q.upsertContact(
            id = peer.address,
            displayName = "Emma",
            prekeyBundleBase64 = peer.identity.prekeyBundle().base64Encoded,
            sessionData = null, myEphemeralKeyData = null, isSessionEstablished = 0L,
            stealthRoot = null, isInitiator = 0L, sendIndex = 0L, recvIndex = 0L, isSelf = 0L,
            profileData = null, ownerAddress = ownerAddress, myNote = "", isMuted = 0L,
            isFavourite = 1L, inCircle = 1L, isBlocked = 0L,
            isVerified = 1L, verifiedAt = now, knownIdentityKey = null, keyChangedAt = null,
            disappearSeconds = 0L, paymentAddress = "", consumedInitDigests = null,
            createdAt = now - 90_000_000,
        )

        script.forEachIndexed { index, (body, outgoing, minutesAgo) ->
            q.insertMessage(
                id = "demo-$index",
                contactId = peer.address,
                body = body,
                photoKey = null,
                isOutgoing = if (outgoing) 1L else 0L,
                sentAt = now - minutesAgo * 60_000L,
                status = if (outgoing) "sent" else "received",
                isRead = 1L,
                kind = "text",
                feeLamports = null,
                deliverySeconds = null,
            )
        }
    }
}
