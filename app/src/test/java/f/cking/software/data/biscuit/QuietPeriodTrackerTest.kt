package f.cking.software.data.biscuit

import org.junit.Assert.assertEquals
import org.junit.Test

class QuietPeriodTrackerTest {

    private var time = 1_000_000L
    private val tracker = QuietPeriodTracker { time }

    @Test
    fun `quiet period is reported once when devices are found again`() {
        assertEquals(null, tracker.onDevicesFound())
        repeat(5) {
            time += 10_000
            tracker.onEmptyScan()
        }
        time += 25_000
        assertEquals(
            "Biscuit was connected, but no devices were found for 1 min 15 s (empty scans: 5)",
            tracker.onDevicesFound(),
        )
        assertEquals(null, tracker.onDevicesFound())
    }

    @Test
    fun `time without a connection is not counted as quiet`() {
        tracker.onDevicesFound()
        assertEquals(null, tracker.onInterrupted())
        time += 3_600_000
        tracker.onEmptyScan()
        time += 10_000
        assertEquals(
            "Biscuit was connected, but no devices were found for 10 s (empty scans: 1)",
            tracker.onInterrupted(),
        )
    }
}
