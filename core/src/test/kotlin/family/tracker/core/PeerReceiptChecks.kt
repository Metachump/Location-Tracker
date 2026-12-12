package family.tracker.core

import java.util.UUID

fun peerReceiptChecks(test: (String, () -> Unit) -> Unit) {
    val trial = PeerReceiptTrial()
    fun response() = PeerReceiptTrial.Response(trial.begin(100), SyntheticReportId(UUID.randomUUID(), 1), 2)
    fun accept(r: PeerReceiptTrial.Response, now: Long = 200) =
        trial.receive(r, now, authorized = true, cached = false, pending = false)

    test("peer challenge bounds delayed delivery and exact retry by viewer elapsed time") {
        val r = response()
        check(trial.markers(150, true).isEmpty())
        accept(r)
        check(trial.markers(300, true).single().member == PreviewMember.B)
        accept(r, 120_099)
        check(trial.markers(120_099, true).single().stale)
        check(trial.markers(120_100, true).isEmpty())
    }
    test("peer rejects superseded challenges and changed responses") {
        val old = response()
        response()
        accept(old)
        check(trial.markers(300, true).isEmpty())
        val r = response()
        accept(r)
        accept(r.copy(slot = 1))
        check(trial.markers(300, true).isEmpty())
    }
    test("peer rejects cache, pending writes and unauthorized responses") {
        for (i in 0..2) {
            val r = response()
            trial.receive(r, 200, authorized = i != 0, cached = i == 1, pending = i == 2)
            accept(r)
            check(trial.markers(300, true).isEmpty())
        }
    }
    test("peer cannot reappear after background, revoked access or elapsed rollback") {
        for (i in 0..2) {
            val r = response()
            accept(r)
            when (i) {
                0 -> trial.clear()
                1 -> check(trial.markers(300, false).isEmpty())
                else -> check(trial.markers(199, true).isEmpty())
            }
            accept(r, 400)
            check(trial.markers(500, true).isEmpty())
        }
    }
}
