package family.tracker.lab

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import android.os.SystemClock
import com.google.android.gms.tasks.Tasks
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Disposable local Auth/Firestore only. Never emit account IDs, credentials or SDK errors. */
internal fun Instrumentation.runRenewal(waitForExpiry: Boolean) {
    var stage = "environment"
    val result = runCatching {
        requireOfflineLocation()
        val sdk = LabSdk.get(targetContext)
        val client = LabClient(sdk)
        fun register() = client.authenticate(
            "renew-${UUID.randomUUID()}@example.test", UUID.randomUUID().toString(), true
        )
        try {
            stage = "register"
            val peer = register()
            sdk.signOut()
            val owner = register()
            stage = "invite"
            val id = client.invite(owner, peer.uid)
            val user = checkNotNull(sdk.auth.currentUser)
            stage = "cached"
            val before = Tasks.await(user.getIdToken(false), 15, TimeUnit.SECONDS)
            check(before.token == sdk.token(owner.uid))
            val lifetime = before.expirationTimestamp - before.issuedAtTimestamp
            check(lifetime in 1L..3600L)
            // Wait a full lifetime without changing either clock. The short run only
            // needs distinct issue times, which the emulator reports in whole seconds.
            if (waitForExpiry) {
                sendStatus(1, Bundle().apply { putString("renewal", "WAITING") })
                SystemClock.sleep(lifetime * 1000L + 5000L)
            } else SystemClock.sleep(1500)
            stage = "refresh"
            val after = Tasks.await(user.getIdToken(!waitForExpiry), 20, TimeUnit.SECONDS)
            check(after.issuedAtTimestamp > before.issuedAtTimestamp)
            check(after.expirationTimestamp > before.expirationTimestamp)
            check(after.token != before.token && after.token == sdk.token(owner.uid))
            stage = "authorization"
            check(client.group(owner, id).status == "pending")
            check(runCatching { sdk.token(peer.uid) }.isFailure)
            sdk.signOut()
            check(runCatching { sdk.token(owner.uid) }.isFailure)
        } finally {
            sdk.signOut()
        }
    }
    finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,
        Bundle().apply { putString("renewal", if (result.isSuccess) "PASS" else "FAIL $stage") })
}
