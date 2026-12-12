package family.tracker.core

import kotlin.math.*

/** Provider-independent Web Mercator viewport. No network, device location, or persistence. */
data class GeoPoint(val latitude: Double, val longitude: Double) {
    init { require(latitude.isFinite() && latitude in -90.0..90.0 && longitude.isFinite() && longitude in -180.0..180.0) }
}
data class WorldPoint(val x: Double, val y: Double)
object GeoProjection {
    const val MAX_LATITUDE = 85.0511287798066
    const val EARTH_RADIUS_METERS = 6378137.0
    fun wrap(x: Double): Double = x - floor(x)
    fun delta(x: Double, center: Double): Double = wrap(x-center+.5)-.5
    fun project(point: GeoPoint): WorldPoint {
        val lat = Math.toRadians(point.latitude.coerceIn(-MAX_LATITUDE, MAX_LATITUDE))
        return WorldPoint((point.longitude+180)/360, (.5-ln(tan(PI/4+lat/2))/(2*PI)).coerceIn(0.0,1.0))
    }
    fun unproject(point: WorldPoint): GeoPoint {
        require(point.x.isFinite() && point.y.isFinite())
        return GeoPoint(Math.toDegrees(atan(sinh(PI*(1-2*point.y.coerceIn(0.0,1.0))))), wrap(point.x)*360-180)
    }
    fun radiusWorld(point: GeoPoint, meters: Double): Double {
        require(meters.isFinite() && meters >= 0)
        return meters/(2*PI*EARTH_RADIUS_METERS*cos(Math.toRadians(point.latitude.coerceIn(-MAX_LATITUDE,MAX_LATITUDE))))
    }
}
data class GeoCamera(val centerX: Double = .5, val centerY: Double = .5, val span: Double = 1.0) {
    init { require(centerX.isFinite() && centerX >= 0 && centerX < 1 && span.isFinite() && span in MIN_SPAN..1.0 && centerY.isFinite() && centerY in span/2..1-span/2) }
    fun screen(point: GeoPoint): WorldPoint = screenWorld(GeoProjection.project(point))
    fun screenWorld(point: WorldPoint): WorldPoint = WorldPoint(GeoProjection.delta(point.x,centerX)/span+.5,(point.y-centerY)/span+.5)
    fun gesture(focusX: Double, focusY: Double, panX: Double, panY: Double, zoom: Double): GeoCamera {
        require(listOf(focusX,focusY,panX,panY,zoom).all { it.isFinite() } && zoom>0)
        val next=(span/zoom).coerceIn(MIN_SPAN,1.0)
        return of(centerX+(focusX-.5)*span-(focusX+panX-.5)*next,
            centerY+(focusY-.5)*span-(focusY+panY-.5)*next,next)
    }
    companion object {
        const val MIN_SPAN = .000002
        fun of(x: Double,y: Double,span: Double): GeoCamera {
            require(x.isFinite() && y.isFinite() && span.isFinite() && span in MIN_SPAN..1.0)
            return GeoCamera(GeoProjection.wrap(x),y.coerceIn(span/2,1-span/2),span)
        }
        fun center(point: GeoPoint,span: Double): GeoCamera = GeoProjection.project(point).let { of(it.x,it.y,span) }
        fun fit(markers: List<GeoMarker>): GeoCamera {
            if(markers.isEmpty()) return GeoCamera()
            val xs=markers.map { GeoProjection.wrap(GeoProjection.project(it.point).x) }.sorted()
            // Cut the largest gap so the fitted interval crosses the dateline when appropriate.
            val gapIndex=xs.indices.maxByOrNull { i -> (if(i==xs.lastIndex) xs[0]+1 else xs[i+1])-xs[i] } ?: 0
            val start=xs[(gapIndex+1)%xs.size]
            val extents=markers.map { m ->
                val p=GeoProjection.project(m.point)
                val r=GeoProjection.radiusWorld(m.point,m.accuracyMeters)
                Triple(start+GeoProjection.wrap(p.x-start),p.y,r)
            }
            val left=extents.minOf { it.first-it.third }; val right=extents.maxOf { it.first+it.third }
            val top=extents.minOf { it.second-it.third }; val bottom=extents.maxOf { it.second+it.third }
            val span=(maxOf(right-left,bottom-top)*1.4).coerceIn(.00012,1.0)
            return of((left+right)/2,(top+bottom)/2,span)
        }
    }
}
data class GeoMarker(val member: PreviewMember, val point: GeoPoint, val accuracyMeters: Double, val stale: Boolean) {
    init { require(accuracyMeters.isFinite() && accuracyMeters in 0.0..10000.0) }
}
internal fun PreviewPoint.fictionalGeoPoint() = GeoPoint(43.0-8.0*y,-125.0+10.0*x)

/** Only already-authorized presentation samples are converted, and only into fictional geographic examples. */
fun syntheticGeoMarkers(members: List<PreviewPresentation>): List<GeoMarker> = members.mapNotNull { m ->
    val sample=m.sample ?: return@mapNotNull null
    if(m.freshness !in listOf(PreviewFreshness.CURRENT,PreviewFreshness.STALE)) return@mapNotNull null
    GeoMarker(m.member,sample.point.fictionalGeoPoint(),
        sample.accuracyGrid*2000,m.freshness==PreviewFreshness.STALE)
}
fun geoHitTest(markers: List<GeoMarker>, camera: GeoCamera, x: Double,y: Double,radius: Double): PreviewMember? {
    if(!x.isFinite() || !y.isFinite() || x !in 0.0..1.0 || y !in 0.0..1.0 || !radius.isFinite() || radius<=0) return null
    return markers.mapNotNull { m -> val p=camera.screen(m.point); if(p.x !in 0.0..1.0 || p.y !in 0.0..1.0) null else m.member to hypot(p.x-x,p.y-y) }
        .filter { it.second<=radius }.minByOrNull { it.second }?.first
}
/** An offline basemap provider supplies polygon rings in WGS84; the UI owns rendering. */
interface GeoBasemapProvider {
    val attribution: String
    fun polygons(): List<List<List<GeoPoint>>>
}
class BundledOutlineProvider(private val read: () -> String): GeoBasemapProvider {
    override val attribution = "Made with Natural Earth · generalized country outlines"
    override fun polygons(): List<List<List<GeoPoint>>> = read().lineSequence().filter { it.isNotBlank() }.map { line ->
        line.split('|').map { ring -> ring.split(';').map { item ->
            val pair=item.split(','); require(pair.size==2); GeoPoint(pair[1].toDouble(),pair[0].toDouble())
        }.also { require(it.size>=4 && it.first()==it.last()) } }
    }.toList().also { require(it.isNotEmpty()) }
}
