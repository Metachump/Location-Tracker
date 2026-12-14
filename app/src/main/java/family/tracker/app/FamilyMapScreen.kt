package family.tracker.app

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.selected
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
internal fun FamilyMapScreen(demo: PlacesDemo, onOpenTracking: () -> Unit) {
    DisposableEffect(demo) {
        onDispose { demo.playback = demo.playback.pause() }
    }
    val scenario = demo.playback.scenario
    val now = demo.playback.seconds
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) demo.playback = demo.playback.pause()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(demo.playback.playing, lifecycle) {
        while (demo.playback.playing) {
            kotlinx.coroutines.delay(2000L)
            demo.playback = if (lifecycle.currentState == androidx.lifecycle.Lifecycle.State.RESUMED)
                demo.playback.tick() else demo.playback.pause()
        }
    }
    var focus by remember { mutableStateOf(PreviewFocus()) }
    var viewport by remember { mutableStateOf(PreviewViewport()) }
    val samples = previewMembers(scenario, demo.playback.lastSample, demo.playback.step, demo.lowBattery).map { previewPresentation(it, now) }
    val partner = samples.first { it.member == PreviewMember.B }
    val progress = remember(demo.playback.lastSample, scenario, demo.playback.transitionFrom) {
        androidx.compose.animation.core.Animatable(if (demo.playback.transitionFrom == null) 1f else 0f)
    }
    LaunchedEffect(progress, demo.playback.playing) {
        if (progress.value < 1f) {
            if (demo.playback.playing) progress.animateTo(1f, androidx.compose.animation.core.tween(1100))
            else progress.snapTo(1f)
        }
    }
    val frame = demo.playback.routeFrame(partner, if (demo.playback.playing) progress.value else 1f)
    val members = samples.map { row ->
        if (row.member == PreviewMember.B && frame != null)
            row.copy(sample = row.sample?.copy(point = frame.point)) else row
    }
    var geographic by remember { mutableStateOf(true) }
    val markers = syntheticGeoMarkers(members)
    var geoCamera by remember { mutableStateOf(GeoCamera.fit(markers)) }
    val resolved = focus.resolve(members)
    val selected = resolved.member
    val follow = resolved.following
    val mapScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    fun showMap() { scope.launch { mapScroll.animateScrollTo(0) } }
    fun choose(value: PreviewScenario) {
        demo.lowBattery = false
        demo.playback = PreviewPlayback(value)
        focus = PreviewFocus(); viewport = PreviewViewport()
        geoCamera = GeoCamera.fit(syntheticGeoMarkers(previewMembers(value,0,0).map { previewPresentation(it,demo.playback.seconds) }))
    }
    fun select(member: PreviewMember) {
        val next = resolved.select(member, members)
        if (next.member == null) return
        focus = next
        markers.firstOrNull { it.member==member }?.let { geoCamera=GeoCamera.center(it.point,.00012) }
        members.first { it.member == member }.sample?.point?.let {
            viewport = PreviewViewport.centered(it.x, it.y, .55)
        }
    }
    LaunchedEffect(focus, resolved) {
        if (focus != resolved) focus = resolved
    }
    LaunchedEffect(markers.map { it.member }) {
        if (selected == null) {
            geoCamera = GeoCamera.fit(markers)
            viewport = PreviewViewport.fit(members)
        }
    }
    val camera = markers.firstOrNull { follow && it.member == selected }?.let {
        GeoCamera.center(it.point, geoCamera.span)
    } ?: geoCamera
    SideEffect { if (follow && geoCamera != camera) geoCamera = camera }
    val mapContent: @Composable ColumnScope.() -> Unit = {
        Text("Family map", style = MaterialTheme.typography.headlineMedium)
        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
            Text("OFFLINE PREVIEW · Fictional member locations. No connected account or live GPS.", Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { demo.playback = demo.playback.toggle() }, enabled = demo.playback.canMove,
                modifier = Modifier.weight(1f)) { Text(if (demo.playback.playing) "Pause" else "Play route") }
            OutlinedButton(onClick = {
                val battery = demo.lowBattery
                choose(scenario)
                demo.lowBattery = battery
            }, modifier = Modifier.weight(1f)) { Text("Reset") }
        }
        Text(when {
            demo.playback.finished -> "Demo complete. Reset to replay."
            !demo.playback.canMove -> "Choose Both current or Partner walking to play a route."
            else -> "Person B moves every 2 seconds. Each step advances demo time by 15 seconds."
        }, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${members.count { it.sample != null }} of 2 markers available", style = MaterialTheme.typography.bodyMedium)
            Text("Demo time: ${now}s", style = MaterialTheme.typography.bodySmall)
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            if(geographic) Button(onClick={ },enabled=false,modifier=Modifier.weight(1f)) { Text("Geographic") }
            else OutlinedButton(onClick={geographic=true;focus=PreviewFocus();geoCamera=GeoCamera.fit(markers)},modifier=Modifier.weight(1f)) { Text("Geographic") }
            if(!geographic) Button(onClick={ },enabled=false,modifier=Modifier.weight(1f)) { Text("Fictional grid") }
            else OutlinedButton(onClick={geographic=false;focus=PreviewFocus();viewport=PreviewViewport.fit(members)},modifier=Modifier.weight(1f)) { Text("Fictional grid") }
        }
        if(geographic) {
            GeographicMapCanvas(markers,camera,selected,::select) { x,y,px,py,z ->
                focus=PreviewFocus(selected); geoCamera=camera.gesture(x,y,px,py,z)
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick={focus=PreviewFocus();geoCamera=GeoCamera.fit(markers)},modifier=Modifier.weight(2f)) { Text("Fit visible") }
                OutlinedButton(onClick={geoCamera=camera.gesture(.5,.5,0.0,0.0,1.6)},enabled=geoCamera.span>GeoCamera.MIN_SPAN,modifier=Modifier.weight(1f)) { Text("+") }
                OutlinedButton(onClick={geoCamera=camera.gesture(.5,.5,0.0,0.0,1/1.6)},enabled=geoCamera.span<1.0,modifier=Modifier.weight(1f)) { Text("−") }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick={focus=PreviewFocus();geoCamera=GeoCamera()},modifier=Modifier.weight(1f)) { Text("World") }
                OutlinedButton(onClick={focus=resolved.copy(following = !follow)},enabled=selected!=null && markers.any { it.member==selected && !it.stale },modifier=Modifier.weight(1f)) { Text(if(follow) "Stop follow" else "Follow selected") }
            }
            Text("Drag or pinch the map. Select a member to inspect its simulated meter-based accuracy ring; tiny rings may be invisible at overview scale.",style=MaterialTheme.typography.bodySmall)
        } else {
            PreviewMapCanvas(members, viewport, selected, onSelect = ::select, places = demo.places)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { focus=PreviewFocus(); viewport=PreviewViewport.fit(members) }, modifier=Modifier.weight(2f)) { Text("Fit visible") }
                OutlinedButton(onClick = { viewport=viewport.zoom(0.75) }, enabled=viewport.span>.25, modifier=Modifier.weight(1f)) { Text("+") }
                OutlinedButton(onClick = { viewport=viewport.zoom(1.35) }, enabled=viewport.span<1.0, modifier=Modifier.weight(1f)) { Text("−") }
            }
            Text("Select a member to center the fictional grid. Rings represent fictional accuracy, not meters.", style = MaterialTheme.typography.bodySmall)
        }
        if (frame != null) {
            val action = if (demo.playback.playing && progress.value < 1f) "Moving" else "Last step"
            Text("Person B · $action ${frame.direction} · Simulated", style = MaterialTheme.typography.labelLarge)
        }
        demo.events.firstOrNull()?.let {
            Text("Simulated · " + it.description(), style = MaterialTheme.typography.labelLarge)
        }
        selected?.let { person ->
            val row = members.first { it.member == person }
            Text((if (follow) "Following " else "Selected ") + person.label() + " · " + row.freshness.label(),
                style = MaterialTheme.typography.titleSmall)
        }
    }
    val panel: @Composable ColumnScope.() -> Unit = {
        Text("Family members", style = MaterialTheme.typography.titleLarge)
        for (member in members) {
            MemberPreviewCard(member, selected == member.member, follow && selected == member.member,
                if (geographic) markers.firstOrNull { it.member == member.member } else null) {
                select(member.member)
                showMap()
            }
        }
        HorizontalDivider()
        Text("Test a scenario", style=MaterialTheme.typography.titleMedium)
        for (pair in PreviewScenario.entries.chunked(2)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                for (value in pair) {
                    if (scenario==value && !demo.lowBattery) Button(onClick={choose(value)},modifier=Modifier.weight(1f)) { Text(value.label(),style=MaterialTheme.typography.labelMedium) }
                    else OutlinedButton(onClick={choose(value)},modifier=Modifier.weight(1f)) { Text(value.label(),style=MaterialTheme.typography.labelMedium) }
                }
            }
        }
        FilterChip(
            selected = demo.lowBattery,
            onClick = {
                val enable = !demo.lowBattery
                choose(PreviewScenario.BOTH_CURRENT)
                demo.lowBattery = enable
            },
            label = { Text("Person B at 12% battery") }
        )
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick={  demo.playback = demo.playback.ageOnly() },enabled=!demo.playback.playing && !demo.playback.finished,modifier=Modifier.weight(1f)) { Text("+30 sec") }
            OutlinedButton(onClick={  demo.playback = demo.playback.nextSample() },enabled=!demo.playback.playing && demo.playback.canMove,modifier=Modifier.weight(1f)) { Text("Next sample") }
        }
        Text("Pause playback to step manually. +30 sec ages both samples without moving either person.",style=MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick=onOpenTracking,modifier=Modifier.fillMaxWidth()) { Text("Open real local tracking diagnostics") }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val spacing = Arrangement.spacedBy(10.dp)
        if (maxWidth >= 600.dp) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1.15f).verticalScroll(mapScroll).padding(12.dp),
                    verticalArrangement = spacing, horizontalAlignment = Alignment.CenterHorizontally,
                    content = mapContent)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = spacing, content = panel)
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(mapScroll).padding(16.dp),
                verticalArrangement = spacing) {
                mapContent()
                panel()
            }
        }
    }
}

