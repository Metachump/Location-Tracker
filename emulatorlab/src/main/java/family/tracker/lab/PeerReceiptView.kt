package family.tracker.lab

import android.os.Handler
import android.os.SystemClock
import androidx.compose.runtime.mutableStateOf
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import family.tracker.core.GeoMarker
import family.tracker.core.LAB_SAMPLE_LEASE_MS
import family.tracker.core.PeerReceiptTrial
import family.tracker.core.SyntheticReportId
import java.util.UUID

/** Main thread only. No restored challenges, cache reads or background listeners. */
internal class PeerReceiptView(private val main: Handler, private val onChange: () -> Unit) {
    private val trial = PeerReceiptTrial()
    private val state = mutableStateOf(emptyList<GeoMarker>())
    var markers: List<GeoMarker>
        get() = state.value
        private set(value) {
            if (state.value == value) return
            state.value = value
            onChange()
        }
    var nonce: UUID? = null
        private set
    private var listener: ListenerRegistration? = null
    private var deadline = 0L
    private var revision = 0L

    fun clear() {
        revision++
        listener?.remove()
        listener = null
        nonce = null
        trial.clear()
        markers = emptyList()
        main.removeCallbacks(refresh)
    }

    private val refresh = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            if (now >= deadline || nonce == null) return clear()
            markers = trial.markers(now, authorized = true)
            main.postDelayed(this, minOf(1000L, deadline - now))
        }
    }

    fun begin(): UUID {
        clear()
        val now = SystemClock.elapsedRealtime()
        deadline = now + LAB_SAMPLE_LEASE_MS
        val request = trial.begin(now)
        nonce = request
        main.post(refresh)
        return request
    }

    fun watch(db: FirebaseFirestore, group: String, publisher: String, request: UUID,
              expected: SyntheticReportId, allowed: () -> Boolean) {
        if (request != nonce || !allowed()) return
        val token = ++revision
        listener?.remove()
        listener = db.document("groups/$group/testOutbox/$publisher")
            .addSnapshotListener(MetadataChanges.INCLUDE) { doc, error ->
                if (token != revision) return@addSnapshotListener
                if (!allowed() || error != null || doc == null || doc.metadata.hasPendingWrites()) {
                    clear()
                    return@addSnapshotListener
                }
                if (doc.metadata.isFromCache) {
                    if (markers.isNotEmpty()) clear()
                    return@addSnapshotListener
                }
                val slot = doc.getLong("slot")
                if (doc.getBoolean("enabled") != true || slot == null || slot !in 0L..3L ||
                    doc.getString("session") != expected.session.toString() || doc.getLong("seq") != expected.sequence) {
                    clear()
                    return@addSnapshotListener
                }
                trial.receive(PeerReceiptTrial.Response(request, expected, slot.toInt()),
                    SystemClock.elapsedRealtime(), authorized = true, cached = false, pending = false)
                main.removeCallbacks(refresh)
                refresh.run()
            }
    }
}
