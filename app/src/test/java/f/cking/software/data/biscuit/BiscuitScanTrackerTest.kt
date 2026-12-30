package f.cking.software.data.biscuit

import org.junit.Assert.assertEquals
import org.junit.Test

class BiscuitScanTrackerTest {

    private var time = 0L
    private val tracker = BiscuitScanTracker { time }

    @Test
    fun `scan is restarted when devices are not repeated`() {
        tracker.onScanStarted()
        report("A", "B", "C")
        time += 1_000 // the rest of the same reports
        report("A", "B", "C")
        time += 10_000
        report("D")
        assertEquals(false, tracker.canContinue())
    }

    @Test
    fun `scan is continued while devices are repeated`() {
        tracker.onScanStarted()
        report("A", "B", "C")
        time += 10_000
        report("A", "B", "C")
        assertEquals(true, tracker.canContinue())
        assertEquals("nothing since the previous batch", false, tracker.canContinue())
        report("A")
        assertEquals(true, tracker.canContinue())
        time += BiscuitScanTracker.MAX_SCAN_AGE_MS
        report("A")
        assertEquals("too old", false, tracker.canContinue())
    }

    @Test
    fun `scan is not continued after reset`() {
        assertEquals(false, tracker.canContinue())
        tracker.onScanStarted()
        report("A", "B", "C")
        time += 10_000
        report("A", "B", "C")
        tracker.reset()
        assertEquals(false, tracker.canContinue())
    }

    @Test
    fun `quiet place does not cause restarts when the firmware is known to repeat devices`() {
        tracker.onScanStarted()
        report("A", "B", "C")
        time += 10_000
        report("A", "B", "C")
        tracker.onScanStarted()
        report("A")
        assertEquals(true, tracker.canContinue())
        tracker.forgetFirmware()
        tracker.onScanStarted()
        report("A")
        assertEquals(false, tracker.canContinue())
    }

    private fun report(vararg addresses: String) = addresses.forEach(tracker::onDetection)
}
