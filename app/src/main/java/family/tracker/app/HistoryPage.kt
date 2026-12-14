package family.tracker.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

private fun stamp(seconds: Long) = "${seconds / 60}:" + (seconds % 60).toString().padStart(2, '0')

@Composable
internal fun HistoryPage(demo: PlacesDemo, openPlaces: () -> Unit) {
    val history = demo.history
    val count = history.tripCount
    if (count == 0) {
        PreviewInformation("Trip history", "No fictional trips yet",
            "Use Next sample in Places or play the route on Map. Only current samples from Person B appear here. History stays in this preview session.",
            "Open Places", openPlaces)
        return
    }
    var index by remember(history) { mutableIntStateOf(count - 1) }
    val trip = remember(history, index) { history.trip(index) }
    var cursor by remember(trip) { mutableIntStateOf(trip.lastIndex) }
    var playing by remember(trip) { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, trip) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) playing = false
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(playing, trip, lifecycle) {
        while (playing && cursor < trip.lastIndex) {
            delay(1200)
            if (playing && lifecycle.currentState == Lifecycle.State.RESUMED) cursor++ else playing = false
        }
        playing = false
    }
    val current = trip[cursor]
    Page("Trip history") {
        Text("Person B · Fictional route · Trip ${index + 1} of $count", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { index-- }, enabled = index > 0, modifier = Modifier.weight(1f)) { Text("Previous") }
            OutlinedButton(onClick = { index++ }, enabled = index + 1 < count, modifier = Modifier.weight(1f)) { Text("Next") }
        }
        val duration = trip.last().seconds - trip.first().seconds
        Text("${stamp(trip.first().seconds)} – ${stamp(trip.last().seconds)} · ${duration}s · " +
            if (trip.size == 5) "Full loop" else "Partial loop")
        TripDiagram(trip, cursor)
        Text("Demo time ${stamp(current.seconds)} · Stop ${current.stop + 1}")
        if (current.insideSince.isEmpty()) Text("Outside all places")
        current.insideSince.forEach { (name, since) ->
            Text("$name · ${current.seconds - since}s observed inside")
        }
        Button(onClick = {
            if (cursor == trip.lastIndex) cursor = 0
            playing = !playing
        }, modifier = Modifier.fillMaxWidth()) {
            Text(if (playing) "Pause" else if (cursor == trip.lastIndex) "Replay trip" else "Play from here")
        }
        Text("Timeline", style = MaterialTheme.typography.titleLarge)
        Text("Choose a sample to jump to it. Times are measured at fictional samples.")
        trip.forEachIndexed { i, moment ->
            val container = if (i == cursor) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
            Card(onClick = { playing = false; cursor = i }, modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = container)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${stamp(moment.seconds)} · Stop ${moment.stop + 1}" +
                        if (i == cursor) " · Selected" else "", style = MaterialTheme.typography.titleMedium)
                    if (i == 0) Text("Start · " + moment.insideSince.keys.joinToString().ifEmpty { "Outside all places" })
                    else if (moment.visits.isEmpty()) Text("No crossing")
                    else moment.visits.forEach { visit ->
                        val event = visit.crossing
                        val observed = visit.observedSeconds?.let { " · ${it}s observed inside" }.orEmpty()
                        Text((if (event.arrived) "Arrived at " else "Left ") + event.place + observed)
                    }
                }
            }
        }
        Text("Resetting the route, changing places or losing a current sample clears history. Replay leaves the map clock unchanged.")
        TextButton(onClick = { demo.clearHistory() }) { Text("Clear trips and crossings") }
    }
}
