package family.tracker.lab

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import family.tracker.app.FamilyMemberCard
import family.tracker.app.GeographicMapCanvas
import family.tracker.core.*

/** Read-only projection of the foreground listener. Never substitute an offline sample. */
@Composable
internal fun PairedFamilyMap(readings: List<LabReading>, sharing: Boolean, pause: () -> Unit) {
    val markers = readings.map { it.marker }
    key(markers.map { it.member }) {
        var camera by remember { mutableStateOf(labOverview) }
        var selected by remember { mutableStateOf<PreviewMember?>(null) }
        var follow by remember { mutableStateOf(false) }
        val current = readings.firstOrNull { it.marker.member == selected && it.canFollow }
        val tracking = follow && current != null
        val view = if (tracking && current != null) GeoCamera.center(current.marker.point, camera.span) else camera
        SideEffect {
            if (!tracking) follow = false
            if (tracking) camera = view
        }
        fun center(person: PreviewMember) {
            val pin = markers.firstOrNull { it.member == person } ?: return
            if (person != selected) follow = false
            selected = person
            camera = GeoCamera.center(pin.point, labOverview.span / 2)
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Family map · Paired demo", style = MaterialTheme.typography.titleLarge)
            Text("Fictional points only. Age measures the sample lease. No GPS, battery or accuracy readings.")
            if (markers.isNotEmpty()) {
                GeographicMapCanvas(markers, view, selected, ::center) { x, y, dx, dy, zoom ->
                    follow = false
                    camera = view.gesture(x, y, dx, dy, zoom)
                }
                if (markers.size == 2 && markers[0].point == markers[1].point)
                    Text("Both phones share a point. Use a card to select either phone.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { selected = null; follow = false; camera = labOverview }) {
                        Text("Fit route")
                    }
                    OutlinedButton(enabled = current != null, onClick = { follow = !tracking }) {
                        Text(if (tracking) "Stop follow" else "Follow selected")
                    }
                }
            }
            for (person in PreviewMember.entries) {
                val row = readings.firstOrNull { it.marker.member == person }
                val local = person == PreviewMember.A
                val status = when {
                    local && !sharing -> "Sharing off"
                    row == null -> "No confirmed sample"
                    row.marker.stale -> "Stale · Last known"
                    else -> "Current"
                }
                FamilyMemberCard(person, if (local) "A · This phone" else "B · Paired phone",
                    status, row != null, row?.marker?.stale == true, selected == person,
                    tracking && selected == person, { center(person) }) {
                    if (row != null) Text("Point ${labPointNumber(row.marker)} · Lease age ${row.leaseAgeSeconds}s")
                    row?.reportedMotion?.let { Text("Reported motion · $it") }
                }
            }
            if (sharing) Button(onClick = pause, modifier = Modifier.fillMaxWidth()) {
                Text("Pause this phone")
            }
        }
    }
}
