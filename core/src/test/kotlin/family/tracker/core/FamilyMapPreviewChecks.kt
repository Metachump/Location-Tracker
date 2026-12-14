package family.tracker.core

fun familyMapPreviewChecks(test: (String, () -> Unit) -> Unit) {
    fun view(scenario: PreviewScenario = PreviewScenario.BOTH_CURRENT, now: Long = 0, last: Long = 0, step: Int = 0) =
        previewMembers(scenario,last,step).map { previewPresentation(it,now) }
    test("map preview two independent fictional members") { check(view().map { it.member } == PreviewMember.entries && view().all { it.freshness == PreviewFreshness.CURRENT }) }
    test("map preview rejects invalid coordinate") { check(runCatching { PreviewPoint(Double.NaN, .5) }.isFailure && runCatching { PreviewPoint(1.1,.5) }.isFailure) }
    test("map preview rejects invalid sample metadata") { check(runCatching { PreviewSample(PreviewPoint(.5,.5),0,101,PreviewMotion.DRIVING,.1) }.isFailure) }
    test("map preview moving freshness boundary") { check(view(now=44)[1].freshness==PreviewFreshness.CURRENT && view(now=45)[1].freshness==PreviewFreshness.STALE) }
    test("map preview stationary freshness boundary") { check(view(now=89)[0].freshness==PreviewFreshness.CURRENT && view(now=90)[0].freshness==PreviewFreshness.STALE) }
    test("map preview stale sample retained within lease") { check(view(now=119).all { it.sample!=null && it.ageSec==119L }) }
    test("map preview expiry hides all sample metadata") { check(view(now=120).all { it.freshness==PreviewFreshness.EXPIRED && it.sample==null && it.ageSec==null }) }
    test("map preview future sample fails closed") { check(view(now=1,last=2)[1].freshness==PreviewFreshness.UNAVAILABLE && view(now=1,last=2)[1].sample==null) }
    test("map preview paused peer is hidden") { check(view(PreviewScenario.PARTNER_PAUSED)[1].let { it.freshness==PreviewFreshness.PAUSED && it.sample==null }) }
    test("map preview offline peer is hidden") { check(view(PreviewScenario.PARTNER_OFFLINE)[1].let { it.freshness==PreviewFreshness.OFFLINE && it.sample==null }) }
    test("map preview revocation clears both markers") { check(view(PreviewScenario.PAIRING_REVOKED).all { it.freshness==PreviewFreshness.REVOKED && it.sample==null }) }
    test("map preview missing sample fails closed") { check(previewPresentation(PreviewMemberState(PreviewMember.A,PreviewAccess.SHARING,null),0).freshness==PreviewFreshness.UNAVAILABLE) }
    test("map preview route advances only on explicit sample") { check(view(step=1)[1].sample!!.point != view()[1].sample!!.point && view(now=30)[1].sample==view()[1].sample) }
    test("map preview explicit sample refreshes timestamp") { check(view(now=100,last=100,step=2)[1].let { it.freshness==PreviewFreshness.CURRENT && it.ageSec==0L }) }
    test("map preview fit includes both markers") { val m=view(); val v=PreviewViewport.fit(m); check(m.all { val p=v.project(it.sample!!.point); p.first in 0.0..1.0 && p.second in 0.0..1.0 }) }
    test("map preview fit empty resets viewport") { check(PreviewViewport.fit(view(PreviewScenario.PAIRING_REVOKED))==PreviewViewport()) }
    test("map preview zoom is bounded") { check(PreviewViewport().zoom(.01).span==.25 && PreviewViewport().zoom(100.0).span==1.0) }
    test("map preview camera clamps edges") { val v=PreviewViewport.centered(0.0,1.0,.25); check(v.centerX==.125 && v.centerY==.875) }
    test("map preview hit test selects nearest member") { val m=view(); val v=PreviewViewport(); check(previewHitTest(m,v,.73,.48,.05)==PreviewMember.B && previewHitTest(m,v,.22,.22,.05)==PreviewMember.A) }
    test("map preview hit test never selects revoked marker") { check(previewHitTest(view(PreviewScenario.PAIRING_REVOKED),PreviewViewport(),.73,.48,.1)==null) }
    test("map preview hit test rejects offscreen markers") { val v=PreviewViewport.centered(.22,.22,.25); check(previewHitTest(listOf(view()[1]),v,1.0,1.0,10.0)==null) }
    val locked = PreviewFocus(PreviewMember.B, true)
    test("card selects current member without following") {
        check(PreviewFocus().select(PreviewMember.B, view()) == PreviewFocus(PreviewMember.B))
    }
    test("switching member never transfers follow") {
        check(locked.select(PreviewMember.A, view()) == PreviewFocus(PreviewMember.A))
    }
    test("recenter retains follow on current route") {
        check(locked.select(PreviewMember.B, view(step = 1)) == locked)
    }
    test("stale sample stays inspectable and stops following") {
        val stale = locked.resolve(view(now = 45))
        check(stale == PreviewFocus(PreviewMember.B) && stale.resolve(view()) == stale)
    }
    test("expiration clears focus at the boundary") {
        check(locked.resolve(view(now = 119)).member == PreviewMember.B)
        check(locked.resolve(view(now = 120)) == PreviewFocus())
    }
    test("paused offline and revoked cards cannot be selected") {
        for (scenario in listOf(PreviewScenario.PARTNER_PAUSED, PreviewScenario.PARTNER_OFFLINE, PreviewScenario.PAIRING_REVOKED)) {
            check(locked.select(PreviewMember.B, view(scenario)) == PreviewFocus())
        }
    }
    test("missing or ambiguous member clears focus") {
        check(locked.resolve(emptyList()) == PreviewFocus())
        check(locked.resolve(view() + view()) == PreviewFocus())
    }
    test("stationary card counts down to stale then hidden") {
        check(view(now = 89)[0].indicators(null)?.untilChangeSec == 1L)
        check(view(now = 90)[0].indicators(null)?.untilChangeSec == 30L)
    }
    test("moving card changes at 45 seconds") {
        check(view(now = 44)[1].indicators(null)?.untilChangeSec == 1L)
        check(view(now = 45)[1].indicators(null)?.untilChangeSec == 75L)
    }
    test("last visible second and expiry") {
        check(view(now = 119).all { it.indicators(null)?.untilChangeSec == 1L })
        check(view(now = 120).all { it.indicators(null) == null })
    }
    test("hidden card states suppress even an attached sample") {
        for (state in PreviewFreshness.entries - setOf(PreviewFreshness.CURRENT, PreviewFreshness.STALE)) {
            check(view()[1].copy(freshness = state).indicators(null) == null)
        }
    }
    test("invalid ages cannot expose readings") {
        for (age in listOf(null, -1L, 45L, 120L)) check(view()[1].copy(ageSec = age).indicators(null) == null)
    }
    test("accuracy matches the selected geographic ring only") {
        val rows = view()
        val markers = syntheticGeoMarkers(rows)
        check(rows[0].indicators(markers[0])?.radiusMeters == 130.0)
        check(rows[1].indicators(markers[1])?.radiusMeters == 70.0)
        check(rows[1].indicators(markers[0])?.radiusMeters == null)
        check(rows[0].indicators(null)?.radiusMeters == null)
    }
    test("low battery indicator boundary and endpoints") {
        val row = view()[0]
        for (percent in listOf(0, 15, 16, 100)) {
            val card = checkNotNull(row.copy(sample = row.sample!!.copy(battery = percent)).indicators(null))
            check(card.batteryPercent == percent && card.lowBattery == (percent <= 15))
        }
    }
    test("low battery demo only changes B and preserves sample age") {
        val rows = previewMembers(PreviewScenario.BOTH_CURRENT, 0, 0, lowBatteryDemo = true)
        check(rows[0].sample?.battery == 86 && rows[1].sample?.battery == 12)
        check(previewPresentation(rows[1], 60).indicators(null)?.ageSec == 60L)
        check(view()[1].sample?.battery == 64)
    }
    test("playback starts paused and resumes without catching up") {
        val initial = PreviewPlayback(PreviewScenario.BOTH_CURRENT)
        check(initial.tick() == initial)
        val paused = initial.toggle().tick().pause()
        check(paused.seconds == 15L && paused.tick() == paused)
        check(paused.toggle().tick().seconds == 30L)
    }
    test("walking loops through all fictional points") {
        var clock = PreviewPlayback(PreviewScenario.PARTNER_WALKING).toggle()
        repeat(4) { clock = clock.tick() }
        check(clock.step == 0 && clock.lastSample == 60L)
    }
    test("restricted and stale scenarios cannot generate samples") {
        for (scenario in listOf(PreviewScenario.PARTNER_STALE, PreviewScenario.PARTNER_OFFLINE,
            PreviewScenario.PAIRING_REVOKED, PreviewScenario.PARTNER_PAUSED)) {
            val clock = PreviewPlayback(scenario)
            check(clock.toggle().tick().nextSample() == clock)
        }
    }
    test("automatic samples keep B fresh while A ages and expires") {
        var clock = PreviewPlayback(PreviewScenario.BOTH_CURRENT).toggle()
        fun states() = previewMembers(clock.scenario, clock.lastSample, clock.step)
            .map { previewPresentation(it, clock.seconds).freshness }
        repeat(6) { clock = clock.tick() }
        check(states() == listOf(PreviewFreshness.STALE, PreviewFreshness.CURRENT))
        repeat(2) { clock = clock.tick() }
        check(states() == listOf(PreviewFreshness.EXPIRED, PreviewFreshness.CURRENT))
    }
    test("manual aging does not move or refresh B") {
        val moving = PreviewPlayback(PreviewScenario.BOTH_CURRENT).toggle().tick()
        check(moving.ageOnly() == moving)
        check(moving.pause().ageOnly() == moving.copy(seconds = 45L, playing = false, transitionFrom = null))
    }
    test("automatic playback stops at the demo limit") {
        var clock = PreviewPlayback(PreviewScenario.BOTH_CURRENT).toggle()
        repeat(240) { clock = clock.tick() }
        check(clock.finished && !clock.playing && clock.seconds == 3600L)
        check(clock.toggle().tick().nextSample().ageOnly() == clock)
    }
    fun partnerAt(clock: PreviewPlayback) = previewPresentation(
        previewMembers(clock.scenario, clock.lastSample, clock.step)[1], clock.seconds)
    test("route frame clamps endpoints and interpolates without changing the sample") {
        val clock = PreviewPlayback(PreviewScenario.BOTH_CURRENT).nextSample()
        val row = partnerAt(clock)
        check(clock.routeFrame(row, -1f)?.point == PreviewPoint(.73, .48))
        check(clock.routeFrame(row, .5f)?.point == PreviewPoint(.73, .62))
        check(clock.routeFrame(row, 2f)?.point == row.sample?.point)
        check(row.sample?.point == PreviewPoint(.73, .76))
        check(clock.routeFrame(row, Float.NaN) == null)
    }
    test("route direction follows all four legs including wraparound") {
        var clock = PreviewPlayback(PreviewScenario.PARTNER_WALKING)
        for (direction in listOf("south", "west", "north", "east")) {
            clock = clock.nextSample()
            check(clock.routeFrame(partnerAt(clock), .5f)?.direction == direction)
        }
    }
    test("hidden, unrelated and outdated samples have no route frame") {
        val clock = PreviewPlayback(PreviewScenario.BOTH_CURRENT).nextSample()
        val row = partnerAt(clock)
        for (state in PreviewFreshness.entries.filter { it != PreviewFreshness.CURRENT }) {
            check(clock.routeFrame(row.copy(freshness = state), .5f) == null)
        }
        check(clock.routeFrame(row.copy(sample = null), .5f) == null)
        check(clock.routeFrame(row.copy(member = PreviewMember.A), .5f) == null)
        check(clock.nextSample().routeFrame(row, .5f) == null)
    }
    test("reset, aging and stale recovery never replay a prior leg") {
        val reset = PreviewPlayback(PreviewScenario.BOTH_CURRENT)
        val aged = reset.nextSample().ageOnly()
        val recovered = aged.ageOnly().nextSample()
        for (clock in listOf(reset, aged, recovered)) {
            check(clock.routeFrame(partnerAt(clock), 0f) == null)
        }
    }
    test("four route samples leave home, visit work and return home") {
        var clock = PreviewPlayback(PreviewScenario.BOTH_CURRENT).toggle()
        val events = mutableListOf<DemoCrossing>()
        repeat(4) {
            val next = clock.tick()
            events += demoCrossings(defaultDemoPlaces(), clock, next)
            clock = next
        }
        check(events == listOf(DemoCrossing("Home", false, 15L), DemoCrossing("Work", true, 30L),
            DemoCrossing("Work", false, 45L), DemoCrossing("Home", true, 60L)))
    }
    test("radius includes the exact boundary") {
        val home = DemoPlace("Home", 0, 25)
        check(home.contains(DemoPlace("Park", 3).center))
        check(!home.copy(radius = 24).contains(DemoPlace("Park", 3).center))
    }
    test("overlapping places evaluate independently") {
        val start = PreviewPlayback(PreviewScenario.PARTNER_WALKING)
        val places = listOf(DemoPlace("Home", 0, 30), DemoPlace("Park", 1))
        check(demoCrossings(places, start, start.nextSample()) == listOf(DemoCrossing("Park", true, 15L)))
    }
    test("duplicate, skipped, aged and reset samples produce no crossings") {
        val start = PreviewPlayback(PreviewScenario.BOTH_CURRENT)
        val next = start.nextSample()
        for (end in listOf(next, next.nextSample().nextSample(), next.ageOnly(), start)) {
            check(demoCrossings(defaultDemoPlaces(), next, end).isEmpty())
        }
    }
    test("stale and expired recovery require a new baseline") {
        val aged = PreviewPlayback(PreviewScenario.BOTH_CURRENT).ageOnly().ageOnly()
        for (clock in listOf(aged, aged.ageOnly().ageOnly())) {
            check(clock.currentPartnerPoint() == null)
            check(demoCrossings(defaultDemoPlaces(), clock, clock.nextSample()).isEmpty())
        }
    }
    test("paused offline revoked and stale scenarios expose no place status") {
        val start = PreviewPlayback(PreviewScenario.BOTH_CURRENT)
        for (scenario in listOf(PreviewScenario.PARTNER_PAUSED, PreviewScenario.PARTNER_OFFLINE,
            PreviewScenario.PAIRING_REVOKED, PreviewScenario.PARTNER_STALE)) {
            val hidden = PreviewPlayback(scenario)
            check(hidden.currentPartnerPoint() == null)
            check(demoCrossings(defaultDemoPlaces(), start, hidden).isEmpty())
        }
    }
    test("place configuration rejects invalid centers and radii") {
        check(runCatching { DemoPlace("Park", 4) }.isFailure)
        check(runCatching { DemoPlace("Park", 1, 36) }.isFailure)
        check(runCatching { DemoPlace("Park", 1, 0) }.isFailure)
    }
    fun historyRun(steps: Int, places: List<DemoPlace> = defaultDemoPlaces()): Pair<DemoHistory, PreviewPlayback> {
        var clock = PreviewPlayback(PreviewScenario.BOTH_CURRENT)
        var history = DemoHistory()
        repeat(steps) {
            val next = clock.nextSample()
            history = history.advance(places, clock, next)
            clock = next
        }
        return history to clock
    }
    test("history needs movement and exposes partial loops") {
        check(DemoHistory().tripCount == 0)
        val history = historyRun(1).first
        check(history.tripCount == 1)
        check(history.trip(0).map { it.seconds } == listOf(0L, 15L))
        check(history.trip(0).first().visits.isEmpty())
    }
    test("trip visits retain observed times without an invented initial arrival") {
        val trip = historyRun(4).first.trip(0)
        check(trip.map { it.stop } == listOf(0, 1, 2, 3, 0))
        check(trip[1].visits.single().observedSeconds == 15L)
        check(trip[2].insideSince == mapOf("Work" to 30L))
        check(trip[3].visits.single() == DemoVisit(DemoCrossing("Work", false, 45L), 15L))
    }
    test("trip boundary preserves an ongoing visit") {
        val history = historyRun(6, listOf(DemoPlace("Home", 0, 30))).first
        check(history.tripCount == 2)
        check(history.trip(0).last() == history.trip(1).first())
        check(history.trip(1).last().visits.single().observedSeconds == 45L)
    }
    test("history ignores pause and repeated frames") {
        val (history, clock) = historyRun(2)
        check(history.advance(defaultDemoPlaces(), clock, clock.toggle()) === history)
        check(history.advance(defaultDemoPlaces(), clock, clock) === history)
    }
    test("reset and unavailable scenarios erase history") {
        val (history, clock) = historyRun(2)
        for (scenario in PreviewScenario.entries) {
            check(history.advance(defaultDemoPlaces(), clock, PreviewPlayback(scenario)).tripCount == 0)
        }
    }
    test("stale recovery cannot join disconnected trips") {
        val (history, clock) = historyRun(2)
        val aged = clock.ageOnly()
        val stale = aged.ageOnly()
        val cleared = history.advance(defaultDemoPlaces(), aged, stale)
        check(cleared.tripCount == 0)
        val fresh = stale.nextSample()
        check(cleared.advance(defaultDemoPlaces(), stale, fresh).tripCount == 0)
        check(cleared.advance(defaultDemoPlaces(), fresh, fresh.nextSample()).trip(0).first().seconds == fresh.seconds)
    }
    test("one hour holds sixty complete trips") {
        val history = historyRun(240).first
        check(history.tripCount == 60)
        check(history.trip(59).last().seconds == 3600L)
        check(runCatching { history.trip(60) }.isFailure)
    }
    fun notices(prefs: DemoPreferences, steps: Int): DemoInbox {
        var clock = PreviewPlayback(PreviewScenario.BOTH_CURRENT)
        var inbox = DemoInbox()
        repeat(steps) {
            val next = clock.nextSample()
            inbox = inbox.update(prefs, defaultDemoPlaces(), clock, next, false)
            clock = next
        }
        return inbox
    }
    test("arrival and departure choices are independent") {
        val arrivals = notices(DemoPreferences(departures = false), 4)
        check(arrivals.items.map { it.detail } == listOf("Home", "Work"))
        check(arrivals.items.all { it.type == DemoNoticeType.ARRIVAL })
        val departures = notices(DemoPreferences(arrivals = false), 4)
        check(departures.items.map { it.seconds } == listOf(45L, 15L))
        check(departures.items.all { it.type == DemoNoticeType.DEPARTURE })
    }
    test("alert feed is newest first and bounded independently of trip history") {
        val items = notices(DemoPreferences(history = false), 16).items
        check(items.size == 12 && items.first().seconds == 240L && items.last().seconds == 75L)
    }
    test("battery warning is once per episode and survives dismissal without repeats") {
        val clock = PreviewPlayback(PreviewScenario.BOTH_CURRENT)
        fun change(inbox: DemoInbox, low: Boolean) =
            inbox.update(DemoPreferences(), defaultDemoPlaces(), clock, clock, low)
        val first = change(DemoInbox(), true)
        check(first.items.single() == DemoNotice(DemoNoticeType.BATTERY, 0, "12%"))
        check(change(first, true) == first)
        check(change(first.clear(), true).items.isEmpty())
        check(change(change(first.clear(), false), true).items.size == 1)
    }
    test("muted battery episodes cannot backfill on enable") {
        val clock = PreviewPlayback(PreviewScenario.BOTH_CURRENT)
        val muted = DemoInbox().update(DemoPreferences(battery = false), emptyList(), clock, clock, true)
        check(muted.items.isEmpty())
        check(muted.update(DemoPreferences(), emptyList(), clock, clock, true).items.isEmpty())
    }
    test("disabling a category removes old alerts without replay on enable") {
        val clock = PreviewPlayback(PreviewScenario.BOTH_CURRENT).nextSample().nextSample()
        val filtered = notices(DemoPreferences(), 2).update(DemoPreferences(arrivals = false),
            defaultDemoPlaces(), clock, clock, false)
        check(filtered.items.single().type == DemoNoticeType.DEPARTURE)
        check(filtered.update(DemoPreferences(), defaultDemoPlaces(), clock, clock, false) == filtered)
    }
    test("sharing off and unavailable samples discard all alerts") {
        val clock = PreviewPlayback(PreviewScenario.BOTH_CURRENT).nextSample()
        val inbox = notices(DemoPreferences(), 1)
        check(inbox.update(DemoPreferences(sharing = false), defaultDemoPlaces(), clock, clock, true) == DemoInbox())
        for (scenario in listOf(PreviewScenario.PARTNER_PAUSED, PreviewScenario.PARTNER_OFFLINE,
            PreviewScenario.PARTNER_STALE, PreviewScenario.PAIRING_REVOKED)) {
            check(inbox.update(DemoPreferences(), defaultDemoPlaces(), clock, PreviewPlayback(scenario), true) == DemoInbox())
        }
        check(inbox.update(DemoPreferences(), emptyList(), clock, clock.ageOnly().ageOnly(), true) == DemoInbox())
    }
    test("route reset clears previous notifications") {
        val start = PreviewPlayback(PreviewScenario.BOTH_CURRENT)
        check(notices(DemoPreferences(), 1).update(DemoPreferences(), defaultDemoPlaces(),
            start.nextSample(), start, false).items.isEmpty())
    }
    test("paired family cards stop following at stale and vanish at expiry") {
        val map = LabMap()
        map.acknowledged(1, 1000L)
        check(map.readings(90000L).single().canFollow)
        val stale = map.readings(91000L).single()
        check(stale.leaseAgeSeconds == 90L && !stale.canFollow)
        check(map.readings(1000L + LAB_SAMPLE_LEASE_MS).isEmpty())
    }
    test("paired peer age includes time already spent on server") {
        val map = LabMap()
        map.peer(2L, 2000L, 200000L, 180000L, false, false)
        val peer = map.readings(5000L).single()
        check(peer.leaseAgeSeconds == 23L && labPointNumber(peer.marker) == 3)
        map.peer(2L, 5000L, 200000L, 180000L, true, false)
        check(map.readings(5000L).isEmpty())
    }
    test("paired cards clear on invalidation and never infer an absent member") {
        val map = LabMap()
        map.acknowledged(0, 100L)
        map.peer(1L, 100L, 100000L, 100000L, false, false)
        check(map.readings(100L).size == 2)
        map.hidePeer()
        check(map.readings(100L).single().marker.member == PreviewMember.A)
        map.clear()
        check(map.readings(100L).isEmpty())
    }
    fun report(index: Int, sequence: Long): LabReading {
        val map = LabMap()
        map.peer(index.toLong(), 1000, 100000, 100000, false, false, sequence = sequence)
        return map.readings(1000).single()
    }
    test("paired observations create visits and alerts once per crossing") {
        val first = PairedFeed().observe(report(0, 2), true, 1000)
        check(first.alerts.isEmpty() && first.isInside(first.places.first()))
        val next = first.observe(report(1, 3), true, 16000)
        check(next.alerts.single() == DemoNotice(DemoNoticeType.DEPARTURE, 15, "Home"))
        check(next.history.last().visits.single().observedSeconds == 15L)
        check(next.observe(report(1, 3), true, 16500) === next)
        val work = next.observe(report(2, 4), true, 31000)
        check(work.alerts.first() == DemoNotice(DemoNoticeType.ARRIVAL, 30, "Work"))
        check(work.observe(report(2, 5), true, 46000).alerts == work.alerts)
    }
    test("paired sequence gaps and stale baselines cannot infer crossings") {
        val first = PairedFeed().observe(report(0, 2), true, 0)
        val gap = first.observe(report(2, 4), true, 30000)
        check(gap.history.size == 1 && gap.alerts.isEmpty())
        check(gap.observe(report(1, 3), true, 31000).history.isEmpty())
        val old = PairedFeed().observe(report(0, 2).copy(leaseAgeSeconds = 89), true, 0)
        check(old.observe(report(1, 3), true, 2000).alerts.isEmpty())
    }
    test("paired activity clears with pause stale missing or untrusted input") {
        val active = PairedFeed().observe(report(0, 2), true, 0).observe(report(1, 3), true, 15000)
        check(active.observe(report(1, 3), false, 16000) == PairedFeed())
        val valid = report(1, 3)
        for (row in listOf(null, valid.copy(sequence = null), valid.copy(leaseAgeSeconds = 90),
            valid.copy(marker = valid.marker.copy(member = PreviewMember.A)))) {
            check(active.observe(row, true, 16000) == PairedFeed())
        }
    }
    test("paired place edits reset activity and respect radius") {
        val initial = PairedFeed().observe(report(0, 2), true, 0)
        val edited = initial.edit(listOf(DemoPlace("Park", 0, 30)))
        check(!edited.available && edited.history.isEmpty())
        val moved = edited.observe(report(0, 2), true, 0).observe(report(1, 3), true, 15000)
        check(moved.isInside(edited.places.first()) && moved.alerts.isEmpty())
    }
    test("paired alert filters are independent from history") {
        val muted = PairedFeed(prefs = DemoPreferences(departures = false))
            .observe(report(0, 2), true, 0).observe(report(1, 3), true, 15000)
        check(muted.history.size == 2 && muted.alerts.isEmpty())
        val alertsOnly = muted.configure(muted.prefs.copy(history = false)).observe(report(2, 4), true, 30000)
        check(alertsOnly.history.isEmpty() && alertsOnly.alerts.single().detail == "Work")
        check(alertsOnly.configure(alertsOnly.prefs.copy(arrivals = false)).alerts.isEmpty())
    }
    test("paired activity is bounded and clearing cannot replay the last sample") {
        var feed = PairedFeed()
        repeat(36) { feed = feed.observe(report(it % 4, it + 2L), true, it * 15000L) }
        check(feed.history.size == 24 && feed.alerts.size == 12)
        val clear = feed.clearActivity().observe(report(3, 37), true, 530000)
        check(clear.history.isEmpty() && clear.alerts.isEmpty())
    }
    test("clock skew recheck requires the same event and a short monotonic deadline") {
        val first = PairedFeed().observe(report(0, 2), true, 1000)
        val pending = RecheckFeed(first, 3, 16000)
        check(pending.resume(4, 16000, 17000) == null)
        check(pending.resume(3, 15999, 17000) == null)
        check(pending.resume(3, 16000, 20000) == null)
        val confirmed = checkNotNull(pending.resume(3, 16000, 17000))
        check(confirmed.observe(report(1, 3), true, 17000).alerts.single().detail == "Home")
    }
}
