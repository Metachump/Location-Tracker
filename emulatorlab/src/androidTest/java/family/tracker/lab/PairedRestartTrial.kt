package family.tracker.lab

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.location.LocationManager
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import java.io.File

/**
 * One step of the paired process-interruption exercise. Each step is a separate process.
 * Steps that end in an interruption kill their own process without any lifecycle callback.
 * Only sequences, opaque fictional IDs and readiness flags cross the harness.
 */
internal fun Instrumentation.pairedRestartStep(args: Bundle) {
    val step = args.getString("step").orEmpty()
    val tag = args.getString("tag").orEmpty()
    val label = "r$tag-$step"
    val driver = RestartDriver(this, "r$tag-")
    try {
        require(tag.matches(Regex("[1-9]")))
        val email = args.getString("email").orEmpty()
        val password = args.getString("password").orEmpty()
        val group = args.getString("group").orEmpty()
        val expect = args.getString("expect")?.toLongOrNull() ?: 0L
        driver.launch()
        when (step) {
            "pair" -> {
                val before = driver.checkpoint()
                driver.signIn(email, password, args.getString("register") == "true")
                val id = if (args.getString("inviter") == "true") {
                    driver.enter("Peer account UID", driver.receive("peer"))
                    driver.click("Create pairing invitation")
                    var created = ""
                    driver.await("invite", 170_000) {
                        created = driver.summary(it).substringAfter("Group: ", "").substringBefore('\n')
                        created.matches(Regex("[a-f0-9-]{36}"))
                    }
                    driver.signal("group", created)
                    created
                } else {
                    val received = driver.receive("group")
                    driver.openGroup(received)
                    driver.await("pending") { driver.summary(it).contains("Pairing: pending") }
                    driver.click("Accept invitation")
                    received
                }
                check(id.isNotEmpty())
                driver.awaitConfirmed()
                driver.click("Walking · ${family.tracker.core.SyntheticCadence.WALKING.seconds} sec")
                driver.await("cadence") { all -> all.any { it.text.toString() == "Walking cadence" } }
                driver.click("Enable synthetic sharing")
                driver.await("local activation") { driver.summary(it).contains("Local test sharing: enabled") }
                var first = 0L
                val points = mutableSetOf<String>()
                driver.await("two distinct confirmed peer points") { all ->
                    val live = driver.live(all)
                    Regex("B point ([1-4])").find(live)?.let {
                        points += it.groupValues[1]
                        if (first == 0L) first = driver.checkpoint()
                    }
                    points.size >= 2
                }
                // A new pairing replaces the old stream's counter. When the first sequence seen is
                // not above the earlier counter, this step shows the old value did not hide it.
                driver.report("stream prior=$before first=$first lower_or_equal=${first in 1..before}")
                driver.signal("exchanging")
                val order = driver.receive("stop")
                if (order.startsWith("at-")) {
                    val target = order.removePrefix("at-").toLong()
                    driver.await("checkpoint reaches publisher's last report", 30_000) { driver.checkpoint() >= target }
                    check(driver.checkpoint() == target) { "checkpoint passed the stopped publisher" }
                }
                driver.interrupt(label)
            }
            "viewer-restart" -> {
                driver.reopen(email, password, group)
                check(expect > 0 && driver.checkpoint() == expect)
                driver.hold("old report stays hidden", 10_000) { all ->
                    driver.peerHidden(all) && driver.localOff(all) && driver.activityCleared(all)
                }
                check(driver.checkpoint() == expect) { "suppressed report changed the checkpoint" }
                driver.signal("suppressed", "seq-$expect")
                driver.receive("continue")
                driver.await("newer confirmed report", 240_000) { all -> !driver.peerHidden(all) }
                val shown = driver.checkpoint()
                check(shown > expect) { "an old sequence became visible" }
                driver.report("newer seq=$shown")
                driver.signal("fresh", "seq-$shown")
                driver.receive("stop")
                driver.interrupt(label)
            }
            "publisher-restart" -> {
                driver.reopen(email, password, group)
                driver.hold("no automatic publishing", 8_000) { driver.localOff(it) }
                driver.signal("idle")
                driver.receive("proceed")
                driver.serverPause()
                // The demo rules reject a new enable within five seconds of the pause write.
                SystemClock.sleep(6_000)
                driver.clickNow("Enable synthetic sharing")
                // Interrupt with the enable request queued or in flight.
                driver.interrupt(label)
            }
            "publisher-reenable" -> {
                driver.reopen(email, password, group)
                driver.hold("interrupted approval stays inactive", 8_000) { driver.localOff(it) }
                driver.signal("idle")
                driver.receive("proceed")
                // A prior lease or interrupted enable can still be open on the server. Pause first.
                driver.serverPause()
                SystemClock.sleep(6_000)
                driver.click("Walking · ${family.tracker.core.SyntheticCadence.WALKING.seconds} sec")
                driver.await("cadence") { all -> all.any { it.text.toString() == "Walking cadence" } }
                driver.click("Enable synthetic sharing")
                driver.await("fresh enable acknowledged") { all ->
                    all.any { it.text.toString() == "Synthetic sharing enabled" } &&
                        driver.summary(all).contains("Local test sharing: enabled")
                }
                driver.await("new report acknowledged") { all ->
                    Regex("reports: ([1-9][0-9]*)").containsMatchIn(driver.summary(all))
                }
                driver.signal("enabled")
                when (driver.receive("final")) {
                    "pause" -> {
                        driver.serverPause()
                        driver.await("local off after pause") { driver.localOff(it, anyReports = true) }
                    }
                    "revoke" -> {
                        driver.click("Revoke pairing")
                        driver.await("revocation confirmed") { all ->
                            all.any { it.text.startsWith("Revoked on server") } &&
                                driver.summary(all).contains("Pairing: revoked")
                        }
                    }
                    else -> error("unknown final action")
                }
            }
            "viewer-damaged" -> {
                driver.reopen(email, password, group)
                driver.hold("damaged checkpoint hides peer", 15_000) { driver.peerHidden(it) }
                driver.signal("held")
                driver.receive("cleared")
                driver.await("recovered after clearing lab counter", 150_000) { all -> !driver.peerHidden(all) }
                check(driver.checkpoint() > 0)
                driver.signal("recovered")
                driver.receive("stop")
                driver.interrupt(label)
            }
            "viewer-after-pause" -> {
                driver.reopen(email, password, group)
                driver.hold("paused peer stays cleared", 10_000) { all ->
                    driver.peerHidden(all) && driver.localOff(all) && driver.activityCleared(all)
                }
            }
            "viewer-after-revoke" -> {
                driver.await("starts signed out") { driver.signedOut(it) }
                driver.signIn(email, password, register = false)
                driver.openGroup(group)
                driver.await("revoked pairing") { driver.summary(it).contains("Pairing: revoked") }
                driver.hold("revoked peer stays cleared", 10_000) { all ->
                    driver.peerHidden(all) && driver.localOff(all) && driver.activityCleared(all) &&
                        driver.summary(all).contains("Sharing authorization: unconfirmed")
                }
                driver.click("Enable synthetic sharing")
                driver.await("enable refused") { all ->
                    all.any { it.text.toString() == "Wait for confirmed sharing authorization before enabling." }
                }
                driver.hold("sharing remains off", 3_000) { driver.localOff(it) }
            }
            else -> error("unknown step")
        }
        check(!targetContext.getSystemService(LocationManager::class.java).isLocationEnabled)
        runOnMainSync { driver.activity.finish() }
        finish(Activity.RESULT_OK, Bundle().apply { putString("restart", "PASS $label") })
    } catch (failure: Throwable) {
        finish(Activity.RESULT_CANCELED, Bundle().apply {
            putString("restart", "FAIL $label at ${driver.stage} (${failure.javaClass.simpleName}: ${failure.message})")
        })
    }
}

