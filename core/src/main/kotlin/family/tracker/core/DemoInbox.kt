package family.tracker.core

enum class DemoNoticeType { ARRIVAL, DEPARTURE, BATTERY }

data class DemoPreferences(
    val sharing: Boolean = true,
    val history: Boolean = true,
    val arrivals: Boolean = true,
    val departures: Boolean = true,
    val battery: Boolean = true
) {
    fun allows(type: DemoNoticeType) = sharing && when (type) {
        DemoNoticeType.ARRIVAL -> arrivals
        DemoNoticeType.DEPARTURE -> departures
        DemoNoticeType.BATTERY -> battery
    }
}

data class DemoNotice(val type: DemoNoticeType, val seconds: Long, val detail: String)

/** Fictional session only. Clearing messages does not re-arm a low battery episode. */
data class DemoInbox(
    val items: List<DemoNotice> = emptyList(),
    private val wasLow: Boolean = false
) {
    fun clear() = copy(items = emptyList())

    fun update(
        prefs: DemoPreferences,
        places: List<DemoPlace>,
        before: PreviewPlayback,
        after: PreviewPlayback,
        lowBattery: Boolean
    ): DemoInbox {
        if (!prefs.sharing || after.currentPartnerPoint() == null) return DemoInbox()
        val reset = before.scenario != after.scenario || after.seconds < before.seconds ||
            before.currentPartnerPoint() == null
        val prior = if (reset) DemoInbox() else this
        val fresh = mutableListOf<DemoNotice>()
        if (!reset) {
            for (event in demoCrossings(places, before, after)) {
                val kind = if (event.arrived) DemoNoticeType.ARRIVAL else DemoNoticeType.DEPARTURE
                fresh += DemoNotice(kind, event.seconds, event.place)
            }
        }
        val partner = previewMembers(after.scenario, after.lastSample, after.step, lowBattery)
            .first { it.member == PreviewMember.B }
        val reading = previewPresentation(partner, after.seconds).indicators(null)
        val low = reading?.lowBattery == true
        if (low && !prior.wasLow) {
            fresh += DemoNotice(DemoNoticeType.BATTERY, after.seconds, "${reading?.batteryPercent}%")
        }
        return DemoInbox((fresh + prior.items).filter { prefs.allows(it.type) }.take(12), low)
    }
}
