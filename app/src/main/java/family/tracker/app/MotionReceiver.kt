package family.tracker.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.ActivityRecognitionResult
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity
import family.tracker.core.Activity

/** Explicit, non-exported receiver. No service is started by an activity event. */
class MotionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val sessionId = intent.data?.pathSegments?.firstOrNull() ?: return
        val target = MotionEvents.listener ?: return
        if (sessionId != MotionEvents.sessionId) return
        when (intent.action) {
            ACTION_TRANSITION -> {
                val result = ActivityTransitionResult.extractResult(intent) ?: return
                result.transitionEvents.sortedBy { it.elapsedRealTimeNanos }.forEach { event ->
                    if (event.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER)
                        target(mapActivity(event.activityType), event.elapsedRealTimeNanos / 1_000_000)
                }
            }
            ACTION_PERIODIC -> {
                val result = ActivityRecognitionResult.extractResult(intent) ?: return
                val best = result.mostProbableActivity
                target(if (best.confidence >= 60) mapActivity(best.type) else Activity.UNKNOWN, result.elapsedRealtimeMillis)
            }
        }
    }
    companion object {
        const val ACTION_TRANSITION = "family.tracker.app.MOTION_TRANSITION"
        const val ACTION_PERIODIC = "family.tracker.app.MOTION_PERIODIC"
    }
}
internal object MotionEvents {
    var sessionId: String? = null
    var listener: ((Activity, Long) -> Unit)? = null
}
private fun mapActivity(type: Int): Activity = when (type) {
    DetectedActivity.IN_VEHICLE -> Activity.DRIVING
    DetectedActivity.ON_BICYCLE -> Activity.CYCLING
    DetectedActivity.RUNNING -> Activity.RUNNING
    DetectedActivity.ON_FOOT, DetectedActivity.WALKING -> Activity.WALKING
    DetectedActivity.STILL -> Activity.STILL
    else -> Activity.UNKNOWN
}