@Composable
private fun MemberPreviewCard(
    member: PreviewPresentation, active: Boolean, following: Boolean,
    geoMarker: GeoMarker?, onSelect: () -> Unit
) {
    val reading = member.indicators(geoMarker)
    val scheme = MaterialTheme.colorScheme
    val stale = member.freshness == PreviewFreshness.STALE
    val tint = when {
        reading == null -> scheme.surfaceVariant
        stale -> Color(0xFF855E0A)
        member.member == PreviewMember.A -> Color(0xFF245BC1)
        else -> Color(0xFF087F78)
    }
    val action = if (active) "Recenter" else "Center"
    val touch = if (reading == null) Modifier else Modifier.clickable(
        onClickLabel = "$action ${member.member.label()} on map", onClick = onSelect
    )
    Card(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { selected = active },
        colors = CardDefaults.cardColors(containerColor = if (active) scheme.secondaryContainer else scheme.surfaceContainer)
    ) {
        Row(Modifier.fillMaxWidth().then(touch).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = CircleShape, color = tint,
                contentColor = if (reading == null) scheme.onSurfaceVariant else Color.White) {
                Box(Modifier.sizeIn(minWidth = 42.dp, minHeight = 42.dp), contentAlignment = Alignment.Center) {
                    Text(member.member.name, style = MaterialTheme.typography.titleMedium)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(member.member.label(), style = MaterialTheme.typography.titleMedium)
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = when {
                        reading == null -> scheme.surfaceVariant
                        stale -> scheme.errorContainer
                        else -> scheme.tertiaryContainer
                    }
                ) {
                    Text(member.freshness.label(), Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelLarge)
                }
                if (reading == null) {
                    Text("Position and telemetry hidden", style = MaterialTheme.typography.bodySmall)
                } else {
                    SampleIndicators(reading, stale)
                    Text(when {
                        following -> "Following · Recenter"
                        active -> "Selected · Recenter"
                        else -> "Center on map"
                    }, color = scheme.primary, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun SampleIndicators(reading: PreviewIndicators, stale: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val age = if (reading.ageSec == 0L) "just now" else "${reading.ageSec} s ago"
    val transition = if (stale) "Hidden" else "Stale"
    Text("Simulated sample · $age", style = MaterialTheme.typography.bodyMedium)
    Text("$transition in ${reading.untilChangeSec} s of demo time", style = MaterialTheme.typography.bodySmall)
    Text("Motion at capture · ${reading.motion.label()}", style = MaterialTheme.typography.bodySmall)
    val accuracy = reading.radiusMeters?.let { "Accuracy radius · ${it.toInt()} m" }
        ?: "Grid accuracy ring · no meter scale"
    Text(accuracy, style = MaterialTheme.typography.bodySmall)
    val battery = if (reading.lowBattery) "Low battery" else "Battery"
    val fill = if (reading.lowBattery) scheme.error else scheme.primary
    Text("$battery at capture · ${reading.batteryPercent}%", color = fill,
        style = MaterialTheme.typography.labelLarge)
    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
        val corner = CornerRadius(size.height / 2)
        drawRoundRect(scheme.outline.copy(alpha = 0.24f), cornerRadius = corner)
        if (reading.batteryPercent > 0) {
            drawRoundRect(fill, size = Size(size.width * reading.batteryPercent / 100f, size.height),
                cornerRadius = corner)
        }
    }
}

@Composable
internal fun PreviewMapCanvas(members: List<PreviewPresentation>, viewport: PreviewViewport, selected: PreviewMember?, onSelect: (PreviewMember)->Unit, places: List<DemoPlace>) {
    val dark=androidx.compose.foundation.isSystemInDarkTheme()
    val ground=if(dark) Color(0xFF26332F) else Color(0xFFE9EEE4)
    val park=if(dark) Color(0xFF354A3B) else Color(0xFFCDDDBB)
    val road=if(dark) Color(0xFF65736E) else Color.White
    val water=if(dark) Color(0xFF315C71) else Color(0xFFB5D8EA)
    val description = members.joinToString(". ",prefix="Fictional map. ") { "${it.member.label()}: ${it.freshness.label()}" }
    val currentMembers by rememberUpdatedState(members)
    val currentSelect by rememberUpdatedState(onSelect)
    Canvas(Modifier.previewMapSize().semantics { contentDescription=description }.pointerInput(viewport) {
        detectTapGestures { tap ->
            if(size.width>0 && size.height>0) previewHitTest(currentMembers,viewport,tap.x.toDouble()/size.width,tap.y.toDouble()/size.height, (26.dp.toPx()/size.width).toDouble())?.let(currentSelect)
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
            for ((index, place) in places.withIndex()) {
                val center = point(place.center.x, place.center.y)
                val radius = (place.radius / 100.0 / viewport.span * size.width).toFloat()
                val tint = if (dark) Color(0xFFD7BBFF) else Color(0xFF5B368C)
                drawCircle(tint.copy(alpha = .10f), radius, center)
                drawCircle(tint, radius, center, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (dark) android.graphics.Color.WHITE else android.graphics.Color.BLACK
                    textSize = 12.dp.toPx()
                    typeface = Typeface.DEFAULT_BOLD
                    textAlign = Paint.Align.CENTER
                }
                val level = places.take(index).count { it.stop == place.stop }
                drawContext.canvas.nativeCanvas.drawText(place.name, center.x, center.y - (23 + level * 14).dp.toPx(), label)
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
