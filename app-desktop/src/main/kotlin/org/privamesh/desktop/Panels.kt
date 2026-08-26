package org.privamesh.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The overlay panels and the pieces they are built from.
 *
 * Panels rather than separate windows: a second window on a desktop gets lost
 * behind the first, and every task here is short. They fade and scale in so the
 * change is visible without being waited on - a panel that simply appears looks
 * like a rendering glitch.
 */

@Composable
fun OverlayPanel(
    title: String,
    onClose: () -> Unit,
    /** Shown to the left of the title when there is somewhere to go back to. */
    onBack: (() -> Unit)? = null,
    width: Dp = 560.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Kept out of the animation so entering starts from the scrim, not from a
    // panel that is already halfway there.
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(Motion.panelSpec()),
            exit = fadeOut(Motion.panelSpec()),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Orbit.bg0.copy(alpha = 0.72f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClose,
                    ),
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(Motion.panelSpec()) + scaleIn(Motion.panelSpec(), initialScale = 0.96f),
            exit = fadeOut(Motion.panelSpec()) + scaleOut(Motion.panelSpec(), targetScale = 0.96f),
        ) {
            Column(
                modifier = Modifier
                    .width(width)
                    .heightIn(max = 720.dp)
                    .background(Orbit.bg1, RoundedCornerShape(18.dp))
                    .border(0.75.dp, Orbit.hairline, RoundedCornerShape(18.dp))
                    // Swallow clicks inside the panel so they do not close it.
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = false,
                    ) {},
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 24.dp, end = 18.dp, top = 20.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    onBack?.let {
                        IconButton(Icon.CHEVRON_LEFT, "Back", size = 28.dp, onClick = it)
                        Spacer(Modifier.width(12.dp))
                    }
                    Text(title, color = Orbit.label, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    IconButton(Icon.CLOSE, "Close", size = 28.dp, onClick = onClose)
                }

                Column(
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                    content = content,
                )
            }
        }
    }
}

@Composable
fun PanelDivider(top: Dp = 20.dp, bottom: Dp = 20.dp) {
    Spacer(Modifier.height(top))
    Box(Modifier.fillMaxWidth().height(1.dp).background(Orbit.hairline))
    Spacer(Modifier.height(bottom))
}

/** A heading inside a panel section. */
@Composable
fun SectionTitle(text: String) {
    Text(text, color = Orbit.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
}

/** Ordinary explanatory copy. */
@Composable
fun Explain(text: String, dim: Boolean = false) {
    Text(
        text,
        color = if (dim) Orbit.label3 else Orbit.label2,
        fontSize = if (dim) 11.sp else 12.sp,
        lineHeight = if (dim) 17.sp else 18.sp,
    )
}

@Composable
fun FieldLabel(text: String) {
    Text(text, color = Orbit.label2, fontSize = 12.sp)
    Spacer(Modifier.height(6.dp))
}

/**
 * One row in a list of settings: icon, label, optional value, chevron.
 *
 * The chevron is what makes a row read as a way in rather than a label. Without
 * it people click the text and nothing about the layout suggested they could.
 */
@Composable
fun SettingsRow(
    icon: Icon,
    title: String,
    subtitle: String? = null,
    value: String? = null,
    onClick: () -> Unit,
) {
    val feedback = rememberFeedback(pressScale = 0.995f)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Color.White.copy(alpha = 0.04f * feedback.lift),
                RoundedCornerShape(12.dp),
            )
            .clickable(
                interactionSource = feedback.interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 13.dp),
    ) {
        Icon(icon, size = 18.dp, tint = Orbit.label2)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Orbit.label, fontSize = 14.sp)
            subtitle?.let {
                Spacer(Modifier.height(2.dp))
                Text(it, color = Orbit.label3, fontSize = 11.sp, lineHeight = 15.sp)
            }
        }
        value?.let {
            Text(it, color = Orbit.label3, fontSize = 12.sp)
            Spacer(Modifier.width(10.dp))
        }
        Icon(
            Icon.CHEVRON_RIGHT,
            size = 14.dp,
            tint = Orbit.label3.copy(alpha = 0.6f + 0.4f * feedback.lift),
        )
    }
}

/** A block of text to read or copy, not to edit. */
@Composable
fun ReadOnlyBlock(text: String, monospace: Boolean = true, large: Boolean = false) {
    Text(
        text,
        color = Orbit.label,
        fontSize = if (large) 17.sp else 12.sp,
        lineHeight = if (large) 26.sp else 18.sp,
        fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
        modifier = Modifier
            .fillMaxWidth()
            .background(Orbit.panel, RoundedCornerShape(10.dp))
            .border(0.75.dp, Orbit.hairline, RoundedCornerShape(10.dp))
            .padding(12.dp),
    )
}

/** A single-line or short multi-line text field. */
@Composable
fun InputBox(
    value: String,
    placeholder: String,
    height: Dp = 42.dp,
    monospace: Boolean = false,
    /** Read by screen readers and by the UI tests. Defaults to the placeholder. */
    label: String = placeholder,
    onValueChange: (String) -> Unit,
) {
    val feedback = rememberFeedback()

    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = height)
            .background(Orbit.panel, RoundedCornerShape(10.dp))
            .border(
                0.75.dp,
                Orbit.hairline.copy(alpha = 0.5f + 0.5f * feedback.lift),
                RoundedCornerShape(10.dp),
            )
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        if (value.isEmpty()) {
            Text(
                placeholder,
                color = Orbit.label3,
                fontSize = 13.sp,
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(
                color = Orbit.label,
                fontSize = 13.sp,
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            ),
            cursorBrush = SolidColor(Orbit.label),
            interactionSource = feedback.interactionSource,
            // The placeholder is drawn as separate text, so without this the field
            // itself has no name at all - nothing for a screen reader to announce
            // and nothing for a test to aim at.
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        )
    }
}

/** Digits only, masked. Anything else typed is dropped rather than rejected later. */
@Composable
fun DigitsBox(
    value: String,
    enabled: Boolean = true,
    /** Read by screen readers and by the UI tests; the field shows only dots. */
    label: String = "Passcode",
    onSubmit: () -> Unit = {},
    onValueChange: (String) -> Unit,
) {
    val feedback = rememberFeedback(enabled)

    BasicTextField(
        value = value,
        enabled = enabled,
        onValueChange = { input -> onValueChange(input.filter { it.isDigit() }.take(12)) },
        textStyle = TextStyle(
            color = if (enabled) Orbit.label else Orbit.label3,
            fontSize = 16.sp,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 4.sp,
        ),
        cursorBrush = SolidColor(Orbit.label),
        visualTransformation = PasswordVisualTransformation('*'),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.NumberPassword,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
        interactionSource = feedback.interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .background(Orbit.panel, RoundedCornerShape(10.dp))
            .border(
                0.75.dp,
                Orbit.hairline.copy(alpha = 0.5f + 0.5f * feedback.lift),
                RoundedCornerShape(10.dp),
            )
            .padding(horizontal = 14.dp, vertical = 13.dp)
            .semantics { contentDescription = label },
    )
}

/** Head and tail of a long string, enough to tell two of them apart. */
fun shortened(text: String, keep: Int = 28): String =
    if (text.length <= keep * 2) text else text.take(keep) + "..." + text.takeLast(keep / 2)
