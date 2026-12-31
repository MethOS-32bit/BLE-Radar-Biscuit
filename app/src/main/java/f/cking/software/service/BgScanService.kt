package f.cking.software.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.widget.Toast
import f.cking.software.R
import f.cking.software.data.biscuit.BiscuitException
import f.cking.software.data.biscuit.BiscuitScanRejectedException
import f.cking.software.data.biscuit.BiscuitScannerHelper
import f.cking.software.data.biscuit.QuietPeriodTracker
import f.cking.software.data.helpers.BleScannerHelper
import f.cking.software.data.helpers.LocationProvider
import f.cking.software.data.helpers.NotificationsHelper
import f.cking.software.data.helpers.PermissionHelper
import f.cking.software.data.helpers.PowerMode
import f.cking.software.data.helpers.PowerModeHelper
import f.cking.software.data.repo.SettingsRepository
import f.cking.software.domain.interactor.CheckBatchForRadarMatchesInteractor
import f.cking.software.domain.interactor.SaveOrMergeBatchInteractor
import f.cking.software.domain.interactor.SaveReportInteractor
import f.cking.software.domain.model.BleScanDevice
import f.cking.software.domain.model.JournalEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger


class BgScanService : Service() {

    private val permissionHelper: PermissionHelper by inject()
    private val bleScannerHelper: BleScannerHelper by inject()
    private val biscuitScannerHelper: BiscuitScannerHelper by inject()
    private val settingsRepository: SettingsRepository by inject()
    private val locationProvider: LocationProvider by inject()
    private val notificationsHelper: NotificationsHelper by inject()
    private val powerModeHelper: PowerModeHelper by inject()
    private val scanWatchdog: ScanWatchdog by inject()
    private val applicationScope: CoroutineScope by inject()

    private val saveOrMergeBatchInteractor: SaveOrMergeBatchInteractor by inject()
    private val checkBatchForRadarMatchesInteractor: CheckBatchForRadarMatchesInteractor by inject()
    private val saveReportInteractor: SaveReportInteractor by inject()

    private val handler = Handler(Looper.getMainLooper())
    private var failureScanCounter: AtomicInteger = AtomicInteger(0)
    private var locationDisabledWasReported: Boolean = false
    private var bluetoothDisabledWasReported: Boolean = false
    private var backgroundLocationRestrictedWasReported: Boolean = false
    private val reportedBiscuitFailures = mutableSetOf<String?>()
    private var biscuitFailuresInRow = 0
    private val quietPeriodTracker = QuietPeriodTracker()
    private var observeScreenBrightnessJob: Job? = null
    private val startTimeMs = System.currentTimeMillis()
    private val foundDevices: MutableSet<String> = ConcurrentHashMap.newKeySet()

    @Volatile
    private var isDestroyed: Boolean = false

    /**
     * Without it the processor falls asleep soon after the screen is turned off, and the next scan is delayed until
     * something else wakes the phone up.
     */
    private val wakeLock: PowerManager.WakeLock by lazy {
        getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BLERadar:BackgroundScan")
            .apply { setReferenceCounted(false) }
    }
    private val nextScanRunnable = Runnable {
        scan()
    }

