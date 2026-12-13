package family.tracker.lab

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import com.google.firebase.auth.FirebaseAuth
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Observe the foreground lab's own Auth events. Never force renewal or export token data. */
internal fun Instrumentation.observePairedExpiry() {
    var stage = "startup"
    val success = runCatching {
        requireOfflineLocation()
        startActivitySync(Intent(targetContext, LabActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val auth = LabSdk.get(targetContext).auth
        val events = LinkedBlockingQueue<Boolean>()
        val listener = FirebaseAuth.IdTokenListener { events.offer(it.currentUser != null) }
        auth.addIdTokenListener(listener)
        try {
            stage = "sign-in"
            val timeout = SystemClock.elapsedRealtime() + 180_000
            while (events.poll(5, TimeUnit.SECONDS) != true) check(SystemClock.elapsedRealtime() < timeout)
            val user = checkNotNull(auth.currentUser)
            val before = com.google.android.gms.tasks.Tasks.await(user.getIdToken(false), 15, TimeUnit.SECONDS)
            check(before.expirationTimestamp - before.issuedAtTimestamp == 3600L)
            val start = SystemClock.elapsedRealtime()
            sendStatus(1, Bundle().apply { putString("paired", "SIGNED_IN") })
            stage = "renewal"
            val end = start + 70 * 60_000L
            while (true) {
                val remaining = end - SystemClock.elapsedRealtime()
                check(remaining > 0 && events.poll(remaining, TimeUnit.MILLISECONDS) == true)
                check(auth.currentUser?.uid == user.uid)
                val after = com.google.android.gms.tasks.Tasks.await(user.getIdToken(false), 15, TimeUnit.SECONDS)
                if (after.token != before.token && after.issuedAtTimestamp > before.issuedAtTimestamp &&
                    after.expirationTimestamp > before.expirationTimestamp) break
            }
            sendStatus(2, Bundle().apply { putString("paired", "RENEWED") })
            stage = "sign-out"
            while (auth.currentUser != null) {
                check(SystemClock.elapsedRealtime() < end)
                events.poll(5, TimeUnit.SECONDS)
            }
            check(SystemClock.elapsedRealtime() - start >= 3600_000L)
            SystemClock.sleep(10000)
        } finally {
            auth.removeIdTokenListener(listener)
        }
    }.isSuccess
    finish(if (success) Activity.RESULT_OK else Activity.RESULT_CANCELED,
        Bundle().apply { putString("paired", if (success) "PASS" else "FAIL $stage") })
}
