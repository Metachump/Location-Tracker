package family.tracker.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private enum class PreviewPage(val title: String, val symbol: String) {
    MAP("Map", "◎"), HISTORY("History", "◷"), PLACES("Places", "◇"), SETTINGS("Settings", "⚙"),
    TRACKING("Local tracking", ""), SIMULATOR("Policy simulator", "")
}

/** The preview cannot access GPS samples, account state or cloud APIs. */
@Composable
internal fun FamilyPreviewShell(trackingScreen: @Composable () -> Unit, simulatorScreen: @Composable () -> Unit) {
    var page by remember { mutableStateOf(PreviewPage.MAP) }
    val busy = TrackingUi.status.running || TrackingUi.status.starting
    val visiblePage = if (busy) PreviewPage.TRACKING else page
    LaunchedEffect(busy) { if (busy) page = PreviewPage.TRACKING }
    Column(Modifier.fillMaxSize()) {
        if (visiblePage == PreviewPage.TRACKING || visiblePage == PreviewPage.SIMULATOR) {
            // While local tracking runs, the existing stop controls remain visible and reachable.
            if (!busy) TextButton(onClick = { page = PreviewPage.MAP }, modifier = Modifier.padding(horizontal = 12.dp)) { Text("Return to family map") }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (visiblePage) {
                PreviewPage.MAP -> FamilyMapScreen(onOpenTracking = { page = PreviewPage.TRACKING })
                PreviewPage.TRACKING -> trackingScreen()
                PreviewPage.SIMULATOR -> simulatorScreen()
                PreviewPage.HISTORY -> PreviewInformation("Location history", "No history is recorded. Trips and retention controls are planned for Phase 7.")
                PreviewPage.PLACES -> PreviewInformation("Saved places", "No places or geofences are configured. Arrival and departure alerts are planned for Phase 6.")
                PreviewPage.SETTINGS -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Settings", style = MaterialTheme.typography.headlineMedium)
                    Text("Offline preview · no account, partner connection or cloud access")
                    Text("Tracking preferences and permissions remain in the existing local tracking screen. Opening it does not start collection.")
                    Button(onClick = { page = PreviewPage.TRACKING }, modifier = Modifier.fillMaxWidth()) { Text("Local tracking & preferences") }
                    OutlinedButton(onClick = { page = PreviewPage.SIMULATOR }, modifier = Modifier.fillMaxWidth()) { Text("Original policy simulator") }
                    Text("The family map uses fictional data and cannot display actual locations. Appearance follows the system theme.", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (!busy && visiblePage in listOf(PreviewPage.MAP, PreviewPage.HISTORY, PreviewPage.PLACES, PreviewPage.SETTINGS)) {
            NavigationBar {
                for (tab in listOf(PreviewPage.MAP, PreviewPage.HISTORY, PreviewPage.PLACES, PreviewPage.SETTINGS)) {
                    NavigationBarItem(selected = visiblePage == tab, onClick = { page = tab },
                        icon = { Text(tab.symbol, style = MaterialTheme.typography.titleLarge) }, label = { Text(tab.title) })
                }
            }
        }
    }
}

@Composable
private fun PreviewInformation(title: String, explanation: String) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Text("Not implemented yet", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
        Text(explanation)
        Text("Offline preview only. No personal data is stored.", style = MaterialTheme.typography.bodySmall)
    }
}
