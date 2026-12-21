package family.tracker.lab

import androidx.activity.ComponentActivity
import android.content.Intent
import android.view.View
import androidx.compose.ui.platform.ComposeView
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.MaterialTheme
import family.tracker.core.LabMap
import family.tracker.core.PairedFeed
import family.tracker.core.GeoMarker
import family.tracker.core.PreviewMember
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.widget.*
import family.tracker.core.SyntheticShareGate
import family.tracker.core.SyntheticCadence
import family.tracker.core.LabReportSchedule
import family.tracker.core.nextSyntheticSlot
import family.tracker.core.labListenerExpired
import family.tracker.core.labListenerTickDelay
import family.tracker.core.labRecheckDelay
import java.time.Instant
import family.tracker.core.LAB_LISTENER_RETRY_MS
import family.tracker.core.LAB_LISTENER_START_LIMIT
import family.tracker.core.labCanStartListener
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.FirebaseFirestoreException
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicBoolean

/** Foreground synthetic lab only. No location permissions or sensors. */
class LabActivity : ComponentActivity() {
    private val sdkDelegate = lazy { LabSdk.get(applicationContext) }
    private val sdk by sdkDelegate
    private val client by lazy { LabClient(sdk) }
    private fun captureClock(): family.tracker.core.SyntheticCaptureClock? {
        val boot = android.provider.Settings.Global.getInt(
            contentResolver, android.provider.Settings.Global.BOOT_COUNT, -1
        )
        return if (boot < 0) null else family.tracker.core.SyntheticCaptureClock(boot, SystemClock.elapsedRealtime())
    }
    private val receiptTrial by lazy { ReceiptTrial(filesDir, client, ::captureClock) }
    private val receiptMarkers = mutableStateOf(emptyList<GeoMarker>())
    private var receiptRefresh: Runnable? = null
    private val worker = LabSdk.worker
    private val main = Handler(Looper.getMainLooper())
    private val receiptPeer = PeerReceiptView(main, ::renderRegional)
    private fun confirmedReceipts() = receiptMarkers.value + receiptPeer.markers
    private val gate = SyntheticShareGate()
    private val visible = AtomicBoolean(false)
    private var busy = false // UI thread only
    @Volatile private var destroyed = false
    private var pauseQueued = false
    private var account: Account? = null // worker-owned
    private var group: Group? = null
    private var sequenceSlot = 0
    private var schedule: LabReportSchedule? = null
    private var cadence = SyntheticCadence.WALKING
    private var published = 0
    private var groupListener: ListenerRegistration? = null
    private var peerListener: ListenerRegistration? = null
    private var groupEpoch = 0L
    private var peerEpoch = 0L
    private var peerRevision = 0L
    private var groupConfirmed = false
    private var nextRetryAt = Long.MAX_VALUE
    private var listenerStarts = 0L
    @Volatile private var nextTickAt = Long.MAX_VALUE
    private val map = LabMap() // main thread only
    private val familyRows = mutableStateOf(emptyList<family.tracker.core.LabReading>())
    private val localSharing = mutableStateOf(false)
    private var recheckFeed: family.tracker.core.RecheckFeed? = null
    private val peerFeed = mutableStateOf(PairedFeed())
    private lateinit var activitySummary: TextView
    private lateinit var familyStatus: TextView
    private lateinit var regionalHost: LinearLayout
    private lateinit var regionalButton: Button
    private var regionalMap: LiveRegionalMap? = null
    private val regionalSelection = RegionalSelection()
    private lateinit var receiptRegionalButton: Button
    private val viewGeneration = AtomicLong(0)
    private lateinit var email: EditText
    private lateinit var password: EditText
    private lateinit var peer: EditText
    private lateinit var groupId: EditText
    private lateinit var summary: TextView
    private val streetPreviews = mutableListOf<Button>()
    private lateinit var result: TextView

