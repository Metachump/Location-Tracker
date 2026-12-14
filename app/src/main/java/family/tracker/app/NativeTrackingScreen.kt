package family.tracker.app

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.location.LocationManager
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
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
import family.tracker.core.Config
import family.tracker.core.Mode
import family.tracker.core.TrackingOptions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType

@Composable
internal fun NativeTrackingScreen() {
    val context = LocalContext.current
    val status = TrackingUi.status
    var consent by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(TrackingPreferences.read(context)) }
    var driving by remember { mutableStateOf(options.config.drivingSec.toString()) }
    var walking by remember { mutableStateOf(options.config.walkingSec.toString()) }
    var active by remember { mutableStateOf(options.config.activeSec.toString()) }
    var stationary by remember { mutableStateOf(options.config.stationarySec.toString()) }
    var quiet by remember { mutableStateOf(options.config.quietSec.toString()) }
    var low by remember { mutableStateOf(options.config.lowBatteryPercent.toString()) }
    var quietEnabled by remember { mutableStateOf(options.quietEnabled) }
    var startHour by remember { mutableStateOf(options.quietStartHour.toString()) }
    var endHour by remember { mutableStateOf(options.quietEndHour.toString()) }
    var settingsMessage by remember { mutableStateOf("") }
    fun preset(value: TrackingOptions) {
        options = value
        driving = value.config.drivingSec.toString(); walking = value.config.walkingSec.toString()
        active = value.config.activeSec.toString(); stationary = value.config.stationarySec.toString()
        quiet = value.config.quietSec.toString(); low = value.config.lowBatteryPercent.toString()
        // Keep explicit quiet-hours choice when changing cadence presets.
        settingsMessage = "Preset selected; save or start to apply."
    }
    fun validated(): TrackingOptions? = runCatching {
        TrackingOptions(Config(drivingSec = driving.toLong(), walkingSec = walking.toLong(),
            activeSec = active.toLong(), stationarySec = stationary.toLong(), quietSec = quiet.toLong(),
            lowBatteryPercent = low.toInt()), quietEnabled, startHour.toInt(), endHour.toInt())
    }.getOrNull()
    var permissionMessage by remember { mutableStateOf("") }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val busy = status.running || status.starting
    var revision by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                revision++
                permissionMessage = ""
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val missing = remember(revision, busy) { context.missingTrackingPermissions() }
    val blocker = remember(revision, busy) { context.trackingBlocker() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        revision++
        permissionMessage = context.trackingBlocker() ?: "Permissions granted. Tracking remains off."
    }
    // Refresh age only while this screen is displayed; no background UI polling.
    LaunchedEffect(status.running) {
        while (status.running) { now = SystemClock.elapsedRealtime(); delay(1000) }
    }
    LaunchedEffect(busy) { if (!busy) consent = false }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Family Tracker", style = MaterialTheme.typography.headlineMedium)
        Text("Local sensor check", style = MaterialTheme.typography.titleMedium)
        Text("This phone collects its own location only after you start. Nothing is sent to another phone or to our cloud. No location history is saved. Stop clears the in-memory session. Android and Google Play services handle the sensor requests.")
        Text(status.message, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
        if (!busy) {
            Text("1. Check access", style = MaterialTheme.typography.titleLarge)
            Text("Choose Precise and While using the app. Physical activity adapts sampling. Notifications provide a visible Stop action. Tracking can continue with the screen off until stopped.")
            val manager = context.getSystemService(NotificationManager::class.java)
            val notificationReady = manager.areNotificationsEnabled() &&
                manager.getNotificationChannel(TRACKING_CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
            val locationOn = context.getSystemService(LocationManager::class.java).isLocationEnabled
            CheckLine("Precise location", Manifest.permission.ACCESS_FINE_LOCATION !in missing)
            CheckLine("Physical activity", Manifest.permission.ACTIVITY_RECOGNITION !in missing)
            CheckLine("Tracking notification", notificationReady)
            CheckLine("Device location", locationOn)
            if (blocker != null) Text(blocker, color = MaterialTheme.colorScheme.error)
            if (missing.isNotEmpty()) {
                Button(enabled = !isVirtualPhone(), onClick = {
                    val group = when {
                        Manifest.permission.ACCESS_FINE_LOCATION in missing -> arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                        Manifest.permission.ACTIVITY_RECOGNITION in missing -> arrayOf(Manifest.permission.ACTIVITY_RECOGNITION)
                        else -> missing.toTypedArray()
                    }
                    launcher.launch(group)
                }) { Text("Request next permission") }
            }
            if (!isVirtualPhone() && blocker != null) {
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}")))
                }) { Text("Open app settings") }
                if (!locationOn) TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                }) { Text("Open location settings") }
            }
            if (permissionMessage.isNotBlank()) Text(permissionMessage)
            Text("2. Confirm this session", style = MaterialTheme.typography.titleLarge)
            Row(Modifier.fillMaxWidth().toggleable(value = consent, role = Role.Checkbox,
                enabled = blocker == null, onValueChange = { consent = it }),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Checkbox(checked = consent, onCheckedChange = null, enabled = blocker == null)
                Text("I agree to local location and physical activity collection during this session.", modifier = Modifier.weight(1f))
            }
            Text("3. Review sampling intervals (seconds)", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { preset(TrackingOptions.saver()) }) { Text("Saver") }
                TextButton(onClick = { preset(TrackingOptions()) }) { Text("Balanced") }
                TextButton(onClick = { preset(TrackingOptions.responsive()) }) { Text("Responsive") }
            }
            SettingNumber("Driving", driving) { driving = it }
            SettingNumber("Walking", walking) { walking = it }
            SettingNumber("Running / cycling", active) { active = it }
            SettingNumber("Stationary", stationary) { stationary = it }
            SettingNumber("Quiet hours interval", quiet) { quiet = it }
            SettingNumber("Low battery threshold (%)", low) { low = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Switch(checked = quietEnabled, onCheckedChange = { quietEnabled = it })
                Text("Enable quiet hours (local clock; after 2 hours still)")
            }
            if (quietEnabled) {
                SettingNumber("Start hour (0–23)", startHour) { startHour = it }
                SettingNumber("End hour (0–23)", endHour) { endHour = it }
            }
            Text("Moving: 5–300s; stationary: 60–3600s; quiet: 60–7200s and at least stationary; battery: 5–50%. Settings apply to the next session.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = {
                val v = validated()
                if (v == null) settingsMessage = "Invalid settings; check ranges and use different quiet start/end hours."
                else { TrackingPreferences.save(context, v); settingsMessage = "Preferences saved. No tracking started." }
            }) { Text("Save preferences") }
            if (settingsMessage.isNotBlank()) Text(settingsMessage)
            Button(enabled = consent && blocker == null, modifier = Modifier.fillMaxWidth(), onClick = {
                val selected = validated()
                if (selected == null) { settingsMessage = "Correct the intervals before starting."; return@Button }
                if (context.trackingBlocker() != null) {
                    consent = false
                    revision++
                    return@Button
                }
                consent = false
                permissionMessage = ""
                TrackingPreferences.save(context, selected)
                TrackingUi.status = TrackingStatus(starting = true, message = "Starting local tracking…")
                try {
                    context.startForegroundService(Intent(context, LocalTrackingService::class.java)
                        .setAction(LocalTrackingService.START))
                } catch (_: Exception) {
                    TrackingUi.status = TrackingStatus(message = "Start failed. Keep the app visible and check permissions.")
                }
            }) { Text("Start local tracking") }
        } else {
            if (status.running) OutlinedButton(enabled = status.liveAllowed || status.mode == Mode.LIVE,
                onClick = {
                    try {
                        context.startService(Intent(context, LocalTrackingService::class.java).setAction(
                            if (status.mode == Mode.LIVE) LocalTrackingService.CANCEL_BOOST else LocalTrackingService.BOOST))
                    } catch (_: Exception) {
                        TrackingUi.status = TrackingUi.status.copy(message = "Boost command unavailable; use Stop if needed.")
                    }
                }) { Text(if (status.mode == Mode.LIVE) "End local boost" else "Boost local tracking for 5 min") }
            Button(modifier = Modifier.fillMaxWidth(), onClick = {
                consent = false
                context.stopService(Intent(context, LocalTrackingService::class.java))
            }) { Text("Pause / stop and clear") }
        }
        HorizontalDivider()
        status.trial?.let { stats ->
            Text("Pixel trial · Local only", style = MaterialTheme.typography.titleLarge)
            val seconds = (now - stats.startedMs).coerceAtLeast(0L) / 1000
            Text("Elapsed: ${seconds / 60}m ${seconds % 60}s")
            Text(stats.firstFixMs?.let { "First accepted fused fix after ${it / 1000.0}s" }
                ?: "Waiting for the first accepted fix")
            Text("Battery at start: " + (stats.initialPercent?.let { "$it%" } ?: "Unavailable"))
            Text(when {
                stats.powerObserved -> "Power connection detected or unknown. Restart unplugged to compare charge."
                stats.usedMicroAh == null -> "Charge counter unavailable or inconsistent"
                else -> "Whole-phone charge used: ${stats.usedMicroAh} µAh"
            })
            Text("Note the readings before stopping. Stop clears these measurements.", style = MaterialTheme.typography.bodySmall)
        }
        Text("Tracking diagnostics", style = MaterialTheme.typography.titleLarge)
        Text("Detected activity: ${status.activity}")
        Text("Effective motion: ${status.effectiveActivity}")
        Text("Policy mode: ${status.mode}")
        Text(status.explanation)
        Text("Quiet window: ${if (status.quietWindow) "Active" else "Inactive"}")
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
        Text("Projected writes/day (this phone, current session pace): ${status.projectedWrites ?: "Need 5 min of data"}")
        Text("Recent mode changes (local only):", style = MaterialTheme.typography.titleMedium)
        status.transitions.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        Text("No cloud writes. No coordinates in logs or UI. Target intervals are not guaranteed by Android.", style = MaterialTheme.typography.bodySmall)
        Text("After reboot, force-stop, or process loss, reopen and start a new session manually. Do not rely on this prototype for emergencies.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SettingNumber(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = { if (it.length <= 5 && it.all { c -> c in '0'..'9' }) onChange(it) },
        label = { Text(label) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth())
}

@Composable
private fun CheckLine(label: String, ready: Boolean) {
    Text(label + if (ready) " · Ready" else " · Needs attention",
        color = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
}
