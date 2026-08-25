package org.privamesh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * First run: create an account or restore one.
 *
 * A desktop install is its own identity with its own phrase, not a second window
 * onto the phone's account. That is said here, plainly, because someone arriving
 * from the iOS app will otherwise expect their conversations to appear and think
 * the app is broken when they do not.
 */
@Composable
fun WelcomeScreen(state: AppState) {
    Centered {
        Text(
            "PrivaMesh",
            color = Orbit.label,
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Private messenger. No servers, no phone number.",
            color = Orbit.label2,
            fontSize = 14.sp,
        )

        Spacer(Modifier.height(36.dp))

        Column(Modifier.width(320.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            PrimaryButton("Create an account", fillWidth = true, onClick = state::createAccount)
            Spacer(Modifier.height(12.dp))
            GhostButton("I have a recovery phrase", fillWidth = true, onClick = state::beginRestore)
        }

        Spacer(Modifier.height(28.dp))
        Text(
            "This desktop gets its own identity and its own recovery phrase.\n" +
                "Conversations from your phone stay on your phone.",
            color = Orbit.label3,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )

        state.notice?.let {
            Spacer(Modifier.height(20.dp))
            Text(it, color = Orbit.label, fontSize = 13.sp)
        }
    }
}

/**
 * The phrase, shown once.
 *
 * There is no copy button on purpose: the clipboard is read by anything running
 * on the machine, and this is the whole account. Writing it down by hand is the
 * point of this screen.
 */
@Composable
fun PhraseScreen(words: List<String>, onContinue: () -> Unit) {
    var confirmed by remember { mutableStateOf(false) }

    Centered {
        Text("Your recovery phrase", color = Orbit.label, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Write these 12 words down, in order. They are the only way back into\n" +
                "this account, and nobody can restore them for you.",
            color = Orbit.label2,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )

        Spacer(Modifier.height(24.dp))

        // Three columns of four: a shape people can check against paper.
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            words.chunked(4).forEachIndexed { column, chunk ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    chunk.forEachIndexed { row, word ->
                        WordCell(index = column * 4 + row + 1, word = word)
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        // The whole row toggles, not just the box: people aim at the words.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
            ) { confirmed = !confirmed },
        ) {
            Checkbox(checked = confirmed) { confirmed = !confirmed }
            Spacer(Modifier.width(10.dp))
            Text("I have written the phrase down", color = Orbit.label2, fontSize = 13.sp)
        }

        Spacer(Modifier.height(20.dp))
        Box(Modifier.width(320.dp)) {
            PrimaryButton("Continue", enabled = confirmed, fillWidth = true, onClick = onContinue)
        }
    }
}

@Composable
fun RestoreScreen(state: AppState) {
    var input by remember { mutableStateOf("") }

    Centered {
        Text("Restore an account", color = Orbit.label, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("Type or paste your 12 words, separated by spaces.", color = Orbit.label2, fontSize = 13.sp)

        Spacer(Modifier.height(20.dp))

        BasicTextField(
            value = input,
            onValueChange = { input = it; state.notice = null },
            textStyle = TextStyle(
                color = Orbit.label,
                fontSize = 15.sp,
                fontFamily = FontFamily.Monospace,
            ),
            cursorBrush = SolidColor(Orbit.label),
            modifier = Modifier
                .width(560.dp)
                .height(96.dp)
                .background(Orbit.panel, RoundedCornerShape(12.dp))
                .border(0.75.dp, Orbit.hairline, RoundedCornerShape(12.dp))
                .padding(14.dp),
        )

        state.notice?.let {
            Spacer(Modifier.height(14.dp))
            Text(it, color = Orbit.label, fontSize = 13.sp)
        }

        Spacer(Modifier.height(20.dp))
        Column(Modifier.width(320.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // Always enabled, and it says what is missing rather than sitting
            // there greyed out: a dead button is the defect App Review caught
            // twice on the phone app.
            PrimaryButton("Restore", fillWidth = true) {
                if (input.isBlank()) state.noteMissingPhrase() else state.restore(input)
            }
            Spacer(Modifier.height(10.dp))
            GhostButton("Back", icon = Icon.CHEVRON_LEFT, fillWidth = true, onClick = state::backToWelcome)
        }
    }
}

// MARK: - Pieces

@Composable
private fun WordCell(index: Int, word: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .width(170.dp)
            .background(Orbit.panel, RoundedCornerShape(8.dp))
            .border(0.75.dp, Orbit.hairline, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text(
            "$index.",
            color = Orbit.label3,
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.width(28.dp),
        )
        Text(
            word,
            color = Orbit.label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun Centered(content: @Composable ColumnScope.() -> Unit) {
    OrbitBackground {
        Column(
            modifier = Modifier.align(Alignment.Center)
                .verticalScroll(rememberScrollState())
                .padding(40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}
