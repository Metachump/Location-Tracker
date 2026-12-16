package family.tracker.lab

import family.tracker.core.SyntheticCadence
import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.location.LocationManager
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import java.io.File
import java.util.UUID

/** Drive the actual lab controls. Only opaque invitation IDs and readiness flags cross the harness. */
internal fun Instrumentation.pairedFamilyTrial(role: String) {
    var stage = "setup"
    try {
        require(role == "owner" || role == "guest")
        check(!targetContext.getSystemService(LocationManager::class.java).isLocationEnabled)
        val activity = startActivitySync(Intent(targetContext, LabActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as LabActivity
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        fun views(view: View): List<TextView> = when (view) {
            is TextView -> listOf(view)
            is ViewGroup -> (0 until view.childCount).flatMap { views(view.getChildAt(it)) }
            else -> emptyList()
        }
        fun await(name: String, probe: (List<TextView>) -> Boolean) {
            stage = name
            sendStatus(1, Bundle().apply { putString("stage", "$role: $name") })
            val until = SystemClock.elapsedRealtime() + if (name == "invite") 170_000L else 130_000L
            while (SystemClock.elapsedRealtime() < until) {
                var success = false
                var rejected = false
                runOnMainSync {
                    val nodes = views(root)
                    rejected = nodes.any { it.text.startsWith("Request rejected or unavailable") }
                    success = probe(nodes)
                }
                if (rejected) {
                    stage = "$name (request rejected)"
                    error("request rejected")
                }
                if (success) return
                SystemClock.sleep(400)
            }
            error("timeout")
        }
        fun click(label: String) {
            await(label) { all ->
                val button = all.filterIsInstance<Button>().firstOrNull { it.text.toString() == label }
                button != null && button.isEnabled && button.performClick()
            }
        }
        fun enter(hint: String, value: String) = runOnMainSync {
            views(root).filterIsInstance<EditText>().first { it.hint.toString() == hint }.setText(value)
        }
        fun summary(all: List<TextView>) = all.firstOrNull { it.text.startsWith("Account: ") }?.text.toString()
        fun signal(name: String, value: String = "ready") {
            File(targetContext.cacheDir, name).writeText(value)
        }
        fun receive(name: String): String {
            val file = File(targetContext.cacheDir, name)
            await(name) { file.length() > 0 }
            return file.readText().trim().also { require(it.matches(Regex("[A-Za-z0-9_-]{1,128}"))) }
        }
        enter("Synthetic email @example.test", "${UUID.randomUUID()}@example.test")
        enter("Synthetic password, 12+ characters", UUID.randomUUID().toString())
        click("Create test account")
        var uid = ""
        await("account") {
            uid = summary(it).substringAfter("Account: ", "").substringBefore('\n')
            uid.matches(Regex("[A-Za-z0-9_-]{1,128}"))
        }
        if (role == "guest") {
            signal("guest-id", uid)
            enter("Invitation / group ID", receive("invite"))
            click("Open group")
            await("pending") { summary(it).contains("Pairing: pending") }
            click("Accept invitation")
        } else {
            enter("Peer account UID", receive("peer-id"))
            click("Create pairing invitation")
            var id = ""
            await("invite") {
                id = summary(it).substringAfter("Group: ", "").substringBefore('\n')
                id.matches(Regex("[a-f0-9-]{36}"))
            }
            signal("group-id", id)
        }
        await("server confirmation") { summary(it).contains("Sharing authorization: confirmed") }
        click("Driving · ${SyntheticCadence.DRIVING.seconds} sec")
        await("cadence") { all -> all.any { it.text.toString() == "Driving cadence" } }
        click("Enable synthetic sharing")
        await("local activation") { summary(it).contains("Local test sharing: enabled") }
        val points = mutableSetOf<String>()
        await("two distinct confirmed peer points") { all ->
            val label = all.firstOrNull { it.text.startsWith("Live demo: ") }?.text.toString()
            if (label.contains("A point ")) Regex("B point ([1-4])").find(label)?.let { points += it.groupValues[1] }
            points.size >= 2
        }
        await("peer history and place alerts") { all ->
            all.any { Regex("Peer activity: ([2-9]|1[0-9]|2[0-4]) samples · ([1-9]|1[0-2]) alerts")
                .matches(it.text) }
        }
        fun cleared(all: List<TextView>) = all.any { it.text.toString() == "Peer activity: 0 samples · 0 alerts" }
        if (role == "guest") {
            signal("moved")
            receive("owner-paused")
            await("remote pause") { all ->
                cleared(all) && all.any { it.text.startsWith("Live demo: A point ") && it.text.endsWith("B hidden") }
            }
            signal("hidden")
        } else {
            receive("peer-moved")
            click("Pause synthetic sharing")
            await("local pause") { all -> cleared(all) && all.any { it.text.startsWith("Live demo: A hidden") } }
            signal("paused")
            receive("peer-hidden")
        }
        check(!targetContext.getSystemService(LocationManager::class.java).isLocationEnabled)
        runOnMainSync { activity.finish() }
        finish(Activity.RESULT_OK, Bundle().apply { putString("paired_map", "PASS $role") })
    } catch (failure: Throwable) {
        finish(Activity.RESULT_CANCELED, Bundle().apply {
            putString("paired_map", "FAIL $role at $stage (${failure.javaClass.simpleName})")
        })
    }
}
