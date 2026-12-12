package family.tracker.lab

import android.app.Activity
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import java.io.File
import kotlin.concurrent.thread

class MapBenchmarkActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var surface: MapView
    private lateinit var status: TextView
    private lateinit var batteryButton: Button
    private var generation = 0
    private var map: MapLibreMap? = null
    private var region: RegionalArchive.Region? = null
    private var renderStarted: Long? = null
    private var resumed = false
    private var chargeRun: Runnable? = null

    override fun onCreate(state: Bundle?) {
        val launchedAt = SystemClock.elapsedRealtime()
        super.onCreate(state)
        MapLibre.getInstance(applicationContext)
        MapLibre.setConnected(false)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
        }
        setContentView(root)
        val options = LinearLayout(this)
        root.addView(options)
        fun choice(label: String, archive: RegionalArchive) {
            options.addView(Button(this).apply {
                text = label
                setOnClickListener { load(archive, SystemClock.elapsedRealtime()) }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        choice("Alexandria 14", RegionalArchive.ALEXANDRIA_14)
        choice("Alexandria 15", RegionalArchive.ALEXANDRIA_15)
        status = TextView(this).apply { text = "Select an installed archive." }
        root.addView(status)
        root.addView(TextView(this).apply { setText(R.string.monaco_credit) })
        surface = MapView(this)
        root.addView(surface, LinearLayout.LayoutParams(-1, 0, 1f))
        surface.onCreate(null)
        surface.addOnDidFinishRenderingMapListener { fully ->
            val start = renderStarted
            if (fully && start != null) {
                renderStarted = null
                status.text = "Rendered in ${SystemClock.elapsedRealtime() - start} ms · PSS ${Debug.getPss()} KiB"
                batteryButton.isEnabled = true
                reportFullyDrawn()
            }
        }
        batteryButton = Button(this).apply {
            text = "Run 5-minute unplugged workload"
            isEnabled = false
            setOnClickListener { measureCharge() }
        }
        root.addView(batteryButton)
        when (intent.getIntExtra("zoom", 0)) {
            14 -> load(RegionalArchive.ALEXANDRIA_14, launchedAt)
            15 -> load(RegionalArchive.ALEXANDRIA_15, launchedAt)
        }
    }

    private fun load(archive: RegionalArchive, started: Long) {
        stopCharge()
        val request = ++generation
        renderStarted = null
        region = null
        batteryButton.isEnabled = false
        status.text = "Verifying archive…"
        thread(name = "Verify benchmark archive") {
            val bounds = runCatching { archive.verify(File(filesDir, archive.fileName)) }.getOrNull()
            runOnUiThread {
                if (isDestroyed || isFinishing || request != generation) return@runOnUiThread
                if (bounds == null) {
                    status.text = "Install the matching verified archive."
                    return@runOnUiThread
                }
                surface.getMapAsync { current ->
                    if (isDestroyed || request != generation) return@getMapAsync
                    current.uiSettings.isAttributionEnabled = false
                    current.uiSettings.isLogoEnabled = false
                    current.uiSettings.setAllGesturesEnabled(false)
                    current.setMinZoomPreference(13.0)
                    current.setMaxZoomPreference(19.0)
                    current.setLatLngBoundsForCameraTarget(LatLngBounds.from(
                        bounds.north, bounds.east, bounds.south, bounds.west))
                    current.moveCamera(CameraUpdateFactory.newLatLngZoom(center(bounds, .5), 14.6))
                    current.setStyle(Style.Builder().fromJson(archive.style(filesDir))) {
                        if (isDestroyed || request != generation) return@setStyle
                        map = current
                        region = bounds
                        renderStarted = started
                    }
                }
            }
        }
    }

    private fun center(bounds: RegionalArchive.Region, x: Double) = LatLng(
        (bounds.south + bounds.north) / 2,
        bounds.west + (bounds.east - bounds.west) * x
    )

    private fun plugged(): Boolean {
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) != 0
    }

    private fun measureCharge() {
        val current = map ?: return
        val bounds = region ?: return
        if (!resumed || chargeRun != null) return
        val battery = getSystemService(BatteryManager::class.java)
        val initial = battery.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        if (plugged() || initial <= 0) {
            status.text = "Unplug the phone and check that its charge counter is available."
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        batteryButton.isEnabled = false
        val start = SystemClock.elapsedRealtime()
        var tick = 0
        val run = object : Runnable {
            override fun run() {
                if (!resumed || plugged()) {
                    stopCharge()
                    status.text = "Workload interrupted. Restart unplugged with the app in front."
                    return
                }
                val elapsed = SystemClock.elapsedRealtime() - start
                if (elapsed >= 300_000) {
                    val charge = battery.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
                    stopCharge()
                    status.text = if (charge > 0) {
                        "Five minutes · charge delta ${initial - charge} µAh · PSS ${Debug.getPss()} KiB"
                    } else "Charge counter unavailable."
                    return
                }
                val east = tick++ % 2 == 0
                current.moveCamera(CameraUpdateFactory.newLatLngZoom(
                    center(bounds, if (east) .56 else .44), if (east) 16.2 else 14.6))
                status.text = "Workload in progress · ${elapsed / 1000} / 300 s"
                handler.postDelayed(this, 2_000)
            }
        }
        chargeRun = run
        handler.post(run)
    }

    private fun stopCharge() {
        chargeRun?.let(handler::removeCallbacks)
        chargeRun = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        batteryButton.isEnabled = region != null
    }

    override fun onStart() { super.onStart(); surface.onStart() }
    override fun onResume() { super.onResume(); resumed = true; surface.onResume() }
    override fun onPause() {
        resumed = false
        if (chargeRun != null) {
            stopCharge()
            status.text = "Workload interrupted. Restart with the app in front."
        }
        surface.onPause()
        super.onPause()
    }
    override fun onStop() { surface.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); surface.onLowMemory() }
    override fun onDestroy() {
        generation++
        stopCharge()
        surface.onDestroy()
        super.onDestroy()
    }
}
