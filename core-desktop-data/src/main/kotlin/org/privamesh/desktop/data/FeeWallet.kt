package org.privamesh.desktop.data

import org.privamesh.chain.SolanaRpcClient

/**
 * The desktop pays its own network fees, so the user has a balance to keep an eye
 * on. This turns lamports into the two things they actually care about: how many
 * messages are left, and whether it is time to top up.
 *
 * The phones never needed any of this — their fees are sponsored — which is why
 * none of it lives in the shared core.
 */
class FeeWallet(
    private val rpc: SolanaRpcClient,
    val address: String,
) {
    /**
     * What a message costs today: two signatures plus the priority fee, matching
     * what MemoTransactionBuilder actually assembles. Kept here rather than
     * guessed, because a wrong estimate shows the user a runway that is not there.
     */
    val lamportsPerMessage: Long = 10_600

    fun balance(): Balance {
        val lamports = runCatching { rpc.balanceLamports(address) }.getOrElse { return Balance.Unknown }
        return Balance.Known(lamports, lamports / lamportsPerMessage)
    }

    sealed interface Balance {
        data class Known(val lamports: Long, val messagesLeft: Long) : Balance {
            val sol: Double get() = lamports / 1_000_000_000.0

            /** Below this the user should be nudged; above it, left alone. */
            val isLow: Boolean get() = messagesLeft in 1 until LOW_WATER
            val isEmpty: Boolean get() = messagesLeft <= 0
        }

        /**
         * The node did not answer. Deliberately NOT reported as zero: telling
         * someone they are out of funds when the network is merely unreachable
         * sends them to top up an account that is already full.
         */
        data object Unknown : Balance
    }

    companion object {
        /** Roughly a week of ordinary use before the warning appears. */
        const val LOW_WATER = 200L
    }
}
