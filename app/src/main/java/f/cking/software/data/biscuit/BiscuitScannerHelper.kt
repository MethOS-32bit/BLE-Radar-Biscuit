package f.cking.software.data.biscuit

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import f.cking.software.data.helpers.BleScannerHelper
import f.cking.software.data.helpers.PowerModeHelper
import f.cking.software.data.repo.SettingsRepository
import f.cking.software.domain.model.BleScanDevice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Collects devices around with an external Biscuit scanner instead of the phone's own radio.
 *
 * The phone only looks for the Biscuit itself, all the detections come from the Biscuit. The Biscuit keeps scanning
 * between batches, so devices found while the app is idling get into the next batch.
 */
class BiscuitScannerHelper(
    private val appContext: Context,
    private val powerModeHelper: PowerModeHelper,
    private val settingsRepository: SettingsRepository,
    private val scope: CoroutineScope,
) {

    enum class State { DISCONNECTED, SEARCHING, CONNECTING, CONNECTED }

    private val mutex = Mutex()
    private val isCollecting = AtomicBoolean(false)
    private val collector = BiscuitDetectionCollector()
    private val scanTracker = BiscuitScanTracker { System.nanoTime() / 1_000_000 }
    private val stateFlow = MutableStateFlow(State.DISCONNECTED)

    @Volatile
    private var connection: BiscuitConnection? = null

    fun observeState(): StateFlow<State> = stateFlow.asStateFlow()

    /**
     * Connects to the Biscuit if needed and collects devices for the duration of a regular scan.
     *
     * @return null if the previous batch is still in progress.
     * @throws BiscuitException if the Biscuit is not available.
     * @throws BleScannerHelper.BluetoothIsNotInitialized if bluetooth is turned off.
     */
    suspend fun collectBatch(): List<BleScanDevice>? {
        if (!isCollecting.compareAndSet(false, true)) return null

        return try {
            // It may wait for the previous connection to be closed
            mutex.withLock { collectBatchLocked() }
        } finally {
            isCollecting.set(false)
        }
    }

    private suspend fun collectBatchLocked(): List<BleScanDevice> {
        try {
            val activeConnection = getOrOpenConnection()
            val receivedLinesBefore = activeConnection.receivedLines
            val isRestarted = ensureScanning(activeConnection)

            delay(powerModeHelper.powerMode().scanDuration)

            if (!activeConnection.isOpen) {
                throw BiscuitException("Connection to Biscuit was lost")
            }
            // Biscuit always answers to a restart. Without it the silence only means that there are no devices around
            if (isRestarted && activeConnection.receivedLines == receivedLinesBefore) {
                throw BiscuitException("Biscuit does not respond")
            }
            return collector.drain(System.currentTimeMillis())
        } catch (e: BiscuitException) {
            closeConnection()
            // Don't lose what was received before the failure. The next batch will try to reconnect
            return collector.drain(System.currentTimeMillis()).ifEmpty { throw e }
        }
    }

    fun disconnect() {
        if (connection == null) return
        scope.launch {
            mutex.withLock {
                try {
                    connection?.takeIf { it.isOpen }?.send(BiscuitProtocol.COMMAND_STOP_SCAN)
                } catch (e: BiscuitException) {
                    Timber.tag(TAG).w(e, "Failed to stop scanning before disconnect")
                } finally {
                    closeConnection()
                    collector.drain(0)
                }
            }
        }
    }

    /**
     * After that the app will connect to the closest Biscuit again.
     */
    fun forgetBiscuit() {
        settingsRepository.setBiscuitAddress(null)
        scanTracker.forgetFirmware()
        disconnect()
    }

    private suspend fun getOrOpenConnection(): BiscuitConnection {
        connection?.takeIf { it.isOpen }?.let { return it }
        closeConnection()

        try {
            stateFlow.value = State.SEARCHING
            val savedAddress = settingsRepository.getBiscuitAddress()
            val device = findBiscuit(savedAddress)

            stateFlow.value = State.CONNECTING
            val newConnection = BiscuitConnection(appContext, device, scope, ::onDetection)
            newConnection.open()
            if (settingsRepository.getBiscuitAddress() != savedAddress) {
                newConnection.close()
                throw BiscuitException("Biscuit was forgotten while connecting")
            }

            connection = newConnection
            settingsRepository.setBiscuitAddress(device.address)
            stateFlow.value = State.CONNECTED
            Timber.tag(TAG).i("Connected to Biscuit ${device.address}")
            return newConnection
        } finally {
            if (connection == null) stateFlow.value = State.DISCONNECTED
        }
    }

    private fun onDetection(detection: BiscuitMessage.Detection) {
        scanTracker.onDetection(detection.address)
        collector.add(detection)
    }

    /** @return true if the scan was restarted */
    private suspend fun ensureScanning(connection: BiscuitConnection): Boolean {
        if (scanTracker.canContinue()) return false

        START_RETRY_DELAYS_MS.forEach { retryDelay ->
            try {
                restartScan(connection)
                return true
            } catch (e: BiscuitScanRejectedException) {
                // The firmware may need some time to release the radio after the previous scan
                Timber.tag(TAG).w(e, "Retry in $retryDelay ms")
                delay(retryDelay)
            }
        }
        restartScan(connection)
        return true
    }

    private suspend fun restartScan(connection: BiscuitConnection) {
        scanTracker.reset()
        connection.sendAndAwait(BiscuitProtocol.COMMAND_STOP_SCAN, STOP_TIMEOUT_MS) {
            it is BiscuitMessage.Status && it.code == BiscuitProtocol.STATUS_READY
        }
        val response = connection.sendAndAwait(BiscuitProtocol.COMMAND_START_BLUETOOTH_SCAN, START_TIMEOUT_MS) {
            it is BiscuitMessage.Response && it.command == "sniffbt"
        }
        if (response is BiscuitMessage.Response && !response.isAccepted) {
            throw BiscuitScanRejectedException(response.details)
        }
        scanTracker.onScanStarted()
    }

    private fun closeConnection() {
        connection?.close()
        connection = null
        scanTracker.reset()
        stateFlow.value = State.DISCONNECTED
    }

    @SuppressLint("MissingPermission")
    private suspend fun findBiscuit(savedAddress: String?): BluetoothDevice {
        val scanner = requireScanner()
        val found = ConcurrentHashMap<String, ScanResult>()
        val savedBiscuit = CompletableDeferred<BluetoothDevice>()

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                found[result.device.address] = result
                if (result.device.address == savedAddress) savedBiscuit.complete(result.device)
            }

            override fun onScanFailed(errorCode: Int) {
                savedBiscuit.completeExceptionally(BiscuitException("Search for Biscuit has failed with error $errorCode"))
            }
        }
        // All Biscuits have the same name, so the service is the only reliable sign.
        // The filter also keeps the search working when the screen is off
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid.fromString(BiscuitProtocol.SERVICE_UUID)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()

        try {
            scanner.startScan(listOf(filter), settings, callback)
            // Without a saved address it waits for the whole period to choose the closest one
            withTimeoutOrNull(if (savedAddress != null) SEARCH_TIMEOUT_MS else FIRST_SEARCH_TIMEOUT_MS) {
                savedBiscuit.await()
            }?.let { return it }
        } finally {
            // Bluetooth might have been turned off during the search
            if (isBluetoothEnabled()) scanner.stopScan(callback)
        }

        return found.values.takeIf { savedAddress == null }?.maxByOrNull { it.rssi }?.device
            ?: throw BiscuitException("Biscuit was not found nearby")
    }

    private fun isBluetoothEnabled(): Boolean {
        return appContext.getSystemService(BluetoothManager::class.java).adapter?.isEnabled == true
    }

    private fun requireScanner(): BluetoothLeScanner {
        if (!isBluetoothEnabled()) throw BleScannerHelper.BluetoothIsNotInitialized()
        return appContext.getSystemService(BluetoothManager::class.java).adapter?.bluetoothLeScanner
            ?: throw BleScannerHelper.BluetoothIsNotInitialized()
    }

    companion object {
        private const val TAG = "BiscuitScannerHelper"
        private const val SEARCH_TIMEOUT_MS = 8_000L
        private const val FIRST_SEARCH_TIMEOUT_MS = 5_000L
        private const val STOP_TIMEOUT_MS = 1_500L
        private const val START_TIMEOUT_MS = 2_000L
        private val START_RETRY_DELAYS_MS = listOf(1_000L, 3_000L)
    }
}
