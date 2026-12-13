package family.tracker.lab

import android.content.Context
import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import family.tracker.core.GeoMarker
import family.tracker.core.labPointNumber
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap

@SuppressLint("ViewConstructor") // Created programmatically with a live map and verified bounds.
internal class RegionalMarkerOverlay(context: Context, private val current: MapLibreMap,
    region: RegionalArchive.Region, private val onDrawn: ((List<GeoMarker>) -> Unit)? = null) : View(context) {
    private val density = resources.displayMetrics.density
    private val anchors = List(4) { slot ->
        // Map the fictional slot to a fraction of the public archive.
        val x = 0.46 + (slot % 2) * 0.08
        val y = 0.52 - (slot / 2) * 0.05
        LatLng(region.south + (region.north - region.south) * y,
            region.west + (region.east - region.west) * x)
    }
    var markers: List<GeoMarker> = emptyList()
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 14 * density
        isFakeBoldText = true
    }
    override fun onDraw(canvas: Canvas) {
        val sharedSlot = markers.size == 2 && markers[0].point == markers[1].point
        for (marker in markers) {
            val point = current.projection.toScreenLocation(anchors[labPointNumber(marker) - 1])
            val x = if (!sharedSlot) point.x else point.x +
                if (marker.member == family.tracker.core.PreviewMember.A) -16 * density else 16 * density
            pen.color = Color.WHITE
            canvas.drawCircle(x, point.y, 15 * density, pen)
            pen.color = if (marker.stale) Color.rgb(107, 81, 37) else Color.rgb(22, 92, 113)
            canvas.drawCircle(x, point.y, 13 * density, pen)
            pen.color = Color.WHITE
            canvas.drawText(marker.member.name, x,
                point.y - (pen.ascent() + pen.descent()) / 2, pen)
        }
        onDrawn?.invoke(markers)
    }
}
