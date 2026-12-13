package family.tracker.lab

import org.junit.Assert.*
import org.junit.Test

class RegionalSelectionTest {
    private val selection = RegionalSelection()

    @Test fun delayedLoadCannotReopenClosedMap() {
        val pending = selection.open(RegionalSource.RECEIPTS)
        selection.close()
        assertNull(selection.source)
        assertFalse(selection.accepts(pending))
    }

    @Test fun delayedFailureCannotCloseOtherStream() {
        val previous = selection.open(RegionalSource.LIVE)
        selection.close()
        val current = selection.open(RegionalSource.RECEIPTS)
        assertFalse(selection.accepts(previous))
        assertTrue(selection.accepts(current))
        assertEquals(RegionalSource.RECEIPTS, selection.source)
    }

    @Test fun reopeningSameStreamDoesNotRestoreOldRequest() {
        val previous = selection.open(RegionalSource.RECEIPTS)
        selection.close()
        val current = selection.open(RegionalSource.RECEIPTS)
        assertFalse(selection.accepts(previous))
        assertTrue(selection.accepts(current))
    }
}