    private val bleListener = object : BleScannerHelper.ScanListener {
        override fun onFailure(exception: Exception) {
            handleError(exception)
        }

        override fun onSuccess(batch: List<BleScanDevice>) {
            if (settingsRepository.getUseBiscuit()) {
                // Biscuit was turned on during the scan, the phone's results are not needed anymore
                scheduleNextScan()
            } else {
                handleScanResult(batch)
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + Dispatchers.IO + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        observeScreenBrightnessJob = powerModeHelper.observeScreenBrightnessMode()
        updateState(ScannerState.IDLING)
    }

    private fun handleError(exception: Throwable) {
        reportError(exception)

        if (failureScanCounter.incrementAndGet() >= MAX_FAILURE_SCANS_TO_CLOSE) {
            reportError(RuntimeException("Ble Scan service has been stopped after $MAX_FAILURE_SCANS_TO_CLOSE errors"))
            notificationsHelper.notifyScanningIsStopped()
            scanWatchdog.onScannerStopped()
            stopSelf()
        } else {
            scheduleNextScan()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {

        if (intent != null && intent.action == ACTION_STOP_SERVICE) {
            Timber.d("Background service close action handled")
            scanWatchdog.onScannerStopped()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        } else if (intent != null && intent.action == ACTION_SCAN_NOW) {
            Timber.d("Background service scan now command")
            scan()
        } else {
            Timber.d("Background service launched")
            scanWatchdog.reportInterruption()
            try {
                try {
                    startForegroundWithType(ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
                } catch (e: SecurityException) {
                    // Location can't be used after a restart in background without the background location permission
                    Timber.w(e)
                    startForegroundWithType(ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
                }
                scanWatchdog.onScannerStarted()
            } catch (e: Exception) {
                reportError(e)
                Toast.makeText(this, R.string.unable_to_run_service_erro_toast, Toast.LENGTH_LONG).show()
                notificationsHelper.notifyScanningIsStopped()
                scanWatchdog.onScannerStopped()
                stopSelf()
                return START_NOT_STICKY
            }

            permissionHelper.checkOrRequestPermission(
                onRequestPermissions = { _, _, _ ->
                    reportError(IllegalStateException("BLE Service is started but permissins are not granted"))
                    scanWatchdog.onScannerStopped()
                    stopSelf()
                },
                onPermissionGranted = {
                    locationProvider.startLocationFetching()
                    scan()
                }
            )
        }

        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        isDestroyed = true
        Timber.d("Background service destroyed")
        reportQuietPeriod(quietPeriodTracker.onInterrupted())
        scope.cancel()
        observeScreenBrightnessJob?.cancel()
        updateState(ScannerState.DISABLED)
        bleScannerHelper.stopScanning()
        biscuitScannerHelper.disconnect()
        locationProvider.stopLocationListening()
        handler.removeCallbacks(nextScanRunnable)
        notificationsHelper.cancel(NotificationsHelper.FOREGROUND_NOTIFICATION_ID)
        if (wakeLock.isHeld) wakeLock.release()
    }

    private fun startForegroundWithType(type: Int) {
        startForeground(
            NotificationsHelper.FOREGROUND_NOTIFICATION_ID,
            notificationsHelper.buildForegroundNotification(
                NotificationsHelper.ServiceNotificationContent.NoDataYet,
                createCloseServiceIntent(this),
                currentSession(),
            ),
            type,
        )
    }

    private fun currentSession() = NotificationsHelper.ScanSession(
        startTimeMs = startTimeMs,
        foundDevicesCount = foundDevices.size,
        isBiscuit = settingsRepository.getUseBiscuit(),
        isLocationSaved = powerModeHelper.powerMode().useLocation && locationProvider.isLocationAvailable(),
    )

    private fun updateNotification(content: NotificationsHelper.ServiceNotificationContent) {
        // The notification must not come back after the service is stopped
        if (isDestroyed) return
        notificationsHelper.updateNotification(content, createCloseServiceIntent(this), currentSession())
    }

    override fun onBind(p0: Intent?): IBinder? {
        return null
    }

    private fun scan() {
        if (isDestroyed) return
        // Each scan prolongs the lock, so it can't be held forever if something goes wrong
        wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS)
        scope.launch {
            try {
                updateState(ScannerState.SCANNING)
                if (settingsRepository.getUseBiscuit()) {
                    scanWithBiscuit()
                } else {
                    biscuitScannerHelper.disconnect()
                    bleScannerHelper.scan(scanListener = bleListener)
                }
            } catch (e: CancellationException) {
                if (isDestroyed) throw e // the service is stopped
                // Only an inner operation was cancelled, scanning has to go on
                handleError(e)
            } catch (e: BleScannerHelper.BluetoothIsNotInitialized) {
                handleBleIsTurnedOffError()
                updateNotification(NotificationsHelper.ServiceNotificationContent.BluetoothIsTurnedOff)
                scheduleNextScan()
            } catch (e: Throwable) {
                // A single failure is not a reason to stop, it gives up only after several failures in a row
                handleError(e)
            }
        }
    }

    private suspend fun scanWithBiscuit() {
        try {
            val batch = biscuitScannerHelper.collectBatch()
            if (batch == null) {
                // The previous one is still in progress and will schedule the next scan. It's scheduled here as well,
                // because the previous one may belong to a service which is already destroyed
                postNextScan(powerModeHelper.powerMode().scanInterval)
                return
            }
            reportedBiscuitFailures.clear()
            biscuitFailuresInRow = 0
            if (batch.isEmpty()) quietPeriodTracker.onEmptyScan() else reportQuietPeriod(quietPeriodTracker.onDevicesFound())
            handleScanResult(batch)
        } catch (e: BiscuitException) {
            // Biscuit may be out of range or charging, so keep trying instead of stopping the service
            Timber.w(e)
            reportQuietPeriod(quietPeriodTracker.onInterrupted())
            // Each kind of failure is reported once until the Biscuit works again
            if (reportedBiscuitFailures.add(e.message)) reportError(e)
            biscuitFailuresInRow++
            updateNotification(
                if (e is BiscuitScanRejectedException) {
                    NotificationsHelper.ServiceNotificationContent.BiscuitCannotScan
                } else {
                    NotificationsHelper.ServiceNotificationContent.BiscuitIsNotConnected
                }
            )
            // Biscuit may be turned off for the whole night, don't waste the battery on searching for it
            val isIdle = biscuitFailuresInRow > BISCUIT_FAILURES_TO_SLOW_DOWN && powerModeHelper.powerMode().state != PowerMode.State.SCREEN_ON
            scheduleNextScan(minInterval = if (isIdle) BISCUIT_SLOW_SEARCH_INTERVAL_MS else 0L)
        }
    }

    private fun handleScanResult(batch: List<BleScanDevice>) {
        scope.launch {
            val notificationContent: NotificationsHelper.ServiceNotificationContent = if (batch.isNotEmpty()) {
                handleNonEmptyBatch(batch)
            } else {
                handleEmptyBatch()
            }

            updateNotification(notificationContent)

            scheduleNextScan()
        }
    }

    private fun handleEmptyBatch(): NotificationsHelper.ServiceNotificationContent {
        return when {
            settingsRepository.getUseBiscuit() -> NotificationsHelper.ServiceNotificationContent.NoDataYet
            !locationProvider.isLocationAvailable() -> handleLocationDisabled()
            !bleScannerHelper.isBluetoothEnabled() -> handleBleIsTurnedOffError()
            !permissionHelper.backgroundLocationAllowed() -> handleBackgroundLocationRestricted()
            else -> NotificationsHelper.ServiceNotificationContent.NoDataYet
        }
    }

    private fun handleBackgroundLocationRestricted(): NotificationsHelper.ServiceNotificationContent {
        if (!backgroundLocationRestrictedWasReported) {
            notificationsHelper.notifyBackgroundLocationIsRestricted()
            reportError(IllegalStateException("Can't scan BLE without background location permission due to Android restrictions."))
            backgroundLocationRestrictedWasReported = true
        }
        return NotificationsHelper.ServiceNotificationContent.BackgroundLocationIsRestricted
    }

    private fun handleLocationDisabled(): NotificationsHelper.ServiceNotificationContent {
        if (!locationDisabledWasReported) {
            notificationsHelper.notifyLocationIsTurnedOff()
            reportError(IllegalStateException("The BLE scanner did not return anything. This may happen if geolocation is turned off at the system level. Location access is required to work with BLE on Android."))
            locationDisabledWasReported = true
        }
        return NotificationsHelper.ServiceNotificationContent.LocationIsTurnedOff
    }

    private fun handleBleIsTurnedOffError(): NotificationsHelper.ServiceNotificationContent {
        if (!bluetoothDisabledWasReported) {
            notificationsHelper.notifyBluetoothIsTurnedOff()
            reportError(BleScannerHelper.BluetoothIsNotInitialized())
            bluetoothDisabledWasReported = true
        }
        return NotificationsHelper.ServiceNotificationContent.BluetoothIsTurnedOff
    }

    private suspend fun handleNonEmptyBatch(batch: List<BleScanDevice>): NotificationsHelper.ServiceNotificationContent {
        locationDisabledWasReported = false
        bluetoothDisabledWasReported = false

        batch.forEach { foundDevices.add(it.address) }

        return try {
            updateState(ScannerState.ANALYZING)
            val savingResult = withContext(Dispatchers.Default) {
                saveOrMergeBatchInteractor.execute(batch)
            }

            val matchedProfiles = checkBatchForRadarMatchesInteractor.execute(savingResult.savedBatch)

            Timber.d("Background scan result: known_devices_count=${savingResult.knownDevicesCount}, matched_profiles=${matchedProfiles.count()}")
            withContext(Dispatchers.Main) {
                handleProfileCheckingResult(matchedProfiles)
            }

            failureScanCounter.set(0)

            if (savingResult.knownDevicesCount > 0) {
                NotificationsHelper.ServiceNotificationContent.KnownDevicesAround(batch.size, savingResult.knownDevicesCount)
            } else {
                NotificationsHelper.ServiceNotificationContent.TotalDevicesAround(batch.size)
            }
        } catch (exception: Throwable) {
            currentCoroutineContext().ensureActive() // if the service is stopped, it's not an error
            handleError(exception)
            NotificationsHelper.ServiceNotificationContent.NoDataYet
        }
    }

    private fun handleProfileCheckingResult(profiles: List<CheckBatchForRadarMatchesInteractor.ProfileResult>) {
        if (profiles.isNotEmpty()) {
            notificationsHelper.notifyRadarProfile(profiles)
        }
    }

    private fun scheduleNextScan(minInterval: Long = 0L) {
        if (isDestroyed) return
        updateState(ScannerState.IDLING)
        scanWatchdog.onScannerAlive()
        postNextScan(maxOf(powerModeHelper.powerMode().scanInterval, minInterval))
    }

    private fun postNextScan(interval: Long) {
        if (isDestroyed) return
        handler.removeCallbacks(nextScanRunnable)
        handler.postDelayed(nextScanRunnable, interval)
    }

    private fun reportQuietPeriod(description: String?) {
        if (description == null) return
        applicationScope.launch {
            saveReportInteractor.execute(JournalEntry.Report.Error(title = description, stackTrace = ""))
        }
    }

    private fun reportError(error: Throwable) {
        Timber.e(error)
        // The service may be stopped right after that, but the report has to be saved
        applicationScope.launch {
            val report = JournalEntry.Report.Error(
                title = "[BLE Service Error]: ${error.message ?: error::class.java}",
                stackTrace = error.stackTraceToString(),
            )
            saveReportInteractor.execute(report)
        }
    }

    enum class ScannerState {
        DISABLED, SCANNING, ANALYZING, IDLING;

        fun isActive(): Boolean {
            return this != DISABLED
        }

        fun isProcessing(): Boolean {
            return this == SCANNING || this == ANALYZING
        }
    }

    companion object {
        private const val MAX_FAILURE_SCANS_TO_CLOSE = 10
        private const val BISCUIT_FAILURES_TO_SLOW_DOWN = 10
        private const val BISCUIT_SLOW_SEARCH_INTERVAL_MS = 60 * 1000L
        private const val WAKE_LOCK_TIMEOUT_MS = 5 * 60 * 1000L

        private const val ACTION_STOP_SERVICE = "stop_ble_scan_service"
        private const val ACTION_SCAN_NOW = "ble_scan_now"

        var state = MutableStateFlow(ScannerState.DISABLED)
            private set
        val isActive: Boolean get() = state.value.isActive()

        private fun updateState(newState: ScannerState) {
            Timber.i("Scanner state: $newState")
            state.tryEmit(newState)
        }

        fun observeIsActive(): Flow<Boolean> {
            return state.map { it.isActive() }
                .distinctUntilChanged()
        }

        private fun createCloseServiceIntent(context: Context): Intent {
            return Intent(context, BgScanService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
        }

        fun start(context: Context) {
            val intent = Intent(context, BgScanService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            if (isActive) {
                context.startService(createCloseServiceIntent(context))
            }
        }

        fun scan(context: Context) {
            if (isActive) {
                val intent = Intent(context, BgScanService::class.java).apply {
                    action = ACTION_SCAN_NOW
                }
                context.startService(intent)
            } else {
                start(context)
            }
        }
    }
}