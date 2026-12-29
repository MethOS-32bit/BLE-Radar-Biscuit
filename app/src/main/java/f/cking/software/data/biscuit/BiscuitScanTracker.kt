package f.cking.software.data.biscuit

/**
 * Decides if the running scan can be continued or has to be restarted.
 *
 * It's not documented whether Biscuit repeats devices which were already reported during the same scan. If it doesn't,
 * the scan must be restarted for each batch, otherwise known devices disappear. But frequent restarts are a load for the
 * firmware and sometimes fail, so the scan is kept as soon as the Biscuit has proved that it repeats devices.
 */
class BiscuitScanTracker(private val currentTimeMs: () -> Long) {

    private val firstReports = hashMapOf<String, Long>()
    private val repeatedDevices = hashSetOf<String>()
    private var startedAt: Long? = null
    private var hasNewReports = false

    @Synchronized
    fun onScanStarted() {
        reset()
        startedAt = currentTimeMs()
    }

    @Synchronized
    fun reset() {
        startedAt = null
        hasNewReports = false
        firstReports.clear()
        repeatedDevices.clear()
    }

    @Synchronized
    fun onDetection(address: String) {
        hasNewReports = true
        val now = currentTimeMs()
        // A name or a payload may come separately right after the first report, it's not a repeat
        if (now - firstReports.getOrPut(address) { now } >= REPEAT_THRESHOLD_MS) repeatedDevices.add(address)
    }

    /**
     * Should be called once per batch.
     */
    @Synchronized
    fun canContinue(): Boolean {
        val isAlive = hasNewReports
        hasNewReports = false
        val startTime = startedAt ?: return false
        return isAlive && repeatedDevices.size >= MIN_REPEATED_DEVICES && currentTimeMs() - startTime < MAX_SCAN_AGE_MS
    }

    companion object {
        const val REPEAT_THRESHOLD_MS = 4_000L
        const val MIN_REPEATED_DEVICES = 3
        const val MAX_SCAN_AGE_MS = 5 * 60 * 1000L
    }
}
