package f.cking.software.data.biscuit

/**
 * Empty scans are not saved to the database, so a quiet place looks the same as a broken scanner.
 * It counts empty scans in a row to report them as a single period.
 */
class QuietPeriodTracker(private val currentTimeMs: () -> Long = System::currentTimeMillis) {

    private var lastDevicesAt: Long? = null
    private var startedAt: Long = 0
    private var emptyScans = 0

    @Synchronized
    fun onEmptyScan() {
        if (emptyScans == 0) startedAt = lastDevicesAt ?: currentTimeMs()
        emptyScans++
    }

    /** @return a description of the finished quiet period if there was one */
    @Synchronized
    fun onDevicesFound(): String? {
        return finish().also { lastDevicesAt = currentTimeMs() }
    }

    /** Should be called when the scanner stops or loses the Biscuit, because it's not known what is around anymore */
    @Synchronized
    fun onInterrupted(): String? {
        return finish().also { lastDevicesAt = null }
    }

    private fun finish(): String? {
        if (emptyScans == 0) return null
        val scans = emptyScans
        emptyScans = 0
        val seconds = (currentTimeMs() - startedAt) / 1000
        val duration = if (seconds < 60) "$seconds s" else "${seconds / 60} min ${seconds % 60} s"
        return "Biscuit was connected, but no devices were found for $duration (empty scans: $scans)"
    }
}
