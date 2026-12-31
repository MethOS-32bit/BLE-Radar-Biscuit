package f.cking.software.data.helpers

import kotlin.math.abs

/**
 * What the user can change in the scan settings. [toPowerMode] turns it into the parameters for the current state of the phone.
 *
 * A Biscuit scans all the time, so for it a scan together with a pause is only a period between two saves.
 */
data class ScanConfig(
    val scanDurationSec: Int,
    val pauseScreenOnSec: Int,
    val pauseScreenOffSec: Int,
    val locationIntervalSec: Int,
    /** Keep the same speed and save positions while Battery Saver of the phone is on */
    val ignoreBatterySaver: Boolean,
) {

    fun toPowerMode(isBatterySaverOn: Boolean, isScreenOn: Boolean, isBiscuit: Boolean): PowerMode {
        val state = when {
            isBatterySaverOn && !ignoreBatterySaver -> PowerMode.State.POWER_SAVING
            !isScreenOn -> PowerMode.State.SCREEN_OFF
            else -> PowerMode.State.SCREEN_ON
        }
        val isPowerSaving = state == PowerMode.State.POWER_SAVING
        val scanDuration = if (isPowerSaving) minOf(scanDurationSec, POWER_SAVING_SCAN_SEC) else scanDurationSec
        val selectedPause = if (isScreenOn) pauseScreenOnSec else pauseScreenOffSec
        val pause = maxOf(
            selectedPause,
            if (isPowerSaving) POWER_SAVING_PAUSE_SEC else 0,
            // Android ignores scans of apps which start them too often
            if (isBiscuit) 0 else PHONE_MIN_CYCLE_SEC - scanDuration,
        )
        return PowerMode(
            state = state,
            scanDuration = scanDuration * 1000L,
            scanInterval = pause * 1000L,
            useLocation = !isPowerSaving,
            locationUpdateInterval = if (isPowerSaving) 60_000L else maxOf(MIN_LOCATION_POLLING_SEC, locationIntervalSec * 2) * 1000L,
            continuousLocationInterval = locationIntervalSec * 1000L,
            useRestrictedBleConfig = state != PowerMode.State.SCREEN_ON,
            filterCacheExpirationTime = when (state) {
                PowerMode.State.SCREEN_ON -> 3
                PowerMode.State.SCREEN_OFF -> 5
                PowerMode.State.POWER_SAVING -> 10
            } * 60 * 1000L,
            tryToTurnOnScreen = state == PowerMode.State.SCREEN_OFF,
        )
    }

    companion object {
        /** Android allows 5 starts in 30 seconds */
        const val PHONE_MIN_CYCLE_SEC = 7
        private const val POWER_SAVING_SCAN_SEC = 2
        private const val POWER_SAVING_PAUSE_SEC = 15
        private const val MIN_LOCATION_POLLING_SEC = 10

        /** Available values, all the presets must use only them */
        val SCAN_DURATIONS_SEC = listOf(3, 5, 10, 15, 20, 30)
        val PAUSES_SEC = listOf(1, 2, 5, 10, 15, 25, 30, 45, 60)
        val LOCATION_INTERVALS_SEC = listOf(1, 3, 5, 10, 15, 30, 60)

        fun List<Int>.indexOfClosest(value: Int): Int = indices.minBy { abs(this[it] - value) }
    }
}

enum class ScanPreset(val config: ScanConfig) {
    HIGH_PERFORMANCE(
        ScanConfig(scanDurationSec = 5, pauseScreenOnSec = 2, pauseScreenOffSec = 2, locationIntervalSec = 1, ignoreBatterySaver = true)
    ),
    STANDARD(
        ScanConfig(scanDurationSec = 5, pauseScreenOnSec = 5, pauseScreenOffSec = 10, locationIntervalSec = 3, ignoreBatterySaver = false)
    ),
    BATTERY_SAVER(
        ScanConfig(scanDurationSec = 5, pauseScreenOnSec = 15, pauseScreenOffSec = 25, locationIntervalSec = 15, ignoreBatterySaver = false)
    );

    companion object {
        /** @return null if the values were changed by the user */
        fun of(config: ScanConfig): ScanPreset? = entries.firstOrNull { it.config == config }
    }
}

data class PowerMode(
    val state: State,
    val scanDuration: Long,
    val scanInterval: Long,
    val useLocation: Boolean,
    val locationUpdateInterval: Long,
    val continuousLocationInterval: Long,
    val useRestrictedBleConfig: Boolean,
    val filterCacheExpirationTime: Long,
    val tryToTurnOnScreen: Boolean,
) {
    enum class State { SCREEN_ON, SCREEN_OFF, POWER_SAVING }
}
