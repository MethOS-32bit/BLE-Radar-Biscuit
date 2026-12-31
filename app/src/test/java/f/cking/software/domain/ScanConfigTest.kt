package f.cking.software.domain

import f.cking.software.data.helpers.PowerMode
import f.cking.software.data.helpers.ScanConfig
import f.cking.software.data.helpers.ScanPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanConfigTest {

    @Test
    fun `standard preset keeps the timing which was used before presets`() {
        val config = ScanPreset.STANDARD.config
        val on = config.toPowerMode(isBatterySaverOn = false, isScreenOn = true, isBiscuit = true)
        assertEquals(PowerMode(PowerMode.State.SCREEN_ON, 5_000, 5_000, true, 10_000, 3_000, false, 180_000, false), on)
        val off = config.toPowerMode(isBatterySaverOn = false, isScreenOn = false, isBiscuit = true)
        assertEquals(PowerMode(PowerMode.State.SCREEN_OFF, 5_000, 10_000, true, 10_000, 3_000, true, 300_000, true), off)
        val saving = config.toPowerMode(isBatterySaverOn = true, isScreenOn = true, isBiscuit = true)
        assertEquals(PowerMode(PowerMode.State.POWER_SAVING, 2_000, 15_000, false, 60_000, 3_000, true, 600_000, false), saving)
    }

    @Test
    fun `high performance keeps its speed and positions in battery saver`() {
        val mode = ScanPreset.HIGH_PERFORMANCE.config.toPowerMode(isBatterySaverOn = true, isScreenOn = false, isBiscuit = true)
        assertEquals(true, mode.useLocation)
        assertEquals(7_000, mode.scanDuration + mode.scanInterval)
    }

    @Test
    fun `phone scanner is never started too often`() {
        for (scan in ScanConfig.SCAN_DURATIONS_SEC) for (pause in ScanConfig.PAUSES_SEC) for (saver in listOf(true, false)) for (screen in listOf(true, false)) {
            val mode = ScanConfig(scan, pause, pause, 3, false).toPowerMode(saver, screen, isBiscuit = false)
            assertTrue("$mode", mode.scanDuration + mode.scanInterval >= ScanConfig.PHONE_MIN_CYCLE_SEC * 1000L)
            assertTrue("$mode", mode.scanInterval >= pause * 1000L)
        }
    }

    @Test
    fun `presets are recognised and use only available values`() {
        ScanPreset.entries.forEach {
            assertEquals(it, ScanPreset.of(it.config.copy()))
            assertTrue(it.config.scanDurationSec in ScanConfig.SCAN_DURATIONS_SEC)
            assertTrue(it.config.pauseScreenOnSec in ScanConfig.PAUSES_SEC)
            assertTrue(it.config.pauseScreenOffSec in ScanConfig.PAUSES_SEC)
            assertTrue(it.config.locationIntervalSec in ScanConfig.LOCATION_INTERVALS_SEC)
        }
        assertEquals(null, ScanPreset.of(ScanPreset.STANDARD.config.copy(scanDurationSec = 10)))
    }
}
