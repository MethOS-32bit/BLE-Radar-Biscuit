package f.cking.software.data.helpers

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import f.cking.software.data.repo.SettingsRepository
import f.cking.software.getValue
import f.cking.software.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.atomic.AtomicInteger

class PowerModeHelper(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val globalScope: CoroutineScope,
) {

    private val powerManager by lazy { context.getSystemService(PowerManager::class.java) }
    private var cachedPowerMode: PowerMode? = null

    private var originalBrightness by AtomicInteger(Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS))

    fun observeScreenBrightnessMode(): Job? {

        if (!Settings.System.canWrite(context) || !settingsRepository.getWakeUpScreenWhileScanning()) {
            Timber.tag(TAG).d("Screen brightness mode is not supported or disabled")
            return null
        }

        val job = globalScope.launch {
            powerManager.userInteractionFlow(context)
                .filter { Settings.System.canWrite(context) && settingsRepository.getWakeUpScreenWhileScanning() }
                .distinctUntilChanged()
                .collect { isActive ->
                    if (isActive) {
                        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, originalBrightness)
                    } else {
                        originalBrightness = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
                        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 0)
                    }
                    Timber.tag(TAG).d("User interaction: $isActive, originalBrightness: $originalBrightness")
                }
        }

        job.invokeOnCompletion {
            if (Settings.System.canWrite(context)) {
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, originalBrightness)
            }
        }

        return job
    }

    fun powerMode(useCached: Boolean = false): PowerMode {
        cachedPowerMode?.takeIf { useCached }?.let { return it }

        return settingsRepository.getScanConfig().toPowerMode(
            isBatterySaverOn = powerManager.isPowerSaveMode,
            isScreenOn = powerManager.isInteractive,
            isBiscuit = settingsRepository.getUseBiscuit(),
        ).also { cachedPowerMode = it }
    }

    fun wakeScreenTemporarily(durationMillis: Long) {

        // Check if screen is already on
        if (powerManager.isInteractive) return

        // Acquire a wake lock to turn on screen at minimum brightness
        val wakeLock = powerManager.newWakeLock(
            PowerManager.SCREEN_DIM_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
            "BLERadar:TemporaryWakeLock"
        )

        wakeLock.acquire(durationMillis)

        // Launch coroutine to release wake lock after duration
        globalScope.launch {
            delay(durationMillis)
            if (wakeLock.isHeld) wakeLock.release()
        }
    }

    companion object {
        private const val TAG = "PowerModeHelper"
    }
}