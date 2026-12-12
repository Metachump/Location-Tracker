package family.tracker.lab

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import family.tracker.app.GeographicMapCanvas
import family.tracker.core.*

@Composable
internal fun LabMapPanel(markers: List<GeoMarker>, receipt: Boolean = false) {
    val peer = markers.firstOrNull { it.member == PreviewMember.B }
    // Discard the camera and selection immediately when a member disappears.
    key(markers.map { it.member }) {
        var camera by remember { mutableStateOf(labOverview) }
        var following by remember { mutableStateOf(false) }
        val view = if (following && peer != null) GeoCamera.center(peer.point, camera.span) else camera
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (receipt) "Confirmed synthetic receipt" else "Synthetic family map",
                style = MaterialTheme.typography.titleLarge)
            Text(if (receipt) "A · This emulator only" else "A · This emulator    B · Paired emulator")
            if (markers.isEmpty()) {
                Text("No confirmed samples. Only active, server-confirmed fictional points appear here.")
                return@Column
            }
            for (marker in markers) {
                val state = if (marker.stale) "Stale" else "Current"
                Text("${marker.member} · Point ${labPointNumber(marker)} · $state")
            }
            if (markers.size == 2 && markers.first().point == markers.last().point) {
                Text("A and B share the same fictional point.")
            }
            GeographicMapCanvas(markers, view, if (following) PreviewMember.B else null, { member ->
                following = member == PreviewMember.B
                camera = GeoCamera.center(markers.first { it.member == member }.point, labOverview.span / 2)
            }) { x, y, dx, dy, zoom ->
                camera = view.gesture(x, y, dx, dy, zoom)
                following = false
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { following = false; camera = labOverview }) { Text("Fit route") }
                if (!receipt) OutlinedButton(enabled = peer != null, onClick = {
                    camera = if (following) view else GeoCamera.center(checkNotNull(peer).point, labOverview.span / 2)
                    following = !following
                }) { Text(if (following) "Stop follow" else "Follow B") }
            }
        }
    }
}
