package family.tracker.lab

import family.tracker.core.PreviewMember
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreetMarkerTrialTest {
    @Test fun peerPausePreservesLocalMarkerAndExpiryClearsIt() {
        val trial = StreetMarkerTrial()
        assertTrue(trial.markers().isEmpty())
        trial.start()
        assertEquals(listOf(PreviewMember.A, PreviewMember.B), trial.markers().map { it.member })
        trial.pausePeer()
        assertEquals(listOf(PreviewMember.A), trial.markers().map { it.member })
        trial.expire()
        assertTrue(trial.markers().isEmpty())
    }

    @Test fun expiryAndSessionClearRemoveBothMarkers() {
        val trial = StreetMarkerTrial()
        trial.start()
        trial.expire()
        assertTrue(trial.markers().isEmpty())
        trial.start()
        trial.clear()
        assertTrue(trial.markers().isEmpty())
    }
}
