package family.tracker.lab

import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import family.tracker.core.LabReading
import family.tracker.core.SyntheticCadence
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Interactive debug-emulator-only experience. Credentials are never saved in Android view state. */
class InteractiveGatewayActivity : ComponentActivity() {
    private companion object { val worker = Executors.newSingleThreadExecutor() }
    private val main = Handler(Looper.getMainLooper())
    private val foreground = AtomicBoolean(false)
    private val consent = AtomicBoolean(false)
    private val epoch = AtomicLong(0)
    private val gated = mutableListOf<Button>()
    private var busy = false
        set(value) { field = value; gated.forEach { it.isEnabled = !value } }
    private var destroyed = false
    private var coordinator: InteractiveSharing? = null // worker only
    private var connected = false // UI only
    private var mode = SyntheticCadence.WALKING
    private val readings = mutableStateOf(emptyList<LabReading>())
    private val sharing = mutableStateOf(false)
    private var observed = emptyList<LabReading>()
    private var observedAt = 0L
    private lateinit var summary: TextView
    private lateinit var mapStatus: TextView
    private lateinit var fingerprintStatus: TextView
    private lateinit var verificationStatus: TextView
    private lateinit var partnerFingerprint: EditText
    private lateinit var root: LinearLayout
    private lateinit var run: EditText
    private lateinit var role: EditText
    private lateinit var credential: EditText
    private var supported = false
    private val tick = object : Runnable {
        override fun run() {
            if (!foreground.get() || destroyed) return
            ageDisplay()
            if (connected && !busy) {
                val selected = mode
                submit { c -> c.tick(selected) { foreground.get() && consent.get() } }
            }
            main.postDelayed(this, 1000)
        }
    }

