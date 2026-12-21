package family.tracker.lab

import android.app.Instrumentation
import android.app.KeyguardManager
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import org.json.JSONArray
import java.util.Base64
import family.tracker.core.IdentityPresentation
import java.io.File
import java.security.KeyStore

private val owner = IdentityPresentation.Role.ALICE
private val peer = IdentityPresentation.Role.BOB

/** Only fixed stages, exception types and source lines are reported; never exception messages or fixture data. */
internal class ProvisioningTrialFailure(val diagnostic: String) : IllegalStateException()

// Only fixed booleans; never dump window titles, view content or fixture metadata.
private class ProvisioningFocusFailure(val flags: String) : IllegalStateException()

internal fun Instrumentation.identityProvisioningTrial(run: String, phase: String) {
    var stage = "initial-guard"
    try {
        runProvisioningTrial(run, phase) { stage = it }
    } catch (failure: Exception) {
        val source = failure.stackTrace.firstOrNull {
            it.fileName in setOf("IdentityProvisioningTrial.kt", "SyntheticIdentityFlow.kt",
                "SyntheticIdentityActivity.kt", "SyntheticIdentityKey.kt", "IdentityPresentation.java")
                && it.lineNumber > 0
        }
        val location = source?.let { " ${it.fileName}:${it.lineNumber}" }.orEmpty()
        val flags = (failure as? ProvisioningFocusFailure)?.let { " ${it.flags}" }.orEmpty()
        throw ProvisioningTrialFailure("${failure.javaClass.simpleName} stage=$stage$location$flags")
    }
}

