package family.tracker.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.unit.dp
import family.tracker.core.*
import family.tracker.core.State

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prepareTrackingChannel()
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                    var simulator by remember { mutableStateOf(false) }
                    Column {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { simulator = false }) { Text("Local tracking") }
                            TextButton(onClick = { simulator = true }, enabled = !TrackingUi.status.running && !TrackingUi.status.starting) { Text("Simulator") }
                        }
                        if (simulator && !TrackingUi.status.running && !TrackingUi.status.starting) TrackingDemo()
                        else NativeTrackingScreen()
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackingDemo() {
    var responsive by remember { mutableStateOf(false) }
    val engine = remember(responsive) { TrackingEngine(if(responsive) Config.responsive() else Config()) }
    var state by remember { mutableStateOf(State()) }
    var time by remember { mutableLongStateOf(0) }
    var sharing by remember { mutableStateOf(false) }
    var activity by remember { mutableStateOf(Activity.STILL) }
    var place by remember { mutableStateOf(false) }
    var quiet by remember { mutableStateOf(false) }
    var low by remember { mutableStateOf(false) }
    var lat by remember { mutableDoubleStateOf(0.0) }
    var result by remember { mutableStateOf<Decision?>(null) }
    var reports by remember { mutableIntStateOf(0) }
    var history by remember { mutableIntStateOf(0) }
    fun tick(seconds: Long = 0, event: PlaceEvent = PlaceEvent.NONE, boost: Boolean = false) {
        time += seconds
        if (sharing && activity in listOf(Activity.WALKING, Activity.DRIVING, Activity.CYCLING)) lat += 0.001
        val d = engine.step(state, Input(time,sharing,activity,if(sharing) Fix(lat,0.0,5.0,time) else null,place,event,quiet,if(low)10 else 80,requestLive=boost))
        state=d.state; result=d
        if(d.report!=null) reports++
        if(d.report?.appendHistory==true) history++
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("Family Tracker", style=MaterialTheme.typography.headlineMedium)
        Text("Offline simulator · synthetic data only. No GPS, accounts or cloud connection.")
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) { Switch(checked=sharing,onCheckedChange={sharing=it;tick(1)}); Text("Simulated sharing") }
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) { Switch(checked=responsive,onCheckedChange={responsive=it; state=State(); result=null;reports=0;history=0;sharing=false}); Text("Responsive preset") }
        Text("Simulated activity")
        for(a in listOf(Activity.STILL,Activity.WALKING,Activity.DRIVING,Activity.CYCLING)) {
            OutlinedButton(onClick={activity=a;tick(1)},modifier=Modifier.fillMaxWidth()) { Text(if(activity==a) "Selected: $a" else a.name) }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick={place=true;tick(1,PlaceEvent.ENTER)}) { Text("Enter place") }
            OutlinedButton(onClick={place=false;tick(1,PlaceEvent.EXIT)}) { Text("Exit place") }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) { Switch(checked=quiet,onCheckedChange={quiet=it;tick(1)}); Text("Quiet window") }
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) { Switch(checked=low,onCheckedChange={low=it;tick(1)}); Text("Low battery") }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { Button(onClick={tick(15)}) {Text("+15 sec")}; Button(onClick={tick(180)}) {Text("+3 min")} }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { Button(onClick={tick(600)}) {Text("+10 min")}; Button(onClick={tick(7200)}) {Text("+2 hr")} }
        Button(onClick={tick(1,boost=true)},enabled=sharing) { Text("Simulate 5-minute live boost") }
        HorizontalDivider()
        Text("Mode: ${state.mode}",style=MaterialTheme.typography.titleLarge)
        Text("Simulated elapsed time: $time seconds")
        Text("Sample: ${result?.cadence?.sampleSec ?: 0}s · Upload: ${result?.cadence?.uploadSec ?: 0}s")
        Text("Accuracy: ${result?.cadence?.accuracy ?: Accuracy.NONE}")
        Text("Reports: $reports · History points: $history")
        Text("Last decision: ${if(result?.report?.capturedFix!=null) "Location" else if(result?.report!=null) "Heartbeat" else "No report"}")
    }
}
