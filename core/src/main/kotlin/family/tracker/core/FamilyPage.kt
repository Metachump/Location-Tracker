package family.tracker.core

/** Only the navigation destination can be restored. No permissions or sessions live here. */
enum class FamilyPage {
    MAP, PLACES, HISTORY, SETTINGS, MAP_TRACKING, SETTINGS_TRACKING, PLACES_SIMULATOR, SIMULATOR;

    val isTracking get() = this == MAP_TRACKING || this == SETTINGS_TRACKING

    fun visible(busy: Boolean): FamilyPage =
        if (!busy || isTracking) this
        else if (this == SETTINGS || this == SIMULATOR) SETTINGS_TRACKING
        else MAP_TRACKING

    fun back(busy: Boolean): FamilyPage? = when {
        busy || this == MAP -> null
        this == PLACES_SIMULATOR -> PLACES
        this == SETTINGS_TRACKING || this == SIMULATOR -> SETTINGS
        else -> MAP
    }

    companion object {
        val tabs = listOf(MAP, PLACES, HISTORY, SETTINGS)
    }
}
