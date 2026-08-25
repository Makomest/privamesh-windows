package org.privamesh.desktop.data

/**
 * The desktop pays its own network fees, so the user has a balance to keep an eye
 * on. This turns lamports into the two things they actually care about: how many
 * messages are left, and whether it is time to top up.
 *
 * The price comes from the shared core, which Android uses as well. It was
 * spelled out here and in two other places, and it is the number the send path
 * refuses on - three copies of it would eventually disagree about when someone
 * is out of funds.
 */
class FeeWallet(
    private val chain: DesktopMessenger.Transport,
    val address: String,
) {
    /**
     * What a message costs today: two signatures plus the priority fee, matching
     * what MemoTransactionBuilder actually assembles. Kept here rather than
     * guessed, because a wrong estimate shows the user a runway that is not there.
     */
    val lamportsPerMessage: Long = org.privamesh.chain.FeeWallet.LAMPORTS_PER_MESSAGE

    fun balance(): Balance {
        val lamports = runCatching { chain.balanceLamports(address) }.getOrElse { return Balance.Unknown }
        return Balance.Known(lamports, lamports / lamportsPerMessage)
    }

    sealed interface Balance {
        data class Known(val lamports: Long, val messagesLeft: Long) : Balance {
            val sol: Double get() = lamports / org.privamesh.chain.FeeWallet.LAMPORTS_PER_SOL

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
        const val LOW_WATER = org.privamesh.chain.FeeWallet.LOW_WATER
    }
}
