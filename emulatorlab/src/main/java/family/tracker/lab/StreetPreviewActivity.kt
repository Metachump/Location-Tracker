package family.tracker.lab

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.WindowCompat
import family.tracker.core.labPointNumber
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import java.io.File
import kotlin.concurrent.thread

/** Non-exported, signed-out lab screen. No identity, sharing state or location component. */
class StreetPreviewActivity : Activity() {
    companion object { const val REGIONAL = "regional" }
    private val archive by lazy { RegionalArchive.entries.firstOrNull { it.name == intent.getStringExtra(REGIONAL) } }
    private val regional get() = archive != null
    private lateinit var surface: MapView
    private var map: MapLibreMap? = null
    private val trial = StreetMarkerTrial()
    private var refreshTrial: (() -> Unit)? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        MapLibre.getInstance(applicationContext)
        MapLibre.setConnected(false)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(Color.WHITE)
        }
        setContentView(root)
        val density = resources.displayMetrics.density
        val pad = (12 * density).toInt()
        fun title(value: String, size: Float) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(Color.rgb(31, 57, 65))
            setPadding(pad, pad / 2, pad, pad / 2)
            root.addView(this)
        }
        WindowCompat.getInsetsController(window, root).isAppearanceLightStatusBars = true
        val heading = title(getString(archive?.title ?: R.string.street_title), 21f)
        val status = title(getString(R.string.street_loading), 14f)
        val credit = title(getString(R.string.monaco_credit), 12f).apply { visibility = View.GONE }
        val frame = FrameLayout(this)
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
        surface = MapView(this)
        frame.addView(surface)
        surface.onCreate(if (regional) null else state)

        // Android draws labels using the system font so the style needs no glyph server.
        val labels = object : View(this) {
            val anchors = FictionalStreets.labels.map { (name, x, y) ->
                name to LatLng(y * FictionalStreets.UNIT, x * FictionalStreets.UNIT)
            }
            val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                textSize = 13 * density
                isFakeBoldText = true
            }
            override fun onDraw(canvas: Canvas) {
                val current = map ?: return
                val zoom = current.cameraPosition.zoom
                for ((name, anchor) in anchors) {
                    if (zoom < 16.0 && anchor.latitude != 0.0) continue
                    val point = current.projection.toScreenLocation(anchor)
                    val half = pen.measureText(name) / 2
                    if (point.x - half < 0 || point.x + half > width) continue
                    pen.style = Paint.Style.STROKE
                    pen.strokeWidth = 3 * density
                    pen.color = Color.WHITE
                    canvas.drawText(name, point.x, point.y, pen)
                    pen.style = Paint.Style.FILL
                    pen.color = Color.rgb(41, 67, 70)
                    canvas.drawText(name, point.x, point.y, pen)
                }
            }
        }
        frame.addView(labels)
        fun addMarkerTrial(current: MapLibreMap, region: RegionalArchive.Region) {
            val overlay = object : View(this@StreetPreviewActivity) {
                private val anchors = List(4) { slot ->
                    // Map the fictional slot to a fraction of the public archive.
                    val x = 0.46 + (slot % 2) * 0.08
                    val y = 0.52 - (slot / 2) * 0.05
                    LatLng(region.south + (region.north - region.south) * y,
                        region.west + (region.east - region.west) * x)
                }
                var markers = trial.markers()
                private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textAlign = Paint.Align.CENTER
                    textSize = 14 * density
                    isFakeBoldText = true
                }
                override fun onDraw(canvas: Canvas) {
                    for (marker in markers) {
                        val point = current.projection.toScreenLocation(anchors[labPointNumber(marker) - 1])
                        pen.color = Color.WHITE
                        canvas.drawCircle(point.x, point.y, 15 * density, pen)
                        pen.color = Color.rgb(22, 92, 113)
                        canvas.drawCircle(point.x, point.y, 13 * density, pen)
                        pen.color = Color.WHITE
                        canvas.drawText(marker.member.name, point.x,
                            point.y - (pen.ascent() + pen.descent()) / 2, pen)
                    }
                }
            }
            frame.addView(overlay)
            val summary = title(getString(R.string.trial_empty), 14f)
            val row = LinearLayout(this)
            root.addView(row)
            refreshTrial = {
                overlay.markers = trial.markers()
                val members = overlay.markers.joinToString { it.member.name }
                summary.text = if (members.isEmpty()) getString(R.string.trial_empty)
                    else getString(R.string.trial_markers, members)
                overlay.invalidate()
            }
            fun action(label: Int, apply: () -> Unit) {
                row.addView(Button(this).apply {
                    setText(label)
                    isAllCaps = false
                    setOnClickListener { apply(); refreshTrial?.invoke() }
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            action(R.string.trial_start, trial::start)
            action(R.string.trial_pause, trial::pausePeer)
            action(R.string.trial_expire, trial::expire)
            action(R.string.trial_revoke, trial::clear)
            current.addOnCameraMoveListener { overlay.invalidate() }
        }
        val controls = LinearLayout(this).apply { gravity = Gravity.CENTER }
        root.addView(controls)
        fun button(label: Int, action: () -> Unit) {
            controls.addView(Button(this).apply {
                setText(label)
                backgroundTintList = ColorStateList.valueOf(Color.rgb(225, 241, 237))
                setTextColor(Color.rgb(20, 70, 65))
                isAllCaps = false
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        var origin = LatLng(0.0, 0.0)
        var initialZoom = 16.1
        fun center() = map?.moveCamera(CameraUpdateFactory.newLatLngZoom(origin, initialZoom))
        button(R.string.street_back) { finish() }
        button(R.string.street_reset) { center() }
        button(R.string.street_out) { map?.moveCamera(CameraUpdateFactory.zoomOut()) }
        button(R.string.street_in) { map?.moveCamera(CameraUpdateFactory.zoomIn()) }
        surface.addOnDidFailLoadingMapListener {
            status.setText(R.string.street_unavailable)
        }
        fun load(region: RegionalArchive.Region?, fallback: Int) {
            if (isDestroyed || isFinishing) return
            val local = region != null
            if (local) {
                labels.visibility = View.GONE
                credit.visibility = View.VISIBLE
            } else heading.setText(R.string.street_title)
            surface.getMapAsync { current ->
                if (isDestroyed || isFinishing) return@getMapAsync
                current.uiSettings.apply {
                    isRotateGesturesEnabled = false
                    isTiltGesturesEnabled = false
                    isAttributionEnabled = false
                    isLogoEnabled = false
                }
                current.setMinZoomPreference(if (local) 13.0 else 15.5)
                current.setMaxZoomPreference(19.0)
                val edge = 450 * FictionalStreets.UNIT
                val bounds = if (region != null) {
                    // The geometric midpoint is offshore. Frame the urban quarter of the
                    // pinned extract using only relative offsets from its own bounds.
                    initialZoom = 14.6
                    origin = LatLng(
                        region.south + (region.north - region.south) * checkNotNull(archive).y,
                        region.west + (region.east - region.west) * checkNotNull(archive).x
                    )
                    LatLngBounds.from(region.north, region.east, region.south, region.west)
                } else LatLngBounds.from(edge, edge, -edge, -edge)
                current.setLatLngBoundsForCameraTarget(bounds)
                val style = if (local) checkNotNull(archive).style(filesDir) else FictionalStreets.style()
                current.setStyle(Style.Builder().fromJson(style)) {
                    if (isDestroyed || isFinishing) return@setStyle
                    map = current
                    if (regional || state == null) center()
                    if (local) {
                        if (archive != RegionalArchive.MONACO) addMarkerTrial(current, checkNotNull(region))
                        surface.contentDescription = getString(R.string.regional_description)
                        status.setText(R.string.monaco_hint)
                        current.addOnCameraMoveStartedListener { status.setText(R.string.monaco_hint) }
                        current.addOnMapClickListener { position ->
                            val p = current.projection.toScreenLocation(position)
                            val hit = RectF(p.x, p.y, p.x, p.y).apply { inset(-pad.toFloat(), -pad.toFloat()) }
                            val name = current.queryRenderedFeatures(hit, "streets")
                                .firstNotNullOfOrNull { it.getStringProperty("name")?.takeIf(String::isNotBlank) }
                            status.text = name ?: getString(R.string.monaco_hint)
                            true
                        }
                        return@setStyle
                    }
                    status.setText(fallback)
                    labels.contentDescription = getString(R.string.street_description)
                    current.addOnCameraMoveListener { labels.invalidate() }
                    labels.invalidate()
                }
            }
        }
        if (!regional) load(null, R.string.street_ready) else {
            val selected = checkNotNull(archive)
            val file = File(filesDir, selected.fileName)
            thread(name = "Verify public map") {
                val region = runCatching { selected.verify(file) }.getOrNull()
                val fallback = if (file.exists()) R.string.monaco_invalid else R.string.monaco_missing
                runOnUiThread { load(region, fallback) }
            }
        }
    }

    override fun onStart() { super.onStart(); surface.onStart() }
    override fun onResume() { super.onResume(); surface.onResume() }
    override fun onPause() { surface.onPause(); super.onPause() }
    override fun onStop() {
        trial.clear()
        refreshTrial?.invoke()
        surface.onStop()
        super.onStop()
    }
    override fun onLowMemory() { super.onLowMemory(); surface.onLowMemory() }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (!regional) surface.onSaveInstanceState(outState)
    }
    override fun onDestroy() {
        map = null
        surface.onDestroy()
        super.onDestroy()
    }
}
