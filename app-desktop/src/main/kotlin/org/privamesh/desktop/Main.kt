package org.privamesh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

/**
 * Desktop entry point.
 *
 * The window is landscape and two-pane by default: the phone layout wastes most
 * of a 16:9 screen. Below [SINGLE_PANE_WIDTH] the split stops making sense and
 * the shell collapses to one pane, which is also what a narrow window on a laptop
 * ends up as.
 */
fun main() = application {
    val state = rememberWindowState(width = 1180.dp, height = 760.dp)

    Window(
        onCloseRequest = ::exitApplication,
        state = state,
        title = "PrivaMesh",
    ) {
        // Enforce the floor the two-pane layout needs; Compose does not do this
        // for us and a 400px window renders as unusable slivers.
        window.minimumSize = java.awt.Dimension(900, 600)

        PrivaMeshTheme {
            AppShell()
        }
    }
}

/** Width below which the two panes stop fitting and we show one at a time. */
val SINGLE_PANE_WIDTH = 900.dp

@Composable
private fun AppShell() {
    BoxWithConstraints(Modifier.fillMaxSize().background(Orbit.bg0)) {
        val wide = maxWidth >= SINGLE_PANE_WIDTH
        Row(Modifier.fillMaxSize()) {
            if (wide) {
                Box(
                    Modifier.width(320.dp).fillMaxHeight().background(Orbit.bg1),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("contacts", color = Orbit.label3)
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(Orbit.hairline))
            }
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Text("PrivaMesh", color = Orbit.label)
            }
        }
    }
}
