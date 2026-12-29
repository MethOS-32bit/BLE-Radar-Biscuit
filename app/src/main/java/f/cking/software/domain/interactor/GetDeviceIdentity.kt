package f.cking.software.domain.interactor

import f.cking.software.concatTwoBytes
import f.cking.software.domain.model.DeviceClass
import f.cking.software.domain.model.ManufacturerInfo

/**
 * Guesses what the device is by the content of its raw advertisement. It works for devices without a name and a system
 * bluetooth class, which is usual for BLE.
 *
 * Apple formats are based on https://github.com/seemoo-lab/AirGuard and https://github.com/theengs/decoder
 */
object GetDeviceIdentity {

    /** @param label human-readable product, it's a product name so it's not translated */
    data class Identity(val label: String, val deviceClass: DeviceClass)

    private const val TYPE_SERVICE_DATA_16 = 0x16.toByte()
    private const val TYPE_MANUFACTURER = 0xFF.toByte()

    private const val MICROSOFT_ID = 0x0006
    private const val SAMSUNG_ID = 0x0075
    private const val IROBOT_ID = 0x0600
    private const val TUYA_ID = 0x07D0
    private const val META_ID = 0x058E
    private const val LUXOTTICA_ID = 0x0D53

    private const val APPLE_OVERFLOW_AREA = 0x01
    private const val APPLE_IBEACON = 0x02
    private const val APPLE_PROXIMITY_PAIRING = 0x07
    private const val APPLE_WATCH_CONNECTION = 0x0B
    private const val APPLE_HANDOFF = 0x0C
    private const val APPLE_NEARBY_INFO = 0x10
    private const val APPLE_FIND_MY = 0x12
    private const val APPLE_IBEACON_LENGTH = 0x15
    private const val APPLE_NEARBY_INFO_WATCH_LENGTH = 5

    private val SAMSUNG_TV_PREFIX = listOf(0x42, 0x04, 0x01, 0x80)
    private val LG_APPLIANCE_REGEX = Regex("^AD_(\\d{3})_")

    private val IBEACON = Identity("iBeacon", DeviceClass.Beacon.IBeacon)
    private val AIRTAG = Identity("AirTag", DeviceClass.Beacon.AirTag)
    private val AIRPODS = Identity("AirPods or Beats", DeviceClass.AudioVideo.Headphones)
    private val APPLE_WATCH = Identity("Apple Watch", DeviceClass.Wearable.WristWatch)
    private val FIND_MY_ACCESSORY = Identity("Find My accessory", DeviceClass.Beacon.Uncategorised)
    private val IPHONE = Identity("iPhone or iPad", DeviceClass.Phone.Smartphone)
    private val APPLE_PERSONAL = Identity("iPhone, iPad or Mac", DeviceClass.Phone.Uncategorised)
    private val APPLE_DEVICE = Identity("Apple device", DeviceClass.Unknown)
    private val TV = Identity("TV", DeviceClass.AudioVideo.VideoDisplayAndLoudspeaker)

    /** The same device sends messages of different types, the most specific one wins */
    private val APPLE_PRIORITY = listOf(IBEACON, AIRTAG, AIRPODS, APPLE_WATCH, FIND_MY_ACCESSORY, IPHONE, APPLE_PERSONAL, APPLE_DEVICE)

    private val AIRPODS_MODELS = mapOf(
        0x0220 to "AirPods 1",
        0x0F20 to "AirPods 2",
        0x0E20 to "AirPods Pro",
        0x1420 to "AirPods Pro 2",
        0x2420 to "AirPods Pro 2 (USB-C)",
        0x0A20 to "AirPods Max",
        0x0320 to "Powerbeats 3",
        0x0520 to "BeatsX",
        0x0620 to "Beats Solo 3",
    )

    private val LG_APPLIANCES = mapOf(
        "101" to "refrigerator",
        "201" to "washing machine",
        "202" to "dryer",
        "204" to "dishwasher",
        "301" to "oven",
        "401" to "air conditioner",
    )

    fun execute(raw: ByteArray?, name: String?): Identity? {
        return raw?.let(::getByAdvertisement) ?: name?.let(::getByName)
    }

    fun getCompanyIds(raw: ByteArray): List<Int> = getManufacturerFrames(raw).map { it.first }

    /**
     * Many devices, trackers for example, declare their service only in the service data.
     * @return 16-bit UUIDs in lower case.
     */
    fun getServiceDataUuids(raw: ByteArray): List<String> {
        return GetBleRecordFramesFromRawInteractor().execute(raw)
            .filter { it.type == TYPE_SERVICE_DATA_16 && it.data.size >= 2 }
            .map { "%04x".format(concatTwoBytes(it.data[1], it.data[0])) }
    }

