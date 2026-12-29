package f.cking.software.data.biscuit

import f.cking.software.domain.model.BleScanDevice

/**
 * Accumulates detections between two batches. A Biscuit reports the same device many times and not every report has
 * a name or a payload, so reports are merged to keep everything that was received about the device.
 */
class BiscuitDetectionCollector {

    private val devices = linkedMapOf<String, Record>()

    @Synchronized
    fun add(detection: BiscuitMessage.Detection) {
        val previous = devices[detection.address]
        val advertisement = detection.payload?.let { BiscuitAdvertisement.fromPayload(it, detection.name) }

        devices[detection.address] = Record(
            name = detection.name ?: advertisement?.name ?: previous?.name,
            rssi = detection.rssi,
            isClassic = detection.isClassic || previous?.isClassic == true,
            raw = advertisement?.raw ?: previous?.raw,
            serviceUuids = previous?.serviceUuids.orEmpty() + advertisement?.serviceUuids.orEmpty(),
        )
    }

    /**
     * Returns everything collected since the previous call.
     */
    @Synchronized
    fun drain(scanTimeMs: Long): List<BleScanDevice> {
        val batch = devices.map { (address, record) ->
            BleScanDevice(
                address = address,
                name = record.name,
                scanTimeMs = scanTimeMs,
                scanRecordRaw = record.raw,
                rssi = record.rssi,
                // Bluetooth Classic has only public addresses. For BLE the app resolves the type from the address itself
                addressType = if (record.isClassic) ADDRESS_TYPE_PUBLIC else null,
                deviceClass = null,
                isPaired = false,
                serviceUuids = record.serviceUuids.toList(),
                isConnectable = false,
                isFromBiscuit = true,
            )
        }
        devices.clear()
        return batch
    }

    private class Record(
        val name: String?,
        val rssi: Int,
        val isClassic: Boolean,
        val raw: ByteArray?,
        val serviceUuids: Set<String>,
    )

    companion object {
        private const val ADDRESS_TYPE_PUBLIC = 0 // BluetoothDevice.ADDRESS_TYPE_PUBLIC
    }
}