/** Drives the lab's real controls. Reads only labels, opaque IDs and the local sequence counter. */
internal class RestartDriver(private val ins: Instrumentation, private val prefix: String) {
    var stage = "launch"
    lateinit var activity: LabActivity
    private lateinit var root: ViewGroup
    private val context get() = ins.targetContext

    fun launch() {
        check(!context.getSystemService(LocationManager::class.java).isLocationEnabled)
        // Clear any task record left by an interrupted process. Never restore saved state.
        activity = ins.startActivitySync(Intent(context, LabActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as LabActivity
        root = activity.findViewById(android.R.id.content)
    }

    private fun views(view: View): List<TextView> = when (view) {
        is TextView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { views(view.getChildAt(it)) }
        else -> emptyList()
    }

    /** The final label is the lab's generic result line. Never include the account summary. */
    fun lastResult(): String {
        var text = ""
        ins.runOnMainSync { text = views(root).lastOrNull()?.text?.toString().orEmpty() }
        return if (text.startsWith("Account: ")) "summary" else text.take(120).replace(Regex("[^A-Za-z0-9 .;,()-]"), "_")
    }

    fun report(message: String) = ins.sendStatus(1, Bundle().apply { putString("restart_note", "$prefix$message") })

    fun await(name: String, timeoutMs: Long = 130_000, probe: (List<TextView>) -> Boolean) {
        stage = name
        ins.sendStatus(1, Bundle().apply { putString("stage", "$prefix$name") })
        val until = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < until) {
            var success = false
            var rejected = false
            ins.runOnMainSync {
                val nodes = views(root)
                rejected = nodes.any { it.text.startsWith("Request rejected or unavailable") }
                success = probe(nodes)
            }
            check(!rejected) { "request rejected" }
            if (success) return
            SystemClock.sleep(400)
        }
        error("timeout; last result: ${lastResult()}")
    }

    /** Require a condition to hold continuously, not just once. */
    fun hold(name: String, durationMs: Long, probe: (List<TextView>) -> Boolean) {
        stage = name
        ins.sendStatus(1, Bundle().apply { putString("stage", "$prefix$name") })
        val until = SystemClock.elapsedRealtime() + durationMs
        while (SystemClock.elapsedRealtime() < until) {
            var held = false
            ins.runOnMainSync { held = probe(views(root)) }
            check(held) { "condition lapsed" }
            SystemClock.sleep(250)
        }
    }

    fun click(label: String) = await(label) { all ->
        val button = all.filterIsInstance<Button>().firstOrNull { it.text.toString() == label }
        button != null && button.isEnabled && button.performClick()
    }

    fun clickNow(label: String) {
        stage = label
        var clicked = false
        ins.runOnMainSync {
            clicked = views(root).filterIsInstance<Button>()
                .firstOrNull { it.text.toString() == label && it.isEnabled }?.performClick() == true
        }
        check(clicked) { "button unavailable" }
    }

    fun enter(hint: String, value: String) = ins.runOnMainSync {
        views(root).filterIsInstance<EditText>().first { it.hint.toString() == hint }.setText(value)
    }

    fun summary(all: List<TextView>) = all.firstOrNull { it.text.startsWith("Account: ") }?.text.toString()
    // A new process has no account, group or enabled sharing. The summary is either the initial
    // label or the first snapshot taken in onStart.
    fun signedOut(all: List<TextView>) = summary(all).let {
        it.startsWith("Account: signed out\nGroup: none\nPairing: none\n") && localOff(all)
    } || (all.none { it.text.startsWith("Account: ") } && all.any { it.text.toString() == "Signed out" })
    fun live(all: List<TextView>) = all.firstOrNull { it.text.startsWith("Live demo: ") }?.text.toString()
    fun peerHidden(all: List<TextView>) = live(all).let { it.startsWith("Live demo: ") && it.endsWith("B hidden") }
    fun activityCleared(all: List<TextView>) = all.any { it.text.toString() == "Peer activity: 0 samples · 0 alerts" }
    fun localOff(all: List<TextView>, anyReports: Boolean = false) = summary(all).let {
        if (anyReports) it.contains("Local test sharing: off · reports: ")
        else it.contains("Local test sharing: off · reports: 0\n")
    }

    fun signIn(email: String, password: String, register: Boolean) {
        require(email.endsWith("@example.test") && password.length >= 12)
        enter("Synthetic email @example.test", email)
        enter("Synthetic password, 12+ characters", password)
        click(if (register) "Create test account" else "Sign in to test account")
        await("account") {
            uid = summary(it).substringAfter("Account: ", "").substringBefore('\n')
            uid.matches(Regex("[A-Za-z0-9_-]{1,128}"))
        }
        signal("uid", uid)
    }

    fun openGroup(id: String) {
        require(id.matches(Regex("[a-f0-9-]{36}")))
        groupId = id
        enter("Invitation / group ID", id)
        click("Open group")
    }

    fun awaitConfirmed() = await("server confirmation") { summary(it).contains("Sharing authorization: confirmed") }

    /** A restarted process must start signed out and with local sharing off. */
    fun reopen(email: String, password: String, group: String) {
        await("starts signed out") { all ->
            signedOut(all) && all.any { it.text.toString() == "No network calls until you sign in." }
        }
        signIn(email, password, register = false)
        await("local sharing off after restart") { localOff(it) }
        openGroup(group)
        awaitConfirmed()
    }

    private var uid = ""
    private var groupId = ""

    fun serverPause() {
        click("Pause synthetic sharing")
        try {
            await("server-confirmed pause") { all -> all.any { it.text.startsWith("Sharing paused on server") } }
        } catch (failure: IllegalStateException) {
            // Temporary diagnostic: repeat the lab's own pause request and report only its outcome.
            val outcome = try {
                val client = LabClient(LabSdk.get(context))
                val account = Account(uid, SystemClock.elapsedRealtime())
                val share = client.share(account, groupId, uid)
                report("diag share seq=${share?.seq} enabled=${share?.enabled} slot=${share?.slot}")
                if (share?.enabled == true) client.publish(account, groupId, false, -1, share)
                "ok"
            } catch (e: Exception) {
                "${e.javaClass.simpleName} ${(e as? LabError)?.status ?: ""} ${e.message?.take(80)}"
            }
            report("diag pause ${outcome.replace(Regex("[^A-Za-z0-9 .=_-]"), "_")}")
            throw failure
        }
    }

    fun checkpoint(): Long {
        val file = File(context.noBackupFilesDir, "lab-peer-sequence")
        if (!file.exists()) return 0L
        return file.readLines().getOrNull(1)?.toLongOrNull() ?: -1L
    }

    fun signal(name: String, value: String = "ready") {
        require(value.matches(Regex("[A-Za-z0-9_-]{1,128}")))
        File(context.cacheDir, "$prefix$name").writeText(value)
    }

    fun receive(name: String): String {
        val file = File(context.cacheDir, "$prefix$name")
        await(name, 300_000) { file.length() > 0 }
        return file.readText().trim().also { require(it.matches(Regex("[A-Za-z0-9_-]{1,128}"))) }
    }

    /** Abrupt process death: no onStop, no server pause and no queued cleanup. */
    fun interrupt(label: String): Nothing {
        stage = "interrupt"
        ins.sendStatus(2, Bundle().apply { putString("restart", "KILLED $label") })
        SystemClock.sleep(500)
        Process.killProcess(Process.myPid())
        SystemClock.sleep(10_000)
        error("process survived interruption")
    }
}
