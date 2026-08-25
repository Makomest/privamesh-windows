package org.privamesh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
 *
 * Everything here responds to hover and press. On a desktop that is not polish:
 * with a pointer on screen and no ripple, an unreactive rectangle gives no sign
 * that it is a control at all.
 */

/** The one bright action on a screen: white fill, black label. */
@Composable
fun PrimaryButton(
    label: String,
    enabled: Boolean = true,
    icon: Icon? = null,
    fillWidth: Boolean = false,
    onClick: () -> Unit,
) {
    val feedback = rememberFeedback(enabled)
    val fill = when {
        !enabled -> Orbit.panel
        // Hover brightens the white slightly; there is no other colour to spend.
        else -> Color.White.copy(alpha = 0.88f + 0.12f * feedback.lift)
    }

    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier.defaultMinSize(minWidth = 200.dp))
            .scale(feedback.scale)
            .background(fill, RoundedCornerShape(percent = 50))
            .clickable(
                enabled = enabled,
                interactionSource = feedback.interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 24.dp, vertical = 13.dp),
    ) {
        val content = if (enabled) Orbit.ink else Orbit.label3
        icon?.let {
            Icon(it, size = 17.dp, tint = content)
            Spacer(Modifier.width(9.dp))
        }
        Text(label, color = content, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Secondary: hairline outline, white label. */
@Composable
fun GhostButton(
    label: String,
    enabled: Boolean = true,
    icon: Icon? = null,
    fillWidth: Boolean = false,
    onClick: () -> Unit,
) {
    val feedback = rememberFeedback(enabled)

    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier.defaultMinSize(minWidth = 200.dp))
            .scale(feedback.scale)
            // A faint fill appears under the pointer, so the outline is not the
            // only thing carrying the state.
            .background(
                Color.White.copy(alpha = 0.05f * feedback.lift),
                RoundedCornerShape(percent = 50),
            )
            .border(
                0.75.dp,
                Orbit.hairline.copy(alpha = 0.5f + 0.5f * feedback.lift),
                RoundedCornerShape(percent = 50),
            )
            .clickable(
                enabled = enabled,
                interactionSource = feedback.interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 24.dp, vertical = 13.dp),
    ) {
        val content = if (enabled) Orbit.label else Orbit.label3
        icon?.let {
            Icon(it, size = 17.dp, tint = content)
            Spacer(Modifier.width(9.dp))
        }
        Text(label, color = content, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * A round icon button, used in headers where a labelled button would crowd.
 *
 * Carries a description for screen readers and for the UI tests, since the glyph
 * itself says nothing to either.
 */
@Composable
fun IconButton(
    icon: Icon,
    description: String,
    size: androidx.compose.ui.unit.Dp = 30.dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val feedback = rememberFeedback(enabled)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .scale(feedback.scale)
            // Quiet at rest, present under the pointer. These sit in headers next
            // to content, and a row of filled circles competes with the thing the
            // header is actually about.
            .background(Orbit.panel.copy(alpha = 0.25f + 0.75f * feedback.lift), CircleShape)
            .border(
                0.75.dp,
                Orbit.hairline.copy(alpha = 0.25f + 0.75f * feedback.lift),
                CircleShape,
            )
            .clickable(
                enabled = enabled,
                interactionSource = feedback.interactionSource,
                indication = null,
                onClick = onClick,
            )
            .semantics(description),
    ) {
        Icon(
            icon,
            size = size * 0.52f,
            tint = if (enabled) Orbit.label.copy(alpha = 0.6f + 0.4f * feedback.lift) else Orbit.label3,
        )
    }
}

/** A square that fills white when checked - the same "attention is a fill" rule. */
@Composable
fun Checkbox(checked: Boolean, onToggle: () -> Unit) {
    val feedback = rememberFeedback()

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(20.dp)
            .scale(feedback.scale)
            .background(
                if (checked) Orbit.label else Orbit.bg0.copy(alpha = 0.6f),
                RoundedCornerShape(5.dp),
            )
            .border(
                0.75.dp,
                if (checked) Orbit.label else Orbit.label3.copy(alpha = 0.6f + 0.4f * feedback.lift),
                RoundedCornerShape(5.dp),
            )
            .clickable(
                interactionSource = feedback.interactionSource,
                indication = null,
                onClick = onToggle,
            ),
    ) {
        if (checked) Icon(Icon.CHECK, size = 13.dp, tint = Orbit.ink)
    }
}

/** A round mark for one-of-several choices; the square one means on or off. */
@Composable
fun RadioDot(selected: Boolean, onSelect: () -> Unit) {
    val feedback = rememberFeedback()

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(18.dp)
            .scale(feedback.scale)
            .background(Orbit.bg0.copy(alpha = 0.6f), CircleShape)
            .border(
                0.75.dp,
                if (selected) Orbit.label else Orbit.label3.copy(alpha = 0.6f + 0.4f * feedback.lift),
                CircleShape,
            )
            .clickable(
                interactionSource = feedback.interactionSource,
                indication = null,
                onClick = onSelect,
            ),
    ) {
        if (selected) Box(Modifier.size(8.dp).background(Orbit.label, CircleShape))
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

/** The accessibility label, which the UI tests read as well. */
private fun Modifier.semantics(description: String): Modifier =
    this.semantics { contentDescription = description }
