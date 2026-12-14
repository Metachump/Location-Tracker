package family.tracker.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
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
    // Restore switches after rotation. Never serialize activity, samples or messages.
    val demo = rememberSaveable(saver = listSaver<PlacesDemo, Boolean>(
        save = { with(it.prefs) { listOf(sharing, history, arrivals, departures, battery) } },
        restore = { PlacesDemo(DemoPreferences(it[0], it[1], it[2], it[3], it[4])) }
    )) { PlacesDemo() }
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
                    if (!demo.prefs.sharing && visible != FamilyPage.SETTINGS) {
                        PreviewInformation("Sharing paused", "Fictional activity is hidden",
                            "Resume the offline preview in Settings to start a new route.",
                            "Open Settings") { page = FamilyPage.SETTINGS }
                    } else when (visible) {
                        FamilyPage.MAP -> FamilyMapScreen(demo) { page = FamilyPage.MAP_TRACKING }
                        FamilyPage.PLACES -> PlacesPage(demo) { page = FamilyPage.PLACES_SIMULATOR }
                        FamilyPage.HISTORY -> if (demo.prefs.history) {
                            HistoryPage(demo) { page = FamilyPage.PLACES }
                        } else {
                            PreviewInformation("Trip history", "History is off",
                                "Enable trip history to record future fictional steps.",
                                "Open Settings") { page = FamilyPage.SETTINGS }
                        }
                        FamilyPage.SETTINGS -> SettingsPage(demo,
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
internal fun Page(title: String, body: @Composable ColumnScope.() -> Unit) {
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
internal fun PreviewInformation(title: String, heading: String, detail: String, action: String, onClick: () -> Unit) {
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
private fun DemoSwitch(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = change)
        .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun SettingsPage(demo: PlacesDemo, onTracking: () -> Unit, onSimulator: () -> Unit) {
    Page("Settings") {
        val prefs = demo.prefs
        Text("Preview privacy", style = MaterialTheme.typography.titleLarge)
        Text("These switches affect only fictional data. Pausing clears trips, crossings and alerts. Resume starts a new route.")
        DemoSwitch("Fictional sharing", prefs.sharing) { demo.configure(prefs.copy(sharing = it)) }
        DemoSwitch("Keep trip history and crossings", prefs.history) { demo.configure(prefs.copy(history = it)) }
        Text("Turning off history clears trips and crossings. Alerts have separate controls.")
        HorizontalDivider()
        Text("Simulated alerts", style = MaterialTheme.typography.titleLarge)
        Text("Alerts appear here only. Turning off a category removes its messages.")
        DemoSwitch("Arrivals", prefs.arrivals) { demo.configure(prefs.copy(arrivals = it)) }
        DemoSwitch("Departures", prefs.departures) { demo.configure(prefs.copy(departures = it)) }
        DemoSwitch("Low battery at 15% or less", prefs.battery) { demo.configure(prefs.copy(battery = it)) }
        val messages = demo.inbox.items
        Text("Recent alerts · ${messages.size} of 12", style = MaterialTheme.typography.titleMedium)
        if (messages.isEmpty()) Text("No alerts. Step through Places or select Person B at 12% battery on Map.")
        for (notice in messages) {
            val message = when (notice.type) {
                DemoNoticeType.ARRIVAL -> "B arrived at ${notice.detail}"
                DemoNoticeType.DEPARTURE -> "B left ${notice.detail}"
                DemoNoticeType.BATTERY -> "B has ${notice.detail} battery left"
            }
            Text("${notice.seconds}s · $message")
        }
        TextButton(onClick = { demo.clearAlerts() }, enabled = messages.isNotEmpty()) { Text("Clear alerts") }
        HorizontalDivider()
        Text("Device and tools", style = MaterialTheme.typography.titleLarge)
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

internal class PlacesDemo(initial: DemoPreferences = DemoPreferences()) {
    var prefs by mutableStateOf(initial)
        private set
    var inbox by mutableStateOf(DemoInbox())
        private set

    fun clearAlerts() { inbox = inbox.clear() }

    fun configure(next: DemoPreferences) {
        prefs = next
        if (!next.sharing) {
            clock = PreviewPlayback(PreviewScenario.BOTH_CURRENT)
            lowBattery = false
            clearHistory()
            inbox = DemoInbox()
        } else {
            if (!next.history) clearHistory()
            inbox = inbox.update(next, places, clock, clock, lowBattery)
        }
    }

    var places by mutableStateOf(defaultDemoPlaces())
        private set
    var events by mutableStateOf(emptyList<DemoCrossing>())
        private set
    var history by mutableStateOf(DemoHistory())
        private set

    fun clearHistory() {
        history = DemoHistory()
        events = emptyList()
    }

    private var batteryExample by mutableStateOf(false)
    var lowBattery: Boolean
        get() = batteryExample
        set(value) {
            batteryExample = value
            inbox = inbox.update(prefs, places, clock, clock, value)
        }
    private var clock by mutableStateOf(PreviewPlayback(PreviewScenario.BOTH_CURRENT))
    var playback: PreviewPlayback
        get() = clock
        set(value) {
            if (!prefs.sharing) return
            inbox = inbox.update(prefs, places, clock, value, lowBattery)
            if (prefs.history) history = history.advance(places, clock, value)
            events = when {
                !prefs.history -> emptyList()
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
        clearAlerts()
        clearHistory()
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
        if (!demo.prefs.history) Text("Crossing history is off in Settings.")
        else if (point == null) Text("No current sample for B. Restart the route to try crossings.")
        else if (demo.events.isEmpty()) Text("Step through the route to see B enter or leave a place.")
        else demo.events.forEach { Text(it.description()) }
        HorizontalDivider()
        Text("Boundaries", style = MaterialTheme.typography.titleLarge)
        Text("Stops run clockwise from the upper right. Editing a place clears crossings, trip history and alerts.")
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
