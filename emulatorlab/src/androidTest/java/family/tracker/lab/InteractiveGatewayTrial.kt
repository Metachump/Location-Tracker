package family.tracker.lab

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

/** Drives real interactive controls, with a disposable bridge and Location disabled. */
internal fun Instrumentation.interactiveGatewayTrial(args: Bundle) {
    val role = args.getString("role").orEmpty()
    var stage = "setup"
    var screen: InteractiveGatewayActivity? = null
    try {
        check(role in listOf("alice", "bob"))
        val location = targetContext.getSystemService(LocationManager::class.java)
        check(!location.isLocationEnabled)
        val run = args.getString("run").orEmpty()
        val token = args.getString("credential").orEmpty()
        check(run.matches(Regex("[a-f0-9]{32}")) && token.matches(Regex("[A-Za-z0-9_-]{43}")))
        stage = "local encrypted client checks"
        encryptedClientChecks(targetContext.noBackupFilesDir)
        stage = "setup interactive screen"
        val activity = startActivitySync(Intent(targetContext, InteractiveGatewayActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as InteractiveGatewayActivity
        screen = activity
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        fun nodes(view: View): List<TextView> = when (view) {
            is TextView -> listOf(view)
            is ViewGroup -> (0 until view.childCount).flatMap { nodes(view.getChildAt(it)) }
            else -> emptyList()
        }
        fun await(name: String, probe: (List<TextView>) -> Boolean) {
            stage = name
            val until = SystemClock.elapsedRealtime() + 45_000L
            while (SystemClock.elapsedRealtime() < until) {
                var ok = false
                runOnMainSync { ok = probe(nodes(root)) }
                if (ok) return
                SystemClock.sleep(250)
            }
            error("Timeout")
        }
        fun enter(hint: String, value: String) = runOnMainSync {
            nodes(root).filterIsInstance<EditText>().single { it.hint.toString() == hint }.setText(value)
        }
        fun click(title: String) {
            await(title) { views ->
                val button = views.filterIsInstance<Button>().firstOrNull { it.text.toString() == title }
                button != null && button.isEnabled && button.performClick()
            }
        }
        fun waitFor(text: String) = await(text) { all -> all.any { it.text.toString() == text } }
        fun signal(name: String) { File(targetContext.cacheDir, name).writeText("ready") }
        fun barrier(name: String) = await(name) { File(targetContext.cacheDir, name).exists() }
        enter("Role: alice or bob", role)
        enter("Host run ID (32 hex)", run)
        enter("Disposable gateway credential", token)
        click("Enroll new synthetic device")
        waitFor("Connected · Pairing: none")
        signal("interactive-enrolled")
        barrier("interactive-pair-go")
        if (role == "alice") click("Invite partner")
        else {
            waitFor("Connected · Pairing: pending")
            click("Accept partner invitation")
        }
        waitFor("Connected · Pairing: active")
        waitFor("Map: local hidden · peer hidden")
        signal("interactive-paired")
        barrier("interactive-start-go")
        // No Start before both independently compared fingerprints are confirmed.
        click("Start fictional sharing")
        waitFor("Map: local hidden · peer hidden")
        click("Offer encryption key")
        var fingerprint = ""
        await("local fingerprint available") { all ->
            val value=all.firstOrNull { Regex("Fingerprint: [a-f0-9]{64}").matches(it.text) }
            if(value!=null) fingerprint=value.text.toString().removePrefix("Fingerprint: ")
            fingerprint.isNotEmpty()
        }
        File(targetContext.cacheDir,"interactive-fingerprint").writeText(fingerprint)
        barrier("interactive-verify-go")
        // Host transfers the OTHER endpoint's displayed fingerprint, not a gateway value.
        val compared=File(targetContext.cacheDir,"interactive-partner-fingerprint").readText().trim()
        check(compared==fingerprint)
        enter("Partner fingerprint (64 hex)",compared)
        click("Confirm partner fingerprint")
        waitFor("Encryption: both verified")
        signal("interactive-verified")
        barrier("interactive-share-go")
        click("Start fictional sharing")
        await("both confirmed markers") { all ->
            all.any { Regex("Map: local point [1-4] · peer point [1-4]").matches(it.text) }
        }
        signal("interactive-mapped")
        if (role == "alice") {
            barrier("interactive-stop-go")
            click("Stop fictional sharing")
            await("local stop") { all ->
                all.any { it.text.toString().startsWith("Map: local hidden") }
            }
        } else {
            await("peer stop") { all ->
                all.any { Regex("Map: local point [1-4] · peer hidden").matches(it.text) }
            }
            click("Stop fictional sharing")
        }
        waitFor("Sharing off · Remote Stop confirmed")
        signal("interactive-stopped")
        barrier("interactive-unpair-go")
        // Explicit unpair is deliberately separate from Stop.
        if (role == "alice") {
            click("Unpair (online confirmation required)")
            await("unpair confirmed") { all -> all.any {
                it.text.toString() in listOf("Pairing retired · Sharing off", "Connected · Pairing: revoked")
            } }
        } else waitFor("Connected · Pairing: revoked")
        waitFor("Map: local hidden · peer hidden")
        check(!location.isLocationEnabled)
        runOnMainSync { activity.finish() }
        finish(Activity.RESULT_OK, Bundle().apply { putString("interactive_gateway", "PASS $role") })
    } catch (failure: Throwable) {
        screen?.let { runOnMainSync { it.finish() } }
        finish(Activity.RESULT_CANCELED, Bundle().apply {
            putString("interactive_gateway", "FAIL $role at $stage (" + failure.javaClass.simpleName + ")")
        })
    }
}
