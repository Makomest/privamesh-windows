package org.privamesh.desktop

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.privamesh.desktop.data.DesktopAccount
import org.privamesh.desktop.data.DesktopStore
import org.privamesh.desktop.data.InMemoryChain
import org.privamesh.desktop.data.UpdateCheck
import java.util.prefs.Preferences
import kotlin.io.path.createTempDirectory

/** A throwaway store per test, so nothing touches the real account on this machine. */
fun inMemoryStore(): DesktopStore = DesktopStore(createTempDirectory("privamesh-ui-test"))

/** A scope the UI tests can hand to [AppState]; work runs off the test thread. */
fun testScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/**
 * An [AppState] that already has an account, ready to drive the main window.
 *
 * Built on an in-memory chain: a UI test must not depend on a Solana node being
 * reachable, and the polling loop would otherwise hit the network every eight
 * seconds for the length of the run.
 */
fun readyState(
    chain: InMemoryChain = InMemoryChain(),
    updates: UpdateCheck = noUpdateCheck(),
    /** Restore from a known phrase when a test needs a reproducible identity. */
    phrase: String? = null,
): AppState {
    val store = inMemoryStore()
    val account = if (phrase == null) {
        requireNotNull(DesktopAccount.create(store.secrets))
    } else {
        val restored = DesktopAccount.restore(phrase.split(" "), store.secrets)
        (restored as DesktopAccount.Restore.Restored).account
    }
    chain.fund(account.address, 1_000_000)

    val state = AppState(store, testScope(), chain, updates)
    state.start()
    waitFor("the account to load") { state.screen is AppState.Screen.Main }
    return state
}

/** A second account, for standing in as the person on the other end. */
fun peerAccount(): DesktopAccount {
    val store = inMemoryStore()
    return requireNotNull(DesktopAccount.create(store.secrets))
}

/**
 * Spin until [condition] holds. [AppState] does its work on a real dispatcher,
 * so the alternative is a sleep long enough to be slow and short enough to flake.
 */
fun waitFor(what: String, timeoutMillis: Long = 15_000, condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMillis
    while (System.currentTimeMillis() < deadline) {
        if (condition()) return
        Thread.sleep(10)
    }
    throw AssertionError("timed out waiting for $what")
}

/**
 * The state at the moment of failure, not at the moment the message was built.
 *
 * A description assembled before the wait reports what was true before anything
 * happened, which is how a timeout ends up saying "notice=null" about a state
 * that has a notice in it by the time it gives up.
 */
fun waitFor(what: () -> String, condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + 15_000
    while (System.currentTimeMillis() < deadline) {
        if (condition()) return
        Thread.sleep(10)
    }
    throw AssertionError("timed out waiting for ${what()}")
}

/**
 * An update check that answers nothing and reaches no network, with its own
 * preferences node so a test run cannot flip the setting on this machine.
 */
fun noUpdateCheck(published: String? = null): UpdateCheck = UpdateCheck(
    currentVersion = "1.0.0",
    fetch = { published },
    prefs = Preferences.userRoot().node("org/privamesh/desktop/test-${System.nanoTime()}"),
)