/** Actual lab Activity and flow, offline, with disposable Android Keystore keys. */
private fun Instrumentation.runProvisioningTrial(run: String, phase: String, checkpoint: (String) -> Unit) {
    val context = targetContext
    check(SyntheticIdentityFlow.offline(context))
    val record = SyntheticIdentityFlow.metadataFile(context, run, peer)
    val ownerRecord = SyntheticIdentityFlow.metadataFile(context, run, owner)
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val deviceAlias = SyntheticIdentityKey.aliasFor(run, peer)
    val authorityAlias = SyntheticIdentityKey.authorityAliasFor(run, peer)
    when (phase) {
        "identity-provision-create" -> {
            checkpoint("disposable-display-ready")
            waitProvisioningDisplay()
            checkpoint("prepare-peer")
            check(!record.exists() && !ownerRecord.exists())
            check(runCatching { SyntheticIdentityFlow.reopen(context, run, peer) }.isFailure)
            val f = SyntheticIdentityFlow.create(context, run, peer)
            check(f.authorityFingerprint != f.deviceFingerprint)
            check(runCatching { SyntheticIdentityFlow.create(context, run, peer) }.isFailure)
            checkpoint("deny-wrong-pins")
            check(runCatching { f.begin() }.isFailure)
            check(runCatching { f.review(owner, f.scope, f.authorityFingerprint, f.deviceFingerprint) }.isFailure)
            check(runCatching { f.review(peer, f.deviceFingerprint, f.authorityFingerprint, f.deviceFingerprint) }.isFailure)
            check(runCatching { f.review(peer, f.scope, f.deviceFingerprint, f.deviceFingerprint) }.isFailure)
            check(runCatching { f.review(peer, f.scope, f.authorityFingerprint, f.authorityFingerprint) }.isFailure)
            check(runCatching { f.begin() }.isFailure)
            fun approve() = f.review(peer, f.scope, f.authorityFingerprint, f.deviceFingerprint)
            checkpoint("cancel-peer")
            approve()
            val stale = f.begin()
            check(runCatching { f.begin() }.isFailure)
            f.cancel()
            check(runCatching { f.complete(stale) }.isFailure)
            check(!f.isSignedIn() && !f.isEnrolled() && !record.exists())
            check(runCatching { f.begin() }.isFailure)
            checkpoint("deny-wrong-token")
            approve()
            val rejected = f.begin()
            check(runCatching { f.complete(rejected, "ZmljdGlvbmFs.ZGVuaWVk.ZmljdGlvbmFs") }.isFailure)
            check(runCatching { f.complete(rejected) }.isFailure)
            check(!record.exists())
            checkpoint("commit-peer")
            approve()
            val valid = f.begin()
            check(runCatching { f.complete(stale) }.isFailure)
            f.complete(valid)
            check(f.isEnrolled() && f.isSignedIn() && record.isFile)
            check(runCatching { f.complete(valid) }.isFailure)
            f.cancel()
            check(!f.isSignedIn() && f.isEnrolled())
            // Separate fictional role: exercise the actual button-driven foreground UI.
            exerciseProvisioningScreen(run, checkpoint)
            checkpoint("verify-owner-record")
            check(ownerRecord.isFile)
            check(SyntheticIdentityFlow.reopen(context, run, owner).isEnrolled())
        }
        "identity-provision-reopen" -> {
            checkpoint("reopen-receipts")
            check(record.isFile && ownerRecord.isFile)
            val f = SyntheticIdentityFlow.reopen(context, run, peer)
            val other = SyntheticIdentityFlow.reopen(context, run, owner)
            check(f.scope != other.scope && f.deviceFingerprint != other.deviceFingerprint)
            check(f.authorityFingerprint != other.authorityFingerprint)
            check(f.isEnrolled() && !f.isSignedIn() && other.isEnrolled() && !other.isSignedIn())
            checkpoint("renew-peer")
            val ticket = f.begin()
            f.complete(ticket)
            check(f.isSignedIn())
            f.cancel()
            val current = record.readBytes()
            val otherBytes = ownerRecord.readBytes()
            check(current.isNotEmpty() && !current.contentEquals(otherBytes))
            // Test-only corruptions: no fallback, no automatic new key, no grant.
            fun rejected(bytes: ByteArray) {
                record.writeBytes(bytes)
                check(runCatching { SyntheticIdentityFlow.reopen(context, run, peer) }.isFailure)
                check(runCatching { f.begin() }.isFailure)
            }
            checkpoint("deny-substituted-receipts")
            rejected(otherBytes) // different role, scope, key and authority
            // A valid signature alone must not authorize the wrong scope, role or generation.
            val signer = SyntheticIdentityKey.openFixtureAuthority(run, peer)
            val decoder = Base64.getUrlDecoder()
            val encoder = Base64.getUrlEncoder().withoutPadding()
            val originalBody = decoder.decode(current.toString(Charsets.US_ASCII).substringBefore('.'))
            fun wrongSignedField(index: Int, value: Any) {
                val wrong = JSONArray(originalBody.toString(Charsets.UTF_8)).put(index, value)
                    .toString().toByteArray(Charsets.UTF_8)
                rejected((encoder.encodeToString(wrong) + "." + encoder.encodeToString(signer.sign(wrong)))
                    .toByteArray(Charsets.US_ASCII))
            }
            wrongSignedField(2, "alice")
            wrongSignedField(3, f.deviceFingerprint)
            wrongSignedField(6, 2)

            rejected(current.clone().also { it[0] = if (it[0] == 65.toByte()) 66.toByte() else 65.toByte() })
            rejected(current.clone().also { val i = it.lastIndex - 2
                it[i] = if (it[i] == 65.toByte()) 66.toByte() else 65.toByte()
            })
            rejected(ByteArray(4097) { 65.toByte() })
            record.writeBytes(current)
            checkpoint("deny-incomplete-receipt")
            val pending = File(record.path + ".new")
            check(pending.createNewFile())
            check(runCatching { SyntheticIdentityFlow.reopen(context, run, peer) }.isFailure)
            check(pending.delete())
            check(SyntheticIdentityFlow.reopen(context, run, peer).isEnrolled())
            check(record.delete())
            check(runCatching { SyntheticIdentityFlow.reopen(context, run, peer) }.isFailure)
            check(runCatching { SyntheticIdentityFlow.create(context, run, peer) }.isFailure)
            record.writeBytes(current)
            // Physical loss simulated with exact disposable aliases, never a production reset path.
            checkpoint("deny-lost-device")
            val withoutDevice = f.begin()
            store.deleteEntry(deviceAlias)
            check(runCatching { SyntheticIdentityFlow.reopen(context, run, peer) }.isFailure)
            check(runCatching { f.complete(withoutDevice) }.isFailure)
            check(!f.isSignedIn())
            check(runCatching { f.begin() }.isFailure)
            store.deleteEntry(authorityAlias)
            check(runCatching { SyntheticIdentityFlow.reopen(context, run, peer) }.isFailure)
        }
        "identity-provision-absent" -> {
            checkpoint("deny-persistent-key-loss")
            check(record.isFile && !store.containsAlias(deviceAlias) && !store.containsAlias(authorityAlias))
            check(runCatching { SyntheticIdentityFlow.reopen(context, run, peer) }.isFailure)
            check(runCatching { SyntheticIdentityFlow.create(context, run, peer) }.isFailure)
            check(!store.containsAlias(deviceAlias) && !store.containsAlias(authorityAlias))
            check(record.delete())
            val other = SyntheticIdentityFlow.reopen(context, run, owner)
            check(other.isEnrolled() && !other.isSignedIn())
            checkpoint("deny-lost-authority")
            val ownerTicket = other.begin()
            store.deleteEntry(SyntheticIdentityKey.authorityAliasFor(run, owner))
            check(runCatching { other.complete(ownerTicket) }.isFailure)
            check(!other.isSignedIn() && runCatching { other.begin() }.isFailure)
            check(runCatching { SyntheticIdentityFlow.reopen(context, run, owner) }.isFailure)
            store.deleteEntry(SyntheticIdentityKey.aliasFor(run, owner))
            check(ownerRecord.delete())
        }
        else -> error("Unknown provisioning phase")
    }
}

