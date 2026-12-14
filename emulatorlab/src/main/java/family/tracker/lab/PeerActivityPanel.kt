package family.tracker.lab

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import family.tracker.app.TripDiagram
import family.tracker.core.*
import kotlinx.coroutines.delay

@Composable
internal fun PeerActivityPanel(feed: PairedFeed, update: ((PairedFeed) -> PairedFeed) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider()
        Text("Paired phone · B", style = MaterialTheme.typography.titleLarge)
        Text("Fictional reports only. Times start at the first observation on this phone. Pausing or losing current data clears activity.")
        if (!feed.available) Text("Waiting for local sharing and a current peer report.")
        TabRow(selectedTabIndex = tab) {
            listOf("Places", "History", "Alerts").forEachIndexed { index, label ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(label) })
            }
        }
        when (tab) {
            0 -> {
                Text("Editing a boundary clears activity. Radii use fictional grid units.")
                feed.places.forEachIndexed { index, place ->
                    fun edit(next: DemoPlace) = update { state ->
                        state.edit(state.places.mapIndexed { i, old -> if (i == index) next else old })
                    }
                    val status = when {
                        !feed.available -> "Unknown"
                        feed.isInside(place) -> "Inside"
                        else -> "Outside"
                    }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text("${place.name} · $status", style = MaterialTheme.typography.titleMedium)
                            Text("Point ${place.stop + 1} · Radius ${place.radius}")
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                repeat(4) { point ->
                                    FilterChip(selected = place.stop == point,
                                        onClick = { edit(place.copy(stop = point)) },
                                        label = { Text("${point + 1}") })
                                }
                            }
                            Slider(value = place.radius.toFloat(), valueRange = 5f..35f, steps = 5,
                                modifier = Modifier.semantics { contentDescription = "${place.name} radius" },
                                onValueChange = { edit(place.copy(radius = (it + .5f).toInt())) })
                        }
                    }
                }
                TextButton(onClick = { update { state ->
                    state.edit(if (state.places.size == 2) state.places + DemoPlace("Park", 1) else state.places.take(2))
                } }) { Text(if (feed.places.size == 2) "Add Park" else "Remove Park") }
                TextButton(onClick = { update { it.edit(defaultDemoPlaces()) } }) { Text("Restore boundaries") }
            }
            1 -> {
                FilterChip(selected = feed.prefs.history,
                    onClick = { update { it.configure(it.prefs.copy(history = !it.prefs.history)) } },
                    label = { Text(if (feed.prefs.history) "History on" else "History off") })
                Text("Up to 24 reports in memory. Alerts are managed separately.")
                if (feed.history.isNotEmpty()) {
                    val route = feed.history
                    var cursor by remember(route) { mutableIntStateOf(route.lastIndex) }
                    var playing by remember(route) { mutableStateOf(false) }
                    LaunchedEffect(playing, route) {
                        while (playing && cursor < route.lastIndex) {
                            delay(1000)
                            if (playing) cursor++
                        }
                        playing = false
                    }
                    TripDiagram(route, cursor)
                    Text("Point ${route[cursor].stop + 1} · +${route[cursor].seconds}s")
                    Button(enabled = route.size > 1, onClick = {
                        if (cursor == route.lastIndex) cursor = 0
                        playing = !playing
                    }) { Text(if (playing) "Pause replay" else "Replay reports") }
                    Text("A new report returns the diagram to the latest point.")
                    for (i in route.indices.reversed()) {
                        val moment = route[i]
                        Card(onClick = { playing = false; cursor = i }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text("+${moment.seconds}s · Point ${moment.stop + 1}")
                                moment.visits.forEach { visit ->
                                    val event = visit.crossing
                                    val duration = visit.observedSeconds?.let { " · ${it}s observed inside" }.orEmpty()
                                    Text((if (event.arrived) "Arrived at " else "Left ") + event.place + duration)
                                }
                            }
                        }
                    }
                } else Text("No reports in history.")
            }
            else -> {
                Text("In-app alerts · Latest 12")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = feed.prefs.arrivals,
                        onClick = { update { it.configure(it.prefs.copy(arrivals = !it.prefs.arrivals)) } },
                        label = { Text("Arrivals") })
                    FilterChip(selected = feed.prefs.departures,
                        onClick = { update { it.configure(it.prefs.copy(departures = !it.prefs.departures)) } },
                        label = { Text("Departures") })
                }
                if (feed.alerts.isEmpty()) Text("No alerts yet.")
                feed.alerts.forEach { notice ->
                    val verb = if (notice.type == DemoNoticeType.ARRIVAL) "arrived at" else "left"
                    Text("+${notice.seconds}s · B $verb ${notice.detail}")
                }
                TextButton(onClick = { update { it.copy(alerts = emptyList()) } }) { Text("Clear alerts") }
            }
        }
        OutlinedButton(onClick = { update { it.clearActivity() } }) { Text("Clear peer activity") }
    }
}