    private fun getManufacturerFrames(raw: ByteArray): List<Pair<Int, List<Int>>> {
        return GetBleRecordFramesFromRawInteractor().execute(raw)
            .filter { it.type == TYPE_MANUFACTURER && it.data.size >= 2 }
            .map { frame -> concatTwoBytes(frame.data[1], frame.data[0]) to frame.data.drop(2).map { it.toInt() and 0xFF } }
    }

    private fun getByAdvertisement(raw: ByteArray): Identity? {
        val frames = getManufacturerFrames(raw)
        val apple = frames.filter { it.first == ManufacturerInfo.APPLE_ID }.flatMap { parseAppleMessages(it.second) }
        if (apple.isNotEmpty()) {
            return apple.minBy { message -> APPLE_PRIORITY.indexOfFirst { it.deviceClass == message.deviceClass } }
        }

        return frames.firstNotNullOfOrNull { (companyId, payload) ->
            when (companyId) {
                MICROSOFT_ID -> parseMicrosoft(payload)
                SAMSUNG_ID -> TV.takeIf { payload.take(SAMSUNG_TV_PREFIX.size) == SAMSUNG_TV_PREFIX }
                IROBOT_ID -> Identity("Robot vacuum", DeviceClass.Toy.Robot)
                TUYA_ID -> Identity("Smart home device", DeviceClass.Unknown)
                META_ID, LUXOTTICA_ID -> Identity("Smart glasses or VR headset", DeviceClass.Wearable.Glasses)
                else -> null
            }
        }
    }

    /** Apple payload is a sequence of type-length-value messages */
    private fun parseAppleMessages(payload: List<Int>): List<Identity> {
        val result = mutableListOf<Identity>()
        var position = 0
        while (position + 1 < payload.size) {
            val type = payload[position]
            // The overflow area has no length and always takes the rest of the message
            val length = if (type == APPLE_OVERFLOW_AREA) payload.size - position - 2 else payload[position + 1]
            val value = payload.drop(position + 2).take(length)

            result += when (type) {
                APPLE_OVERFLOW_AREA -> IPHONE // iOS apps advertising in background
                APPLE_IBEACON -> if (length == APPLE_IBEACON_LENGTH) IBEACON else APPLE_DEVICE
                APPLE_PROXIMITY_PAIRING -> parseAirPods(value)
                APPLE_WATCH_CONNECTION -> APPLE_WATCH
                APPLE_HANDOFF -> APPLE_PERSONAL
                APPLE_NEARBY_INFO -> {
                    val isWatch = length == APPLE_NEARBY_INFO_WATCH_LENGTH && value.getOrNull(1).let { it == 0x98 || it == 0x18 }
                    if (isWatch) APPLE_WATCH else APPLE_PERSONAL
                }
                APPLE_FIND_MY -> parseFindMy(value)
                else -> APPLE_DEVICE
            }
            position += 2 + length
        }
        return result
    }

    private fun parseAirPods(value: List<Int>): Identity {
        val model = if (value.size > 2 && value[0] == 1) AIRPODS_MODELS[(value[1] shl 8) or value[2]] else null
        return if (model != null) AIRPODS.copy(label = model) else AIRPODS
    }

    /** Find My message, bits 4-5 of the status are the type of the device */
    private fun parseFindMy(value: List<Int>): Identity {
        return when ((value.firstOrNull() ?: 0) shr 4 and 0b11) {
            0b01 -> AIRTAG
            0b10 -> FIND_MY_ACCESSORY
            0b11 -> AIRPODS
            else -> APPLE_DEVICE
        }
    }

    /** Connected Devices Platform beacon, see [MS-CDP] 2.2.2.2.3 */
    private fun parseMicrosoft(payload: List<Int>): Identity? {
        if (payload.size < 2 || payload[0] != 1) return null
        return when (payload[1] and 0x1F) {
            1 -> Identity("Xbox", DeviceClass.AudioVideo.VideoGamingToy)
            6, 7, 8 -> Identity("Phone or tablet", DeviceClass.Phone.Smartphone)
            9 -> Identity("Windows PC", DeviceClass.Computer.Desktop)
            15 -> Identity("Windows laptop", DeviceClass.Computer.Laptop)
            16 -> Identity("Windows tablet", DeviceClass.Computer.Uncategorised)
            else -> null
        }
    }

    private fun getByName(name: String): Identity? {
        val lgAppliance = LG_APPLIANCE_REGEX.find(name)?.groupValues?.get(1)
        return when {
            lgAppliance != null -> Identity("LG ${LG_APPLIANCES[lgAppliance] ?: "home appliance"}", DeviceClass.Unknown)
            name.contains("QLED") || name.contains("OLED") -> TV
            else -> null
        }
    }
}