/** Propagate assertions to the instrumentation thread instead of crashing the UI thread. */
private fun Instrumentation.provisioningOnMain(action: () -> Unit) {
    var failure: Exception? = null
    runOnMainSync {
        try {
            action()
        } catch (caught: Exception) {
            failure = caught
        }
    }
    failure?.let { throw it }
}

private data class ProvisioningDisplay(
    val interactive: Boolean, val keyguardLocked: Boolean, val deviceSecure: Boolean
) {
    val ready: Boolean get() = interactive && !keyguardLocked && !deviceSecure
    fun flags() = "interactive=$interactive keyguardLocked=$keyguardLocked deviceSecure=$deviceSecure"
}

private fun Instrumentation.provisioningDisplay(): ProvisioningDisplay {
    val power = checkNotNull(targetContext.getSystemService(PowerManager::class.java))
    val keyguard = checkNotNull(targetContext.getSystemService(KeyguardManager::class.java))
    return ProvisioningDisplay(power.isInteractive, keyguard.isKeyguardLocked, keyguard.isDeviceSecure)
}

private fun Instrumentation.waitProvisioningDisplay() {
    check(SyntheticIdentityFlow.offline(targetContext))
    val deadline = SystemClock.elapsedRealtime() + 15_000
    var display = provisioningDisplay()
    while (!display.ready && !display.deviceSecure && SystemClock.elapsedRealtime() < deadline) {
        Thread.sleep(100)
        display = provisioningDisplay()
    }
    if (!display.ready) throw ProvisioningFocusFailure(display.flags())
}

private data class ProvisioningWindow(
    val display: ProvisioningDisplay, val resumed: Boolean, val visible: Boolean,
    val attached: Boolean, val focused: Boolean, val finishing: Boolean, val destroyed: Boolean
) {
    val ready: Boolean get() = display.ready && resumed && visible && attached && focused && !finishing && !destroyed
    fun flags() = "${display.flags()} resumed=$resumed visible=$visible attached=$attached focused=$focused finishing=$finishing destroyed=$destroyed"
}

private fun Instrumentation.waitProvisioningFocus(activity: SyntheticIdentityActivity) {
    val deadline = SystemClock.elapsedRealtime() + 20_000
    do {
        lateinit var state: ProvisioningWindow
        provisioningOnMain {
            val decor = activity.window.peekDecorView()
            state = ProvisioningWindow(provisioningDisplay(),
                activity.lifecycle.currentState == Lifecycle.State.RESUMED,
                decor?.let { it.isShown && it.windowVisibility == View.VISIBLE } == true,
                decor?.isAttachedToWindow == true, activity.hasWindowFocus(),
                activity.isFinishing, activity.isDestroyed)
        }
        if (state.ready) return
        if (state.display.deviceSecure || state.finishing || state.destroyed ||
            SystemClock.elapsedRealtime() >= deadline) throw ProvisioningFocusFailure(state.flags())
        Thread.sleep(100)
    } while (true)
}

/** One retry before any owner control is touched, on the offline disposable emulator only. */
private fun Instrumentation.prepareProvisioningDisplayForRetry() {
    check(SyntheticIdentityFlow.offline(targetContext) && !provisioningDisplay().deviceSecure)
    // Fixed commands with no user-controlled arguments or log output. Dismiss
    // only the non-secure emulator keyguard; never disable or bypass a secure lock.
    val commands = listOf("input keyevent KEYCODE_WAKEUP", "wm dismiss-keyguard",
        "input keyevent KEYCODE_HOME", "cmd statusbar collapse", "wm dismiss-keyguard")
    for (command in commands) {
        ParcelFileDescriptor.AutoCloseInputStream(uiAutomation.executeShellCommand(command)).use { output ->
            val buffer = ByteArray(1024)
            while (output.read(buffer) != -1) { /* discard shell output */ }
        }
    }
    waitProvisioningDisplay()
}

