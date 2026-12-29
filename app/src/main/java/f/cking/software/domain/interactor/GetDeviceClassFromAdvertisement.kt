package f.cking.software.domain.interactor

import f.cking.software.concatTwoBytes
import f.cking.software.domain.model.DeviceClass
import f.cking.software.domain.model.ManufacturerInfo

/**
 * Resolves a device type by the content of its raw advertisement. It works for devices without a name and a system
 * bluetooth class, which is usual for BLE.
 */
object GetDeviceClassFromAdvertisement {

    private const val TYPE_SERVICE_DATA_16 = 0x16.toByte()
    private const val TYPE_MANUFACTURER = 0xFF.toByte()

    private const val MICROSOFT_ID = 0x0006
    private const val META_ID = 0x058E
    private const val LUXOTTICA_ID = 0x0D53

    private const val APPLE_IBEACON = 0x02
    private const val APPLE_PROXIMITY_PAIRING = 0x07
    private const val APPLE_WATCH_CONNECTION = 0x0B
    private const val APPLE_FIND_MY = 0x12
    private const val APPLE_IBEACON_LENGTH = 0x15
    private const val APPLE_FIND_MY_LENGTH = 0x19

    fun execute(raw: ByteArray): DeviceClass {
        return GetBleRecordFramesFromRawInteractor().execute(raw)
            .filter { it.type == TYPE_MANUFACTURER && it.data.size > 2 }
            .map { frame ->
                val payload = frame.data.drop(2).map { it.toInt() and 0xFF }
                when (concatTwoBytes(frame.data[1], frame.data[0])) {
                    ManufacturerInfo.APPLE_ID -> getAppleClass(payload)
                    MICROSOFT_ID -> getMicrosoftClass(payload)
                    META_ID, LUXOTTICA_ID -> DeviceClass.Wearable.Glasses
                    else -> DeviceClass.Unknown
                }
            }
            .firstOrNull { it != DeviceClass.Unknown }
            ?: DeviceClass.Unknown
    }

    /**
     * Many devices, trackers for example, declare their service only in the service data.
     * @return 16-bit UUIDs in lower case.
     */
    fun getServiceDataUuids(raw: ByteArray): List<String> {
        return GetBleRecordFramesFromRawInteractor().execute(raw)
            .filter { it.type == TYPE_SERVICE_DATA_16 && it.data.size >= 2 }
            .map { "%04x".format(concatTwoBytes(it.data[1], it.data[0])) }
    }

    /** Apple payload is a sequence of type-length-value messages */
    private fun getAppleClass(payload: List<Int>): DeviceClass {
        var position = 0
        while (position + 1 < payload.size) {
            val type = payload[position]
            val length = payload[position + 1]
            val firstByte = payload.getOrNull(position + 2)

            when {
                type == APPLE_IBEACON && length == APPLE_IBEACON_LENGTH -> return DeviceClass.Beacon.IBeacon
                type == APPLE_PROXIMITY_PAIRING -> return DeviceClass.AudioVideo.Headphones
                type == APPLE_WATCH_CONNECTION -> return DeviceClass.Wearable.WristWatch
                // Bits 4-5 of the status are the type of the lost device
                type == APPLE_FIND_MY && length == APPLE_FIND_MY_LENGTH && firstByte != null -> return when ((firstByte shr 4) and 0b11) {
                    0b01 -> DeviceClass.Beacon.AirTag
                    0b10 -> DeviceClass.Beacon.Uncategorised
                    0b11 -> DeviceClass.AudioVideo.Headphones
                    else -> DeviceClass.Unknown // iPhone, iPad or Mac
                }
            }
            position += 2 + length
        }
        return DeviceClass.Unknown
    }

    /** Connected Devices Platform beacon, see [MS-CDP] 2.2.2.2.3 */
    private fun getMicrosoftClass(payload: List<Int>): DeviceClass {
        if (payload.size < 2 || payload[0] != 1) return DeviceClass.Unknown
        return when (payload[1] and 0x1F) {
            1 -> DeviceClass.AudioVideo.VideoGamingToy
            6, 7, 8 -> DeviceClass.Phone.Smartphone
            9 -> DeviceClass.Computer.Desktop
            15 -> DeviceClass.Computer.Laptop
            16 -> DeviceClass.Computer.Uncategorised
            else -> DeviceClass.Unknown
        }
    }
}
