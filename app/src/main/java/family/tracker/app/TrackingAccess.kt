package family.tracker.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build

internal const val TRACKING_CHANNEL = "local_tracking"
internal fun Context.prepareTrackingChannel() {
    (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(
        NotificationChannel(TRACKING_CHANNEL, "Local tracking", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Visible notification while this phone collects location locally"
            setShowBadge(false)
        })
}
internal fun Context.missingTrackingPermissions(): List<String> = buildList {
    if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
    }
    if (checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) != PackageManager.PERMISSION_GRANTED)
        add(Manifest.permission.ACTIVITY_RECOGNITION)
    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
        add(Manifest.permission.POST_NOTIFICATIONS)
}
internal fun isVirtualPhone() = Build.FINGERPRINT.startsWith("generic") ||
    Build.FINGERPRINT.startsWith("unknown") || Build.MODEL.contains("sdk_gphone") ||
    Build.MODEL.contains("Emulator") || Build.HARDWARE in setOf("goldfish", "ranchu")

internal fun Context.trackingBlocker(): String? {
    if (isVirtualPhone()) return "Local sensor testing requires a physical phone."
    if (missingTrackingPermissions().isNotEmpty()) return "Precise location, physical activity and notification permissions are required for this test."
    if (!(getSystemService(Context.LOCATION_SERVICE) as LocationManager).isLocationEnabled) return "Turn on device location in Settings to start."
    val manager = (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
    if (!manager.areNotificationsEnabled() || manager.getNotificationChannel(TRACKING_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE)
        return "Enable the Local tracking notification in Settings."
    return null
}
