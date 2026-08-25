package org.privamesh.desktop.data

import org.privamesh.crypto.PasscodeVault
import org.privamesh.crypto.SecretRead
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class StoreTest {

    private val root = createTempDirectory("privamesh-test")
    private val store = DesktopStore(root)

    @AfterTest fun cleanup() {
        runCatching { store.close() }
        root.toFile().deleteRecursively()
    }

    // MARK: - Contacts and messages

    @Test
    fun `a contact survives a round trip`() {
        insertContact(id = "addr1", name = "Emma")

        val row = assertNotNull(store.db.schemaQueries.contactById("addr1").executeAsOneOrNull())
        assertEquals("Emma", row.displayName)
        assertEquals("owner", row.ownerAddress)
    }

    @Test
    fun `contacts are listed per account`() {
        insertContact(id = "a", name = "Emma", owner = "ownerA")
        insertContact(id = "b", name = "Alex", owner = "ownerB")

        val mine = store.db.schemaQueries.contactsForOwner("ownerA").executeAsList()
        assertEquals(1, mine.size, "one account must never see another's contacts")
        assertEquals("Emma", mine.first().displayName)
    }

    @Test
    fun `deleting a contact takes its messages with it`() {
        insertContact(id = "addr1", name = "Emma")
        insertMessage("m1", "addr1")
        insertMessage("m2", "addr1")

        store.db.schemaQueries.deleteContact("addr1")

        val left = store.db.schemaQueries.messagesFor("addr1").executeAsList()
        assertTrue(left.isEmpty(), "messages must not outlive their conversation")
    }

    /** The chain can hand us the same transaction twice; it must not double-post. */
    @Test
    fun `the same message id is only stored once`() {
        insertContact(id = "addr1", name = "Emma")
        insertMessage("dup", "addr1", body = "first")
        insertMessage("dup", "addr1", body = "second")

        val rows = store.db.schemaQueries.messagesFor("addr1").executeAsList()
        assertEquals(1, rows.size)
        assertEquals("first", rows.first().body, "a replay must not overwrite what we already had")
    }

    @Test
    fun `unread counts only incoming unread`() {
        insertContact(id = "addr1", name = "Emma")
        insertMessage("in1", "addr1", outgoing = false, read = false)
        insertMessage("in2", "addr1", outgoing = false, read = false)
        insertMessage("out", "addr1", outgoing = true, read = false)

        assertEquals(2, store.db.schemaQueries.unreadCount("addr1").executeAsOne())

        store.db.schemaQueries.markRead("addr1")
        assertEquals(0, store.db.schemaQueries.unreadCount("addr1").executeAsOne())
    }

    /** Verified is set by hand and dropped automatically when the key changes. */
    @Test
    fun `a key change clears verification and raises the flag`() {
        insertContact(id = "addr1", name = "Emma")
        val q = store.db.schemaQueries
        q.setVerified(1L, System.currentTimeMillis(), "addr1")
        assertEquals(1L, q.contactById("addr1").executeAsOne().isVerified)

        q.noteKeyChange(ByteArray(32) { 9 }, System.currentTimeMillis(), "addr1")

        val row = q.contactById("addr1").executeAsOne()
        assertEquals(0L, row.isVerified, "the user verified the OLD key")
        assertNotNull(row.keyChangedAt)

        q.acknowledgeKeyChange("addr1")
        assertEquals(null, q.contactById("addr1").executeAsOne().keyChangedAt)
    }

    // MARK: - Secrets

    @Test
    fun `a secret round trips and delete makes it missing`() {
        val secret = "recovery phrase".toByteArray()
        assertTrue(store.secrets.write("phrase", secret))

        val read = store.secrets.read("phrase")
        assertTrue(read is SecretRead.Found)
        assertTrue((read as SecretRead.Found).value.contentEquals(secret))

        store.secrets.delete("phrase")
        assertTrue(store.secrets.read("phrase") is SecretRead.Missing)
    }

    /** Missing and unreadable must stay distinguishable - see the iOS bug this
     *  prevents: an unreadable passcode looked absent, so the app offered to
     *  create a new one over it. */
    @Test
    fun `an absent secret reports missing, never unavailable`() {
        assertTrue(store.secrets.read("never-written") is SecretRead.Missing)
    }

    // MARK: - Passcode, using the shared vault

    @Test
    fun `passcode set, verified, and a wrong one rejected`() {
        val vault = PasscodeVault(store.secrets, store.attempts)
        assertTrue(vault.isPasscodeConfirmedAbsent, "a fresh store has no passcode")

        assertTrue(vault.setPasscode("123456"))

        assertTrue(vault.isPasscodeSet)
        assertFalse(vault.isPasscodeConfirmedAbsent)
        assertEquals(PasscodeVault.Verification.Correct, vault.verify("123456"))
        assertTrue(vault.verify("000000") != PasscodeVault.Verification.Correct)
    }

    /** The shared vault refuses to overwrite a passcode unless asked explicitly:
     *  that is what stops an unreadable store from costing someone their lock. */
    @Test
    fun `an existing passcode is not silently replaced`() {
        val vault = PasscodeVault(store.secrets, store.attempts)
        assertTrue(vault.setPasscode("111111"))

        assertFalse(vault.setPasscode("222222"), "overwriting must be explicit")
        assertEquals(PasscodeVault.Verification.Correct, vault.verify("111111"))
    }

    // MARK: - Helpers

    private fun insertContact(id: String, name: String, owner: String = "owner") {
        store.db.schemaQueries.upsertContact(
            id = id, displayName = name, prekeyBundleBase64 = "",
            sessionData = null, myEphemeralKeyData = null, isSessionEstablished = 0L,
            stealthRoot = null, isInitiator = 0L, sendIndex = 0L, recvIndex = 0L, isSelf = 0L,
            profileData = null, ownerAddress = owner, myNote = "", isMuted = 0L,
            isFavourite = 0L, inCircle = 0L, isBlocked = 0L, isVerified = 0L, verifiedAt = null,
            knownIdentityKey = null, keyChangedAt = null, disappearSeconds = 0L,
            paymentAddress = "", consumedInitDigests = null,
            createdAt = System.currentTimeMillis(),
        )
    }

    private fun insertMessage(
        id: String, contactId: String, body: String = "hi",
        outgoing: Boolean = false, read: Boolean = true,
    ) {
        store.db.schemaQueries.insertMessage(
            id = id, contactId = contactId, body = body, photoKey = null,
            isOutgoing = if (outgoing) 1L else 0L, sentAt = System.currentTimeMillis(),
            status = "received", isRead = if (read) 1L else 0L, kind = "text",
            feeLamports = null, deliverySeconds = null,
        )
    }
}