private fun Instrumentation.exerciseProvisioningScreen(run: String, checkpoint: (String) -> Unit) {

    fun nodes(view: View): List<View> = listOf(view) +
        (if (view is ViewGroup) (0 until view.childCount).flatMap { nodes(view.getChildAt(it)) }
            else emptyList())

    // Clear only this fictional app's Activity task. This cannot delete its
    // files/keys, and the first attempt has not prepared the owner's device.
    fun launchOwnerScreen(): SyntheticIdentityActivity {
        repeat(2) { attempt ->
            checkpoint(if (attempt == 0) "launch-owner-screen" else "relaunch-owner-screen")
            val candidate = startActivitySync(Intent(targetContext, SyntheticIdentityActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as SyntheticIdentityActivity
            try {
                checkpoint(if (attempt == 0) "initial-owner-focus" else "retry-owner-focus")
                waitProvisioningFocus(candidate)
                return candidate
            } catch (failure: ProvisioningFocusFailure) {
                provisioningOnMain { candidate.finish() }
                waitForIdleSync()
                if (attempt != 0) throw failure
                checkpoint("retry-disposable-display")
                prepareProvisioningDisplayForRetry()
            }
        }
        error("Fictional owner screen launch failed")
    }
    val activity = launchOwnerScreen()
    try {
        lateinit var all: List<View>
        provisioningOnMain { all = nodes(activity.window.decorView) }
        fun button(text: String) = all.filterIsInstance<Button>().single { it.text.toString() == text }
        fun enter(hint: String, value: String) =
            all.filterIsInstance<EditText>().single { it.hint.toString() == hint }.setText(value)
        fun label(prefix: String) = all.filterIsInstance<TextView>().single { it.text.toString().startsWith(prefix) }
        fun click(text: String) {
            val b = button(text)
            check(b.isEnabled && b.performClick())
        }
        val spins = all.filterIsInstance<Spinner>()
        check(spins.size == 2)

        // Spinner selection and layout are asynchronous. Let each input update settle before clicking.
        fun review() {
            provisioningOnMain {
                val lines = label("Role:").text.toString().lines()
                check(lines.size == 4 && lines[0] == "Role: ALICE")
                spins[1].setSelection(1, false)
                enter("Reviewed fictional scope", lines[1].substringAfter("Scope: "))
                enter("Reviewed authority fingerprint", lines[2].substringAfter("Authority: "))
                enter("Reviewed device fingerprint", lines[3].substringAfter("Device: "))
            }
            waitForIdleSync()
            provisioningOnMain {
                check(spins[1].selectedItemPosition == 1)
                click("Confirm simulated owner review")
                check(button("Start fictional sign-in").isEnabled)
            }
        }
        checkpoint("prepare-owner-screen")
        provisioningOnMain {
            enter("Fictional run ID (32 hex)", run)
            spins[0].setSelection(1, false)
            check(!button("Start fictional sign-in").isEnabled)
        }
        waitForIdleSync()
        provisioningOnMain {
            check(spins[0].selectedItemPosition == 1)
            click("Prepare new fictional device")
            check(label("Prepared").text.toString().contains("Awaiting"))
        }
        checkpoint("cancel-owner-screen")
        review()
        provisioningOnMain {
            click("Start fictional sign-in")
            check(button("Return fictional sign-in response").isEnabled)
            click("Cancel / sign out")
            check(!button("Return fictional sign-in response").isEnabled)
        }
        checkpoint("start-background-attempt")
        review()
        provisioningOnMain {
            click("Start fictional sign-in")
            check(button("Return fictional sign-in response").isEnabled)
        }

        // Launch a second Activity from the first Activity, in its existing task (not a
        // detached MULTIPLE_TASK). Finishing it returns to the same original instance.
        checkpoint("launch-same-task-cover")
        val monitor = addMonitor(SyntheticIdentityActivity::class.java.name, null, false)
        val cover = try {
            provisioningOnMain {
                activity.startActivity(Intent(activity, SyntheticIdentityActivity::class.java))
            }
            checkNotNull(waitForMonitorWithTimeout(monitor, 15000L)) as SyntheticIdentityActivity
        } finally {
            removeMonitor(monitor)
        }
        check(cover !== activity)
        try {
            checkpoint("cover-focus-and-pause")
            waitProvisioningFocus(cover)
            provisioningOnMain {
                check(!button("Return fictional sign-in response").isEnabled)
                check(label("Paused").text.toString().endsWith("Sharing off"))
            }
        } finally {
            provisioningOnMain { cover.finish() }
        }
        checkpoint("restored-owner-focus")
        waitProvisioningFocus(activity)
        provisioningOnMain {
            check(!button("Return fictional sign-in response").isEnabled)
        }
        checkpoint("complete-owner-screen")
        review()
        provisioningOnMain {
            click("Start fictional sign-in")
            click("Return fictional sign-in response")
            check(label("Synthetic identity accepted").text.toString().endsWith("Sharing off"))
            click("Cancel / sign out")
            check(label("Signed out").text.toString().endsWith("Sharing off"))
        }
    } finally {
        provisioningOnMain { activity.finish() }
        waitForIdleSync()
    }
}
