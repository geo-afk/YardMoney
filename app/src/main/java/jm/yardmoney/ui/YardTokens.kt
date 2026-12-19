package jm.yardmoney.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import jm.yardmoney.core.ColorContrast

/*
 * The app's meaning colours, worked out from whatever colour scheme Settings produced. Nothing here
 * keeps a look of its own: each colour has a fixed hue so money in always reads as green and a
 * warning as amber, but its lightness and strength follow the theme, and each is nudged until it
 * reads on that theme's cards. Nord, Dracula, Light or wallpaper colours all get their own set.
 */

/** Hues used for the meaning colours and record types. Accounts use [accountKindHue]. */
internal object YardHue {
    const val MONEY_IN = 155
    const val WARNING = 42
    const val OVERDUE = 16
    const val EXPENSE = 8
    const val MOVE = 218
    const val REPAYMENT = 32
    const val PLUM = 278
}

internal class YardColors(private val scheme: ColorScheme) {
    val dark = ColorContrast.luminance(scheme.surface.toArgb()) < .5

    /** The card surface every meaning colour must read on. */
    private val card = scheme.surfaceContainer

    /** Money arriving: pay, refunds, interest. */
    val moneyIn = hue(YardHue.MONEY_IN, text = true)

    /** Something to keep an eye on: part paid, due soon. */
    val warning = hue(YardHue.WARNING, text = true, saturation = .9f)

    /** Late or over: overdue bills, interest and fees. */
    val overdue = hue(YardHue.OVERDUE, text = true, saturation = .85f)

    /** Needs, Wants and Savings, in that order. */
    val groups: List<Color> = chartColors(scheme)
    val needs = groups[0]
    val wants = groups[1]
    val savings = groups[2]

    /** Text and icons on [card] surfaces. */
    val onCard = scheme.onSurface

    /**
     * A colour of [hue] for this theme: light and bright on dark themes, deep on light ones, then
     * nudged to at least 3:1 (4.5:1 for [text]) on the theme's cards.
     */
    fun hue(hue: Int, text: Boolean = false, saturation: Float = .66f): Color {
        val seed =
            if (dark) Color.hsl(hue.toFloat(), saturation, .70f)
            else Color.hsl(hue.toFloat(), saturation, .33f)
        return Color(ColorContrast.readable(seed.toArgb(), card.toArgb(), if (text) 4.5 else 3.0))
    }

    /** A quiet surface tinted with [hue], for headers and cards that belong to one thing. */
    fun hueContainer(hue: Int): Color =
        Color(
            ColorContrast.blend(
                scheme.surfaceContainerLow.toArgb(),
                hue(hue).toArgb(),
                if (dark) .20 else .12,
            )
        )

    /** Text that reads on [hueContainer]. */
    fun onHueContainer(hue: Int): Color =
        Color(
            ColorContrast.readable(scheme.onSurface.toArgb(), hueContainer(hue).toArgb(), 7.0)
        )

    /** The colour on a button filled with [hue]. */
    fun onHue(hue: Int): Color {
        val fill = hue(hue).toArgb()
        val light = ColorContrast.ratio(-1, fill)
        val darkText = ColorContrast.ratio(-0x1000000, fill)
        return if (light >= darkText) Color.White else Color(0xFF101010)
    }

    /** The colour an account kind is drawn in: its own hue, at this theme's lightness. */
    fun account(kind: String) = hue(accountKindHue(kind))

    /** The tinted surface of an account kind, for its card in the Record sheet and its home. */
    fun accountContainer(kind: String) = hueContainer(accountKindHue(kind))

    fun onAccountContainer(kind: String) = onHueContainer(accountKindHue(kind))

    /** The colour a record type is drawn in on its form. */
    fun recordType(kind: String): Color =
        when (kind) {
            "INCOME",
            "REFUND" -> moneyIn
            "ADJUSTMENT" -> scheme.onSurfaceVariant
            else -> hue(recordTypeHue(kind))
        }

    fun recordTypeContainer(kind: String): Color =
        when (kind) {
            "INCOME",
            "REFUND" -> hueContainer(YardHue.MONEY_IN)
            "ADJUSTMENT" -> scheme.surfaceContainerHigh
            else -> hueContainer(recordTypeHue(kind))
        }
}

/** The hue of each kind of record: warm for spending, blue for moving, orange for repaying. */
internal fun recordTypeHue(kind: String) =
    when (kind) {
        "EXPENSE" -> YardHue.EXPENSE
        "INCOME",
        "REFUND" -> YardHue.MONEY_IN
        "TRANSFER" -> YardHue.MOVE
        "REPAYMENT" -> YardHue.REPAYMENT
        else -> YardHue.MOVE
    }

/** The meaning colours for the colour scheme in use here. */
@Composable
internal fun yardColors(): YardColors {
    val scheme = MaterialTheme.colorScheme
    return remember(scheme) { YardColors(scheme) }
}

/** An account kind's colour in the current theme. */
@Composable internal fun accountColor(kind: String): Color = yardColors().account(kind)

/** An account kind's tinted surface in the current theme. */
@Composable internal fun accountContainer(kind: String): Color = yardColors().accountContainer(kind)
