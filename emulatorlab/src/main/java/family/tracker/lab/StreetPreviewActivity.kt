package family.tracker.lab

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.WindowCompat
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/** Non-exported, signed-out lab screen. No identity, sharing state or location component. */
class StreetPreviewActivity : Activity() {
    private lateinit var surface: MapView
    private var map: MapLibreMap? = null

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
        title(getString(R.string.street_title), 21f)
        val status = title(getString(R.string.street_loading), 14f)
        val frame = FrameLayout(this)
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
        surface = MapView(this)
        frame.addView(surface)
        surface.onCreate(state)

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
        fun center() = map?.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(0.0, 0.0), 16.1))
        button(R.string.street_back) { finish() }
        button(R.string.street_reset) { center() }
        button(R.string.street_out) { map?.moveCamera(CameraUpdateFactory.zoomOut()) }
        button(R.string.street_in) { map?.moveCamera(CameraUpdateFactory.zoomIn()) }
        surface.addOnDidFailLoadingMapListener {
            status.setText(R.string.street_unavailable)
        }
        surface.getMapAsync { current ->
            if (isDestroyed || isFinishing) return@getMapAsync
            current.uiSettings.apply {
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
                isAttributionEnabled = false
                isLogoEnabled = false
            }
            current.setMinZoomPreference(15.5)
            current.setMaxZoomPreference(19.0)
            val edge = 450 * FictionalStreets.UNIT
            current.setLatLngBoundsForCameraTarget(LatLngBounds.from(edge, edge, -edge, -edge))
            current.setStyle(Style.Builder().fromJson(FictionalStreets.style())) {
                if (isDestroyed || isFinishing) return@setStyle
                map = current
                if (state == null) center()
                status.setText(R.string.street_ready)
                labels.contentDescription = getString(R.string.street_description)
                current.addOnCameraMoveListener { labels.invalidate() }
                labels.invalidate()
            }
        }
    }

    override fun onStart() { super.onStart(); surface.onStart() }
    override fun onResume() { super.onResume(); surface.onResume() }
    override fun onPause() { surface.onPause(); super.onPause() }
    override fun onStop() { surface.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); surface.onLowMemory() }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        surface.onSaveInstanceState(outState)
    }
    override fun onDestroy() {
        map = null
        surface.onDestroy()
        super.onDestroy()
    }
}
