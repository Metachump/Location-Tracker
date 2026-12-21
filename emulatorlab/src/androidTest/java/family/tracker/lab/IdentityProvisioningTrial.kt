package family.tracker.lab

import android.app.Instrumentation
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import org.json.JSONArray
import java.util.Base64
import family.tracker.core.IdentityPresentation
import java.io.File
import java.security.KeyStore

private val owner = IdentityPresentation.Role.ALICE
private val peer = IdentityPresentation.Role.BOB

/** Actual lab Activity and flow, offline, with disposable Android Keystore keys. */
internal fun Instrumentation.identityProvisioningTrial(run: String, phase: String) {
    val context = targetContext
    check(SyntheticIdentityFlow.offline(context))
    val record = SyntheticIdentityFlow.metadataFile(context, run, peer)
    val ownerRecord = SyntheticIdentityFlow.metadataFile(context, run, owner)
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val deviceAlias = SyntheticIdentityKey.aliasFor(run, peer)
    val authorityAlias = SyntheticIdentityKey.authorityAliasFor(run, peer)
    when (phase) {
        "identity-provision-create" -> {
            check(!record.exists() && !ownerRecord.exists())
            check(runCatching { SyntheticIdentityFlow.reopen(context, run, peer) }.isFailure)
            val f = SyntheticIdentityFlow.create(context, run, peer)
            check(f.authorityFingerprint != f.deviceFingerprint)
            check(runCatching { SyntheticIdentityFlow.create(context, run, peer) }.isFailure)
            check(runCatching { f.begin() }.isFailure)
            check(runCatching { f.review(owner, f.scope, f.authorityFingerprint, f.deviceFingerprint) }.isFailure)
            check(runCatching { f.review(peer, f.deviceFingerprint, f.authorityFingerprint, f.deviceFingerprint) }.isFailure)
            check(runCatching { f.review(peer, f.scope, f.deviceFingerprint, f.deviceFingerprint) }.isFailure)
            check(runCatching { f.review(peer, f.scope, f.authorityFingerprint, f.authorityFingerprint) }.isFailure)
            check(runCatching { f.begin() }.isFailure)
            fun approve() = f.review(peer, f.scope, f.authorityFingerprint, f.deviceFingerprint)
            approve()
            val stale = f.begin()
            check(runCatching { f.begin() }.isFailure)
            f.cancel()
            check(runCatching { f.complete(stale) }.isFailure)
            check(!f.isSignedIn() && !f.isEnrolled() && !record.exists())
            check(runCatching { f.begin() }.isFailure)
            approve()
            val rejected = f.begin()
            check(runCatching { f.complete(rejected, "ZmljdGlvbmFs.ZGVuaWVk.ZmljdGlvbmFs") }.isFailure)
            check(runCatching { f.complete(rejected) }.isFailure)
            check(!record.exists())
            approve()
            val valid = f.begin()
            check(runCatching { f.complete(stale) }.isFailure)
            f.complete(valid)
            check(f.isEnrolled() && f.isSignedIn() && record.isFile)
            check(runCatching { f.complete(valid) }.isFailure)
            f.cancel()
            check(!f.isSignedIn() && f.isEnrolled())
            // Separate fictional role: exercise the actual button-driven foreground UI.
            exerciseProvisioningScreen(run)
            check(ownerRecord.isFile)
            check(SyntheticIdentityFlow.reopen(context, run, owner).isEnrolled())
        }
        "identity-provision-reopen" -> {
            check(record.isFile && ownerRecord.isFile)
            val f = SyntheticIdentityFlow.reopen(context, run, peer)
            val other = SyntheticIdentityFlow.reopen(context, run, owner)
            check(f.scope != other.scope && f.deviceFingerprint != other.deviceFingerprint)
            check(f.authorityFingerprint != other.authorityFingerprint)
            check(f.isEnrolled() && !f.isSignedIn() && other.isEnrolled() && !other.isSignedIn())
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
            check(record.isFile && !store.containsAlias(deviceAlias) && !store.containsAlias(authorityAlias))
            check(runCatching { SyntheticIdentityFlow.reopen(context, run, peer) }.isFailure)
            check(runCatching { SyntheticIdentityFlow.create(context, run, peer) }.isFailure)
            check(!store.containsAlias(deviceAlias) && !store.containsAlias(authorityAlias))
            check(record.delete())
            val other = SyntheticIdentityFlow.reopen(context, run, owner)
            check(other.isEnrolled() && !other.isSignedIn())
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

private fun Instrumentation.exerciseProvisioningScreen(run: String) {
    fun launch(overlay: Boolean = false) = startActivitySync(Intent(targetContext, SyntheticIdentityActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or (if (overlay) Intent.FLAG_ACTIVITY_MULTIPLE_TASK else 0))) as SyntheticIdentityActivity

    fun waitFocus(activity: SyntheticIdentityActivity) {
        repeat(100) {
            var focused = false
            runOnMainSync { focused = activity.hasWindowFocus() }
            if (focused) return
            Thread.sleep(100)
        }
        error("Fictional identity activity not focused")
    }

    fun nodes(view: View): List<View> = listOf(view) +
        (if (view is ViewGroup) (0 until view.childCount).flatMap { nodes(view.getChildAt(it)) }
            else emptyList())

    val activity = launch()
    try {
        waitFocus(activity)
        lateinit var all: List<View>
        runOnMainSync { all = nodes(activity.window.decorView) }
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
        fun review() {
            val lines = label("Role:").text.toString().lines()
            check(lines.size == 4 && lines[0] == "Role: ALICE")
            spins[1].setSelection(1)
            enter("Reviewed fictional scope", lines[1].substringAfter("Scope: "))
            enter("Reviewed authority fingerprint", lines[2].substringAfter("Authority: "))
            enter("Reviewed device fingerprint", lines[3].substringAfter("Device: "))
            click("Confirm simulated owner review")
        }
        runOnMainSync {
            enter("Fictional run ID (32 hex)", run)
            spins[0].setSelection(1)
            check(!button("Start fictional sign-in").isEnabled)
            click("Prepare new fictional device")
            review()
            click("Start fictional sign-in")
            click("Cancel / sign out")
            check(!button("Return fictional sign-in response").isEnabled)
            review()
            click("Start fictional sign-in")
        }
        // Background the first screen through an actual Activity transition.
        val overlay = launch(overlay = true)
        try {
            waitFocus(overlay)
            runOnMainSync {
                check(!button("Return fictional sign-in response").isEnabled)
                check(label("Paused").text.toString().endsWith("Sharing off"))
            }
        } finally {
            runOnMainSync { overlay.finish() }
        }
        waitFocus(activity)
        runOnMainSync {
            check(!button("Return fictional sign-in response").isEnabled)
            review()
            click("Start fictional sign-in")
            click("Return fictional sign-in response")
            check(label("Synthetic identity accepted").text.toString().endsWith("Sharing off"))
            click("Cancel / sign out")
            check(label("Signed out").text.toString().endsWith("Sharing off"))
        }
    } finally {
        runOnMainSync { activity.finish() }
        waitForIdleSync()
    }
}
