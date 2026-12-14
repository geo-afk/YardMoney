package jm.yardmoney.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import jm.yardmoney.data.Account
import jm.yardmoney.data.AccountBalance
import org.junit.*
import org.junit.Assert.*

/** Uses the test host activity and restores preferences; never opens or clears the ledger. */
class ThemeUiTest {
    @get:Rule val compose = createComposeRule()
    private val prefs
        get() =
            InstrumentationRegistry.getInstrumentation()
                .targetContext
                .getSharedPreferences("appearance", Context.MODE_PRIVATE)

    private var original: Map<String, *> = emptyMap<String, Any>()

    @Before
    fun savePreferences() {
        original = prefs.all
    }

    @After
    fun restorePreferences() {
        val edit = prefs.edit().clear()
        original.forEach { (key, value) ->
            when (value) {
                is String -> edit.putString(key, value)
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is Long -> edit.putLong(key, value)
                is Float -> edit.putFloat(key, value)
            }
        }
        edit.commit()
    }

    @Test
    fun namedThemesPersistThroughHomeAndPlanAndRenderActivity() {
        var actualBackground = 0
        compose.setContent {
            YardTheme {
                HomeDesignTheme {
                    PlanDesignTheme {
                        val appearance by rememberAppearance()
                        val color = MaterialTheme.colorScheme.background.toArgb()
                        SideEffect { actualBackground = color }
                        Surface {
                            Column(Modifier.width(390.dp).fillMaxHeight()) {
                                Text(
                                    "Activity · ${appearance.mode}",
                                    Modifier.padding(16.dp),
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                Box(Modifier.weight(1f)) {
                                    ActivityPage(
                                        homeFixture(),
                                        java.time.LocalDate.of(2026, 10, 16),
                                        {},
                                        {},
                                    )
                                }
                                MoneyNavigation(
                                    "Activity",
                                    {},
                                    tabs = allMoneyDestinations.map { it.label },
                                )
                            }
                        }
                    }
                }
            }
        }
        for ((name, preset) in themePresets) {
            compose.runOnIdle {
                prefs.edit().putString("theme", name).putBoolean("dynamic", false).commit()
            }
            compose.onNodeWithText("Activity · $name").assertIsDisplayed()
            compose.runOnIdle { assertEquals(preset.background.toInt(), actualBackground) }
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
            val dir =
                java.io
                    .File(
                        InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
                            ?: InstrumentationRegistry.getInstrumentation()
                                .targetContext
                                .getExternalFilesDir(null)!!
                                .absolutePath,
                        "navigation-themes",
                    )
                    .apply { mkdirs() }
            java.io.File(dir, name.replace(" ", "-") + ".png").outputStream().use {
                InstrumentationRegistry.getInstrumentation()
                    .uiAutomation
                    .takeScreenshot()
                    .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test
    fun smallWindowLargeTextAndWholeRowSelectionRemainUsable() {
        prefs.edit().putString("theme", "Light").putBoolean("dynamic", false).commit()
        compose.setContent {
            YardTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                    Surface {
                        Column(
                            Modifier.width(320.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp)
                        ) {
                            Text(
                                "A little clarity before payday.",
                                style = MaterialTheme.typography.headlineSmall,
                            )
                            Text(
                                "Typical pay guides your plan and never adds money automatically.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            var value by remember { mutableStateOf("") }
                            Field("Typical take-home pay (J$; optional)", value) { value = it }
                            var checked by remember { mutableStateOf(false) }
                            Tick("I verified the receipt total and Jamaican dollars", checked) {
                                checked = it
                            }
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("A little clarity before payday.").assertIsDisplayed()
        compose
            .onNodeWithText("I verified the receipt total and Jamaican dollars")
            .performScrollTo()
            .performClick()
        compose.onNode(isToggleable()).assertIsOn()
    }

    @Test
    fun headingActionAndLongAccountRemainReachableAtDoubleTextSize() {
        prefs.edit().putString("theme", "Light").putBoolean("dynamic", false).commit()
        var opened = false
        compose.setContent {
            YardTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                    Surface {
                        Column(
                            Modifier.width(320.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            SectionHeading(
                                "Bills and protected money",
                                subtitle = "Your upcoming payments",
                                action = {
                                    TextButton(onClick = { opened = true }) {
                                        Text("View all bills")
                                    }
                                },
                            )
                            AccountTile(
                                AccountBalance(
                                    Account(
                                        "large-text",
                                        "Household and everyday spending account",
                                        "CURRENT",
                                        0L,
                                        true,
                                    ),
                                    12345678900L,
                                ),
                                Modifier.fillMaxWidth(),
                            ) {
                                opened = true
                            }
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("View all bills").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertTrue(opened)
            opened = false
        }
        // An account tile now says what its own kind's balance means, in the same words the
        // account's own settings use.
        compose.onNodeWithText("Counts towards safe to spend").performScrollTo().assertIsDisplayed()
        compose
            .onNodeWithText("Household and everyday spending account")
            .performScrollTo()
            .performClick()
        compose.runOnIdle { assertTrue(opened) }
        val title =
            compose.onNodeWithText("Bills and protected money").fetchSemanticsNode().boundsInRoot
        val action = compose.onNodeWithText("View all bills").fetchSemanticsNode().boundsInRoot
        assertTrue("Action should not squeeze the large heading", action.top >= title.bottom)
    }

    @Test
    fun persistedModesAndAccentChangesReachTheSharedTheme() {
        var color: androidx.compose.ui.graphics.Color? = null
        compose.setContent {
            YardTheme {
                color = MaterialTheme.colorScheme.background
                Surface { Text("Theme preview") }
            }
        }
        for (mode in listOf("Light", "Dark", "AMOLED")) {
            compose.runOnIdle {
                prefs
                    .edit()
                    .putString("theme", mode)
                    .putBoolean("dynamic", false)
                    .putInt("accent", 0xFFAD2857.toInt())
                    .apply()
            }
            compose.waitForIdle()
            compose.onNodeWithText("Theme preview").assertIsDisplayed()
            if (mode == "AMOLED")
                compose.runOnIdle { assertEquals(androidx.compose.ui.graphics.Color.Black, color) }
        }
    }

    @Test
    fun dynamicColorPreferenceHasSafeOlderAndroidFallback() {
        prefs.edit().putString("theme", "Light").putBoolean("dynamic", true).commit()
        compose.setContent { YardTheme { Surface { Text("Wallpaper theme preview") } } }
        compose.onNodeWithText("Wallpaper theme preview").assertIsDisplayed()
    }
}
