package org.privamesh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The controls, written by hand rather than taken from Material.
 *
 * Not stubbornness: the design rule carried over from the phones is greyscale
 * only - attention is a white fill, state is a white stroke, hierarchy is weight
 * and opacity. Material's buttons arrive with an accent colour and a ripple, and
 * suppressing those everywhere is more code than drawing the two shapes we use.
 */

/** The one bright action on a screen: white fill, black label. */
@Composable
fun PrimaryButton(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .defaultMinSize(minWidth = 280.dp)
            .background(
                if (enabled) Orbit.label else Orbit.panel,
                RoundedCornerShape(percent = 50),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 13.dp),
    ) {
        Text(
            label,
            color = if (enabled) Orbit.ink else Orbit.label3,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Secondary: hairline outline, white label. */
@Composable
fun GhostButton(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .defaultMinSize(minWidth = 280.dp)
            .border(0.75.dp, Orbit.hairline, RoundedCornerShape(percent = 50))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 13.dp),
    ) {
        Text(
            label,
            color = if (enabled) Orbit.label else Orbit.label3,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** A square that fills white when checked - the same "attention is a fill" rule. */
@Composable
fun Checkbox(checked: Boolean, onToggle: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(20.dp)
            .background(
                if (checked) Orbit.label else Orbit.bg0.copy(alpha = 0.6f),
                RoundedCornerShape(5.dp),
            )
            .border(
                0.75.dp,
                if (checked) Orbit.label else Orbit.label3,
                RoundedCornerShape(5.dp),
            )
            .clickable(onClick = onToggle),
    ) {
        if (checked) {
            Text("✓", color = Orbit.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** A small round dot used for unread counts and status marks. */
@Composable
fun CountBadge(count: Long) {
    if (count <= 0) return
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .defaultMinSize(minWidth = 20.dp)
            .background(Orbit.label, CircleShape)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            if (count > 99) "99+" else count.toString(),
            color = Orbit.ink,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
