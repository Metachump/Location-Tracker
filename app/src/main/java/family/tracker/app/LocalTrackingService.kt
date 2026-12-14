package family.tracker.app

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.location.Location
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import com.google.android.gms.location.*
import com.google.android.gms.tasks.CancellationTokenSource
import family.tracker.core.Accuracy
import family.tracker.core.Cadence
import family.tracker.core.TrackingOptions
import java.time.LocalTime
import family.tracker.core.Fix
import family.tracker.core.LocalSession
import family.tracker.core.Mode
import java.util.UUID

/** Started only from a visible, consented UI. No auto-start, persistence, cloud or location logs. */
class LocalTrackingService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val fused by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private val recognition by lazy { ActivityRecognition.getClient(this) }
    private var trial: family.tracker.core.LocalTrialStats? = null
    private var session: LocalSession? = null
    private var options = TrackingOptions()
    private var id: String? = null
    private var transitionIntent: PendingIntent? = null
    private var periodicIntent: PendingIntent? = null
    private var transitionReady = false
    private var periodicReady = false
    private var callback: LocationCallback? = null
    private var cadence: Cadence? = null
    private var freshRequest: CancellationTokenSource? = null
    private var active = false
    private var ending = false
    private val timer = object : Runnable {
        override fun run() {
            if (!active) return
            evaluate()
            if (active) handler.postDelayed(this, if ((cadence?.sampleSec ?: 0L) >= 60L) 30_000L else 15_000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { finish("Stopped from notification — local data cleared"); return START_NOT_STICKY }
        if (intent?.action == BOOST || intent?.action == CANCEL_BOOST) {
            if (active) evaluate(requestLive = intent.action == BOOST, cancelLive = intent.action == CANCEL_BOOST)
            else stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action != START || ending) { if (!active) stopSelf(); return START_NOT_STICKY }
        if (active) return START_NOT_STICKY
        prepareTrackingChannel()
        trackingBlocker()?.let { finish(it); return START_NOT_STICKY }
        try {
            startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            options = TrackingPreferences.read(this)
            val started = SystemClock.elapsedRealtime()
            session = LocalSession(options.config, started, enhanced = true)
            if (BuildConfig.BUILD_TYPE == "pixelTrial") {
                val initial = battery()
                trial = family.tracker.core.LocalTrialStats(started, initial.percent, chargeCounter(), initial.plugged)
            }
            active = true
            id = UUID.randomUUID().toString()
            TrackingUi.status = TrackingStatus(running = true, message = "Starting local sensors — no sharing")
            registerMotion()
            evaluate()
            if (active) handler.postDelayed(timer, 15_000L)
        } catch (_: Exception) {
            finish("Unable to start local tracking. Check permissions and Google Play services.")
        }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 2, Intent(this, LocalTrackingService::class.java).setAction(STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, TRACKING_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Family Tracker: local tracking active")
            .setContentText("Location stays on this phone. Tap Stop to clear the session.")
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build()).build()
    }

    private fun motionIntent(action: String, request: Int): PendingIntent = PendingIntent.getBroadcast(this, request,
        Intent(this, MotionReceiver::class.java).setAction(action).setData(Uri.parse("familytracker://motion/${id}/$request")),
        PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0))

    @SuppressLint("MissingPermission") // Runtime gate checked before start and during every evaluation.
    private fun registerMotion() {
        MotionEvents.sessionId = id
        MotionEvents.listener = { activity, whenMillis, confidence, transition ->
            val s = session
            if (active && s != null && s.activityEvent(activity, whenMillis, SystemClock.elapsedRealtime(), confidence, transition)) evaluate()
        }
        val types = listOf(DetectedActivity.IN_VEHICLE, DetectedActivity.ON_BICYCLE,
            DetectedActivity.RUNNING, DetectedActivity.WALKING, DetectedActivity.STILL)
        val transitions = types.map { type -> ActivityTransition.Builder().setActivityType(type)
            .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_ENTER).build() }
        val transition = motionIntent(MotionReceiver.ACTION_TRANSITION, 3)
        val periodic = motionIntent(MotionReceiver.ACTION_PERIODIC, 4)
        transitionIntent = transition; periodicIntent = periodic
        recognition.requestActivityTransitionUpdates(ActivityTransitionRequest(transitions), transition)
            .addOnSuccessListener {
                if (!active || transitionIntent != transition) { runCatching { recognition.removeActivityTransitionUpdates(transition) } }
                else { transitionReady = true; evaluate() }
            }.addOnFailureListener { if (active && transitionIntent == transition) finish("Activity transitions unavailable; tracking stopped.") }
        recognition.requestActivityUpdates(60_000L, periodic)
            .addOnSuccessListener {
                if (!active || periodicIntent != periodic) { runCatching { recognition.removeActivityUpdates(periodic) } }
                else { periodicReady = true; evaluate() }
            }.addOnFailureListener { if (active && periodicIntent == periodic) finish("Activity recognition unavailable; tracking stopped.") }
    }

    private data class Power(val percent: Int?, val charging: Boolean, val plugged: Boolean)

    private fun chargeCounter(): Long? = runCatching {
        getSystemService(BatteryManager::class.java)
            .getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER).takeIf { it > 0 }
    }.getOrNull()

    private fun battery(): Power {
        val info = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = info?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = info?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val percent = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0,100) else null
        val status = info?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = info?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) != 0
        return Power(percent, status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL, plugged)
    }

    private fun evaluate(location: Location? = null, requestLive: Boolean = false, cancelLive: Boolean = false) {
        if (!active) return
        trackingBlocker()?.let { finish(it); return }
        val s = session ?: return
        val now = SystemClock.elapsedRealtime()
        val capture = location?.let { it.elapsedRealtimeNanos / 1_000_000 }
        val fix = location?.let { Fix(it.latitude, it.longitude,
            if (it.hasAccuracy()) it.accuracy.toDouble() else Double.NaN,
            it.elapsedRealtimeNanos / 1_000_000_000, if (it.hasSpeed()) it.speed.toDouble() else null,
            if (it.hasSpeedAccuracy()) it.speedAccuracyMetersPerSecond.toDouble() else null) }
        val power = battery()
        val percent = power.percent ?: 100
        val charging = power.charging
        val quiet = options.inQuietWindow(LocalTime.now().hour)
        val decision = s.step(now, percent, charging, fix, capture, quiet, requestLive, cancelLive) ?: return
        trial = trial?.observe(now, chargeCounter(), power.plugged, s.acceptedSamples > 0)
        // Publish only non-coordinate diagnostics. Samples and simulated reports are separate counters.
        TrackingUi.status = TrackingStatus(running = true, message = "Local tracking active — no cloud connection",
            activity = s.activity, mode = decision.state.mode, cadence = decision.cadence,
            trial = trial, battery = power.percent, charging = charging, fixAccuracy = s.latestFix?.accuracyMeters,
            fixElapsedMillis = s.latestFix?.capturedSec?.times(1000), samples = s.acceptedSamples,
            rejected = s.rejectedSamples, reports = s.reports, history = s.historyPoints,
            transitionReady = transitionReady, periodicReady = periodicReady,
            effectiveActivity = s.effectiveActivity, explanation = s.explanation, transitions = s.recentTransitions(),
            projectedWrites = s.projectedWrites(now), quietWindow = quiet,
            liveAllowed = charging || percent > options.config.lowBatteryPercent)
        if (decision.cadence != cadence) configureLocation(decision.cadence)
        if (active && decision.requestFreshFix) requestFresh(decision.cadence)
    }

    private fun priority(accuracy: Accuracy): Int = when (accuracy) {
        Accuracy.HIGH -> Priority.PRIORITY_HIGH_ACCURACY
        Accuracy.BALANCED -> Priority.PRIORITY_BALANCED_POWER_ACCURACY
        Accuracy.LOW -> Priority.PRIORITY_LOW_POWER
        Accuracy.NONE -> Priority.PRIORITY_PASSIVE
    }

    @SuppressLint("MissingPermission")
    private fun configureLocation(next: Cadence) {
        callback?.let { runCatching { fused.removeLocationUpdates(it) } }
        callback = null
        freshRequest?.cancel(); freshRequest = null
        cadence = next
        if (!active || next.accuracy == Accuracy.NONE) return
        val cb = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                if (active && callback === this) result.locations.sortedBy { it.elapsedRealtimeNanos }.forEach {
                    if (active && callback === this) evaluate(it)
                }
            }
        }
        callback = cb
        val millis = next.sampleSec * 1000
        val request = LocationRequest.Builder(priority(next.accuracy), millis)
            .setMinUpdateIntervalMillis(millis).setMaxUpdateAgeMillis(0L).setWaitForAccurateLocation(false).build()
        try {
            fused.requestLocationUpdates(request, cb, Looper.getMainLooper())
                .addOnSuccessListener { if (!active || callback !== cb) runCatching { fused.removeLocationUpdates(cb) } }
                .addOnFailureListener { if (active && callback === cb) finish("Location request failed; tracking stopped.") }
        } catch (_: Exception) { finish("Location request unavailable; tracking stopped.") }
    }

    @SuppressLint("MissingPermission")
    private fun requestFresh(next: Cadence) {
        if (!active || freshRequest != null || next.accuracy == Accuracy.NONE) return
        val token = CancellationTokenSource(); freshRequest = token
        // Low-power stationary updates can be imprecise; request a balanced fresh fix on a policy trigger.
        val accuracy = if (next.accuracy == Accuracy.LOW) Accuracy.BALANCED else next.accuracy
        val request = CurrentLocationRequest.Builder().setPriority(priority(accuracy))
            .setMaxUpdateAgeMillis(0).setDurationMillis(15_000).build()
        try {
            fused.getCurrentLocation(request, token.token).addOnCompleteListener { task ->
                if (!active || freshRequest !== token) return@addOnCompleteListener
                freshRequest = null
                if (task.isSuccessful) task.result?.let { evaluate(it) }
                // A missing fix is not a new position; periodic callbacks remain active.
            }
        } catch (_: Exception) { finish("Location request unavailable; tracking stopped.") }
    }

    private fun clear() {
        active = false
        handler.removeCallbacksAndMessages(null)
        session?.stop(); session = null
        trial = null
        if (MotionEvents.sessionId == id) { MotionEvents.listener = null; MotionEvents.sessionId = null }
        callback?.let { runCatching { fused.removeLocationUpdates(it) } }; callback = null
        freshRequest?.cancel(); freshRequest = null
        transitionIntent?.let { pi ->
            try {
                recognition.removeActivityTransitionUpdates(pi)
            } catch (_: SecurityException) {
                // Activity recognition permission was revoked.
            } finally {
                pi.cancel()
            }
        }
        periodicIntent?.let { pi ->
            try {
                recognition.removeActivityUpdates(pi)
            } catch (_: SecurityException) {
                // Activity recognition permission was revoked.
            } finally {
                pi.cancel()
            }
        }
        transitionIntent = null; periodicIntent = null
        cadence = null
    }
    private fun finish(message: String) {
        ending = true
        clear()
        TrackingUi.status = TrackingStatus(message = message)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    override fun onDestroy() {
        clear()
        if (!ending) TrackingUi.status = TrackingStatus(message = "Stopped — local data cleared")
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
    companion object {
        const val START = "family.tracker.app.START_LOCAL"
        const val STOP = "family.tracker.app.STOP_LOCAL"
        const val BOOST = "family.tracker.app.BOOST_LOCAL"
        const val CANCEL_BOOST = "family.tracker.app.CANCEL_BOOST_LOCAL"
        private const val NOTIFICATION_ID = 100
    }
}
