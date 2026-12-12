package family.tracker.app

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import family.tracker.core.*

// Leave room for scrolling beside the square map on short, wide displays.
@Composable
internal fun Modifier.previewMapSize(): Modifier {
    val height = LocalWindowInfo.current.containerSize.height
    val maxSide = with(LocalDensity.current) { (height * 0.6f).toDp() }
    return fillMaxWidth().wrapContentWidth().widthIn(max = maxSide)
        .fillMaxWidth().aspectRatio(1f)
}

private fun PreviewFreshness.label() = when(this) {
    PreviewFreshness.CURRENT -> "Current"
    PreviewFreshness.STALE -> "Stale — last known"
    PreviewFreshness.EXPIRED -> "Expired — hidden"
    PreviewFreshness.PAUSED -> "Sharing paused"
    PreviewFreshness.REVOKED -> "Pairing revoked"
    PreviewFreshness.OFFLINE -> "Offline — hidden"
    PreviewFreshness.UNAVAILABLE -> "Unavailable"
}
private fun PreviewMember.label() = "Person $name"
private fun PreviewScenario.label() = when(this) {
    PreviewScenario.BOTH_CURRENT -> "Both current"
    PreviewScenario.PARTNER_STALE -> "Partner stale"
    PreviewScenario.PARTNER_PAUSED -> "Partner paused"
    PreviewScenario.PARTNER_OFFLINE -> "Partner offline"
    PreviewScenario.PAIRING_REVOKED -> "Pairing revoked"
    PreviewScenario.PARTNER_WALKING -> "Partner walking"
}
private fun PreviewMotion.label() = when(this) {
    PreviewMotion.STATIONARY -> "Stationary"
    PreviewMotion.WALKING -> "Walking"
    PreviewMotion.DRIVING -> "Driving"
}

