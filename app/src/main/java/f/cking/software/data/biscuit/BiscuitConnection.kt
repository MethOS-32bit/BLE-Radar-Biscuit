package f.cking.software.data.biscuit

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.time.ZonedDateTime
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/**
 * A single GATT link to a Biscuit. It can't be reused after it was closed.
 */
@SuppressLint("MissingPermission")
class BiscuitConnection(
    private val context: Context,
    private val device: BluetoothDevice,
    private val scope: CoroutineScope,
    private val onDetection: (BiscuitMessage.Detection) -> Unit,
) {

    private enum class Operation { CONNECT, MTU, DISCOVER, SUBSCRIBE, WRITE }

    private class PendingOperation(val type: Operation, val result: CompletableDeferred<Boolean>)

    private class Waiter(val predicate: (BiscuitMessage) -> Boolean, val result: CompletableDeferred<BiscuitMessage>)

    // Android executes only one GATT operation at a time and silently drops the others
    private val operationMutex = Mutex()
    private val lineBuffer = BiscuitLineBuffer()
    private val waiters = CopyOnWriteArrayList<Waiter>()

    @Volatile
    private var pendingOperation: PendingOperation? = null

    @Volatile
    private var gatt: BluetoothGatt? = null

    @Volatile
    private var commandCharacteristic: BluetoothGattCharacteristic? = null

    @Volatile
    var isOpen: Boolean = false
        private set

    /** How many lines were received, allows to detect a stuck link */
    @Volatile
    var receivedLines: Long = 0
        private set

    private val callback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                complete(Operation.CONNECT, true)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                Timber.tag(TAG).i("Biscuit is disconnected, status: $status")
                close()
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            complete(Operation.MTU, status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            complete(Operation.DISCOVER, status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            complete(Operation.SUBSCRIBE, status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            complete(Operation.WRITE, status == BluetoothGatt.GATT_SUCCESS)
        }

        // Android 13+
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            onNotification(value)
        }

        @Deprecated("Used by the system on Android 12 and below")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            characteristic.value?.let(::onNotification)
        }
    }

    suspend fun open() {
        try {
            operationMutex.withLock {
                executeLocked(Operation.CONNECT, CONNECT_TIMEOUT_MS) {
                    gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
                    gatt != null
                }
            }
            // A lower MTU works too, just slower, so the result is not important
            execute(Operation.MTU, isRequired = false) { it.requestMtu(MTU) }
            execute(Operation.DISCOVER) { it.discoverServices() }

            val service = requireGatt().getService(UUID.fromString(BiscuitProtocol.SERVICE_UUID))
            val response = service?.getCharacteristic(UUID.fromString(BiscuitProtocol.RESPONSE_CHARACTERISTIC_UUID))
            commandCharacteristic = service?.getCharacteristic(UUID.fromString(BiscuitProtocol.COMMAND_CHARACTERISTIC_UUID))
            if (response == null || commandCharacteristic == null) {
                throw BiscuitException("The connected device does not support the Biscuit protocol")
            }

            // Biscuit does not send anything until notifications are enabled
            subscribe(response)
            isOpen = true
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    suspend fun send(command: String) {
        execute(Operation.WRITE) { gatt ->
            val characteristic = commandCharacteristic ?: throw BiscuitException("Biscuit is not connected")
            val bytes = command.toByteArray()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeCharacteristic(characteristic, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == GATT_WRITE_STARTED
            } else {
                writeLegacy(gatt, characteristic, bytes)
            }
        }
    }

    /**
     * Sends the command and waits for the message matching the predicate.
     * @return null if there was no such message in time.
     */
    suspend fun sendAndAwait(command: String, timeoutMs: Long, predicate: (BiscuitMessage) -> Boolean): BiscuitMessage? {
        // It must be registered before sending, the response may come before the write operation is finished
        val waiter = Waiter(predicate, CompletableDeferred())
        waiters.add(waiter)
        return try {
            send(command)
            withTimeoutOrNull(timeoutMs) { waiter.result.await() }
        } finally {
            waiters.remove(waiter)
        }
    }

    fun close() {
        isOpen = false
        val current = gatt
        gatt = null
        commandCharacteristic = null
        current?.disconnect()
        current?.close()

        val error = BiscuitException("Connection to Biscuit was lost")
        pendingOperation?.result?.completeExceptionally(error)
        waiters.forEach { it.result.completeExceptionally(error) }
    }

    private suspend fun subscribe(characteristic: BluetoothGattCharacteristic) {
        execute(Operation.SUBSCRIBE) { gatt ->
            val descriptor = characteristic.getDescriptor(UUID.fromString(CLIENT_CONFIG_DESCRIPTOR_UUID))
                ?: throw BiscuitException("Biscuit does not support notifications")
            val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE

            gatt.setCharacteristicNotification(characteristic, true) && if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeDescriptor(descriptor, value) == GATT_WRITE_STARTED
            } else {
                writeLegacy(gatt, descriptor, value)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun writeLegacy(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, bytes: ByteArray): Boolean {
        characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        characteristic.value = bytes
        return gatt.writeCharacteristic(characteristic)
    }

    @Suppress("DEPRECATION")
    private fun writeLegacy(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, bytes: ByteArray): Boolean {
        descriptor.value = bytes
        return gatt.writeDescriptor(descriptor)
    }

    private suspend fun execute(
        type: Operation,
        isRequired: Boolean = true,
        start: (BluetoothGatt) -> Boolean,
    ) = operationMutex.withLock {
        executeLocked(type, OPERATION_TIMEOUT_MS, isRequired) { start(requireGatt()) }
    }

    private suspend fun executeLocked(type: Operation, timeoutMs: Long, isRequired: Boolean = true, start: () -> Boolean) {
        val result = CompletableDeferred<Boolean>()
        pendingOperation = PendingOperation(type, result)
        try {
            val isSuccess = start() && withTimeoutOrNull(timeoutMs) { result.await() } == true
            if (!isSuccess && isRequired) {
                throw BiscuitException("Biscuit connection has failed on $type")
            }
        } finally {
            pendingOperation = null
        }
    }

    private fun complete(type: Operation, isSuccess: Boolean) {
        // The type is checked because some callbacks may come without a request, for example MTU changes
        pendingOperation?.takeIf { it.type == type }?.result?.complete(isSuccess)
    }

    private fun requireGatt(): BluetoothGatt = gatt ?: throw BiscuitException("Biscuit is not connected")

    private fun onNotification(value: ByteArray) {
        lineBuffer.append(value).forEach { line ->
            receivedLines++
            val message = BiscuitProtocol.parse(line)
            when (message) {
                is BiscuitMessage.Detection -> onDetection(message)
                is BiscuitMessage.TimeRequest -> syncTime()
                is BiscuitMessage.Error, is BiscuitMessage.Unknown -> Timber.tag(TAG).w("Biscuit: $line")
                else -> Timber.tag(TAG).d("Biscuit: $line")
            }
            waiters.forEach { if (it.predicate(message)) it.result.complete(message) }
        }
    }

    private fun syncTime() {
        scope.launch {
            try {
                send(BiscuitProtocol.timeSyncCommand(ZonedDateTime.now()))
            } catch (e: BiscuitException) {
                // Not critical, Biscuit repeats the request until it's answered
                Timber.tag(TAG).w(e, "Failed to sync time")
            }
        }
    }

    companion object {
        private const val TAG = "BiscuitConnection"
        private const val CLIENT_CONFIG_DESCRIPTOR_UUID = "00002902-0000-1000-8000-00805f9b34fb"
        private const val MTU = 517
        private const val GATT_WRITE_STARTED = 0 // BluetoothStatusCodes.SUCCESS, requires API 31
        private const val CONNECT_TIMEOUT_MS = 15_000L
        private const val OPERATION_TIMEOUT_MS = 5_000L
    }
}

open class BiscuitException(message: String) : RuntimeException(message)

class BiscuitScanRejectedException(details: String) : BiscuitException("Biscuit has rejected the scan: $details")
