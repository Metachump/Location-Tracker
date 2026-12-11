package family.tracker.app

import android.content.Context
import family.tracker.core.Config
import family.tracker.core.TrackingOptions

/** Stores numeric preferences only. Never saves location, motion evidence, or consent. */
internal object TrackingPreferences {
    private const val NAME = "tracking_preferences"
    fun read(context: Context): TrackingOptions {
        val p = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        return runCatching {
            TrackingOptions(Config(stationarySec = p.getLong("stationary", 600),
                quietSec = p.getLong("quiet", 1800), walkingSec = p.getLong("walking", 30),
                activeSec = p.getLong("active", 15), drivingSec = p.getLong("driving", 15),
                lowBatteryPercent = p.getInt("low", 15)),
                p.getBoolean("quietEnabled", false), p.getInt("quietStart", 23), p.getInt("quietEnd", 7))
        }.getOrDefault(TrackingOptions())
    }
    fun save(context: Context, options: TrackingOptions) {
        val c = options.config
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit()
            .putLong("stationary", c.stationarySec).putLong("quiet", c.quietSec)
            .putLong("walking", c.walkingSec).putLong("active", c.activeSec)
            .putLong("driving", c.drivingSec).putInt("low", c.lowBatteryPercent)
            .putBoolean("quietEnabled", options.quietEnabled).putInt("quietStart", options.quietStartHour)
            .putInt("quietEnd", options.quietEndHour).apply()
    }
}