    private fun safeDevice() = Build.VERSION.SDK_INT >= 33 && (Build.HARDWARE == "ranchu" ||
        Build.FINGERPRINT.startsWith("generic") || Build.MODEL.contains("sdk_gphone")) &&
        !getSystemService(LocationManager::class.java).isLocationEnabled

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 40, 32, 48) }
        setContentView(ScrollView(this).apply { addView(root) })
        label("Connected synthetic gateway", 22f)
        label("Emulator only. Fictional locations; no GPS. Use disposable host credentials only. Keep Location off. Leaving this screen stops sharing.")
        supported = safeDevice()
        if (!supported) { label("Unavailable: requires Android 13+ emulator with Location off."); return }
        role = field("Role: alice or bob")
        run = field("Host run ID (32 hex)")
        credential = field("Disposable gateway credential").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        button("Enroll new synthetic device", gatedCommand = true) { connect(true) }
        button("Reconnect enrolled device", gatedCommand = true) { connect(false) }
        summary = label("Not connected")
        button("Invite partner", gatedCommand = true) { submit { it.invite() } }
        button("Accept partner invitation", gatedCommand = true) { submit { it.accept() } }
        label("Compare the full fingerprint on both devices in person or through an independently trusted channel. Never use a code supplied only by the gateway.")
        button("Offer encryption key", gatedCommand = true) { submit { it.offerKey() } }
        fingerprintStatus = label("Fingerprint: unavailable")
        verificationStatus = label("Encryption: not verified")
        partnerFingerprint = field("Partner fingerprint (64 hex)")
        button("Confirm partner fingerprint", gatedCommand = true) {
            val compared = partnerFingerprint.text.toString().trim()
            partnerFingerprint.text.clear()
            submit { it.confirmKey(compared) }
        }
        button("Start fictional sharing", gatedCommand = true) {
            if (busy || !connected || sharing.value || verificationStatus.text.toString() != "Encryption: both verified") return@button
            consent.set(true)
            submit { c -> c.start { foreground.get() && consent.get() } }
        }
        button("Stop fictional sharing") { requestStop() }
        button("Retry pending Stop") { requestStop() }
        button("Unpair (online confirmation required)", gatedCommand = true) {
            consent.set(false); epoch.incrementAndGet(); hide()
            if (!connected) return@button
            enqueueRetirement(unpair = true)
        }
        label("Fictional motion · walking/driving 5s; stationary 60–75s")
        for (cadence in SyntheticCadence.entries) {
            button(cadence.name.lowercase().replaceFirstChar { it.uppercase() }) {
                mode = cadence
            }
        }
        mapStatus = label("Map: local hidden · peer hidden")
        root.addView(ComposeView(this).apply {
            isSaveEnabled = false
            setContent { MaterialTheme { PairedFamilyMap(readings.value, sharing.value, ::requestStop) } }
        })
    }

    private fun label(value: String, size: Float = 16f) = TextView(this).apply {
        text = value; textSize = size; isSaveEnabled = false; root.addView(this)
    }
    private fun field(hintText: String) = EditText(this).apply {
        hint = hintText; setSingleLine(true); isSaveEnabled = false
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        root.addView(this)
    }
    private fun button(title: String, gatedCommand: Boolean = false, click: () -> Unit) = Button(this).apply {
        text = title; setOnClickListener { click() }; root.addView(this)
        if (gatedCommand) gated.add(this)
    }

    private fun connect(enroll: Boolean) {
        if (busy || connected || !foreground.get() || !safeDevice()) return
        val name = role.text.toString().trim()
        val id = run.text.toString().trim()
        val token = credential.text.toString().trim()
        credential.text.clear()
        if (name !in listOf("alice", "bob") || !id.matches(Regex("[a-f0-9]{32}")) ||
            !token.matches(Regex("[A-Za-z0-9_-]{43}"))) {
            summary.text = "Enter a valid synthetic role, run ID and disposable credential"
            return
        }
        busy = true
        val revision = epoch.get()
        worker.execute {
            val result = runCatching {
                check(foreground.get() && epoch.get() == revision)
                InteractiveSharing(applicationContext, id, name, token, enroll)
            }
            val c = result.getOrNull()
            coordinator = c
            main.post {
                if (epoch.get() != revision) return@post
                busy = false
                if (destroyed || !foreground.get()) return@post
                connected = c != null
                summary.text = if (c == null) "Enrollment or reconnection unavailable · Sharing off"
                    else c.message
            }
        }
    }

    private fun submit(action: (InteractiveSharing) -> Unit) {
        if (!connected || busy || !foreground.get() || destroyed) return
        if (!safeDevice()) { requestStop(); return }
        busy = true
        val revision = epoch.get()
        worker.execute {
            val c = coordinator
            val success = runCatching {
                if (foreground.get() && epoch.get() == revision) action(checkNotNull(c))
            }.isSuccess
            if (!success) {
                consent.set(false)
                runCatching { c?.failed() }
            }
            val enabled = success && c?.isSharing() == true && consent.get()
            val rows = if (success) c?.rows().orEmpty() else emptyList()
            val pending = c?.hasPendingStop() == true
            val fingerprint = c?.fingerprint
            val verified = success && c?.keysConfirmed == true
            val status = if (success) c?.message.orEmpty()
                else if (pending) "Unavailable · Sharing off · Remote Stop pending"
                else "Unavailable · Sharing off"
            main.post {
                if (epoch.get() != revision) return@post
                busy = false
                if (destroyed || !foreground.get()) return@post
                if (!enabled) consent.set(false)
                sharing.value = enabled
                observed = rows
                observedAt = SystemClock.elapsedRealtime()
                summary.text = status
                fingerprintStatus.text = "Fingerprint: " + (fingerprint ?: "unavailable")
                verificationStatus.text = if (verified) "Encryption: both verified" else "Encryption: not verified"
                ageDisplay()
            }
        }
    }

    private fun requestStop() {
        consent.set(false); epoch.incrementAndGet(); hide()
        if (supported && connected) {
            summary.text = "Sharing off · Confirming remote Stop"
            enqueueRetirement(false)
        }
    }

    private fun enqueueRetirement(unpair: Boolean) {
        // Queue even when another request is in flight; epoch suppresses stale UI callbacks.
        busy = true
        val revision = epoch.get()
        worker.execute {
            val c = coordinator
            val success = runCatching {
                checkNotNull(c)
                c.stopLocal()
                if (unpair) c.unpair() else c.reconcile()
            }.isSuccess
            if (!success) runCatching { c?.failed() }
            val status = if (success) c?.message.orEmpty()
                else "Sharing off · Remote retirement not confirmed"
            main.post {
                if (epoch.get() != revision) return@post
                busy = false
                if (!destroyed && foreground.get()) {
                    hide()
                    verificationStatus.text = "Encryption: not verified"
                    fingerprintStatus.text = "Fingerprint: unavailable"
                    summary.text = status
                }
            }
        }
    }

    private fun hide() {
        observed = emptyList(); readings.value = emptyList(); sharing.value = false
        if (::mapStatus.isInitialized) mapStatus.text = "Map: local hidden · peer hidden"
    }
    private fun ageDisplay() {
        val elapsed = ((SystemClock.elapsedRealtime() - observedAt).coerceAtLeast(0L) / 1000L) + 1L
        readings.value = observed.mapNotNull { row ->
            val age = row.leaseAgeSeconds + elapsed
            if (age >= 120L) null else row.copy(leaseAgeSeconds = age,
                marker = row.marker.copy(stale = age >= 90L),
                reportedMotion = if (age >= 90L) null else row.reportedMotion)
        }
        fun point(member: family.tracker.core.PreviewMember): String =
            readings.value.firstOrNull { it.marker.member == member }?.let {
                "point " + family.tracker.core.labPointNumber(it.marker)
            } ?: "hidden"
        mapStatus.text = "Map: local " + point(family.tracker.core.PreviewMember.A) +
            " · peer " + point(family.tracker.core.PreviewMember.B)
    }

    override fun onResume() {
        super.onResume()
        if (supported) { foreground.set(true); main.post(tick) }
    }
    override fun onPause() {
        foreground.set(false); consent.set(false); epoch.incrementAndGet()
        main.removeCallbacks(tick); hide()
        if (supported) enqueueRetirement(false)
        super.onPause()
    }
    override fun onDestroy() {
        destroyed = true
        main.removeCallbacks(tick)
        worker.execute { coordinator?.closeKeys() }
        super.onDestroy()
    }
}
