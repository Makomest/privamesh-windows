package org.privamesh.desktop.data

import org.privamesh.chain.Keypair
import org.privamesh.chain.SolanaRpcClient
import org.privamesh.messaging.ChainMemo
import org.privamesh.messaging.ChainReader

/**
 * The whole of what this client asks of a blockchain: put a memo at an address,
 * read memos back, and say what an account can still afford.
 *
 * One interface rather than three parameters threaded through the app, so the
 * window can be built against an in-memory chain and every layer above the node
 * stays under test.
 */
interface DesktopChain : DesktopMessenger.Transport, ChainReader

/** The real one. */
class SolanaChain(rpc: SolanaRpcClient) : DesktopChain {
    private val transport = SolanaTransport(rpc)
    private val reader = SolanaChainReader(rpc)

    override fun submit(destinationAddress: String, memoBase64: String, signer: Keypair): String =
        transport.submit(destinationAddress, memoBase64, signer)

    override fun balanceLamports(address: String): Long = transport.balanceLamports(address)

    override fun memosAt(address: String, limit: Int): List<ChainMemo> =
        reader.memosAt(address, limit)
}

/**
 * A chain that exists only in this process.
 *
 * Used by the tests and by `--demo`. Nothing is signed for real and nothing
 * leaves the machine, so it must never stand in for the real one at runtime.
 */
class InMemoryChain : DesktopChain {
    private val memos = mutableMapOf<String, MutableList<ChainMemo>>()
    private val balances = mutableMapOf<String, Long>()
    private var counter = 0

    fun fund(address: String, lamports: Long) { balances[address] = lamports }

    /**
     * Put a memo at an address without going through [submit].
     *
     * What an attacker does: copy bytes that are already public into a
     * transaction of their own. Used by the replay tests.
     */
    fun injectMemo(address: String, memo: ChainMemo) {
        memos.getOrPut(address) { mutableListOf() }.add(memo)
    }

    /** Every memo ever submitted, for checking that nothing readable leaked. */
    fun everything(): List<String> = memos.values.flatten().map { it.memo }

    override fun submit(destinationAddress: String, memoBase64: String, signer: Keypair): String {
        val signature = "sig${counter++}"
        memos.getOrPut(destinationAddress) { mutableListOf() }
            .add(ChainMemo(signature = signature, memo = memoBase64, blockTimeSeconds = counter.toLong()))
        return signature
    }

    override fun balanceLamports(address: String): Long = balances[address] ?: 0L

    override fun memosAt(address: String, limit: Int): List<ChainMemo> =
        memos[address].orEmpty().take(limit)
}
