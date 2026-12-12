package family.tracker.lab

import android.content.Context
import android.annotation.SuppressLint
import android.widget.FrameLayout
import family.tracker.core.GeoMarker
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/** The foreground lab supplies one authorized marker stream at a time. */
@SuppressLint("ViewConstructor") // Created programmatically with a verified archive and bounds.
internal class LiveRegionalMap(
    context: Context,
    private val archive: RegionalArchive,
    private val region: RegionalArchive.Region,
    onUnavailable: () -> Unit
) : FrameLayout(context) {
    private val surface: MapView
    private var overlay: RegionalMarkerOverlay? = null
    private var markers: List<GeoMarker> = emptyList()
    private var closed = false
    private var rendered = false
    private var drawn: List<GeoMarker>? = null

    init {
        MapLibre.getInstance(context.applicationContext)
        MapLibre.setConnected(false)
        val bounds = LatLngBounds.from(region.north, region.east, region.south, region.west)
        surface = MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true))
        isSaveEnabled = false
        addView(surface)
        surface.onCreate(null)
        surface.addOnDidFinishRenderingMapListener { fully ->
            if (fully && !closed && overlay != null && !rendered) {
                rendered = true
                describeOverlay()
            }
        }
        surface.addOnDidFailLoadingMapListener { if (!closed) onUnavailable() }
        surface.getMapAsync { map ->
            if (closed) return@getMapAsync
            map.uiSettings.isAttributionEnabled = false
            map.uiSettings.isLogoEnabled = false
            map.uiSettings.isTiltGesturesEnabled = false
            map.uiSettings.isRotateGesturesEnabled = false
            map.setLatLngBoundsForCameraTarget(bounds)
            map.setMinZoomPreference(13.0)
            map.setMaxZoomPreference(19.0)
            map.setStyle(Style.Builder().fromJson(archive.style(context.filesDir))) {
                if (closed) return@setStyle
                val center = LatLng(
                    region.south + (region.north - region.south) * 0.53,
                    region.west + (region.east - region.west) * 0.50
                )
                map.moveCamera(CameraUpdateFactory.newLatLngZoom(center, 14.5))
                val layer = RegionalMarkerOverlay(context, map, region) { value ->
                    if (!closed && drawn != value) {
                        drawn = value
                        describeOverlay()
                    }
                }
                overlay = layer
                addView(layer)
                map.addOnCameraMoveListener { layer.invalidate() }
                show(markers)
            }
        }
        surface.onStart()
        surface.onResume()
    }

    fun show(value: List<GeoMarker>) {
        markers = value
        val layer = overlay ?: return
        if (layer.markers == value) return
        contentDescription = null
        drawn = null
        layer.markers = value
        layer.invalidate()
    }

    private fun describeOverlay() {
        val value = drawn ?: return
        if (!rendered || closed || value != markers) return
        contentDescription = if (value.isEmpty()) context.getString(R.string.trial_empty) else
            context.getString(R.string.trial_markers, value.joinToString {
                context.getString(if (it.stale) R.string.regional_stale else R.string.regional_current, it.member.name)
            })
    }

    fun close() {
        if (closed) return
        closed = true
        show(emptyList())
        overlay = null
        surface.onPause()
        surface.onStop()
        surface.onDestroy()
        removeAllViews()
    }
}
