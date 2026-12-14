package jm.yardmoney.ui

import jm.yardmoney.Prefs
import org.junit.Assert.*
import org.junit.Test

/** Which chart a section draws, and that one section's choice is its own. */
class ChartStyleTest {
    @Test
    fun aSavedNameNamesItsStyle() {
        ChartStyle.entries.forEach { assertEquals(it, chartStyleFor(it.name)) }
    }

    @Test
    fun nothingSavedOrAnUnknownNameFallsBackToBars() {
        assertEquals(ChartStyle.BARS, chartStyleFor(null))
        assertEquals(ChartStyle.BARS, chartStyleFor(""))
        // A style a later version added, read by an older one, still draws something.
        assertEquals(ChartStyle.BARS, chartStyleFor("CANDLESTICK"))
        assertEquals(ChartStyle.BARS, chartStyleFor("bars"))
    }

    @Test
    fun eachSectionKeepsItsChoiceUnderItsOwnName() {
        assertEquals("chartStyle_activity", Prefs.chartStyle("activity"))
        assertNotEquals(Prefs.chartStyle("activity"), Prefs.chartStyle("months"))
    }

    @Test
    fun everyStyleSaysWhatItIsAndWhatItShows() {
        ChartStyle.entries.forEach {
            assertTrue(it.label.isNotBlank())
            assertTrue(it.detail.isNotBlank())
        }
        assertEquals(ChartStyle.BARS, ChartStyle.entries.first())
    }
}
