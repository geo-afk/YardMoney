package jm.yardmoney.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import java.io.File
import jm.yardmoney.core.ColorContrast
import org.junit.Assert.*
import org.junit.Test

/**
 * Screens take every colour from the theme Settings produced. A hard-coded colour only belongs in
 * the theme itself, the chart palette and the meaning-colour tokens.
 */
class NoFixedColorsTest {
    private val allowed = setOf("YardTheme.kt", "ChartPalette.kt", "YardTokens.kt")

    private fun uiSources(): List<File> {
        val root =
            listOf(File("src/main/java/jm/yardmoney/ui"), File("app/src/main/java/jm/yardmoney/ui"))
                .first { it.isDirectory }
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    @Test
    fun screensUseNoFixedColours() {
        val offenders =
            uiSources()
                .filter { it.name !in allowed }
                .flatMap { file ->
                    file.readLines().mapIndexedNotNull { i, line ->
                        if ("Color(0x" in line) "${file.name}:${i + 1}: ${line.trim()}" else null
                    }
                }
        assertTrue("Fixed colours outside the theme:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun screensUseThemeShapesNotFixedCorners() {
        // The paper receipt keeps its own square look; everything else follows Control corners.
        val offenders =
            uiSources()
                .filter { it.name !in allowed && it.name != "ShopReceipt.kt" }
                .flatMap { file ->
                    file.readLines().mapIndexedNotNull { i, line ->
                        if (Regex("""RoundedCornerShape\(\d+\.dp\)""").containsMatchIn(line))
                            "${file.name}:${i + 1}: ${line.trim()}"
                        else null
                    }
                }
        assertTrue("Fixed corners outside the theme:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun meaningColoursReadOnEveryTheme() {
        for (mode in listOf("Light", "Dark", "AMOLED") + themePresets.keys) {
            val scheme = customColors(Appearance(mode), mode != "Light")
            val tokens = YardColors(scheme)
            val card = scheme.surfaceContainer
            fun ratio(a: Color, b: Color) = ColorContrast.ratio(a.toArgb(), b.toArgb())
            for (c in listOf(tokens.moneyIn, tokens.warning, tokens.overdue))
                assertTrue("$mode text colour", ratio(c, card) >= 4.5)
            for (kind in jm.yardmoney.data.FinanceRepository.ACCOUNT_KINDS) {
                assertTrue("$mode $kind colour", ratio(tokens.account(kind), card) >= 3.0)
                assertTrue(
                    "$mode $kind container text",
                    ratio(tokens.onAccountContainer(kind), tokens.accountContainer(kind)) >= 4.5,
                )
                val hue = accountKindHue(kind)
                assertTrue(
                    "$mode $kind button text",
                    ratio(tokens.onHue(hue), tokens.hue(hue)) >= 3.0,
                )
            }
        }
    }

    @Test
    fun classicLookIsAThemeNotAnOverride() {
        val preset = themePresets.getValue("YardMoney Classic")
        assertEquals(0xFF0C1411, preset.background)
        assertTrue("YardMoney Classic" in appearanceModes)
        val scheme = customColors(Appearance("YardMoney Classic"), true)
        assertEquals(0xFF0C1411.toInt(), scheme.background.toArgb())
    }
}
