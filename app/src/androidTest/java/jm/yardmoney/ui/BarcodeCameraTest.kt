package jm.yardmoney.ui

import android.Manifest
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class BarcodeCameraTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun cameraAccessReasonIsReadable() {
        compose.setContent {
            YardTheme { Surface { BarcodeCameraStatus(false, false, false, null) } }
        }
        compose
            .onNodeWithText(
                "Camera access is needed to scan a product. You can allow it or enter the barcode instead."
            )
            .assertIsDisplayed()
    }

    @Test
    fun multipleProductsAskForOneBarcode() {
        compose.setContent { YardTheme { Surface { BarcodeCameraStatus(true, true, true, null) } } }
        compose
            .onNodeWithText(
                "More than one barcode is visible. Keep just one product barcode in view."
            )
            .assertIsDisplayed()
    }

    @Test
    @SdkSuppress(minSdkVersion = 28)
    fun cameraCanOpenCancelAndReopenWithoutKeepingThePreviousSession() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.grantRuntimePermission(
            instrumentation.targetContext.packageName,
            Manifest.permission.CAMERA,
        )
        compose.setContent {
            var open by remember { mutableStateOf(true) }
            YardTheme {
                Surface {
                    if (open)
                        BarcodeCamera(
                            { open = false },
                            {},
                            { open = false },
                        )
                    else Button({ open = true }) { Text("Open camera again") }
                }
            }
        }
        fun ready() =
            compose.waitUntil(15_000) {
                compose
                    .onAllNodesWithText("Camera ready. Point it at the barcode on a package.")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
        ready()
        compose.onNodeWithText("Cancel scan").performScrollTo().performClick()
        compose.onNodeWithText("Open camera again").performClick()
        ready()
        compose.onNodeWithText("Enter barcode instead").performScrollTo().performClick()
        compose.onNodeWithText("Open camera again").assertIsDisplayed()
    }
}
