package org.privamesh.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * The palette, ported from the phones.
 *
 * The rule the iOS source states loudest is greyscale only, no hue anywhere:
 * attention is a white fill, state is a white stroke, and hierarchy comes from
 * weight, size and label opacity. Material's default accent is exactly what that
 * direction rules out, so every colour is pinned here rather than inherited.
 */
object Orbit {
    val bg0 = Color(0xFF000000)            // true black
    val bg1 = Color(0xFF0E0E0E)            // faint lift behind the scene
    val label = Color.White                // primary
    val label2 = Color(0x8CFFFFFF)         // secondary, 0.55
    val label3 = Color(0x4DFFFFFF)         // tertiary, 0.30
    val ink = Color(0xFF000000)            // numerals inside a white fill
    val hairline = Color(0x29FFFFFF)       // 0.16 dividers
    val panel = Color(0x13FFFFFF)          // 0.075 surfaces
}

private val scheme = darkColorScheme(
    primary = Orbit.label,
    onPrimary = Orbit.ink,
    background = Orbit.bg0,
    onBackground = Orbit.label,
    surface = Orbit.bg1,
    onSurface = Orbit.label,
    surfaceVariant = Orbit.panel,
    onSurfaceVariant = Orbit.label2,
    outline = Orbit.hairline,
)

@Composable
fun PrivaMeshTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}
