package family.tracker.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import family.tracker.core.Activity
import family.tracker.core.Cadence
import family.tracker.core.Mode

/** Main-thread only. No coordinates are exposed or saved by the diagnostic UI. */
internal data class TrackingStatus(
    val running: Boolean = false,
    val starting: Boolean = false,
    val message: String = "Stopped — no location collection",
    val activity: Activity = Activity.UNKNOWN,
    val mode: Mode = Mode.PAUSED,
    val cadence: Cadence? = null,
    val trial: family.tracker.core.LocalTrialStats? = null,
    val battery: Int? = null,
    val charging: Boolean = false,
    val fixAccuracy: Double? = null,
    val fixElapsedMillis: Long? = null,
    val samples: Long = 0,
    val rejected: Long = 0,
    val reports: Long = 0,
    val history: Long = 0,
    val transitionReady: Boolean = false,
    val periodicReady: Boolean = false,
    val effectiveActivity: Activity = Activity.UNKNOWN,
    val explanation: String = "—",
    val transitions: List<String> = emptyList(),
    val projectedWrites: Long? = null,
    val quietWindow: Boolean = false,
    val liveAllowed: Boolean = false
)
internal object TrackingUi {
    var status by mutableStateOf(TrackingStatus())
}
