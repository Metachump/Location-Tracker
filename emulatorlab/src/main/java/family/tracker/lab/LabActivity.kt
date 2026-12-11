package family.tracker.lab

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.widget.*
import family.tracker.core.SyntheticShareGate
import family.tracker.core.SyntheticCadence
import family.tracker.core.syntheticReportDue
import family.tracker.core.nextSyntheticSlot
import family.tracker.core.labSessionExpired
import family.tracker.core.labNextTickDelayMs
import family.tracker.core.labPeerDisplayFresh
import family.tracker.core.LAB_PUBLICATION_FLOOR_MS
import family.tracker.core.LAB_SESSION_LIMIT_MS
import family.tracker.core.labReadBackoffMs
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Foreground synthetic lab only. No location permissions, sensors, saved tokens or durable queue. */
class LabActivity : Activity() {
    private val client = LabClient()
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val gate = SyntheticShareGate()
    private val visible = AtomicBoolean(false)
    private var busy = false // UI thread only
    private var destroyed = false
    private var pauseQueued = false
    private var account: Account? = null // worker-owned
    private var group: Group? = null
    private var sequenceSlot = 0
    private var lastSend: Long? = null
    private var cadence = SyntheticCadence.WALKING
    private var published = 0
    private var lastPeerSlot: Int? = null // worker-owned
    private var lastPeerChange: Long? = null
    private var readFailures = 0
    @Volatile private var nextTickAt = Long.MAX_VALUE
    private var peerCheckedAt: Long? = null // UI thread only
    private var viewGeneration = 0L // UI thread only; invalidates late display callbacks
    private lateinit var email: EditText
    private lateinit var password: EditText
    private lateinit var peer: EditText
    private lateinit var groupId: EditText
    private lateinit var summary: TextView
    private lateinit var result: TextView
    private lateinit var partner: TextView
    private lateinit var root: LinearLayout
    private val actions = mutableListOf<Button>()
    private var supported = false
    private fun emulator() = Build.FINGERPRINT.startsWith("generic") || Build.FINGERPRINT.startsWith("unknown") || Build.MODEL.contains("sdk_gphone") || Build.MODEL.contains("Emulator")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supported = emulator()
        root = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(32,56,32,48) }
        setContentView(ScrollView(this).apply { addView(root) })
        label("Family Tracker — SYNTHETIC LAB",22f)
        label("Development Android emulator only. Never enter real credentials. No GPS access or real location data. Two-minute server lease; pause is confirmed only when acknowledged. Test sign-in expires locally after 55 minutes.")
        if(!supported) { label("Unsupported device: use an Android emulator. No connection attempted."); return }
        email=field("Synthetic email @example.test")
        password=field("Synthetic password, 12+ characters").apply { inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        action("Create test account") { auth(true) }; action("Sign in to test account") { auth(false) }
        summary=label("Signed out")
        peer=field("Peer account UID")
        action("Create pairing invitation") { val p=peer.text.toString().trim(); submit { check(!gate.isEnabled()); val a=requireAccount(); val id=client.invite(a,p); group=client.group(a,id); id } }
        groupId=field("Invitation / group ID")
        action("Open group") { val id=groupId.text.toString().trim(); submit { check(!gate.isEnabled()); group=client.group(requireAccount(),id); "Group loaded" } }
        action("Accept invitation") { submit { val a=requireAccount(); val g=requireGroup(); client.status(a,g.id,"active"); group=client.group(a,g.id); "Invitation accepted" } }
        action("Revoke pairing") { gate.stop(); submit { val a=requireAccount(); val g=requireGroup(); client.status(a,g.id,"revoked"); group=client.group(a,g.id); "Revoked on server" } }
        label("Synthetic report cadence: 60s still, 30s walking, 15s driving. Foreground test only.")
        action("Stationary · 60 sec") { submit { cadence=SyntheticCadence.STILL; "Stationary cadence" } }
        action("Walking · 30 sec") { submit { cadence=SyntheticCadence.WALKING; "Walking cadence" } }
        action("Driving · 15 sec") { submit { cadence=SyntheticCadence.DRIVING; "Driving cadence" } }
        action("Enable synthetic sharing") {
            if (gate.isEnabled()) { result.text="Already sharing"; return@action }
            val ticket=gate.beginEnable()
            submit {
                check(visible.get()); val a=requireAccount(); val g=requireGroup(); check(g.status=="active")
                client.publish(a,g.id,true,-1,client.share(a,g.id,a.uid))
                if(!visible.get() || !gate.confirmEnable(ticket)) { pauseServer(); "Enable canceled" }
                else { lastSend=null; sequenceSlot=0; "Synthetic sharing enabled" }
            }
        }
        Button(this).apply { text="Pause synthetic sharing"; setOnClickListener { requestPause() }; root.addView(this) }
        action("Sign out") { gate.stop(); submit { val outcome=try { pauseServer() } catch(_:Exception) { "Pause not confirmed; lease expires" }; account=null; group=null; published=0; "$outcome; signed out" } }
        partner=label("Peer sample unavailable")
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
        submit { check(account==null); account=client.authenticate(e,p,register); "Authenticated" }
    }
    private fun requireAccount() = checkNotNull(account) { "Sign in first" }
    private fun expireSessionIfNeeded(): Boolean {
        val a=account ?: return false
        if (!labSessionExpired(SystemClock.elapsedRealtime(),a.authenticatedAt)) return false
        gate.stop()
        try { pauseServer() } catch(_:Exception) { /* server lease remains the fallback */ }
        account=null; group=null; lastSend=null; lastPeerSlot=null; lastPeerChange=null
        return true
    }
    private fun scheduleNext(immediate: Boolean=false) {
        val a=account
        val now=SystemClock.elapsedRealtime()
        nextTickAt=if(a==null) Long.MAX_VALUE else if(immediate && group?.status in listOf("active","pending")) now
        else now + minOf(
            (LAB_SESSION_LIMIT_MS-(now-a.authenticatedAt)).coerceAtLeast(0),
            maxOf(labReadBackoffMs(readFailures),labNextTickDelayMs(group?.status,now,lastPeerChange,gate.isEnabled(),lastSend,cadence,a.authenticatedAt))
        )
    }
    private fun requireGroup() = checkNotNull(group) { "Open a group first" }
    private fun pauseServer(): String {
        gate.stop()
        val a=account ?: return "Local sharing stopped"
        val g=group ?: return "Local sharing stopped"
        if(g.status!="active") return "Local sharing stopped; group not active"
        val current=client.share(a,g.id,a.uid)
        if(current?.enabled==true) client.publish(a,g.id,false,-1,current)
        return "Sharing paused on server"
    }
    private fun peerSample(): String {
        val a=account ?: return "Peer sample unavailable"
        val g=group ?: return "Peer sample unavailable"
        group=client.group(a,g.id)
        if(group?.status!="active") { gate.stop(); return "Pairing inactive; peer sample unavailable" }
        val s=try { client.share(a,g.id,g.peer(a.uid)) } catch(e:LabError) { if(e.status==403 || e.status==404) null else throw e }
        val slot=s?.takeIf { it.enabled && it.slot in 0..3 }?.slot
        if(slot!=null && lastPeerSlot!=null && slot!=lastPeerSlot) lastPeerChange=SystemClock.elapsedRealtime()
        lastPeerSlot=slot
        return if(slot==null || s==null) "Peer sample unavailable / paused / expired" else "Peer synthetic point ${slot+1} · server time ${s.updatedAt} · last successful check"
    }
    private fun snapshot(): String = "Account: ${account?.uid ?: "signed out"}\nGroup: ${group?.id ?: "none"}\nPairing: ${group?.status ?: "none"}\nLocal test sharing: ${if(gate.isEnabled()) "enabled" else "off"} · reports: $published\nHTTP read attempts: ${client.readAttempts} · commit attempts: ${client.commitAttempts} (not billed totals)"
    private fun requestPause() {
        gate.stop()
        if(pauseQueued || destroyed || !supported) return
        pauseQueued=true; busy=true; actions.forEach { it.isEnabled=false }
        result.text="Local reports stopped; requesting server pause."
        viewGeneration++; peerCheckedAt=null; partner.text="Peer sample unavailable"
        worker.execute {
            val message=try { pauseServer() } catch(_:Exception) { "Local reports stopped. Server pause unconfirmed; last sample lease expires." }
            scheduleNext()
            val text=snapshot()
            main.post { if(!destroyed) { summary.text=text; result.text=message; partner.text="Peer sample unavailable until refreshed"; pauseQueued=false; busy=false; actions.forEach { it.isEnabled=true } } }
        }
    }
    private fun finishOperation() { if(!pauseQueued) { busy=false; actions.forEach { it.isEnabled=true } } }
    private fun submit(operation: () -> String) {
        if(busy || destroyed || !supported) return
        busy=true; actions.forEach { it.isEnabled=false }
        viewGeneration++; peerCheckedAt=null; partner.text="Peer sample unavailable"
        worker.execute {
            var message: String
            try { if(expireSessionIfNeeded()) message="Test session expired; sign in again" else message=operation() } catch(e:Exception) {
                val wasSharing=gate.stop()
                val paused=if(wasSharing) try { pauseServer(); true } catch(_:Exception) { false } else false
                message="Request rejected or unavailable${if(e is LabError) " (HTTP ${e.status})" else ""}. No update queued. ${if(paused) "Server pause confirmed." else "Check account/group; lease may expire in 2 min."}"
            }
            lastPeerSlot=null; lastPeerChange=null; readFailures=0; scheduleNext(immediate=true)
            val text=snapshot(); val id=group?.id
            main.post { if(!destroyed) { summary.text=text; if(id!=null) groupId.setText(id); if(!pauseQueued) result.text=message; partner.text="Peer sample unavailable until refreshed"; finishOperation() } }
        }
    }
    private val ticker=object: Runnable {
        override fun run() {
            if(!visible.get() || destroyed || !supported) return
            val now=SystemClock.elapsedRealtime()
            if(!labPeerDisplayFresh(now,peerCheckedAt)) partner.text="Peer sample unavailable until refreshed"
            if(!busy && now>=nextTickAt) {
                busy=true; peerCheckedAt=null; partner.text="Refreshing peer sample…"; actions.forEach { it.isEnabled=false }
                val generation=viewGeneration
                worker.execute {
                    var message="Peer refresh"
                    var sample="Peer sample unavailable"
                    var checkedAt: Long?=null
                    try {
                        if(expireSessionIfNeeded()) message="Test session expired; sign in again"
                        else if(visible.get() && account!=null && group?.status in listOf("active","pending")) {
                            sample=peerSample()
                            checkedAt=SystemClock.elapsedRealtime()
                            if(visible.get() && gate.isEnabled() && syntheticReportDue(SystemClock.elapsedRealtime(),lastSend,cadence) && (lastSend?.let { SystemClock.elapsedRealtime()-it>=LAB_PUBLICATION_FLOOR_MS } ?: true)) {
                                val a=requireAccount(); val g=requireGroup()
                                val previous=client.share(a,g.id,a.uid)
                                if(visible.get() && gate.isEnabled()) {
                                    check(previous?.enabled==true)
                                    client.publish(a,g.id,true,sequenceSlot,previous)
                                    published++; sequenceSlot=nextSyntheticSlot(sequenceSlot,cadence)
                                    lastSend=SystemClock.elapsedRealtime(); message="Synthetic report acknowledged"
                                }
                            }
                        }
                        readFailures=0
                    } catch(e:Exception) {
                        readFailures=(readFailures+1).coerceAtMost(3)
                        val wasSharing=gate.stop()
                        val paused=if(wasSharing) try { pauseServer(); true } catch(_:Exception) { false } else false
                        if(e is LabError && e.status==401) { account=null; group=null }
                        sample="Peer unavailable; stale display cleared"
                        checkedAt=null
                        message="Connection interrupted; read backoff ${labReadBackoffMs(readFailures)/1000}s; no publication retry. ${if(paused) "Server pause confirmed." else "Remote lease may remain for up to 2 min."}"
                    }
                    scheduleNext()
                    val text=snapshot()
                    main.post { if(!destroyed) { summary.text=text; peerCheckedAt=if(visible.get() && !pauseQueued && generation==viewGeneration) checkedAt else null; partner.text=if(labPeerDisplayFresh(SystemClock.elapsedRealtime(),peerCheckedAt)) sample else "Peer sample unavailable"; if(!pauseQueued && message!="Peer refresh") result.text=message; finishOperation() } }
                }
            }
            main.postDelayed(this,1000)
        }
    }
    override fun onStart() { super.onStart(); if(supported) { visible.set(true); nextTickAt=0; main.postDelayed(ticker,1000) } }
    override fun onStop() {
        visible.set(false); gate.stop(); main.removeCallbacks(ticker)
        if(supported) {
            viewGeneration++; peerCheckedAt=null; partner.text="Peer sample unavailable"
            worker.execute { try { pauseServer() } catch(_:Exception) { /* no retry; server lease expires */ } }
        }
        super.onStop()
    }
    override fun onDestroy() { destroyed=true; worker.shutdown(); super.onDestroy() }
}
