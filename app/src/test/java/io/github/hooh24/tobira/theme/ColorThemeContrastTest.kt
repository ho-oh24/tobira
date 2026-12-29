package io.github.hooh24.tobira.theme

import io.github.hooh24.tobira.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** Reads the colors from the resource files, so every [ColorTheme] is checked as it ships (#106). */
class ColorThemeContrastTest {

    /** The colors and styles of dark or light (#148). */
    private class Mode(val name: String, val colors: Map<String, String>, private val styles: Map<String, Map<String, String>>) {
        fun palette(theme: ColorTheme): Map<String, String> {
            val field = R.style::class.java.fields.single { it.name.startsWith("Theme_Tobira") && it.getInt(null) == theme.style }
            // The default theme takes them from the style that differs between dark and light.
            val style = field.name.replace('_', '.').let { if (it == "Theme.Tobira") "Base.$it" else it }
            return styles.getValue(style).filterKeys { it in THEME_ATTRS }
        }
    }

    private val dark = Mode("DARK", colorsIn("values"), stylesIn("values"))
    private val light = Mode("LIGHT", dark.colors + colorsIn("values-notnight"), stylesIn("values-notnight"))

    private fun colorsIn(dir: String): Map<String, String> =
        elements(dir, "colors.xml", "color").associate { it.getAttribute("name") to it.textContent.trim() }

    /** The items each style itself sets. */
    private fun stylesIn(dir: String): Map<String, Map<String, String>> =
        (elements(dir, "themes.xml", "style") + elements(dir, "color_themes.xml", "style")).associate { style ->
            val items = style.getElementsByTagName("item")
            style.getAttribute("name") to List(items.length) { items.item(it) as Element }
                .associate { it.getAttribute("name") to it.textContent.trim() }
        }

    private fun elements(dir: String, file: String, tag: String): List<Element> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$dir", file))
        val nodes = document.getElementsByTagName(tag)
        return List(nodes.length) { nodes.item(it) as Element }
    }

    private fun forEachTheme(check: (name: String, palette: Map<String, String>, colors: Map<String, String>) -> Unit) {
        for (mode in listOf(dark, light)) {
            ColorTheme.entries.forEach { check("${mode.name} ${it.name}", mode.palette(it), mode.colors) }
        }
    }

    private fun assertContrast(name: String, foreground: String, background: String, atLeast: Double) {
        val ratio = contrast(rgb(foreground), rgb(background))
        assertTrue("$name: $foreground on $background is $ratio, below $atLeast", ratio >= atLeast)
    }

    @Test
    fun everyThemeSetsEveryColor() = forEachTheme { name, palette, colors ->
        assertEquals(name, THEME_ATTRS, palette.keys)
        assertTrue(name, colors.isNotEmpty())
        assertEquals(name, "#24" + palette.getValue("themeAccent").drop(1), palette.getValue("themeAccentSurface"))
    }

    @Test
    fun defaultLooksAsBefore() {
        assertEquals(
            mapOf(
                "themeBar" to "#1C1D20",
                "themeBarElevated" to "#25262A",
                "themeSheet" to "#202124",
                "themeInput" to "#26272B",
                "themeTabActive" to "#2A2B2F",
                "themeHighlight" to "#3A3C41",
                "themeAccent" to "#4FB4D6",
                "themeAccentSurface" to "#244FB4D6",
            ),
            dark.palette(ColorTheme.DEFAULT),
        )
    }

    @Test
    fun textAndIconsAreReadable() = forEachTheme { name, palette, colors ->
        for (surface in SURFACES) {
            val background = palette.getValue(surface)
            for (text in listOf("text_strong", "text_primary", "text_secondary")) {
                assertContrast("$name $text $surface", colors.getValue(text), background, TEXT)
            }
            // Hints, and icons of tabs in the background.
            assertContrast("$name text_muted $surface", colors.getValue("text_muted"), background, ICON)
            assertContrast("$name state_danger $surface", colors.getValue("state_danger"), background, ICON)
        }
        assertContrast("$name highlight", colors.getValue("text_primary"), palette.getValue("themeHighlight"), TEXT)
    }

    @Test
    fun accentIsReadable() = forEachTheme { name, palette, colors ->
        val accent = palette.getValue("themeAccent")
        for (surface in SURFACES) assertContrast("$name accent $surface", accent, palette.getValue(surface), TEXT)
        // Links and buttons on a page, and the text on a filled button.
        assertContrast("$name accent canvas", accent, colors.getValue("bg_canvas"), TEXT)
        // A menu item that is on: the accent on its own translucent surface over the sheet.
        val tile = blend(rgb(accent), rgb(palette.getValue("themeSheet")), 0x24 / 255.0)
        val ratio = contrast(rgb(accent), tile)
        assertTrue("$name active tile: $ratio", ratio >= TEXT)
    }

    /** The status bar is over the canvas, the navigation bar over these. */
    @Test
    fun systemBarIconsAreReadable() = forEachTheme { name, palette, colors ->
        val behind = listOf("themeBar", "themeSheet").map { palette.getValue(it) } + colors.getValue("bg_canvas")
        for (background in behind) {
            assertContrast("$name system bar", if (name.startsWith("DARK")) "#FFFFFF" else "#000000", background, 7.0)
        }
    }

    @Test
    fun privateTabsStandOut() = forEachTheme { name, palette, colors ->
        val pairs = listOf(
            "bg_private" to "themeBar",
            "bg_private" to "themeInput",
            "bg_private_active" to "themeTabActive",
            "accent_private" to "themeAccent",
        )
        for ((private, normal) in pairs) {
            val difference = difference(rgb(colors.getValue(private)), rgb(palette.getValue(normal)))
            assertTrue("$name $private / $normal: $difference", difference >= 10)
        }
    }

    @Test
    fun activeTabStandsOut() = forEachTheme { name, palette, colors ->
        val difference = difference(rgb(palette.getValue("themeBar")), rgb(palette.getValue("themeTabActive")))
        assertTrue("$name: $difference", difference >= 6)
    }

    @Test
    fun unknownIdsAreTheDefault() {
        ColorTheme.entries.forEach { assertEquals(it, ColorTheme.fromId(it.id)) }
        assertEquals(ColorTheme.entries.size, ColorTheme.entries.distinctBy { it.id }.size)
        assertEquals(ColorTheme.DEFAULT, ColorTheme.fromId(null))
        assertEquals(ColorTheme.DEFAULT, ColorTheme.fromId("BLUE"))
    }

    private companion object {
        /** WCAG AA for text, and for icons. */
        const val TEXT = 4.5
        const val ICON = 3.0

        val SURFACES = listOf("themeBar", "themeBarElevated", "themeSheet", "themeInput", "themeTabActive")
        val THEME_ATTRS = SURFACES.toSet() + setOf("themeHighlight", "themeAccent", "themeAccentSurface")

        /** Red, green and blue from 0 to 1. */
        fun rgb(hex: String): List<Double> {
            require(Regex("#[0-9A-Fa-f]{6}").matches(hex)) { hex }
            return hex.drop(1).chunked(2).map { it.toInt(16) / 255.0 }
        }

        fun blend(over: List<Double>, under: List<Double>, alpha: Double) =
            over.zip(under) { a, b -> a * alpha + b * (1 - alpha) }

        fun linear(color: List<Double>) = color.map { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }

        fun luminance(color: List<Double>): Double {
            val (r, g, b) = linear(color)
            return 0.2126 * r + 0.7152 * g + 0.0722 * b
        }

        fun contrast(a: List<Double>, b: List<Double>): Double {
            val x = luminance(a) + 0.05
            val y = luminance(b) + 0.05
            return max(x, y) / min(x, y)
        }

        /** How different two colors look (CIE76); about 2 is just noticeable. */
        fun difference(a: List<Double>, b: List<Double>): Double =
            sqrt(lab(a).zip(lab(b)) { x, y -> (x - y).pow(2) }.sum())

        fun lab(color: List<Double>): List<Double> {
            val (r, g, b) = linear(color)
            fun f(t: Double) = if (t > 0.008856) cbrt(t) else 7.787 * t + 16.0 / 116
            val x = f((0.4124 * r + 0.3576 * g + 0.1805 * b) / 0.9505)
            val y = f(0.2126 * r + 0.7152 * g + 0.0722 * b)
            val z = f((0.0193 * r + 0.1192 * g + 0.9505 * b) / 1.089)
            return listOf(116 * y - 16, 500 * (x - y), 200 * (y - z))
        }
    }
}
