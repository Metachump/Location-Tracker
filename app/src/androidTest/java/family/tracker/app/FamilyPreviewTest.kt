package family.tracker.app

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.location.LocationManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FamilyPreviewTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Before fun offlineOnly() {
        ui.activityRule.scenario.onActivity {
            check(!it.getSystemService(LocationManager::class.java).isLocationEnabled) {
                "Use a disposable emulator with Location disabled."
            }
        }
    }

    private fun tab(label: String) {
        val item = ui.onNode(hasText(label) and hasClickAction())
        item.performClick()
        item.assertIsSelected()
    }

    private fun tap(label: String) {
        ui.onNodeWithText(label).performScrollTo().assertIsEnabled().performClick()
    }

    private fun see(label: String) {
        ui.onNodeWithText(label).performScrollTo().assertIsDisplayed()
    }

    @Test fun routeReplayDoesNotAdvanceOrDuplicateEvents() {
        tab("Places")
        repeat(4) { tap("Next sample") }
        see("45s · B left Work")
        tab("History")
        see("Left Work · 15s observed inside")
        tap("Replay trip")
        ui.mainClock.advanceTimeBy(5500)
        see("Demo time 1:00 · Stop 1")
        tab("Map")
        see("Demo time: 60s")
        tab("Settings")
        see("Recent alerts · 4 of 12")
    }

    @Test fun mutedDeparturesAndIndependentHistory() {
        tab("Settings")
        ui.onNodeWithText("Departures").assertIsOn()
        tap("Departures")
        ui.onNodeWithText("Departures").assertIsOff()
        tab("Places")
        repeat(2) { tap("Next sample") }
        tab("Settings")
        see("Recent alerts · 1 of 12")
        see("30s · B arrived at Work")
        tap("Keep trip history and crossings")
        tab("History")
        see("History is off")
        tab("Settings")
        see("Recent alerts · 1 of 12")
        tap("Arrivals")
        see("Recent alerts · 0 of 12")
    }

    @Test fun pauseSurvivesRotationAndResumeStartsClean() {
        tab("Places")
        tap("Next sample")
        tab("Settings")
        see("Recent alerts · 1 of 12")
        tap("Fictional sharing")
        ui.onNodeWithText("Fictional sharing").assertIsOff()
        ui.activityRule.scenario.onActivity {
            it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        ui.waitUntil(15000) {
            var landscape = false
            ui.activityRule.scenario.onActivity {
                landscape = it.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            }
            landscape
        }
        ui.waitForIdle()
        ui.onNodeWithText("Fictional sharing").assertIsOff()
        for (name in listOf("Map", "Places", "History")) {
            tab(name)
            see("Fictional activity is hidden")
            ui.onNodeWithText("Next sample").assertDoesNotExist()
            ui.onNodeWithText("Replay trip").assertDoesNotExist()
            ui.onNodeWithText("Play route").assertDoesNotExist()
        }
        tab("Settings")
        tap("Fictional sharing")
        see("Recent alerts · 0 of 12")
        tab("History")
        see("No fictional trips yet")
        tab("Map")
        see("Demo time: 0s")
    }

    @Test fun accessibleGridAndRevocation() {
        tap("Fictional grid")
        val description = "Fictional map. Person A: Current. Person B: Current"
        ui.onNodeWithContentDescription(description).assertExists()
        tap("Next sample")
        tap("Pairing revoked")
        ui.onNodeWithContentDescription(description).assertDoesNotExist()
        see("0 of 2 markers available")
        tab("History")
        see("No fictional trips yet")
        tab("Settings")
        see("Recent alerts · 0 of 12")
    }

    @Test fun batteryAlertDismissalDoesNotRepeat() {
        tap("Person B at 12% battery")
        tab("Settings")
        see("0s · B has 12% battery left")
        tap("Clear alerts")
        tab("Map")
        tap("Next sample")
        tab("Settings")
        see("Recent alerts · 1 of 12")
        see("15s · B left Home")
    }

    @Test fun localCheckCannotStartSensorsInEmulator() {
        tab("Settings")
        tap("Local tracking & preferences")
        see("Local sensor check")
        see("Local sensor testing requires a physical phone.")
        ui.onNodeWithText("Request next permission").assertIsNotEnabled()
        ui.onNodeWithText("Start local tracking").assertIsNotEnabled()
        ui.runOnIdle { check(!TrackingUi.status.running && !TrackingUi.status.starting) }
    }
}
