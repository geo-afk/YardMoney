package jm.yardmoney.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import jm.yardmoney.core.ColorContrast

/*
 * Needs, Wants and Savings keep one hue each on every screen and theme: green, blue, orange.
 * Each mode has its own step, checked with a colour-vision validator against the default,
 * Dracula, Nord and Tokyo Night chart surfaces (worst pair: Savings vs Needs, deutan ΔE 10.5
 * dark / 8.9 light, target 8). Purple was dropped because it collapsed onto blue for deutans.
 * Amber is reserved for warnings, never a series.
 */
private val darkGroupSeeds = listOf(0xFF1FAE7E, 0xFF3D8FEE, 0xFFE0782A)
private val lightGroupSeeds = listOf(0xFF008F66, 0xFF2A78D6, 0xFFD0621A)

/** The three budget groups in their fixed order. */
internal val budgetGroups = listOf("NEEDS", "WANTS", "SAVINGS")

/** Needs, Wants and Savings colours for [scheme], nudged if needed to keep 3:1 on its cards. */
internal fun chartColors(scheme: ColorScheme): List<Color> {
    val dark = ColorContrast.luminance(scheme.surface.toArgb()) < .5
    val seeds = if (dark) darkGroupSeeds else lightGroupSeeds
    return seeds.map {
        Color(ColorContrast.readable(it.toInt(), scheme.surfaceContainerHighest.toArgb(), 3.0))
    }
}

@Composable internal fun chartColors(): List<Color> = chartColors(MaterialTheme.colorScheme)

/** Colour of one budget group ("NEEDS", "WANTS" or "SAVINGS"); other values get Needs. */
@Composable
internal fun budgetGroupColor(bucket: String): Color =
    chartColors()[budgetGroups.indexOf(bucket.uppercase()).coerceAtLeast(0)]
