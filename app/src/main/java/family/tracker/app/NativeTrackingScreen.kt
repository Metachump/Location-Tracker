package family.tracker.app

import android.content.Intent
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
internal fun NativeTrackingScreen() {
    val context = LocalContext.current
    val status = TrackingUi.status
    var consent by remember { mutableStateOf(false) }
    var responsive by remember { mutableStateOf(false) }
    var permissionMessage by remember { mutableStateOf("") }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val busy = status.running || status.starting
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionMessage = context.trackingBlocker() ?: "Permissions granted. Tap Start local tracking to begin."
    }
    // Refresh age only while this screen is displayed; no background UI polling.
    LaunchedEffect(status.running) {
        while (status.running) { now = SystemClock.elapsedRealtime(); delay(1000) }
    }
    LaunchedEffect(busy) { if (!busy) consent = false }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Family Tracker", style = MaterialTheme.typography.headlineMedium)
        Text("Phase 2 · Local device diagnostics", style = MaterialTheme.typography.titleMedium)
        Text("This phone collects its own location only after you start. Nothing is sent to another phone or to our cloud. No location history is saved. Stop clears the in-memory session. Android and Google Play services handle the sensor requests.")
        Text(status.message, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
        if (!busy) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Checkbox(checked = consent, onCheckedChange = { consent = it })
                Text("I agree to local location and physical activity collection during this session.", modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Switch(checked = responsive, onCheckedChange = { responsive = it })
                Text(if (responsive) "Responsive preset" else "Balanced preset")
            }
            Text(if (responsive) "Driving: 5s · walking: 10s · still: 1 min" else "Driving: 15s · walking: 30s · still: 10 min (report targets)")
            Button(enabled = consent, modifier = Modifier.fillMaxWidth(), onClick = {
                val missing = context.missingTrackingPermissions()
                if (missing.isNotEmpty()) launcher.launch(missing.toTypedArray())
                else {
                    val blocker = context.trackingBlocker()
                    if (blocker != null) permissionMessage = blocker
                    else {
                        permissionMessage = ""
                        TrackingUi.status = TrackingStatus(starting = true, message = "Starting local tracking…")
                        try {
                            context.startForegroundService(Intent(context, LocalTrackingService::class.java)
                                .setAction(LocalTrackingService.START).putExtra(LocalTrackingService.RESPONSIVE, responsive))
                        } catch (_: Exception) {
                            TrackingUi.status = TrackingStatus(message = "Start failed. Keep the app visible and check permissions.")
                        }
                    }
                }
            }) { Text("Start local tracking / grant permissions") }
            if (permissionMessage.isNotBlank()) Text(permissionMessage)
        } else {
            Button(modifier = Modifier.fillMaxWidth(), onClick = {
                consent = false
                context.stopService(Intent(context, LocalTrackingService::class.java))
            }) { Text("Pause / stop and clear") }
        }
        HorizontalDivider()
        Text("Tracking diagnostics", style = MaterialTheme.typography.titleLarge)
        Text("Detected activity: ${status.activity}")
        Text("Policy mode: ${status.mode}")
        Text("Target GPS sampling: ${status.cadence?.sampleSec?.let { "$it s" } ?: "—"}")
        Text("Target local report interval: ${status.cadence?.uploadSec?.let { "$it s" } ?: "—"}")
        Text("Requested accuracy: ${status.cadence?.accuracy ?: "—"}")
        Text("Battery: ${status.battery?.let { "$it%" } ?: "—"}${if (status.charging) " (charging)" else ""}")
        Text("Motion transitions: ${if (status.transitionReady) "Registered" else "Not registered"}")
        Text("Periodic activity: ${if (status.periodicReady) "Registered" else "Not registered"}")
        Text("Last accepted fix accuracy: ${status.fixAccuracy?.let { String.format(Locale.US, "%.1f m", it) } ?: "No fix"}")
        val age = status.fixElapsedMillis?.let { ((now - it).coerceAtLeast(0L)) / 1000 }
        Text("Last accepted fix age: ${age?.let { "$it seconds" } ?: "No fix"}")
        if (age != null && age > (status.cadence?.sampleSec ?: 0L) + 60) Text("Location is older than expected; not a live position.", color = MaterialTheme.colorScheme.error)
        Text("Accepted samples: ${status.samples} · rejected: ${status.rejected}")
        Text("Local policy reports: ${status.reports} · would-be history points: ${status.history}")
        Text("No cloud writes. No coordinates in logs or UI. Target intervals are not guaranteed by Android.", style = MaterialTheme.typography.bodySmall)
        Text("After reboot, force-stop, or process loss, reopen and start a new session manually. Do not rely on this prototype for emergencies.", style = MaterialTheme.typography.bodySmall)
    }
}
