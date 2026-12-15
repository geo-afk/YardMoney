package jm.yardmoney.ui

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import jm.yardmoney.*
import jm.yardmoney.data.Profile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The statement scanner can be reached without knowing where it lives. */
class StatementEntryUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun prepare(): YardMoneyApplication = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName == "jm.yardmoney.testhost")
        val app = context.applicationContext as YardMoneyApplication
        if (app.repository.dao.getProfile() == null) {
            val today = app.repository.today
            app.repository.onboard(
                Profile(
                    name = "Statement entry test",
                    typicalNetMinor = 0,
                    frequency = "MONTHLY",
                    nextPayday = today.plusDays(14).toString(),
                    anchorDay = 20,
                    secondDay = 28,
                    needsBp = 5000,
                    wantsBp = 3000,
                    savingsBp = 2000,
                    periodStart = today.toString(),
                    budgetIncomeMinor = 0,
                ),
                1000000,
            )
        }
        app
    }

    private fun <T> unlocked(app: YardMoneyApplication, block: () -> T): T {
        val prefs = app.appearancePrefs()
        val lock = prefs.getBoolean(Prefs.LOCK, false)
        prefs.edit().putBoolean(Prefs.LOCK, false).commit()
        return try {
            block()
        } finally {
            prefs.edit().putBoolean(Prefs.LOCK, lock).commit()
        }
    }

    @Test
    fun homeOffersTheStatementScanner() {
        val app = prepare()
        unlocked(app) {
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(10000) {
                    compose
                        .onAllNodesWithTag("Home action Statement")
                        .fetchSemanticsNodes()
                        .isNotEmpty()
                }
                compose.onNodeWithTag("Home action Statement").performScrollTo().performClick()
                compose.waitUntil(10000) {
                    compose
                        .onAllNodesWithText("Photograph pages")
                        .fetchSemanticsNodes()
                        .isNotEmpty()
                }
                compose.onNodeWithText("Choose a PDF or photo").assertExists()
                compose.onNodeWithText("Choose a CSV file").assertExists()
            }
        }
    }

    @Test
    fun aSharedPhotoAsksWhetherItIsAReceiptOrAStatement() {
        val app = prepare()
        val before = runBlocking { app.repository.dao.readTransactions().size }
        val file = java.io.File(app.cacheDir, "exports/shared-${System.nanoTime()}.png")
        file.parentFile!!.mkdirs()
        file.writeBytes(ByteArray(0))
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.files", file)
        try {
            unlocked(app) {
                val intent =
                    Intent(app, MainActivity::class.java)
                        .setAction(Intent.ACTION_SEND)
                        .setType("image/png")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                ActivityScenario.launch<MainActivity>(intent).use {
                    compose.waitUntil(10000) {
                        compose
                            .onAllNodesWithText("What is this photo?")
                            .fetchSemanticsNodes()
                            .isNotEmpty()
                    }
                    compose.onNodeWithText("Statement page").performClick()
                    compose.waitUntil(10000) {
                        compose
                            .onAllNodesWithText("Import or scan a statement")
                            .fetchSemanticsNodes()
                            .isNotEmpty()
                    }
                    assertEquals(before, runBlocking { app.repository.dao.readTransactions().size })
                }
            }
        } finally {
            file.delete()
        }
    }
}