    private lateinit var root: LinearLayout
    private val actions = mutableListOf<Button>()
    private var supported = false
    private fun emulator() = Build.FINGERPRINT.startsWith("generic") || Build.FINGERPRINT.startsWith("unknown") ||
        Build.MODEL.contains("sdk_gphone") || Build.MODEL.contains("Emulator") ||
        (Build.HARDWARE == "ranchu" && Build.PRODUCT == "sdk_phone64_x86_64" &&
            Build.MODEL == "Android SDK built for x86_64")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supported = emulator()
        root = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(32,56,32,48) }
        setContentView(ScrollView(this).apply { addView(root) })
        label("Family Tracker — SYNTHETIC LAB",22f)
        label("Development Android emulator only. Never enter real credentials. No GPS access or real location data. Two-minute server lease; pause is confirmed only when acknowledged. SDK auth refreshes tokens; four-hour test session cap. Synthetic credentials only.")
        if(!supported) { label("Unsupported device: use an Android emulator. No connection attempted."); return }
        Button(this).apply {
            text = "Offline synthetic sign-in and provisioning"
            setOnClickListener {
                requestPause()
                startActivity(Intent(this@LabActivity, SyntheticIdentityActivity::class.java))
            }
            root.addView(this)
        }

        action("Open connected synthetic gateway") {
            requestPause()
            startActivity(Intent(this, InteractiveGatewayActivity::class.java))
        }
        for (archive in listOf(null) + RegionalArchive.entries) {
            Button(this).apply {
                setText(archive?.button ?: R.string.street_open)
                setOnClickListener {
                    startActivity(Intent(this@LabActivity, StreetPreviewActivity::class.java)
                        .putExtra(StreetPreviewActivity.REGIONAL, archive?.name))
                }
                streetPreviews.add(this)
                actions.add(this)
                root.addView(this)
            }
        }
        email=field("Synthetic email @example.test")
        password=field("Synthetic password, 12+ characters").apply { inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        action("Create test account") { auth(true) }; action("Sign in to test account") { auth(false) }
        summary=label("Signed out")
        peer=field("Peer account UID")
        action("Create pairing invitation") { val p=peer.text.toString().trim(); submit { check(!gate.isEnabled()); detachAll(); group=null; val a=requireAccount(); val id=client.invite(a,p); group=client.group(a,id); id } }
        groupId=field("Invitation / group ID")
        action("Open group") { val id=groupId.text.toString().trim(); submit { check(!gate.isEnabled()); detachAll(); group=null; group=client.group(requireAccount(),id); "Group loaded" } }
        action("Accept invitation") { submit { val a=requireAccount(); val g=requireGroup(); client.status(a,g.id,"active"); group=client.group(a,g.id); "Invitation accepted" } }
        action("Revoke pairing") { gate.stop(); invalidateDisplay(); submit {
            detachAll()
            val a = requireAccount()
            val g = requireGroup()
            val localReceiptCleared = runCatching { receiptTrial.revokeLocal(a, g) }.isSuccess
            client.status(a, g.id, "revoked")
            group = client.group(a, g.id)
            if (localReceiptCleared) group?.takeIf { it.status == "revoked" }?.let {
                runCatching { receiptTrial.revoke(a, it) { false } }
            }
            if (localReceiptCleared) "Revoked on server" else "Revoked on server. Local receipt storage unavailable"
        } }
        label("Synthetic report cadence: 60s then 75s still, ${SyntheticCadence.WALKING.seconds}s walking, ${SyntheticCadence.DRIVING.seconds}s driving. Foreground test only.")
        action("Stationary · 60–75 sec") { submit { cadence=SyntheticCadence.STILL; "Stationary cadence" } }
        action("Walking · ${SyntheticCadence.WALKING.seconds} sec") { submit { cadence=SyntheticCadence.WALKING; "Walking cadence" } }
        action("Driving · ${SyntheticCadence.DRIVING.seconds} sec") { submit { cadence=SyntheticCadence.DRIVING; "Driving cadence" } }
        action("Enable synthetic sharing") {
            if (gate.isEnabled()) { result.text="Already sharing"; return@action }
            val ticket=gate.beginEnable()
            submit {
                check(visible.get()); val a=requireAccount(); val g=requireGroup(); if (g.status != "active" || !groupConfirmed) return@submit "Wait for confirmed sharing authorization before enabling."
                client.publish(a,g.id,true,-1,client.share(a,g.id,a.uid))
                if(!visible.get() || !gate.confirmEnable(ticket)) { pauseServer(); "Enable canceled" }
                else { schedule=LabReportSchedule(SystemClock.elapsedRealtime()); sequenceSlot=0; "Synthetic sharing enabled" }
            }
        }
        Button(this).apply { text="Pause synthetic sharing"; setOnClickListener { requestPause() }; root.addView(this) }
        activitySummary = label(peerFeed.value.summary).apply { isSaveEnabled = false }
        familyStatus = label("Waiting for confirmed samples").apply { isSaveEnabled = false }
        root.addView(ComposeView(this).apply {
            isSaveEnabled = false
            setContent {
                MaterialTheme {
                    androidx.compose.foundation.layout.Column {
                        PairedFamilyMap(familyRows.value, localSharing.value, ::requestPause)
                        PeerActivityPanel(peerFeed.value) { change ->
                            recheckFeed = null
                            peerFeed.value = change(peerFeed.value)
                            activitySummary.text = peerFeed.value.summary
                        }
                    }
                }
            }
        })
        action("Sign out") { gate.stop(); invalidateDisplay(); submit {
            detachAll()
            val receipt = runCatching { revokeCurrentReceipt() }.getOrDefault("Receipt storage unavailable")
            val outcome = try { pauseServer() } catch (_: Exception) { "Pause not confirmed; lease expires" }
            clearIdentity()
            published = 0
            "$outcome; $receipt; signed out"
        } }
        label("Synthetic receipt map · manual requests and fictional answers")
        action("Start receipt session") { receiptCommand(true) { a, g, allowed -> receiptTrial.begin(a, g, allowed) } }
        action("Request peer sample") {
            val nonce = receiptPeer.begin()
            receiptCommand(true, clearSender = false) { a, g, allowed ->
                client.challengePeer(a, g, nonce, allowed)
                "Peer sample requested. Ask the other emulator to queue and send its answer"
            }
        }
        action("Queue peer answer") {
            receiptCommand(true) { a, g, allowed ->
                receiptTrial.queue(a, g) { client.pendingChallenge(a, g, allowed) }
            }
        }
        action("Show peer answer") {
            val request = receiptPeer.nonce
            receiptCommand(true, clearSender = false) { a, g, allowed ->
                if (request == null) return@receiptCommand "Request a fresh peer sample first"
                val publisher = g.peer(a.uid)
                val expected = try {
                    client.proof(a, g.id, publisher, request, allowed).also { check(reserveListener()) }
                } catch (_: Exception) {
                    main.post { if (receiptPeer.nonce == request) receiptPeer.clear() }
                    return@receiptCommand "No verified peer answer. Request a new sample before trying again"
                }
                main.post { receiptPeer.watch(sdk.db, g.id, publisher, request, expected, allowed) }
                "Checking the peer receipt against the server"
            }
        }
        action("Queue synthetic report") { receiptCommand(false) { a, g, _ -> receiptTrial.queue(a, g) } }
        action("Send and simulate lost acknowledgment") {
            sendReceipt(true)
        }
        action("Send or retry queued report") {
            sendReceipt(false)
        }
        action("Revoke receipt session") {
            receiptCommand(false) { a, g, allowed -> receiptTrial.revoke(a, g, allowed) }
        }
        root.addView(ComposeView(this).apply {
            isSaveEnabled = false
            setContent { MaterialTheme { LabMapPanel(confirmedReceipts(), receipt = true) } }
        })
        receiptRegionalButton = Button(this).apply {
            setText(R.string.receipt_regional_open)
            setOnClickListener { toggleRegionalMap(RegionalSource.RECEIPTS) }
            root.addView(this)
        }
        regionalButton = Button(this).apply {
            setText(R.string.live_regional_open)
            setOnClickListener { toggleRegionalMap(RegionalSource.LIVE) }
            root.addView(this)
        }
        regionalHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(regionalHost)
        result=label("No network calls until you sign in.")
        // Disable Android view-state persistence for synthetic credentials and account/group text.
        root.isSaveEnabled=false
        window.setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE, android.view.WindowManager.LayoutParams.FLAG_SECURE)
    }
    private fun label(text: String, size: Float=16f): TextView = TextView(this).apply { this.text=text; textSize=size; setPadding(0,10,0,10); root.addView(this) }
    private fun field(hint: String): EditText = EditText(this).apply { this.hint=hint; setSingleLine(true); isSaveEnabled=false; root.addView(this) }
    private fun action(text: String, block: () -> Unit) { Button(this).apply { this.text=text; setOnClickListener { block() }; actions.add(this); root.addView(this) } }
    private fun auth(register: Boolean) {
        val e=email.text.toString().trim(); val p=password.text.toString(); password.text.clear()
        submit { check(account==null); account=client.authenticate(e,p,register); listenerStarts=0; "Authenticated" }
    }
    private fun requireAccount() = checkNotNull(account) { "Sign in first" }
    private fun revokeCurrentReceipt(): String {
        val a = account ?: return "No receipt session"
        val g = group ?: return "No receipt session"
        return receiptTrial.revoke(a, g) { visible.get() && !destroyed }
    }

    private fun clearReceiptMap() {
        receiptRefresh?.let { main.removeCallbacks(it) }
        receiptRefresh = null
        receiptMarkers.value = emptyList()
        renderRegional()
    }

    private fun sendReceipt(simulateLoss: Boolean) {
        receiptCommand(true) { a, g, allowed ->
            receiptTrial.send(a, g, simulateLoss, allowed) { marker, session, captured ->
                // Transfer the confirmed marker from the serialized worker to the UI once.
                main.post {
                    if (!allowed()) return@post
                    clearReceiptMap()
                    receiptRefresh = object : Runnable {
                        override fun run() {
                            if (receiptRefresh !== this) return
                            val now = runCatching { captureClock() }.getOrNull()
                            val points = marker.markers(session.takeIf { allowed() }, now)
                            if (points.isEmpty() || now == null) {
                                clearReceiptMap()
                                return
                            }
                            receiptMarkers.value = points
                            renderRegional()
                            val remaining = family.tracker.core.LAB_SAMPLE_LEASE_MS - (now.elapsedMs - captured)
                            main.postDelayed(this, minOf(1000L, remaining))
                        }
                    }
                    receiptRefresh?.run()
                }
            }
        }
    }

    private fun receiptCommand(
        requireConfirmedGroup: Boolean,
        clearSender: Boolean = true,
        operation: (Account, Group, () -> Boolean) -> String
    ) {
        if (clearSender) clearReceiptMap()
        val generation = viewGeneration.get()
        val allowed = {
            visible.get() && !destroyed && generation == viewGeneration.get()
        }
        submit {
            try {
                check(allowed())
                val a = requireAccount()
                val g = requireGroup()
                if (requireConfirmedGroup && (!groupConfirmed || g.status != "active")) {
                    return@submit "No confirmed active pairing. Reconnect and check the pairing before retrying."
                }
                operation(a, g, allowed)
            } catch (_: ReceiptAccessDenied) {
                "Receipt access denied. The session may have expired or access may have changed. " +
                    "Check the pairing. If still active, tap Revoke receipt session, then use a new pairing."
            } catch (_: Exception) {
                "Receipt action unavailable. Check your connection and pairing before retrying."
            }
        }
    }
    private fun clearIdentity() {
        gate.stop(); detachAll(); account=null; group=null; schedule=null
        if(sdkDelegate.isInitialized()) sdk.signOut()
    }
    private fun expireSessionIfNeeded(): Boolean {
        val a=account ?: return false
        if (!labListenerExpired(SystemClock.elapsedRealtime(),a.authenticatedAt)) return false
        gate.stop()
        runCatching { revokeCurrentReceipt() }
        try { pauseServer() } catch(_:Exception) { /* server lease remains the fallback */ }
        clearIdentity()
        return true
    }
    private fun scheduleNext() {
        val a=account
        val now=SystemClock.elapsedRealtime()
        nextTickAt=if(a==null || !visible.get()) Long.MAX_VALUE else now +
            labListenerTickDelay(now,a.authenticatedAt,nextRetryAt,gate.isEnabled() && groupConfirmed,schedule?.acknowledgedAt,cadence,schedule)
    }
    private fun requireGroup() = checkNotNull(group) { "Open a group first" }
    /** Names only the failure kind, never response bodies or identifiers. */
    private fun pauseFailure(e: Exception) = (e as? LabError)?.let { "HTTP ${it.status}" } ?: e.javaClass.simpleName.ifEmpty { "error" }
    private fun pauseServer(): String {
        gate.stop()
        val a=account ?: return "Local sharing stopped"
        val g=group ?: return "Local sharing stopped"
        if(g.status!="active") return "Local sharing stopped; group not active"
        val current=client.share(a,g.id,a.uid)
        if(current?.enabled==true) try { client.publish(a,g.id,false,-1,current) } catch(e: Exception) {
            // An ambiguous reply (e.g. emulator CANCELLED) may follow an applied write; only a
            // server read showing our newer disabled record confirms the pause.
            val after=runCatching { client.share(a,g.id,a.uid) }.getOrNull()
            if(after==null || after.enabled || after.seq<=current.seq) throw e
            return "Sharing paused on server (confirmed by read after ${pauseFailure(e)})"
        }
        return "Sharing paused on server"
    }
    private fun invalidateDisplay() {
        viewGeneration.incrementAndGet()
        // Cancel pending archive loads before clearing either marker stream.
        closeRegionalMap()
        receiptPeer.clear()
        clearReceiptMap()
        recheckFeed = null
        map.clear()
        renderMap()
    }
    private fun reserveListener(): Boolean {
        if(!labCanStartListener(listenerStarts)) { nextRetryAt=Long.MAX_VALUE; return false }
        listenerStarts++
        return true
    }
    private fun renderMap() {
        val sharing = gate.isEnabled()
        val tick = SystemClock.elapsedRealtime()
        if (!sharing || recheckFeed?.expired(tick) == true) recheckFeed = null
        val rows = map.readings(tick).filter { sharing || it.marker.member != PreviewMember.A }
        peerFeed.value = peerFeed.value.observe(rows.firstOrNull { it.marker.member == PreviewMember.B }, sharing, tick)
        if (::activitySummary.isInitialized && activitySummary.text != peerFeed.value.summary)
            activitySummary.text = peerFeed.value.summary
        familyRows.value = rows
        localSharing.value = sharing
        if (::familyStatus.isInitialized) {
            val summary = PreviewMember.entries.joinToString(" · ", prefix = "Live demo: ") { person ->
                val marker = rows.firstOrNull { it.marker.member == person }?.marker
                if (marker == null) "$person hidden" else "$person point ${family.tracker.core.labPointNumber(marker)}"
            }
            if (familyStatus.text != summary) familyStatus.text = summary
        }
        renderRegional()
    }
    private fun renderRegional() {
        regionalMap?.show(when (regionalSelection.source) {
            RegionalSource.RECEIPTS -> confirmedReceipts()
            RegionalSource.LIVE -> familyRows.value.map { it.marker }
            null -> emptyList()
        })
    }
    private fun closeRegionalMap() {
        regionalSelection.close()
        regionalMap?.close()
        regionalMap = null
        regionalHost.removeAllViews()
        regionalButton.setText(R.string.live_regional_open)
        receiptRegionalButton.setText(R.string.receipt_regional_open)
    }

    private fun toggleRegionalMap(source: RegionalSource) {
        val closing = regionalSelection.source == source
        closeRegionalMap()
        if (closing) return
        val request = regionalSelection.open(source)
        if (source == RegionalSource.RECEIPTS) receiptRegionalButton.setText(R.string.receipt_regional_close)
        else regionalButton.setText(R.string.live_regional_close)
        regionalHost.addView(TextView(this).apply { setText(R.string.live_regional_loading) })
        val archive = RegionalArchive.ALEXANDRIA_15
        val file = java.io.File(filesDir, archive.fileName)
        worker.execute {
            val region = runCatching { archive.verify(file) }.getOrNull()
            main.post {
                if (destroyed || !visible.get() || !regionalSelection.accepts(request)) return@post
                regionalHost.removeAllViews()
                if (region == null) {
                    regionalHost.addView(TextView(this).apply { setText(R.string.live_regional_missing) })
                    return@post
                }
                regionalHost.addView(TextView(this).apply {
                    val credit = if (source == RegionalSource.RECEIPTS) R.string.receipt_regional_credit
                        else R.string.live_regional_credit
                    text = getString(credit, getString(R.string.monaco_credit))
                })
                val view = LiveRegionalMap(this, archive, region) {
                    if (regionalSelection.accepts(request)) {
                        closeRegionalMap()
                        result.setText(R.string.street_unavailable)
                    }
                }
                regionalMap = view
                regionalHost.addView(view, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (300 * resources.displayMetrics.density).toInt()
                ))
                renderRegional()
            }
        }
    }
    private fun clearPeer(all: Boolean = false) {
        val generation=viewGeneration.get()
        main.post {
            if (!destroyed && generation == viewGeneration.get()) {
                recheckFeed = null
                if (all) {
                    receiptPeer.clear()
                    clearReceiptMap()
                    map.clear()
                } else map.hidePeer()
                renderMap()
            }
        }
    }
    private fun detachPeer(all: Boolean = false) {
        peerEpoch++; peerListener?.remove(); peerListener=null; clearPeer(all)
    }
    private fun detachAll() {
        groupEpoch++; groupListener?.remove(); groupListener=null; detachPeer(all = true)
        groupConfirmed=false; nextRetryAt=Long.MAX_VALUE
    }
    private val checkpoint by lazy {
        family.tracker.core.LabReplayCheckpoint(java.io.File(noBackupFilesDir, "lab-peer-sequence"))
    }

    private fun displayPeer(source: Pair<String, String>, slot: Long?, serverTime: Long?, cached: Boolean, pending: Boolean,
                            firstSeen: Long, sequence: Long?, motion: String?, rechecked: Boolean = false) {
        val received = SystemClock.elapsedRealtime()
        val wall = System.currentTimeMillis()
        val generation = viewGeneration.get()
        // This callback runs on the serialized SDK worker, never on the UI thread.
        val prior = if (sequence != null && slot != null && slot in 0L..3L &&
            firstSeen <= received && received - firstSeen < family.tracker.core.LAB_SAMPLE_LEASE_MS &&
            family.tracker.core.labSampleRemainingMs(wall, serverTime, cached, pending) > 0) {
            try { checkpoint.record(source, sequence) } catch (_: Exception) {
                clearPeer()
                return
            }
        } else 0L
        main.post {
            if (!destroyed && visible.get() && generation == viewGeneration.get()) {
                val saved = recheckFeed
                recheckFeed = null
                if (rechecked && gate.isEnabled()) {
                    saved?.resume(sequence, firstSeen, SystemClock.elapsedRealtime())?.let { peerFeed.value = it }
                }
                map.peer(slot, received, wall, serverTime, cached, pending, firstSeen, sequence, motion, source, prior)
                renderMap()
            }
        }
    }
    private fun attachPeer() {
        val a=account ?: return
        val g=group ?: return
        if(!visible.get() || destroyed || !groupConfirmed || g.status!="active" || peerListener!=null) return
        if(!reserveListener()) return
        val source = g.id to g.peer(a.uid)
        val epoch=++peerEpoch
        val view=viewGeneration.get()
        peerListener=sdk.db.document("groups/${g.id}/testShares/${g.peer(a.uid)}")
            .addSnapshotListener(worker, MetadataChanges.INCLUDE) { doc,error ->
                if(epoch!=peerEpoch || view!=viewGeneration.get() || destroyed || !visible.get() || !groupConfirmed) return@addSnapshotListener
                val revision = ++peerRevision
                if(error!=null) {
                    detachPeer(all = error.code != FirebaseFirestoreException.Code.PERMISSION_DENIED)
                    // A peer without a readable sample receives PERMISSION_DENIED under the existing rules.
                    // Reattach no sooner than 30s; do not broaden rules merely to permit listeners.
                    if(error.code!=FirebaseFirestoreException.Code.PERMISSION_DENIED) gate.stop()
                    nextRetryAt=SystemClock.elapsedRealtime()+LAB_LISTENER_RETRY_MS
                } else if(doc!=null && doc.exists() && doc.getBoolean("enabled")==true) {
                    val stamp = doc.getTimestamp("updatedAt")?.toDate()?.time
                    val cached = doc.metadata.isFromCache
                    val pending = doc.metadata.hasPendingWrites()
                    val slot = doc.getLong("slot")
                    val motion = doc.get("motion") as? String
                    val sequence = doc.getLong("seq")
                    val seen = SystemClock.elapsedRealtime()
                    val delay = labRecheckDelay(System.currentTimeMillis(), stamp, cached, pending)
                    if (delay == null) {
                        displayPeer(source, slot, stamp, cached, pending, seen, sequence, motion)
                    } else {
                        main.post {
                            if (!destroyed && visible.get() && view == viewGeneration.get()) {
                                // Hide the panel now. Keep only a short-lived, non-rendered
                                // reference to the preceding confirmed observations.
                                recheckFeed = if (sequence != null && gate.isEnabled() && peerFeed.value.available)
                                    family.tracker.core.RecheckFeed(peerFeed.value, sequence, seen) else null
                                map.hidePeer()
                                renderMap()
                            }
                        }
                        // AVD clocks can trail the host. Never render a future snapshot or
                        // extend its lease. Re-read once, only while this event is current.
                        main.postDelayed({
                            worker.execute recheck@{
                                fun current() = revision == peerRevision && epoch == peerEpoch &&
                                    view == viewGeneration.get() && !destroyed && visible.get() &&
                                    groupConfirmed && !labListenerExpired(SystemClock.elapsedRealtime(), a.authenticatedAt)
                                if (!current()) return@recheck
                                val share = try { client.share(a, g.id, g.peer(a.uid)) } catch (_: Exception) { null }
                                if (current() && share?.enabled == true && share.slot.toLong() == slot && share.seq.toLong() == sequence && share.motion == motion &&
                                    runCatching { Instant.parse(share.updatedAt).toEpochMilli() }.getOrNull() == stamp) {
                                    displayPeer(source, slot, stamp, false, false, seen, share.seq.toLong(), motion, rechecked = true)
                                } else if (current()) clearPeer()
                            }
                        }, delay)
                    }
                } else clearPeer()
                scheduleNext()
            }
    }
    private fun attachGroup() {
        val a=account ?: return
        val g=group ?: return
        if(!visible.get() || destroyed || groupListener!=null || g.status=="revoked") return
        if(!reserveListener()) return
        val epoch=++groupEpoch
        val view=viewGeneration.get()
        groupListener=sdk.db.document("groups/${g.id}")
            .addSnapshotListener(worker, MetadataChanges.INCLUDE) { doc,error ->
                if(epoch!=groupEpoch || view!=viewGeneration.get() || destroyed || !visible.get()) return@addSnapshotListener
                if(error!=null) {
                    gate.stop(); detachAll(); nextRetryAt=SystemClock.elapsedRealtime()+LAB_LISTENER_RETRY_MS
                } else if(doc==null || !doc.exists() || doc.metadata.isFromCache || doc.metadata.hasPendingWrites()) {
                    // Never treat a cache-only group snapshot as current authorization.
                    gate.stop(); groupConfirmed=false; detachPeer(all = true)
                } else {
                    val owner=doc.getString("ownerUid"); val guest=doc.getString("inviteeUid"); val status=doc.getString("status")
                    if(owner!=g.owner || guest!=g.guest || a.uid !in listOf(owner,guest) || status !in listOf("pending","active","revoked")) {
                        gate.stop(); detachAll()
                    } else {
                        group=g.copy(status=checkNotNull(status)); groupConfirmed = status == "active"
                        if(status=="active") { nextRetryAt=Long.MAX_VALUE; attachPeer() }
                        else {
                            gate.stop()
                            detachPeer(all = true)
                            if (status == "revoked") {
                                runCatching { receiptTrial.revoke(a, g.copy(status = "revoked")) { false } }
                                detachAll()
                            }
                        }
                    }
                }
                scheduleNext()
                val text=snapshot(); val generation=viewGeneration.get()
                main.post { if(!destroyed && visible.get() && generation==viewGeneration.get()) summary.text=text }
            }
    }
    private fun snapshot(): String {
        val a = account
        val g = group
        val notice = if (a == null || g == null) null else runCatching {
            receiptTrial.pendingNotice(a, g)
        }.getOrElse { "Unable to verify local receipt status." }
        return "Account: ${account?.uid ?: "signed out"}\nGroup: ${group?.id ?: "none"}\nPairing: ${group?.status ?: "none"}\nSharing authorization: ${if (groupConfirmed && g?.status == "active") "confirmed" else "unconfirmed"}\nLocal test sharing: ${if(gate.isEnabled()) "enabled" else "off"} · reports: $published\nHTTP read attempts: ${if(sdkDelegate.isInitialized()) client.readAttempts else 0} · commit attempts: ${if(sdkDelegate.isInitialized()) client.commitAttempts else 0} · listener starts: $listenerStarts/$LAB_LISTENER_START_LIMIT (not billed totals; sign in again if exhausted)" +
            (notice?.let { "\n$it" } ?: "")
    }
    private fun requestPause() {
        gate.stop()
        if(pauseQueued || destroyed || !supported) return
        pauseQueued=true; busy=true; actions.forEach { it.isEnabled=false }
        result.text="Local reports stopped; requesting server pause."
        invalidateDisplay()
        worker.execute {
            detachAll()
            val receipt = runCatching { revokeCurrentReceipt() }.getOrDefault("Receipt storage unavailable")
            val message=try { pauseServer() } catch(e:Exception) { "Local reports stopped. Server pause unconfirmed (${pauseFailure(e)}); last sample lease expires." }
            attachGroup(); scheduleNext()
            val text=snapshot()
            main.post { if(!destroyed) {
                summary.text = text
                result.text = getString(R.string.lab_pause_result, message, receipt)
                pauseQueued = false
                busy = false
                actions.forEach { it.isEnabled = true }
            } }
        }
    }
    private fun finishOperation() { if(!pauseQueued) { busy=false; actions.forEach { it.isEnabled=true } } }
    private fun submit(operation: () -> String) {
        if(busy || destroyed || !supported) return
        busy=true; actions.forEach { it.isEnabled=false }
        worker.execute {
            val oldAccount=account?.uid; val oldGroup=group?.id
            var message: String
            try { if(expireSessionIfNeeded()) message="Test session expired; sign in again" else message=operation() } catch(e:Exception) {
                val wasSharing=gate.stop()
                if (wasSharing) clearPeer(all = true)
                val paused=if(wasSharing) try { pauseServer(); true } catch(_:Exception) { false } else false
                message="Request rejected or unavailable${if(e is LabError) " (HTTP ${e.status})" else ""}. No update queued. ${if(paused) "Server pause confirmed." else "Check account/group; lease may expire in 2 min."}"
            }
            if(oldAccount!=account?.uid || oldGroup!=group?.id || group?.status=="revoked") detachAll()
            if(visible.get() && !destroyed) { attachGroup(); if(groupConfirmed && peerListener==null && nextRetryAt==Long.MAX_VALUE) attachPeer() }
            scheduleNext()
            val text=snapshot(); val id=group?.id
            val signedOut = account == null
            main.post { if(!destroyed) {
                streetPreviews.forEach { it.visibility = if (signedOut) View.VISIBLE else View.GONE }
                summary.text=text; if(id!=null) groupId.setText(id); if(!pauseQueued) result.text=message; finishOperation()
            } }
        }
    }
    private val ticker=object: Runnable {
        override fun run() {
            if(!visible.get() || destroyed || !supported) return
            val now=SystemClock.elapsedRealtime()
            renderMap()
            if(!busy && now>=nextTickAt) {
                busy=true; actions.forEach { it.isEnabled=false }
                worker.execute {
                    var message: String?=null
                    try {
                        if(expireSessionIfNeeded()) message="Test session expired; sign in again"
                        else if(visible.get() && account!=null) {
                            if(SystemClock.elapsedRealtime()>=nextRetryAt) {
                                nextRetryAt=Long.MAX_VALUE
                                attachGroup(); attachPeer()
                            }
                            val plan = schedule
                            val tick = SystemClock.elapsedRealtime()
                            if (groupConfirmed && gate.isEnabled() && plan != null &&
                                plan.delayMs(tick, cadence) == 0L) {
                                check(!plan.expired(tick))
                                val a=requireAccount(); val g=requireGroup()
                                val previous=client.share(a,g.id,a.uid)
                                if(visible.get() && gate.isEnabled()) {
                                    check(previous?.enabled==true)
                                    val sent = SystemClock.elapsedRealtime()
                                    check(!plan.expired(sent))
                                    val slot = sequenceSlot
                                    val generation = viewGeneration.get()
                                    val motion = when (cadence) {
                                        SyntheticCadence.STILL -> "STILL"
                                        SyntheticCadence.WALKING -> "WALKING"
                                        SyntheticCadence.DRIVING -> "DRIVING"
                                        else -> null
                                    }
                                    client.publish(a,g.id,true,slot,previous,motion) { visible.get() && !destroyed && gate.isEnabled() }
                                    main.post {
                                        if (!destroyed && visible.get() && gate.isEnabled() && generation == viewGeneration.get()) {
                                            map.acknowledged(slot, sent)
                                            renderMap()
                                        }
                                    }
                                    published++; sequenceSlot=nextSyntheticSlot(sequenceSlot,cadence)
                                    schedule = plan.acknowledged(SystemClock.elapsedRealtime(), cadence)
                                    message="Synthetic report acknowledged"
                                }
                            }
                        }
                    } catch(e:Exception) {
                        val wasSharing=gate.stop()
                        val paused=if(wasSharing) try { pauseServer(); true } catch(_:Exception) { false } else false
                        if(e is LabError && e.status==401) clearIdentity()
                        clearPeer(all = true)
                        message="Request failed; no publication retry. ${if(paused) "Server pause confirmed." else "Remote lease may remain for up to 2 min."}"
                    }
                    scheduleNext()
                    val text=snapshot()
                    main.post { if(!destroyed) { summary.text=text; if(!pauseQueued && message!=null) result.text=message; finishOperation() } }
                }
            }
            main.postDelayed(this,1000)
        }
    }
    override fun onStart() {
        super.onStart()
        if(supported) {
            visible.set(true)
            worker.execute {
                val expired=expireSessionIfNeeded(); attachGroup(); scheduleNext()
                val text=snapshot()
                main.post { if(!destroyed && visible.get()) { summary.text=text; if(expired) result.text="Test session expired; sign in again" } }
            }
            main.postDelayed(ticker,1000)
        }
    }
    override fun onStop() {
        visible.set(false); gate.stop(); main.removeCallbacks(ticker)
        if(supported) {
            invalidateDisplay()
            worker.execute { detachAll(); try { pauseServer() } catch(_:Exception) { /* no retry; server lease expires */ }; scheduleNext() }
        }
        super.onStop()
    }
    override fun onDestroy() {
        destroyed=true
        if(supported) worker.execute { clearIdentity() }
        super.onDestroy()
    }
}
