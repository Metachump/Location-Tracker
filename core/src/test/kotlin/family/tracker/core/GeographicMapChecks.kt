package family.tracker.core

import kotlin.math.abs

fun geographicMapChecks(test: (String, () -> Unit) -> Unit) {
    fun near(a:Double,b:Double)=abs(a-b)<1e-7
    val p=GeoPoint(38.5,-121.5)
    val marker=GeoMarker(PreviewMember.A,p,50.0,false)
    fun markers(s:PreviewScenario,now:Long=0)=syntheticGeoMarkers(previewMembers(s,0,0).map { previewPresentation(it,now) })
    test("geo projection equator") { check(GeoProjection.project(GeoPoint(0.0,0.0))==WorldPoint(.5,.5)) }
    test("geo projection round trip") { val q=GeoProjection.unproject(GeoProjection.project(p));check(near(q.latitude,p.latitude)&&near(q.longitude,p.longitude)) }
    test("geo pole clamps") { check(GeoProjection.project(GeoPoint(90.0,0.0)).y in 0.0..1e-8) }
    test("geo invalid coordinates") { check(runCatching { GeoPoint(Double.NaN,0.0) }.isFailure && runCatching { GeoPoint(0.0,181.0) }.isFailure) }
    test("geo equator scale") { check(GeoProjection.radiusWorld(GeoPoint(0.0,0.0),1000.0) in .0000249.. .0000251) }
    test("geo latitude scale") { check(near(GeoProjection.radiusWorld(GeoPoint(60.0,0.0),1000.0),2*GeoProjection.radiusWorld(GeoPoint(0.0,0.0),1000.0))) }
    test("geo camera centers") { val c=GeoCamera.center(p,.01); val q=c.screen(p);check(near(q.x,.5)&&near(q.y,.5)) }
    test("geo antimeridian wraps") { val c=GeoCamera.center(GeoPoint(0.0,179.0),.1);check(c.screen(GeoPoint(0.0,-179.0)).x in .55.. .56) }
    test("geo fit antimeridian") { val c=GeoCamera.fit(listOf(marker.copy(point=GeoPoint(0.0,179.0)),marker.copy(member=PreviewMember.B,point=GeoPoint(0.0,-179.0))));check(c.span<.02 && (c.centerX<.01 || c.centerX>.99)) }
    test("geo fit both") { val ms=markers(PreviewScenario.BOTH_CURRENT);val c=GeoCamera.fit(ms);check(ms.all { val q=c.screen(it.point);q.x in .1.. .9 && q.y in .1.. .9 }) }
    test("geo fit none") { check(GeoCamera.fit(emptyList())==GeoCamera()) }
    test("geo zoom focus stays fixed") { val c=GeoCamera.center(p,.01); val q=GeoProjection.unproject(WorldPoint(c.centerX+.002,c.centerY-.002));val z=c.gesture(.7,.3,0.0,0.0,2.0);check(near(z.screen(q).x,.7)&&near(z.screen(q).y,.3)) }
    test("geo pan follows drag") { val c=GeoCamera.center(p,.01).gesture(.5,.5,.1,-.1,1.0);check(near(c.screen(p).x,.6)&&near(c.screen(p).y,.4)) }
    test("geo pan clamps poles") { val c=GeoCamera.center(p,.1).gesture(.5,.5,0.0,100.0,1.0);check(near(c.centerY,.05)) }
    test("geo zoom bounds") { val c=GeoCamera.center(p,.1);check(c.gesture(.5,.5,0.0,0.0,1e10).span==GeoCamera.MIN_SPAN && c.gesture(.5,.5,0.0,0.0,.00001).span==1.0) }
    test("geo pause hides peer") { check(markers(PreviewScenario.PARTNER_PAUSED).map { it.member }==listOf(PreviewMember.A)) }
    test("geo offline hides peer") { check(markers(PreviewScenario.PARTNER_OFFLINE).size==1) }
    test("geo revoke hides all") { check(markers(PreviewScenario.PAIRING_REVOKED).isEmpty()) }
    test("geo expiry hides all") { check(markers(PreviewScenario.BOTH_CURRENT,120).isEmpty()) }
    test("geo stale retained distinctly") { check(markers(PreviewScenario.PARTNER_STALE,60).single { it.member==PreviewMember.B }.stale) }
    test("geo hit visible marker") { check(geoHitTest(listOf(marker),GeoCamera.center(p,.01),.5,.5,.05)==PreviewMember.A) }
    test("geo hit absent marker") { check(geoHitTest(emptyList(),GeoCamera(),.5,.5,.05)==null) }
    test("geo basemap parser") { val b=BundledOutlineProvider { "0,0;1,0;1,1;0,0" };check(b.polygons().single().single()[2]==GeoPoint(1.0,1.0)) }
    test("geo actual bundled geographic data parses") {
        val file=listOf(java.io.File("app/src/main/assets/maps/world-outline.txt"),java.io.File("../app/src/main/assets/maps/world-outline.txt")).first { it.isFile }
        val polygons=BundledOutlineProvider { file.readText() }.polygons()
        check(polygons.size==288 && polygons.sumOf { p -> p.sumOf { it.size } }==8385)
    }
    test("geo basemap rejects malformed rings") { check(runCatching { BundledOutlineProvider { "0,0;1,0;1,1;1,1" }.polygons() }.isFailure) }
}