@Composable
internal fun FamilyMapScreen(onOpenTracking: () -> Unit) {
    var scenario by remember { mutableStateOf(PreviewScenario.BOTH_CURRENT) }
    var now by remember { mutableLongStateOf(0L) }
    var lastRoute by remember { mutableLongStateOf(0L) }
    var routeStep by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<PreviewMember?>(null) }
    var viewport by remember { mutableStateOf(PreviewViewport()) }
    val members = previewMembers(scenario, lastRoute, routeStep).map { previewPresentation(it, now) }
    var geographic by remember { mutableStateOf(true) }
    val markers = syntheticGeoMarkers(members)
    var geoCamera by remember { mutableStateOf(GeoCamera.fit(markers)) }
    var follow by remember { mutableStateOf(false) }
    fun choose(value: PreviewScenario) {
        scenario = value; now = if(value == PreviewScenario.PARTNER_STALE) 60L else 0L
        lastRoute = 0L; routeStep = 0; selected = null; viewport = PreviewViewport(); follow = false
        geoCamera = GeoCamera.fit(syntheticGeoMarkers(previewMembers(value,0,0).map { previewPresentation(it,now) }))
    }
    fun select(member: PreviewMember) {
        selected = member
        markers.firstOrNull { it.member==member }?.let { geoCamera=GeoCamera.center(it.point,.00012) }
        members.first { it.member == member }.sample?.point?.let {
            viewport = PreviewViewport.centered(it.x, it.y, .55)
        }
    }
    LaunchedEffect(members, selected) {
        if (selected != null && members.none { it.member == selected && it.sample != null }) {
            selected = null; follow=false; viewport = PreviewViewport.fit(members); geoCamera=GeoCamera.fit(markers)
        }
    }
    LaunchedEffect(markers.map { it.member }) {
        // Reset the overview when visibility changes; do not keep a hidden person's centered position.
        if(selected!=null && markers.none { it.member==selected }) { selected=null; follow=false }
        if(selected==null) geoCamera=GeoCamera.fit(markers)
    }
    LaunchedEffect(markers, selected, follow) {
        if(follow) markers.firstOrNull { it.member==selected }?.let { geoCamera=GeoCamera.center(it.point,geoCamera.span) }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Family Map", style = MaterialTheme.typography.headlineMedium)
        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
            Text("OFFLINE PREVIEW · Fictional member locations. No connected account or live GPS.", Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${members.count { it.sample != null }} of 2 markers available", style = MaterialTheme.typography.bodyMedium)
            Text("Demo time: ${now}s", style = MaterialTheme.typography.bodySmall)
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            if(geographic) Button(onClick={ },enabled=false,modifier=Modifier.weight(1f)) { Text("Geographic") }
            else OutlinedButton(onClick={geographic=true;follow=false;selected=null;geoCamera=GeoCamera.fit(markers)},modifier=Modifier.weight(1f)) { Text("Geographic") }
            if(!geographic) Button(onClick={ },enabled=false,modifier=Modifier.weight(1f)) { Text("Fictional grid") }
            else OutlinedButton(onClick={geographic=false;follow=false;selected=null;viewport=PreviewViewport.fit(members)},modifier=Modifier.weight(1f)) { Text("Fictional grid") }
        }
        if(geographic) {
            GeographicMapCanvas(markers,geoCamera,selected,::select) { x,y,px,py,z ->
                follow=false; geoCamera=geoCamera.gesture(x,y,px,py,z)
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick={follow=false;selected=null;geoCamera=GeoCamera.fit(markers)},modifier=Modifier.weight(2f)) { Text("Fit both") }
                OutlinedButton(onClick={geoCamera=geoCamera.gesture(.5,.5,0.0,0.0,1.6)},enabled=geoCamera.span>GeoCamera.MIN_SPAN,modifier=Modifier.weight(1f)) { Text("+") }
                OutlinedButton(onClick={geoCamera=geoCamera.gesture(.5,.5,0.0,0.0,1/1.6)},enabled=geoCamera.span<1.0,modifier=Modifier.weight(1f)) { Text("−") }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick={follow=false;selected=null;geoCamera=GeoCamera()},modifier=Modifier.weight(1f)) { Text("World") }
                OutlinedButton(onClick={follow=!follow},enabled=selected!=null && markers.any { it.member==selected },modifier=Modifier.weight(1f)) { Text(if(follow) "Stop follow" else "Follow selected") }
            }
            Text("Drag or pinch the map. Select a member to inspect its simulated meter-based accuracy ring; tiny rings may be invisible at overview scale.",style=MaterialTheme.typography.bodySmall)
        } else {
            PreviewMapCanvas(members, viewport, selected, onSelect = ::select)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { selected=null; viewport=PreviewViewport.fit(members) }, modifier=Modifier.weight(2f)) { Text("Fit both") }
                OutlinedButton(onClick = { viewport=viewport.zoom(0.75) }, enabled=viewport.span>.25, modifier=Modifier.weight(1f)) { Text("+") }
                OutlinedButton(onClick = { viewport=viewport.zoom(1.35) }, enabled=viewport.span<1.0, modifier=Modifier.weight(1f)) { Text("−") }
            }
            Text("Select a member to center the fictional grid. Rings represent fictional accuracy, not meters.", style = MaterialTheme.typography.bodySmall)
        }
        for (member in members) {
            MemberPreviewCard(member, selected == member.member, if(geographic) markers.firstOrNull { it.member==member.member } else null) { select(member.member) }
        }
        HorizontalDivider()
        Text("Test a scenario", style=MaterialTheme.typography.titleMedium)
        for (pair in PreviewScenario.entries.chunked(2)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                for (value in pair) {
                    if (scenario==value) Button(onClick={choose(value)},modifier=Modifier.weight(1f)) { Text(value.label(),style=MaterialTheme.typography.labelMedium) }
                    else OutlinedButton(onClick={choose(value)},modifier=Modifier.weight(1f)) { Text(value.label(),style=MaterialTheme.typography.labelMedium) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick={ now=(now+30).coerceAtMost(3600) },enabled=now<3600,modifier=Modifier.weight(1f)) { Text("+30 sec") }
            OutlinedButton(onClick={ now=(now+15).coerceAtMost(3600); lastRoute=now; routeStep=(routeStep+1)%4 },enabled=now<3600 && scenario in listOf(PreviewScenario.BOTH_CURRENT,PreviewScenario.PARTNER_WALKING),modifier=Modifier.weight(1f)) { Text("Next sample") }
        }
        Text("Advance time to see old markers expire. Next sample moves only Person B along fictional sample points. Select a scenario to reset the clock. Nothing updates in the background.",style=MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick=onOpenTracking,modifier=Modifier.fillMaxWidth()) { Text("Open real local tracking diagnostics") }
    }
}

