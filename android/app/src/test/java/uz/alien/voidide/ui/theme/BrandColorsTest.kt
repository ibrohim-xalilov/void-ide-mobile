package uz.alien.voidide.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The splash and the launcher icon take their colours from res/values(-night)/colors.xml, the
 * Compose theme from Color.kt. They must agree, or splash -> welcome -> app is no longer seamless.
 */
class BrandColorsTest {

    private val day = readColors("src/main/res/values/colors.xml")
    private val night = day + readColors("src/main/res/values-night/colors.xml")

    @Test
    fun orangeIsTheSame() {
        assertSame("brand_orange", day, BrandOrange)
    }

    @Test
    fun dayBackgroundAndInkMatchTheSplash() {
        assertSame("splash_background", day, DayBackground)
        assertSame("welcome_foreground", day, DayOnSurface)
    }

    @Test
    fun nightBackgroundAndInkMatchTheSplash() {
        assertSame("splash_background", night, NightBackground)
        assertSame("welcome_foreground", night, NightOnSurface)
    }

    private fun assertSame(name: String, colors: Map<String, String>, expected: Color) {
        val argb = resolve(name, colors).removePrefix("#").let { if (it.length == 6) "FF$it" else it }
        assertEquals("$name in colors.xml", expected.toArgb(), argb.toLong(16).toInt())
    }

    /** Follows @color/ references within the same set. */
    private fun resolve(name: String, colors: Map<String, String>): String {
        var value = colors[name] ?: error("no colour $name")
        while (value.startsWith("@color/")) value = colors[value.removePrefix("@color/")] ?: error("no colour $value")
        return value
    }

    private fun readColors(path: String): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path))
        val nodes = doc.getElementsByTagName("color")
        return (0 until nodes.length).associate { i ->
            val node = nodes.item(i)
            node.attributes.getNamedItem("name").nodeValue to node.textContent.trim()
        }
    }
}
