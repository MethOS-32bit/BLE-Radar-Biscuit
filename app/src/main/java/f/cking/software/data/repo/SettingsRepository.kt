package f.cking.software.data.repo

import android.content.SharedPreferences
import androidx.core.content.edit
import f.cking.software.BuildConfig
import f.cking.software.TheAppConfig
import f.cking.software.data.helpers.ScanConfig
import f.cking.software.data.helpers.ScanPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class SettingsRepository(
    private val sharedPreferences: SharedPreferences,
) {

    private val silentModeState = MutableStateFlow(getSilentMode())
    private val hideBackgroundLocationWarning = MutableStateFlow(getHideBackgroundLocationWarning())
    private val enableDeepAnalysisState = MutableStateFlow(false)

    fun setGarbagingTime(time: Long) {
        sharedPreferences.edit().putLong(KEY_GARBAGING_TIME, time).apply()
    }

    fun getGarbagingTime(): Long {
        return sharedPreferences.getLong(KEY_GARBAGING_TIME, TheAppConfig.DEVICE_GARBAGING_TIME)
    }

    fun setUseGpsLocationOnly(value: Boolean) {
        sharedPreferences.edit().putBoolean(KEY_USE_GPS_ONLY, value).apply()
    }

    fun getUseGpsLocationOnly(): Boolean {
        return sharedPreferences.getBoolean(KEY_USE_GPS_ONLY, TheAppConfig.USE_GPS_LOCATION_ONLY)
    }

    fun getPermissionsIntroWasShown(): Boolean {
        return sharedPreferences.getBoolean(KEY_PERMISSIONS_INTRO_WAS_SHOWN, false)
    }

    fun setPermissionsIntroWasShown(value: Boolean) {
        sharedPreferences.edit().putBoolean(KEY_PERMISSIONS_INTRO_WAS_SHOWN, value).apply()
    }

    fun getRunOnStartup(): Boolean {
        return sharedPreferences.getBoolean(KEY_RUN_ON_STARTUP, false)
    }

    fun setRunOnStartup(value: Boolean) {
        sharedPreferences.edit().putBoolean(KEY_RUN_ON_STARTUP, value).apply()
    }

    fun getFirstAppLaunchTime(): Long {
        return sharedPreferences.getLong(KEY_FIRST_APP_LAUNCH_TIME, NO_APP_LAUNCH_TIME)
    }

    fun setFirstAppLaunchTime(value: Long) {
        sharedPreferences.edit().putLong(KEY_FIRST_APP_LAUNCH_TIME, value).apply()
    }

    fun getEnjoyTheAppAnswered(): Boolean {
        return sharedPreferences.getBoolean(KEY_ENJOY_THE_APP_ANSWERED, false)
    }

    fun setEnjoyTheAppAnswered(value: Boolean) {
        sharedPreferences.edit().putBoolean(KEY_ENJOY_THE_APP_ANSWERED, value).apply()
    }

    fun setHideBackgroundLocationWarning(value: Long) {
        sharedPreferences.edit { putLong(KEY_HIDE_BACKGROUND_LOCATION_WARNING, value) }
        hideBackgroundLocationWarning.tryEmit(value)
    }

    fun getHideBackgroundLocationWarning(): Long {
        return sharedPreferences.getLong(KEY_HIDE_BACKGROUND_LOCATION_WARNING, 0L)
    }

    fun observeHideBackgroundLocationWarning(): Flow<Long> {
        return hideBackgroundLocationWarning
    }

    fun getEnjoyTheAppStartingPoint(): Long {
        return sharedPreferences.getLong(KEY_ENJOY_THE_APP_STARTING_POINT, NO_ENJOY_THE_APP_STARTING_POINT)
    }

    fun setEnjoyTheAppStartingPoint(value: Long) {
        sharedPreferences.edit { putLong(KEY_ENJOY_THE_APP_STARTING_POINT, value) }
    }

    fun setSilentMode(enabled: Boolean) {
        sharedPreferences.edit { putBoolean(KEY_SILENT_NETWORK_MODE, enabled) }
        silentModeState.tryEmit(getSilentMode())
    }

    fun getSilentMode(): Boolean {
        return sharedPreferences.getBoolean(KEY_SILENT_NETWORK_MODE, BuildConfig.OFFLINE_MODE_DEFAULT_STATE)
    }

    fun observeSilentMode(): Flow<Boolean> {
        return silentModeState
    }

    fun getCurrentBatchSortingStrategyId(): Int {
        return sharedPreferences.getInt(KEY_CURRENT_BATCH_SORTING_STRATEGY_ID, 0)
    }

    fun setCurrentBatchSortingStrategyId(value: Int) {
        sharedPreferences.edit { putInt(KEY_CURRENT_BATCH_SORTING_STRATEGY_ID, value) }
    }

    fun setEnableDeepAnalysis(value: Boolean) {
        enableDeepAnalysisState.value = value
        //sharedPreferences.edit { putBoolean(KEY_ENABLE_DEEP_ANALYSIS, value) }
    }

    fun getEnableDeepAnalysis(): Boolean {
        return enableDeepAnalysisState.value
        //return sharedPreferences.getBoolean(KEY_ENABLE_DEEP_ANALYSIS, false)
    }

    fun setDisclaimerWasAccepted(value: Boolean) {
        sharedPreferences.edit { putBoolean(KEY_DISCLAIMER_WAS_ACCEPTED, value) }
    }

    fun getDisclaimerWasAccepted(): Boolean {
        return sharedPreferences.getBoolean(KEY_DISCLAIMER_WAS_ACCEPTED, false)
    }

    fun getWhatIsThisAppForWasShown(): Boolean {
        return sharedPreferences.getBoolean(KEY_WHAT_IS_THIS_APP_FOR_WAS_SHOWN, false)
    }

    fun setWhatIsThisAppForWasShown(value: Boolean) {
        sharedPreferences.edit { putBoolean(KEY_WHAT_IS_THIS_APP_FOR_WAS_SHOWN, value) }
    }

    fun getWakeUpScreenWhileScanning(): Boolean {
        return sharedPreferences.getBoolean(KEY_WAKE_UP_SCREEN_WHILE_SCANNING, false)
    }

    fun setWakeUpScreenWhileScanning(value: Boolean) {
        sharedPreferences.edit { putBoolean(KEY_WAKE_UP_SCREEN_WHILE_SCANNING, value) }
    }

    fun getScannerShouldRun(): Boolean {
        return sharedPreferences.getBoolean(KEY_SCANNER_SHOULD_RUN, false)
    }

    fun setScannerShouldRun(value: Boolean) {
        sharedPreferences.edit { putBoolean(KEY_SCANNER_SHOULD_RUN, value) }
    }

    fun getScannerLastAliveTime(): Long {
        return sharedPreferences.getLong(KEY_SCANNER_LAST_ALIVE_TIME, 0L)
    }

    fun setScannerLastAliveTime(value: Long) {
        sharedPreferences.edit { putLong(KEY_SCANNER_LAST_ALIVE_TIME, value) }
    }

    fun getUseBiscuit(): Boolean {
        return sharedPreferences.getBoolean(KEY_USE_BISCUIT, TheAppConfig.USE_BISCUIT)
    }

    fun setUseBiscuit(value: Boolean) {
        sharedPreferences.edit { putBoolean(KEY_USE_BISCUIT, value) }
    }

    fun getBiscuitAddress(): String? {
        return sharedPreferences.getString(KEY_BISCUIT_ADDRESS, null)
    }

    fun setBiscuitAddress(value: String?) {
        sharedPreferences.edit { putString(KEY_BISCUIT_ADDRESS, value) }
    }

    fun getScanConfig(): ScanConfig {
        val presetName = sharedPreferences.getString(KEY_SCAN_PRESET, ScanPreset.STANDARD.name)
        ScanPreset.entries.firstOrNull { it.name == presetName }?.let { return it.config }

        val default = ScanPreset.STANDARD.config
        return ScanConfig(
            scanDurationSec = sharedPreferences.getInt(KEY_SCAN_DURATION, default.scanDurationSec),
            pauseScreenOnSec = sharedPreferences.getInt(KEY_SCAN_PAUSE_SCREEN_ON, default.pauseScreenOnSec),
            pauseScreenOffSec = sharedPreferences.getInt(KEY_SCAN_PAUSE_SCREEN_OFF, default.pauseScreenOffSec),
            locationIntervalSec = sharedPreferences.getInt(KEY_SCAN_LOCATION_INTERVAL, default.locationIntervalSec),
            ignoreBatterySaver = sharedPreferences.getBoolean(KEY_SCAN_IGNORE_BATTERY_SAVER, default.ignoreBatterySaver),
        )
    }

    fun setScanConfig(value: ScanConfig) {
        sharedPreferences.edit {
            // A preset is saved by its name to get new values if the preset is changed in an update
            putString(KEY_SCAN_PRESET, ScanPreset.of(value)?.name ?: SCAN_PRESET_CUSTOM)
            putInt(KEY_SCAN_DURATION, value.scanDurationSec)
            putInt(KEY_SCAN_PAUSE_SCREEN_ON, value.pauseScreenOnSec)
            putInt(KEY_SCAN_PAUSE_SCREEN_OFF, value.pauseScreenOffSec)
            putInt(KEY_SCAN_LOCATION_INTERVAL, value.locationIntervalSec)
            putBoolean(KEY_SCAN_IGNORE_BATTERY_SAVER, value.ignoreBatterySaver)
        }
    }

    companion object {
        private const val KEY_SCAN_PRESET = "key_scan_preset"
        private const val KEY_SCAN_DURATION = "key_scan_duration_sec"
        private const val KEY_SCAN_PAUSE_SCREEN_ON = "key_scan_pause_screen_on_sec"
        private const val KEY_SCAN_PAUSE_SCREEN_OFF = "key_scan_pause_screen_off_sec"
        private const val KEY_SCAN_LOCATION_INTERVAL = "key_scan_location_interval_sec"
        private const val KEY_SCAN_IGNORE_BATTERY_SAVER = "key_scan_ignore_battery_saver"
        private const val SCAN_PRESET_CUSTOM = "CUSTOM"
        private const val KEY_GARBAGING_TIME = "key_garbaging_time"
        private const val KEY_USE_GPS_ONLY = "key_use_gps_location_only"
        private const val KEY_PERMISSIONS_INTRO_WAS_SHOWN = "key_permissions_intro_was_shown"
        private const val KEY_RUN_ON_STARTUP = "key_run_on_startup"
        private const val KEY_FIRST_APP_LAUNCH_TIME = "key_first_app_launch_time"
        private const val KEY_ENJOY_THE_APP_ANSWERED = "key_enjoy_the_app_answered_v1"
        private const val KEY_ENJOY_THE_APP_STARTING_POINT = "key_enjoy_the_app_starting_point"
        private const val KEY_SILENT_NETWORK_MODE = "silent_network_mode"
        private const val KEY_CURRENT_BATCH_SORTING_STRATEGY_ID = "key_current_batch_sorting_strategy_id"
        private const val KEY_HIDE_BACKGROUND_LOCATION_WARNING = "key_hide_background_location_warning"
        private const val KEY_ENABLE_DEEP_ANALYSIS = "key_enable_deep_analysis_v2"
        private const val KEY_DISCLAIMER_WAS_ACCEPTED = "key_disclaimer_was_accepted"
        private const val KEY_WHAT_IS_THIS_APP_FOR_WAS_SHOWN = "what_is_this_app_for_was_shown"
        private const val KEY_WAKE_UP_SCREEN_WHILE_SCANNING = "key_wake_up_screen_while_scanning"
        private const val KEY_SCANNER_SHOULD_RUN = "key_scanner_should_run"
        private const val KEY_SCANNER_LAST_ALIVE_TIME = "key_scanner_last_alive_time"
        private const val KEY_USE_BISCUIT = "key_use_biscuit"
        private const val KEY_BISCUIT_ADDRESS = "key_biscuit_address"

        const val NO_APP_LAUNCH_TIME = -1L
        const val NO_ENJOY_THE_APP_STARTING_POINT = -1L
    }
}