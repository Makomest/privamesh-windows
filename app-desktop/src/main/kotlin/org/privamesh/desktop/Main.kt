package org.privamesh.desktop

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.privamesh.desktop.data.DesktopStore
import org.privamesh.desktop.data.SelfCheck

/**
 * Desktop entry point.
 *
 * The window is landscape and two-pane, because a phone layout in a 16:9 window
 * wastes most of the screen. The minimum size is the floor below which that split
 * stops working.
 */
fun main(args: Array<String>) {
    // Proves a fresh install works before anyone puts an account in it: SQLite,
    // DPAPI and TLS all come from a stripped runtime and all fail late.
    if (args.contains("--self-check")) {
        kotlin.system.exitProcess(SelfCheck.report())
    }
    ui()
}

private fun ui() = application {
    val windowState = rememberWindowState(width = 1180.dp, height = 760.dp)

    // One store and one scope for the life of the process. The store owns a SQLite
    // connection, so it is closed when the window goes away rather than left to a
    // finalizer.
    val store = remember { DesktopStore(DesktopStore.defaultRoot()) }
    val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
    val state = remember { AppState(store, scope) }

    LaunchedEffect(Unit) { state.start() }

    // Idle is measured from real keyboard and mouse activity, watched at the AWT
    // level rather than through Compose: a modifier only sees events that reach
    // the composable under the pointer, and typing into a text field would not
    // count as use.
    DisposableEffect(Unit) {
        val listener = java.awt.event.AWTEventListener { state.noteUserInput() }
        java.awt.Toolkit.getDefaultToolkit().addAWTEventListener(
            listener,
            java.awt.AWTEvent.KEY_EVENT_MASK or
                java.awt.AWTEvent.MOUSE_EVENT_MASK or
                java.awt.AWTEvent.MOUSE_MOTION_EVENT_MASK or
                java.awt.AWTEvent.MOUSE_WHEEL_EVENT_MASK,
        )
        onDispose { java.awt.Toolkit.getDefaultToolkit().removeAWTEventListener(listener) }
    }

    DisposableEffect(Unit) {
        onDispose {
            scope.cancel()
            store.close()
        }
    }

    Window(
        onCloseRequest = ::exitApplication,
        state = windowState,
        title = "PrivaMesh",
        // Taskbar and title bar. Without it Compose shows its own default mark,
        // which is how a shipped build ends up looking like somebody's demo.
        icon = appIcon(),
    ) {
        // Compose does not enforce a minimum, and a 400px window renders the two
        // panes as unusable slivers.
        window.minimumSize = java.awt.Dimension(900, 600)

        PrivaMeshTheme {
            // Crossfaded, because these are whole-surface changes: onboarding to
            // the chats, or the chats to a lock screen. Cutting between them
            // looks like the app restarted.
            Crossfade(
                targetState = state.screen,
                animationSpec = Motion.screenSpec(),
                label = "screen",
            ) { screen ->
                when (screen) {
                    AppState.Screen.Loading -> Splash()
                    AppState.Screen.Locked -> LockScreen(state)
                    AppState.Screen.Welcome -> WelcomeScreen(state)
                    is AppState.Screen.ShowPhrase -> PhraseScreen(screen.words, state::phraseAcknowledged)
                    AppState.Screen.Restore -> RestoreScreen(state)
                    AppState.Screen.Main -> MainScreen(state)
                }
            }
        }
    }
}

/**
 * The window icon, loaded from resources.
 *
 * Returns null rather than throwing if the resource is missing: a build with no
 * icon should still open a window.
 */
@Composable
private fun appIcon(): androidx.compose.ui.graphics.painter.Painter? = remember {
    runCatching {
        val stream = object {}.javaClass.getResourceAsStream("/app-icon.png") ?: return@runCatching null
        androidx.compose.ui.graphics.painter.BitmapPainter(
            stream.use { androidx.compose.ui.res.loadImageBitmap(it) },
        )
    }.getOrNull()
}

@Composable
private fun Splash() {
    OrbitBackground {
        Text(
            "PrivaMesh",
            color = Orbit.label3,
            fontSize = 15.sp,
            modifier = Modifier.align(Alignment.Center),
        )
    }
}
