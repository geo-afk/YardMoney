package jm.yardmoney.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test

class InsightsUiTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.of(2026, 10, 16)

    private fun show(large: Boolean = false) {
        val data = homeFixture()
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, if (large) 2f else 1f)
            ) {
                YardTheme {
                    MaterialTheme(colorScheme = darkColorScheme()) {
                        HomeDesignTheme {
                            Surface {
                                Column(
                                    Modifier.width(if (large) 320.dp else 390.dp)
                                        .verticalScroll(rememberScrollState())
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    FinancialCharts(data, today)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun shot(name: String) {
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir =
            File(
                    InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
                        ?: InstrumentationRegistry.getInstrumentation()
                            .targetContext
                            .getExternalFilesDir(null)!!
                            .absolutePath,
                    "home-review",
                )
                .apply { mkdirs() }
        File(dir, "$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun insightsTellTheStoryInOrder() {
        show()
        compose.onNodeWithText("This pay period").assertIsDisplayed()
        compose.onNodeWithText("Spent", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Came in", useUnmergedTree = true).assertExists()
        shot("insights-top")
        compose.onNodeWithText("Where it went").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("By category").performScrollTo().assertIsDisplayed()
        shot("insights-where")
        compose.onNodeWithText("Last six months").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("Period bars").performScrollTo().assertIsDisplayed()
        shot("insights-months")
        compose.onNodeWithText("Savings progress").performScrollTo().assertIsDisplayed()
        shot("insights-goals")
    }

    @Test
    fun insightsAtDoubleTextSize() {
        show(large = true)
        compose.onNodeWithText("This pay period").assertIsDisplayed()
        shot("insights-large-top")
        compose.onNodeWithText("By merchant").performScrollTo().assertIsDisplayed()
        shot("insights-large-where")
        compose.onNodeWithTag("Period bars").performScrollTo().assertIsDisplayed()
        shot("insights-large-months")
    }
}
