package org.privamesh.desktop.data

import org.privamesh.crypto.ContactCard
import org.privamesh.crypto.PrekeyBundle
import org.privamesh.messaging.Discovery
import org.privamesh.messaging.Nicknames

/**
 * Finding someone by handle, and being findable.
 *
 * The registry is a public Solana address that people write memos to: a handle,
 * an address, and a wallet-signed prekey bundle. Nothing about it is ours - there
 * is no server to ask and no account to have - which is why it is worth the
 * awkwardness of reading a chain to do a lookup.
 *
 * The desktop could do neither before this. It never published, so nobody on a
 * phone could find a desktop account by name, and it could not search, so the
 * only way to add anyone was a link or a QR.
 */
class DesktopDirectory(
    private val account: DesktopAccount,
    /** Reads and writes the chain. An in-memory one in tests, Solana in the app. */
    private val chain: DesktopChain,
) {
    /**
     * Look a handle up in the registry.
     *
     * The bundle that comes back is signed by the wallet that owns the address,
     * and that signature is checked before anything is returned. Without it,
     * anyone could publish a record claiming a handle and pointing it at their own
     * keys - which is precisely the attack a directory invites.
     */
    fun find(query: String): ContactCard? {
        val record = findRecord(query) ?: return null
        val bundle = Discovery.bundleOf(record) ?: return null
        return ContactCard(address = record.address, bundle = bundle.base64Encoded)
    }

    /** The registry record itself, which also carries the handle. */
    fun findRecord(query: String): Discovery.Record? {
        val needle = query.trim()
        if (needle.isEmpty()) return null

        // Each memo is kept with the time the chain says it landed, because that
        // order is what decides who owns a handle. The timestamp inside a record
        // decides nothing: the registry is a public address, and anyone could
        // write a far-future number into their own record and take over an
        // existing handle for one network fee.
        val entries = runCatching {
            chain.memosAt(Discovery.REGISTRY_ADDRESS, DISCOVERY_PAGE_SIZE).mapNotNull { memo ->
                // No block time means the transaction cannot be ordered, and a
                // record that cannot be ordered cannot win a first-claim contest.
                memo.blockTimeSeconds?.let { memo.memo to it }
            }
        }.getOrDefault(emptyList())

        return Discovery.ownerRecord(Discovery.dated(entries), needle)
    }

    /**
     * Publish this account's handle so a phone can find it.
     *
     * Costs one transaction from the fee wallet and is permanent, so it is never
     * automatic. The bundle is classical on purpose: the packed registry form has
     * no field for the post-quantum prekey, and a signature over bytes no reader
     * can reconstruct is a record everyone rejects, including us.
     */
    fun publish(handle: String = Nicknames.generate(account.address)): Result<String> = runCatching {
        val name = handle.trim()
        require(name.length >= 2) { "a handle is at least two characters" }

        val bundle: PrekeyBundle = account.identity.prekeyBundle(includePQ = false)
            .walletSigned(account.address, account.feeWallet.seed)

        val record = Discovery.Record(
            nickname = name,
            address = account.address,
            bundle = java.util.Base64.getEncoder().encodeToString(bundle.discoveryPacked),
            publishedAt = System.currentTimeMillis() / 1000.0,
        )

        chain.submit(Discovery.REGISTRY_ADDRESS, Discovery.encode(record), account.feeWallet)
    }

    /**
     * The handle already reserved to this address, if any.
     *
     * Read-only and free. Worth doing after a restore: the registry keeps the
     * handle someone published, while the local preference that remembers it does
     * not survive a reinstall - so without this they would be told the name they
     * own is taken.
     */
    fun reservedHandle(): String? =
        findRecord(account.address)?.nickname?.takeIf { it.isNotEmpty() && it != account.address }

    private companion object {
        const val DISCOVERY_PAGE_SIZE = 500
    }
}
