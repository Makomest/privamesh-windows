package org.privamesh.desktop

import org.privamesh.chain.Keypair
import org.privamesh.desktop.data.DesktopAccount
import org.privamesh.desktop.data.DesktopChain
import org.privamesh.desktop.data.DesktopStore
import org.privamesh.desktop.data.InMemoryChain
import org.privamesh.messaging.ChainMemo
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The background loops, counted.
 *
 * Locking and unlocking is an ordinary thing to do several times a day, and each
 * unlock adopts the account again. If that starts another poller each time, the
 * app quietly ends up with several of them: more RPC traffic than the user
 * thinks, and two of them decrypting the same arrival at once, which is a race
 * over ratchet state rather than a performance problem.
 */
class BackgroundLoopsTest {

    /** A chain that counts how often anything asks it to read. */
    private class CountingChain(private val scans: AtomicInteger) : DesktopChain {
        private val inner = InMemoryChain()

        fun fund(address: String, lamports: Long) = inner.fund(address, lamports)

        override fun submit(destinationAddress: String, memoBase64: String, signer: Keypair): String =
            inner.submit(destinationAddress, memoBase64, signer)

        override fun balanceLamports(address: String): Long = inner.balanceLamports(address)

        override fun memosAt(address: String, limit: Int): List<ChainMemo> {
            scans.incrementAndGet()
            return inner.memosAt(address, limit)
        }
    }

    @Test
    fun `unlocking repeatedly does not leave extra pollers running`() {
        val scans = AtomicInteger()
        val store = DesktopStore(createTempDirectory("privamesh-loops"))
        val account = requireNotNull(DesktopAccount.create(store.secrets))
        val chain = CountingChain(scans).also { it.fund(account.address, 1_000_000) }

        val scope = testScope()
        fun liveLoops(): Int =
            scope.coroutineContext[kotlinx.coroutines.Job]!!.children.count { it.isActive }

        val app = AppState(store, scope, chain, noUpdateCheck())
        app.start()
        waitFor("the app to open") { app.screen is AppState.Screen.Main }
        app.setPasscode("1234")

        // Lock and unlock the way someone would over a working day.
        repeat(4) { round ->
            app.lock()
            waitFor("locked") { app.screen is AppState.Screen.Locked }
            app.unlock("1234")
            waitFor({
                "unlocked (round $round; screen=${app.screen}; " +
                    "notice=${app.lockNotice}; cooldown=${app.lockoutSecondsLeft})"
            }) { app.screen is AppState.Screen.Main }
        }

        // Let the one-shot work from each unlock finish, so what is left running
        // is the long-lived loops and nothing else.
        Thread.sleep(600)

        // Two loops belong here: the poller and the idle watch. Counting them is
        // the point - a poller spends most of its life asleep, so measuring RPC
        // traffic would miss four of them stacked up.
        val live = liveLoops()
        assertTrue(
            live <= 3,
            "$live background loops are running after four unlocks; each adopt started another",
        )
    }
}
