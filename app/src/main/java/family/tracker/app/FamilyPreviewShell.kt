package family.tracker.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import family.tracker.core.*

private data class Tab(val title: String, val icon: Int)

private val destinations = mapOf(
    FamilyPage.MAP to Tab("Map", R.drawable.nav_map),
    FamilyPage.PLACES to Tab("Places", R.drawable.nav_places),
    FamilyPage.HISTORY to Tab("History", R.drawable.nav_history),
    FamilyPage.SETTINGS to Tab("Settings", R.drawable.nav_settings)
)

@Composable
internal fun FamilyPreviewShell(trackingScreen: @Composable () -> Unit, simulatorScreen: @Composable () -> Unit) {
    val demo = remember { PlacesDemo() }
    var page by rememberSaveable { mutableStateOf(FamilyPage.MAP) }
    val busy = TrackingUi.status.running || TrackingUi.status.starting
    val visible = page.visible(busy)
    // Remain on the stop screen after a session ends, including a start from outside the shell.
    LaunchedEffect(visible) { if (busy) page = visible }
    val parent = visible.back(busy)
    BackHandler(enabled = parent != null) { parent?.let { page = it } }

    if (visible !in FamilyPage.tabs) {
        Column(Modifier.fillMaxSize()) {
            if (parent != null) {
                TextButton(onClick = { page = parent }, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text("Back to " + destinations.getValue(parent).title)
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (visible.isTracking) trackingScreen() else simulatorScreen()
            }
        }
        return
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val rail = maxWidth >= 600.dp || maxWidth > maxHeight
        Row(Modifier.fillMaxSize()) {
            if (rail) {
                NavigationRail(windowInsets = WindowInsets(0, 0, 0, 0)) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        for (tab in FamilyPage.tabs) {
                            val item = destinations.getValue(tab)
                            NavigationRailItem(
                                selected = visible == tab, onClick = { page = tab },
                                icon = { Icon(painterResource(item.icon), contentDescription = null) },
                                label = { Text(item.title) }
                            )
                        }
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (visible) {
                        FamilyPage.MAP -> FamilyMapScreen(demo) { page = FamilyPage.MAP_TRACKING }
                        FamilyPage.PLACES -> PlacesPage(demo) { page = FamilyPage.PLACES_SIMULATOR }
                        FamilyPage.HISTORY -> PreviewInformation(
                            "Location history", "No trips recorded",
                            "This preview saves no routes or location history. Explore fictional movement on the map.",
                            "View family map"
                        ) { page = FamilyPage.MAP }
                        FamilyPage.SETTINGS -> SettingsPage(
                            onTracking = { page = FamilyPage.SETTINGS_TRACKING },
                            onSimulator = { page = FamilyPage.SIMULATOR }
                        )
                        else -> error("Unexpected tool on tab surface")
                    }
                }
                if (!rail) {
                    NavigationBar(windowInsets = WindowInsets(0, 0, 0, 0)) {
                        for (tab in FamilyPage.tabs) {
                            val item = destinations.getValue(tab)
                            NavigationBarItem(
                                selected = visible == tab, onClick = { page = tab },
                                icon = { Icon(painterResource(item.icon), contentDescription = null) },
                                label = { Text(item.title) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Page(title: String, body: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Offline preview", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            body()
        }
    }
}

@Composable
private fun PreviewInformation(title: String, heading: String, detail: String, action: String, onClick: () -> Unit) {
    Page(title) {
        ActionCard(heading, detail, action, onClick)
    }
}

@Composable
private fun ActionCard(title: String, detail: String, action: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(detail)
            FilledTonalButton(onClick = onClick) { Text(action) }
        }
    }
}

@Composable
private fun SettingsPage(onTracking: () -> Unit, onSimulator: () -> Unit) {
    Page("Settings") {
        ActionCard(
            "Local tracking", "Review permissions and preferences for this phone. Collection starts only when you turn it on. Nothing is shared with another phone.",
            "Local tracking & preferences", onTracking
        )
        ActionCard(
            "Policy simulator", "Try fictional movement, place alerts and battery levels without using GPS.",
            "Open simulator", onSimulator
        )
        Text("The family map uses fictional data. There is no account or cloud connection. Appearance follows your system theme.",
            style = MaterialTheme.typography.bodyMedium)
    }
}

internal class PlacesDemo {
    var places by mutableStateOf(defaultDemoPlaces())
        private set
    var events by mutableStateOf(emptyList<DemoCrossing>())
        private set
    var lowBattery by mutableStateOf(false)
    private var clock by mutableStateOf(PreviewPlayback(PreviewScenario.BOTH_CURRENT))
    var playback: PreviewPlayback
        get() = clock
        set(value) {
            events = when {
                value.scenario != clock.scenario || value.seconds < clock.seconds ||
                    value.currentPartnerPoint() == null -> emptyList()
                value.lastSample != clock.lastSample -> (demoCrossings(places, clock, value) + events).take(8)
                else -> events
            }
            clock = value
        }

    fun edit(updated: List<DemoPlace>) {
        if (places == updated) return
        places = updated
        events = emptyList()
    }
}

internal fun DemoCrossing.description() =
    "${seconds}s · B " + (if (arrived) "arrived at " else "left ") + place

@Composable
private fun PlacesPage(demo: PlacesDemo, simulator: () -> Unit) {
    val clock = demo.playback
    val point = clock.currentPartnerPoint()
    Page("Places") {
        Text("Fictional places only. Changes last for this preview session. No device alerts are sent.")
        val rows = previewMembers(clock.scenario, clock.lastSample, clock.step, demo.lowBattery)
            .map { previewPresentation(it, clock.seconds) }
        PreviewMapCanvas(rows, PreviewViewport(), null, {}, demo.places)
        Text("Demo time ${clock.seconds}s · 100 units across the grid")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { demo.playback = clock.nextSample() }, enabled = clock.canMove,
                modifier = Modifier.weight(1f)) { Text("Next sample") }
            OutlinedButton(onClick = {
                demo.lowBattery = false
                demo.playback = PreviewPlayback(PreviewScenario.BOTH_CURRENT)
            }, modifier = Modifier.weight(1f)) { Text("Restart route") }
        }
        Text("Simulated crossings", style = MaterialTheme.typography.titleMedium)
        if (point == null) Text("No current sample for B. Restart the route to try crossings.")
        else if (demo.events.isEmpty()) Text("Step through the route to see B enter or leave a place.")
        else demo.events.forEach { Text(it.description()) }
        HorizontalDivider()
        Text("Boundaries", style = MaterialTheme.typography.titleLarge)
        Text("Stops run clockwise from the upper right. Editing a place clears simulated crossings.")
        demo.places.forEachIndexed { index, place ->
            fun update(value: DemoPlace) {
                demo.edit(demo.places.mapIndexed { i, old -> if (i == index) value else old })
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(place.name, style = MaterialTheme.typography.titleMedium)
                    Text(when {
                        point == null -> "B unavailable"
                        place.contains(point) -> "B inside"
                        else -> "B outside"
                    })
                    Text("Center · Stop ${place.stop + 1}")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        repeat(4) { stop ->
                            FilterChip(selected = place.stop == stop, onClick = { update(place.copy(stop = stop)) },
                                label = { Text("${stop + 1}") })
                        }
                    }
                    Text("Radius · ${place.radius} grid units")
                    Slider(value = place.radius.toFloat(), valueRange = 5f..35f, steps = 5,
                        onValueChange = { update(place.copy(radius = (it + 0.5f).toInt())) },
                        modifier = Modifier.semantics { contentDescription = "${place.name} radius" })
                    if (index == 2) {
                        listOf("Park", "Gym", "School").forEach { name ->
                            FilterChip(selected = place.name == name, onClick = { update(place.copy(name = name)) },
                                label = { Text(name) })
                        }
                        TextButton(onClick = { demo.edit(demo.places.take(2)) }) { Text("Remove custom place") }
                    }
                }
            }
        }
        if (demo.places.size == 2) {
            OutlinedButton(onClick = { demo.edit(demo.places + DemoPlace("Park", 1)) }) { Text("Add custom place") }
        }
        TextButton(onClick = { demo.edit(defaultDemoPlaces()) }) { Text("Restore default places") }
        TextButton(onClick = simulator) { Text("Try the simulator") }
    }
}
