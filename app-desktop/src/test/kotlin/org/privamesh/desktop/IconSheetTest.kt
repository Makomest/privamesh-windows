package org.privamesh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.use
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * A contact sheet of every icon at the sizes the app uses.
 *
 * Written to build/screens so drawn shapes can be checked at a glance. Icons are
 * the one thing that looks fine in code and wrong on screen: a stroke that reads
 * at 24 dp turns into a smudge at 14.
 */
class IconSheetTest {

    @Test
    fun `every icon renders at every size used`() {
        val out = File("build/screens").apply { mkdirs() }

        ImageComposeScene(width = 760, height = 560, density = Density(1f)) {
            PrivaMeshTheme {
                Column(
                    Modifier.fillMaxSize().background(Orbit.bg0).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon.entries.chunked(6).forEach { row ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            row.forEach { icon ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(icon, size = 14.dp)
                                    Icon(icon, size = 18.dp)
                                    Icon(icon, size = 28.dp)
                                    Text(icon.name, color = Orbit.label3, fontSize = 9.sp)
                                }
                            }
                        }
                    }
                }
            }
        }.use { scene ->
            val image = scene.render()
            val file = File(out, "icons.png")
            file.writeBytes(requireNotNull(image.encodeToData(EncodedImageFormat.PNG)).bytes)
            assertTrue(file.length() > 4_000, "the sheet rendered almost nothing")
        }
    }
}
