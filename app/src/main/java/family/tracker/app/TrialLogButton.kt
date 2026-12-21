package family.tracker.app

import android.content.ContentResolver
import android.content.ContentValues
import android.os.SystemClock
import android.provider.MediaStore
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import family.tracker.core.LocalTrialStats
import family.tracker.core.testLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun TrialLogButton(status: TrackingStatus, stats: LocalTrialStats) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var result by remember(stats.startedMs) { mutableStateOf("") }
    Text("Save a snapshot of counters, mode, timing and battery to Downloads before Stop. No coordinates. Saved files remain until you delete them.")
    OutlinedButton(enabled = !saving, onClick = {
        val log = stats.testLog(SystemClock.elapsedRealtime(), status.battery, status.samples,
            status.rejected, status.reports, status.mode, status.cadence, status.transitionReady,
            status.periodicReady, status.fixAccuracy, status.fixElapsedMillis)
        saving = true
        result = ""
        scope.launch {
            result = withContext(Dispatchers.IO) {
                try {
                    saveTrialLog(resolver, log)
                    "Saved in Downloads. Look for Pixel-Trial in Files."
                } catch (_: Exception) {
                    "Save failed. Check available storage and retry before stopping."
                }
            }
            saving = false
        }
    }) { Text(if (saving) "Saving…" else "Collect test logs") }
    if (result.isNotEmpty()) Text(result)
}

private fun saveTrialLog(resolver: ContentResolver, log: String) {
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "Pixel-Trial.txt")
        put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
    try {
        checkNotNull(resolver.openOutputStream(uri)).use { it.write(log.toByteArray()) }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        check(resolver.update(uri, values, null, null) == 1)
    } catch (failure: Exception) {
        runCatching { resolver.delete(uri, null, null) }
        throw failure
    }
}
