package org.privamesh.desktop

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.privamesh.desktop.data.DesktopStore
import kotlin.io.path.createTempDirectory

/** A throwaway store per test, so nothing touches the real account on this machine. */
fun inMemoryStore(): DesktopStore = DesktopStore(createTempDirectory("privamesh-ui-test"))

/** A scope the UI tests can hand to [AppState]; work runs off the test thread. */
fun testScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
