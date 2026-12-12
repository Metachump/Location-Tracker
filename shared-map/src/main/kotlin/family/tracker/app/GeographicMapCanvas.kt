package family.tracker.app

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import family.tracker.core.*
import kotlin.math.roundToInt

// Leave room for scrolling beside the square map on short, wide displays.
@Composable
internal fun Modifier.previewMapSize(): Modifier {
    val height = LocalWindowInfo.current.containerSize.height
    val maxSide = with(LocalDensity.current) { (height * 0.6f).toDp() }
    return fillMaxWidth().wrapContentWidth().widthIn(max = maxSide)
        .fillMaxWidth().aspectRatio(1f)
}

private data class ProjectedPolygon(val rings: List<List<WorldPoint>>, val left: Double, val right: Double, val top: Double, val bottom: Double)

/** Real generalized geographic outlines, but fictional member samples. Never requests tiles. */
@Composable
internal fun GeographicMapCanvas(markers: List<GeoMarker>, camera: GeoCamera, selected: PreviewMember?,
    onSelect: (PreviewMember) -> Unit, onGesture: (Double,Double,Double,Double,Double)->Unit) {
    val context=LocalContext.current
    val provider=remember(context) { BundledOutlineProvider { context.assets.open("maps/world-outline.txt").bufferedReader().use { it.readText() } } }
    val result=remember(provider) { runCatching {
        provider.polygons().map { polygon ->
            val rings=polygon.map { ring -> ring.map(GeoProjection::project) }
            val points=rings.flatten()
            ProjectedPolygon(rings,points.minOf { it.x },points.maxOf { it.x },points.minOf { it.y },points.maxOf { it.y })
        }
    } }
    val polygons=result.getOrElse { emptyList() }
    val dark=isSystemInDarkTheme()
    val water=if(dark) Color(0xFF263D4B) else Color(0xFFBDDCEB)
    val land=if(dark) Color(0xFF354B3E) else Color(0xFFE5ECDD)
    val outline=if(dark) Color(0xFF83988B) else Color(0xFF8A9B88)
    val currentCamera by rememberUpdatedState(camera)
    val currentMarkers by rememberUpdatedState(markers)
    val currentSelect by rememberUpdatedState(onSelect)
    val currentGesture by rememberUpdatedState(onGesture)
    val description="Offline geographic overview. Fictional markers: "+markers.joinToString { "Person ${it.member.name}, ${if(it.stale) "stale" else "current"}" }
    Canvas(Modifier.previewMapSize().semantics { contentDescription=description }
        .pointerInput(Unit) {
            detectTransformGestures(panZoomLock=true) { centroid,pan,zoom,_ ->
                if(size.width>0 && size.height>0 && zoom.isFinite() && zoom>0f) {
                    currentGesture(centroid.x.toDouble()/size.width,centroid.y.toDouble()/size.height,
                        pan.x.toDouble()/size.width,pan.y.toDouble()/size.height,zoom.toDouble())
                }
            }
        }.pointerInput(Unit) {
            detectTapGestures { tap ->
                if(size.width>0 && size.height>0) geoHitTest(currentMarkers,currentCamera,tap.x.toDouble()/size.width,
                    tap.y.toDouble()/size.height,(26.dp.toPx()/size.width).toDouble())?.let(currentSelect)
            }
        }) {
        fun position(x:Double,y:Double)=Offset(((x-camera.centerX)/camera.span+.5).toFloat()*size.width,
            ((y-camera.centerY)/camera.span+.5).toFloat()*size.height)
        val left=camera.centerX-camera.span/2; val right=camera.centerX+camera.span/2
        val top=camera.centerY-camera.span/2; val bottom=camera.centerY+camera.span/2
        clipRect {
            drawRect(water)
            for(poly in polygons) {
                if(poly.bottom<top || poly.top>bottom) continue
                for(wrap in -1..1) {
                    if(poly.right+wrap<left || poly.left+wrap>right) continue
                    val path=Path().apply {
                        fillType=PathFillType.EvenOdd
                        for(ring in poly.rings) {
                            val start=position(ring.first().x+wrap,ring.first().y)
                            moveTo(start.x,start.y)
                            for(p in ring.drop(1)) { val q=position(p.x+wrap,p.y);lineTo(q.x,q.y) }
                            close()
                        }
                    }
                    drawPath(path,land)
                    drawPath(path,outline,style=Stroke(.75.dp.toPx()))
                }
            }
            for(marker in markers) {
                val p=camera.screen(marker.point)
                val center=Offset((p.x*size.width).toFloat(),(p.y*size.height).toFloat())
                val radius=(GeoProjection.radiusWorld(marker.point,marker.accuracyMeters)/camera.span*size.width).toFloat()
                if(center.x+radius<0 && center.x< -30.dp.toPx() || center.x-radius>size.width && center.x>size.width+30.dp.toPx() ||
                   center.y+radius<0 && center.y< -30.dp.toPx() || center.y-radius>size.height && center.y>size.height+30.dp.toPx()) continue
                val color=if(marker.stale) Color(0xFF855E0A) else if(marker.member==PreviewMember.A) Color(0xFF245BC1) else Color(0xFF087F78)
                if(radius>=.5f) { drawCircle(color.copy(alpha=.16f),radius,center); drawCircle(color.copy(alpha=.75f),radius,center,style=Stroke(1.dp.toPx())) }
                if(selected==marker.member) drawCircle(color,21.dp.toPx(),center,style=Stroke(2.dp.toPx()))
                drawCircle(Color.White,16.dp.toPx(),center);drawCircle(color,13.dp.toPx(),center)
                val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color=android.graphics.Color.WHITE; textSize=13.dp.toPx();typeface=Typeface.DEFAULT_BOLD;textAlign=Paint.Align.CENTER }
                drawContext.canvas.nativeCanvas.drawText(marker.member.name,center.x,center.y-(paint.ascent()+paint.descent())/2,paint)
            }
            // North-up indicator, independent of the gesture state.
            val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color=if(dark) android.graphics.Color.WHITE else android.graphics.Color.BLACK;textSize=13.dp.toPx();typeface=Typeface.DEFAULT_BOLD }
            drawContext.canvas.nativeCanvas.drawText("N ↑",10.dp.toPx(),20.dp.toPx(),paint)
        }
    }
    if(result.isFailure) Text("Bundled map unavailable. Use the fictional grid instead.",color=MaterialTheme.colorScheme.error)
    else Text(provider.attribution,style=MaterialTheme.typography.labelSmall)
    val latitude=GeoProjection.unproject(WorldPoint(camera.centerX,camera.centerY)).latitude
    val widthMeters=camera.span/GeoProjection.radiusWorld(GeoPoint(latitude,0.0),1.0)
    val scale=if(widthMeters>=1000) "${(widthMeters/1000).roundToInt()} km" else "${widthMeters.roundToInt()} m"
    Text("Approx. map width at center: $scale · North up · No street detail",style=MaterialTheme.typography.bodySmall)
}
