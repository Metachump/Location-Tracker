package family.tracker.lab

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import family.tracker.core.SyntheticCaptureClock
import family.tracker.core.SyntheticOutbox
import family.tracker.core.SyntheticReportId
import java.io.File
import java.util.UUID

/** Storage phases stay offline. Only explicitly selected network tests use demo services. */
class OutboxStorageInstrumentation : Instrumentation() {
    private lateinit var args: Bundle

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        args = checkNotNull(arguments)
        start()
    }

    override fun onStart() {
        val phase = args.getString("phase").orEmpty()
        if (phase == "interactive-gateway") {
            interactiveGatewayTrial(args)
            return
        }
        if (phase == "connected-gateway-recover") {
            connectedGatewayRecover(args)
            return
        }
        if (phase == "connected-gateway") {
            connectedGatewayTrial(args)
            return
        }
        if (phase == "paired-family") {
            pairedFamilyTrial(args.getString("role").orEmpty())
            return
        }
        if (phase == "paired-restart") {
            pairedRestartStep(args)
            return
        }
        if (phase == "paired-expiry") {
            observePairedExpiry()
            return
        }
        if (phase == "accounting") {
            runAccounting()
            return
        }
        if (phase == "renewal" || phase == "renewal-expiry") {
            runRenewal(waitForExpiry = phase == "renewal-expiry")
            return
        }
        try {
            val run = args.getString("run").orEmpty()
            require(run.matches(Regex("[a-f0-9]{32}")))
            check(Settings.Global.getInt(targetContext.contentResolver, Settings.Global.AIRPLANE_MODE_ON) == 1)
            if (phase in setOf("identity-key-create", "identity-key-reopen", "identity-key-absent")) {
                identityKeyTrial(targetContext, run, phase)
                finish(Activity.RESULT_OK, Bundle().apply { putString("storage_result", "PASS $phase") })
                return
            }
            if (phase in setOf("identity-provision-create", "identity-provision-reopen", "identity-provision-absent")) {
                identityProvisioningTrial(run, phase)
                finish(Activity.RESULT_OK, Bundle().apply { putString("storage_result", "PASS $phase") })
                return
            }
            val work = File(targetContext.cacheDir, "outbox-test-$run")
            val fixture = File(work, "fixture")
            val box = SyntheticOutbox(File(work, "outbox").toPath())
            val checkpoint = family.tracker.core.LabReplayCheckpoint(File(work, "peer-sequence"))
            val peer = "group" to "publisher"
            check(!family.tracker.core.SyntheticShareGate().isEnabled())
            when (phase) {
                "enqueue" -> {
                    check(work.mkdir())
                    check(checkpoint.record(peer, 7) == 0L)
                    val session = box.begin()
                    fixture.writeText(session.toString())
                    val boot = Settings.Global.getInt(targetContext.contentResolver, Settings.Global.BOOT_COUNT)
                    val report = checkNotNull(box.enqueue(session, 2, 1_000,
                        SyntheticCaptureClock(boot, SystemClock.elapsedRealtime())))
                    check(report.id == SyntheticReportId(session, 1))
                }
                "retry" -> {
                    check(checkpoint.record(peer, 7) == 7L)
                    check(checkpoint.record(peer, 8) == 7L)
                    val session = UUID.fromString(fixture.readText())
                    check(box.activeSession() == session)
                    val report = checkNotNull(box.pendingFor(session))
                    check(report.id == SyntheticReportId(session, 1) &&
                        report.slot == 2 && report.capturedWallMs == 1_000L)
                    val boot = Settings.Global.getInt(targetContext.contentResolver, Settings.Global.BOOT_COUNT)
                    check(report.isFreshAt(SyntheticCaptureClock(boot, SystemClock.elapsedRealtime())))
                    check(box.acknowledge(report.id))
                    val second = checkNotNull(box.enqueue(session, 3, 2_000))
                    check(second.id == SyntheticReportId(session, 2))
                    // Model an abandoned temporary file. The journal only reads committed snapshots.
                    File(work, "synthetic-outbox-abandoned.tmp").writeBytes(byteArrayOf(1))
                }
                "revoke" -> {
                    val session = UUID.fromString(fixture.readText())
                    check(box.pendingFor(session)?.id == SyntheticReportId(session, 2))
                    check(box.revoke(session))
                }
                "verify" -> {
                    check(checkpoint.record(peer, 6) == 8L)
                    val session = UUID.fromString(fixture.readText())
                    check(box.pendingRevocation() == session)
                    check(box.pendingFor(session) == null)
                    check(!box.acknowledge(SyntheticReportId(session, 2)))
                    check(runCatching { box.begin() }.isFailure)
                    check(box.acknowledgeRevocation(session))
                    check(box.begin() != session)
                    work.listFiles()?.forEach { check(it.delete()) }
                    check(work.delete())
                }
                else -> error("Unknown storage phase")
            }
            finish(Activity.RESULT_OK, Bundle().apply { putString("storage_result", "PASS $phase") })
        } catch (failure: Exception) {
            finish(Activity.RESULT_CANCELED, Bundle().apply {
                val detail = if (failure is ProvisioningTrialFailure) failure.diagnostic
                    else failure.javaClass.simpleName
                putString("storage_result", "FAIL $phase ($detail)")
            })
        }
    }
}