@Composable
private fun MemberPreviewCard(member: PreviewPresentation, selected: Boolean, geoMarker: GeoMarker?, onSelect: () -> Unit) {
    val sample=member.sample
    val colors = if (selected) CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.secondaryContainer) else CardDefaults.cardColors()
    Card(modifier=Modifier.fillMaxWidth(),colors=colors) {
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Text(member.member.label(),style=MaterialTheme.typography.titleMedium)
                Text(member.freshness.label(),style=MaterialTheme.typography.labelMedium, color=if(member.freshness==PreviewFreshness.STALE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            }
            if(sample!=null) {
                Text("${sample.motion.label()} · Battery ${sample.battery}%",style=MaterialTheme.typography.bodyMedium)
                Text("Sample age: ${member.ageSec} sec · Simulated",style=MaterialTheme.typography.bodySmall)
                if(geoMarker!=null) Text("Simulated accuracy: ${geoMarker.accuracyMeters.toInt()} m",style=MaterialTheme.typography.bodySmall)
                TextButton(onClick=onSelect) { Text(if(selected) "Recenter ${member.member.label()}" else "Center ${member.member.label()}") }
            } else Text("Position and telemetry hidden",style=MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PreviewMapCanvas(members: List<PreviewPresentation>, viewport: PreviewViewport, selected: PreviewMember?, onSelect: (PreviewMember)->Unit) {
    val dark=androidx.compose.foundation.isSystemInDarkTheme()
    val ground=if(dark) Color(0xFF26332F) else Color(0xFFE9EEE4)
    val park=if(dark) Color(0xFF354A3B) else Color(0xFFCDDDBB)
    val road=if(dark) Color(0xFF65736E) else Color.White
    val water=if(dark) Color(0xFF315C71) else Color(0xFFB5D8EA)
    val description = members.joinToString(". ",prefix="Fictional map. ") { "${it.member.label()}: ${it.freshness.label()}" }
    Canvas(Modifier.previewMapSize().semantics { contentDescription=description }.pointerInput(members,viewport) {
        detectTapGestures { tap ->
            if(size.width>0 && size.height>0) previewHitTest(members,viewport,tap.x.toDouble()/size.width,tap.y.toDouble()/size.height, (26.dp.toPx()/size.width).toDouble())?.let(onSelect)
        }
    }) {
        fun point(x:Double,y:Double):Offset {
            val (px,py)=viewport.project(PreviewPoint(x,y));return Offset((px*size.width).toFloat(),(py*size.height).toFloat())
        }
        clipRect {
            drawRect(ground)
            for ((x,y) in listOf(.05 to .06,.43 to .14,.64 to .65)) {
                drawRoundRect(park,topLeft=point(x,y),size=Size((.18/viewport.span*size.width).toFloat(),(.18/viewport.span*size.height).toFloat()),cornerRadius=CornerRadius(8.dp.toPx()))
            }
            drawLine(water,point(0.0,.69),point(1.0,.16),strokeWidth=(.09/viewport.span*size.width).toFloat())
            for(v in listOf(.22,.48,.73,.9)) {
                val stroke=(.035/viewport.span*size.width).toFloat()
                drawLine(road,point(v,0.0),point(v,1.0),strokeWidth=stroke)
                drawLine(road,point(0.0,v),point(1.0,v),strokeWidth=stroke)
            }
            for(member in members) {
                val sample=member.sample ?: continue
                val center=point(sample.point.x,sample.point.y)
                val stale=member.freshness==PreviewFreshness.STALE
                val color=if(stale) Color(0xFF855E0A) else if(member.member==PreviewMember.A) Color(0xFF245BC1) else Color(0xFF087F78)
                val radius=(sample.accuracyGrid/viewport.span*size.width).toFloat()
                drawCircle(color.copy(alpha=.17f),radius,center)
                drawCircle(color.copy(alpha=.7f),radius,center,style=androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                if(selected==member.member) drawCircle(color,22.dp.toPx(),center,style=androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                drawCircle(Color.White,17.dp.toPx(),center)
                drawCircle(color,14.dp.toPx(),center)
                val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color=android.graphics.Color.WHITE; textSize=14.dp.toPx(); typeface=Typeface.DEFAULT_BOLD; textAlign=Paint.Align.CENTER }
                drawContext.canvas.nativeCanvas.drawText(member.member.name,center.x,center.y-(paint.ascent()+paint.descent())/2,paint)
            }
        }
    }
}
