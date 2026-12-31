package f.cking.software.domain.interactor

import f.cking.software.concatTwoBytes
import f.cking.software.domain.model.DeviceClass
import f.cking.software.domain.model.ManufacturerInfo

/**
 * Guesses what the device is by the content of its raw advertisement. It works for devices without a name and a system
 * bluetooth class, which is usual for BLE.
 *
 * Apple formats are based on https://github.com/seemoo-lab/AirGuard and https://github.com/theengs/decoder
 * The other signs were checked on real scans where the same devices were seen with their names.
 */
object GetDeviceIdentity {

    /** @param label human-readable product, it's a product name so it's not translated */
    data class Identity(val label: String, val deviceClass: DeviceClass)

    private const val TYPE_SERVICE_DATA_16 = 0x16.toByte()
    private const val TYPE_MANUFACTURER = 0xFF.toByte()
    private const val TYPE_MESH_BEACON = 0x2B.toByte()

    private const val MICROSOFT_ID = 0x0006
    private const val SAMSUNG_ID = 0x0075
    const val ECOFLOW_ID = 0xB5B5 // not registered
    private const val EPSON_ID = 0x0040
    private const val NINTENDO_ID = 0x0553
    private const val TBS_ID = 0x05C9
    private const val MIDEA_ID = 0x06A8
    private const val DOMETIC_ID = 0x0845
    private const val DJI_ID = 0x08AA
    private const val GARMIN_ID = 0x0087
    private const val HAIER_ID = 0x0929
    private const val GOPRO_ID = 0x02F2
    private const val SHOKZ_ID = 0x0CAC
    private const val WELLINGTON_ID = 0x0578
    private const val DYSON_ID = 0x0A12
    private const val HOLMAN_ID = 0x0374
    private const val VICTRON_ID = 0x02E1
    private const val FABTRONICS_ID = 0x0447
    const val GOODWE_ID = 0x4F47 // not registered, it is the beginning of "GOODWE" in ASCII
    private const val IBM_ID = 0x0003
    private const val LOGITECH_SERVICE = "fe61"
    private const val IROBOT_ID = 0x0600
    private const val TUYA_ID = 0x07D0
    private const val META_ID = 0x058E
    private const val LUXOTTICA_ID = 0x0D53

    private const val FUJIFILM_ID = 0x04D8
    private const val CANON_ID = 0x01A9
    private const val CANON_CAMERA_SERVICE = "000100000000"
    private const val NINEBOT_ID = 0x424E // not registered, "NB" in ASCII

    private const val APPLE_OVERFLOW_AREA = 0x01
    private const val APPLE_IBEACON = 0x02
    private const val APPLE_PROXIMITY_PAIRING = 0x07
    private const val APPLE_WATCH_CONNECTION = 0x0B
    private const val APPLE_HANDOFF = 0x0C
    private const val APPLE_NEARBY_INFO = 0x10
    private const val APPLE_FIND_MY = 0x12
    private const val APPLE_IBEACON_LENGTH = 0x15
    const val ORBIT_ID = 0x047F // is registered to another company, but it's what Orbit devices send

    private val QUICK_SHARE_PREFIX = listOf(0x2C, 0xFE, 0xFC, 0x12, 0x8E).map { it.toByte() }
    private const val TYPE_TX_POWER = 0x0A.toByte()
    private val TYPES_UUID_16 = setOf<Byte>(0x02, 0x03)
    private val TYPES_UUID_128 = setOf<Byte>(0x06, 0x07)

    private val BATTERY_CAPACITY_REGEX = Regex("\\d\\s?Ah\\b", RegexOption.IGNORE_CASE) // "Ranger 125Ah"
    private val BATTERY_MONITOR_REGEX = Regex("^(iTECH|[DS]P04S)\\d", RegexOption.IGNORE_CASE)
    private val LITHIUM_BATTERY_REGEX = Regex("^LT[0-9A-Z]{2,3}X\\d{4}[A-Z]\\d{4}[A-Z]\\d{5}$") // "LT15BX3725A2525E60166"
    private val LITHIUM_PACK_REGEX = Regex("^(SPB-?20\\d{6}|AL12\\d{3}BT\\d)") // "SPB20240611010483", "AL12105BT260118077"
    private val VEHICLE_TRACKER_REGEX = Regex("^(FM[A-Z]\\d{3}_\\d{7}|TFT_BLE_\\d{15})") // Teltonika, the digits are a part of IMEI
    private val GALAXY_BUDS_REGEX = Regex("^(Galaxy )?Buds\\d")
    private val LG_APPLIANCE_REGEX = Regex("^AD_(\\d{3})_")
    private val TESLA_IBEACON_UUID = hexToInts("74278bdab64445208f0c720eaf059935")

    private val IBEACON = Identity("iBeacon", DeviceClass.Beacon.IBeacon)
    private val TESLA = Identity("Tesla car", DeviceClass.AudioVideo.CarAudio)
    private val AIRTAG = Identity("AirTag", DeviceClass.Beacon.AirTag)
    private val AIRPODS = Identity("AirPods or Beats", DeviceClass.AudioVideo.Headphones)
    private val APPLE_WATCH = Identity("Apple Watch", DeviceClass.Wearable.WristWatch)
    private val FIND_MY_ACCESSORY = Identity("Find My accessory", DeviceClass.Beacon.Uncategorised)
    private val IPHONE = Identity("iPhone", DeviceClass.Phone.Smartphone)
    private val IPAD = Identity("iPad", DeviceClass.Phone.Smartphone)
    private val IPAD_OR_MAC = Identity("iPad or Mac", DeviceClass.Computer.Uncategorised)
    private val IOS_DEVICE = Identity("iPhone or iPad", DeviceClass.Phone.Smartphone)
    private val APPLE_PERSONAL = Identity("iPhone, iPad or Mac", DeviceClass.Phone.Uncategorised)
    private val APPLE_DEVICE = Identity("Apple device", DeviceClass.Unknown)

    /** The same device sends messages of different types, the most specific one wins */
    private val APPLE_PRIORITY =
        listOf(TESLA, IBEACON, AIRTAG, AIRPODS, APPLE_WATCH, FIND_MY_ACCESSORY, IPAD, IPHONE, IPAD_OR_MAC, IOS_DEVICE, APPLE_PERSONAL, APPLE_DEVICE)

    private val GARMIN = Identity("Garmin device", DeviceClass.Unknown)
    private val DJI = Identity("DJI device", DeviceClass.Unknown)

    /** They don't tell much about the product, so a known name is better. iBeacon is only a format used by many products */
    private val GENERAL_IDENTITIES = setOf(IBEACON, GARMIN, DJI)

    private val ANDROID_PHONE = Identity("Android phone or tablet", DeviceClass.Phone.Smartphone)

    private val SAMSUNG_TV = Identity("Samsung TV", DeviceClass.AudioVideo.VideoDisplayAndLoudspeaker)
    private val SAMSUNG_PREFIXES = listOf(
        hexToInts("42048340") to Identity("Samsung soundbar", DeviceClass.AudioVideo.Loudspeaker),
        hexToInts("420401") to SAMSUNG_TV,
        hexToInts("021834") to SAMSUNG_TV,
        hexToInts("021844") to SAMSUNG_TV,
        hexToInts("021861") to Identity("Samsung phone", DeviceClass.Phone.Smartphone),
        hexToInts("0100020001") to Identity("Samsung Galaxy Watch", DeviceClass.Wearable.WristWatch),
    )

    /** Suffixes are used for 128-bit UUIDs. The order is important, general platforms go last */
    private val SERVICES = listOf(
        "4fafc2011fb5459e8fccc5c9c331914b" to Identity("Biscuit scanner", DeviceClass.Unknown),
        "425944204155544f" to Identity("BYD car", DeviceClass.AudioVideo.CarAudio), // "BYD AUTO" in ASCII
        "4500000198b74e29a03f1601746430" to Identity("Pool equipment", DeviceClass.Unknown),
        "c521f0000d704d4f8e4340d84c50ab38" to Identity("Irrigation controller", DeviceClass.Unknown),
        "fd50" to Identity("Smart home device", DeviceClass.Unknown), // Tuya
        "cbbfe0e1f7f3420684e084cbb3d09dfc" to Identity("Android TV", DeviceClass.AudioVideo.VideoDisplayAndLoudspeaker),
        "3e1d50cd7e3e427d8e1cb78aa87fe624" to Identity("Phone or tablet with Spotify", DeviceClass.Phone.Smartphone),
        "fe00" to Identity("Amazon Echo or other Amazon device", DeviceClass.Unknown),
        "0000e0ff3c17d2938e4814fe2e4da212" to Identity("Solar inverter", DeviceClass.Unknown), // GoodWe
        "a201" to Identity("Smart home device", DeviceClass.Unknown), // Tuya
        "feaf" to Identity("Google Nest device", DeviceClass.Unknown),
        "fe0e" to Identity("Setec power equipment", DeviceClass.Unknown), // caravans
        "fe0f" to Identity("Philips Hue light", DeviceClass.Unknown),
        "fd5f" to Identity("Smart glasses or VR headset", DeviceClass.Wearable.Glasses), // Meta
        "fdf7" to Identity("HP printer", DeviceClass.Unknown),
        "fe1f" to GARMIN,
        "fd63" to Identity("Fitbit", DeviceClass.Wearable.WristWatch),
        "fd62" to Identity("Fitbit", DeviceClass.Wearable.WristWatch),
        "fea0" to Identity("Google Home or Chromecast", DeviceClass.Unknown),
        "fe78" to Identity("HP printer", DeviceClass.Unknown),
        "ff09" to Identity("Anker power equipment", DeviceClass.Unknown),
        "febe" to Identity("Bose speaker or headphones", DeviceClass.AudioVideo.Uncategorised),
        "fe07" to Identity("Sonos speaker", DeviceClass.AudioVideo.Loudspeaker),
        "fddf" to Identity("JBL audio device", DeviceClass.AudioVideo.Uncategorised),
        "feed" to Identity("Tile tracker", DeviceClass.Beacon.Uncategorised),
        "fd59" to Identity("Samsung SmartTag", DeviceClass.Beacon.SmartTag),
        "fd5a" to Identity("Samsung SmartTag", DeviceClass.Beacon.SmartTag),
        "fcb2" to Identity("Tracker tag", DeviceClass.Beacon.Uncategorised),
        "fd69" to Identity("Samsung device", DeviceClass.Unknown),
        "fe2c" to Identity("Headphones or earbuds", DeviceClass.AudioVideo.Headphones), // Google Fast Pair
        "fcf1" to ANDROID_PHONE,
        "fe9f" to Identity("Google device", DeviceClass.Unknown),
        "fef3" to Identity("Android device", DeviceClass.Phone.Uncategorised),
    )

    private val NAMES = listOf(
        // It goes before TVs because of names like "OLED gradient lightstrip"
        "lightstrip" to Identity("Smart light", DeviceClass.Unknown),
        "Bose" to Identity("Bose speaker or headphones", DeviceClass.AudioVideo.Uncategorised),
        "XRS-" to Identity("UHF CB radio", DeviceClass.Unknown), // GME
        "opener_" to Identity("Gate or garage opener", DeviceClass.Unknown),
        "CFX3" to Identity("Portable fridge", DeviceClass.Unknown), // Dometic
        "Schlage" to Identity("Smart lock", DeviceClass.Unknown),
        "Square Reader" to Identity("Card reader", DeviceClass.Unknown),
        "OBDII" to Identity("Car diagnostic adapter", DeviceClass.AudioVideo.CarAudio),
        "OBD2" to Identity("Car diagnostic adapter", DeviceClass.AudioVideo.CarAudio),
        "SkyQ" to Identity("TV remote", DeviceClass.Unknown),
        "Battery Monitor" to Identity("Battery monitor", DeviceClass.Unknown),
        "SmartShunt" to Identity("Battery monitor", DeviceClass.Unknown),
        "OBD-" to Identity("Car diagnostic adapter", DeviceClass.AudioVideo.CarAudio),
        "LMU_" to Identity("Vehicle GPS unit", DeviceClass.AudioVideo.CarAudio),
        "ULTIMATE9" to Identity("Car accessory", DeviceClass.AudioVideo.CarAudio),
        "RVLevel" to Identity("Caravan leveller", DeviceClass.Unknown),
        "LEDBLE" to Identity("Smart light", DeviceClass.Unknown),
        "BLEDIM" to Identity("Smart light", DeviceClass.Unknown),
        "SRS-" to Identity("Sony speaker", DeviceClass.AudioVideo.Loudspeaker),
        "soundcore" to Identity("Soundcore audio device", DeviceClass.AudioVideo.Uncategorised),
        "Shokz" to Identity("Headphones or earbuds", DeviceClass.AudioVideo.Headphones),
        "HUAWEI WATCH" to Identity("Huawei watch", DeviceClass.Wearable.WristWatch),
        "OM8-" to Identity("DJI Osmo Mobile 8 gimbal", DeviceClass.Unknown),
        "Galaxy Watch" to Identity("Samsung Galaxy Watch", DeviceClass.Wearable.WristWatch),
        "BlazePod" to Identity("Training light", DeviceClass.Unknown),
        "QLED" to Identity("TV", DeviceClass.AudioVideo.VideoDisplayAndLoudspeaker),
        "OLED" to Identity("TV", DeviceClass.AudioVideo.VideoDisplayAndLoudspeaker),
        "Beats" to AIRPODS,
        "WH-1000X" to Identity("Headphones or earbuds", DeviceClass.AudioVideo.Headphones),
        "webOS TV" to Identity("LG TV", DeviceClass.AudioVideo.VideoDisplayAndLoudspeaker),
        "ULT WEAR" to Identity("Headphones or earbuds", DeviceClass.AudioVideo.Headphones), // Sony
        "JBL" to Identity("JBL audio device", DeviceClass.AudioVideo.Uncategorised),
        "Forerunner" to Identity("Garmin watch", DeviceClass.Wearable.WristWatch),
        "POOL" to Identity("Pool equipment", DeviceClass.Unknown),
        "BlackVue" to Identity("Dash cam", DeviceClass.AudioVideo.VideoCamera),
        "70mai" to Identity("Dash cam", DeviceClass.AudioVideo.VideoCamera),
        "Tesla Keyfob" to Identity("Car key", DeviceClass.Unknown),
        "CarKey" to Identity("Car key", DeviceClass.Unknown),
        "ARBCAN" to Identity("Car accessory", DeviceClass.AudioVideo.CarAudio),
        "SPEN" to Identity("Samsung S Pen", DeviceClass.Unknown),
        "Slim Folio" to Identity("Keyboard", DeviceClass.Unknown),
        "BYD" to Identity("BYD car", DeviceClass.AudioVideo.CarAudio),
        "DashView" to Identity("Dash cam", DeviceClass.AudioVideo.VideoCamera),
        "CelFi" to Identity("Mobile signal booster", DeviceClass.Unknown),
        "WLA-" to Identity("Solar inverter", DeviceClass.Unknown), // GoodWe
        "Aiper" to Identity("Robot cleaner", DeviceClass.Toy.Robot),
        "BMS-" to Identity("Battery monitor", DeviceClass.Unknown),
        "Minn Kota" to Identity("Boat motor", DeviceClass.Unknown),
        "Klipsch" to Identity("Speaker", DeviceClass.AudioVideo.Loudspeaker),
        "PWS" to Identity("Weather station", DeviceClass.Unknown), // personal weather station
        "TPMS" to Identity("Tyre pressure sensor", DeviceClass.AudioVideo.CarAudio),
        "SP105E" to Identity("Smart light", DeviceClass.Unknown), // LED strip controller
        "WHOOP" to Identity("WHOOP fitness band", DeviceClass.Wearable.Uncategorised),
        "SmartSolar" to Identity("Solar or battery equipment", DeviceClass.Unknown), // Victron
        "BT-TH-" to Identity("Solar or battery equipment", DeviceClass.Unknown), // Renogy
        "MPPT" to Identity("Solar or battery equipment", DeviceClass.Unknown),
        "LE_WF-" to Identity("Headphones or earbuds", DeviceClass.AudioVideo.Headphones), // Sony
        "LE_WH-" to Identity("Headphones or earbuds", DeviceClass.AudioVideo.Headphones), // Sony
        "FineVu" to Identity("Dash cam", DeviceClass.AudioVideo.VideoCamera),
        "BAT-BT-" to Identity("Irrigation controller", DeviceClass.Unknown), // Rain Bird
        "OfficeJet" to Identity("HP printer", DeviceClass.Unknown),
        "ZQ630" to Identity("Label printer", DeviceClass.Unknown), // Zebra
        "Yuka-" to Identity("Robot lawn mower", DeviceClass.Toy.Robot), // Mammotion
        "Apple Pencil" to Identity("Apple Pencil", DeviceClass.Unknown),
        "Tribit" to Identity("Speaker", DeviceClass.AudioVideo.Loudspeaker),
        "SKG Watch" to Identity("Smart watch", DeviceClass.Wearable.WristWatch),
        "SpinTouch" to Identity("Pool equipment", DeviceClass.Unknown), // LaMotte water tester
        "TBB_" to Identity("Solar or battery equipment", DeviceClass.Unknown), // TBB Power, caravans
        "INTELLI-Grid" to Identity("Solar or battery equipment", DeviceClass.Unknown), // TBB Power
        "xiaoxiang BMS" to Identity("Battery monitor", DeviceClass.Unknown),
        "RTMShunt" to Identity("Battery monitor", DeviceClass.Unknown),
        "Zeekr" to Identity("Zeekr car", DeviceClass.AudioVideo.CarAudio),
        "SAIC_" to Identity("MG or SAIC car", DeviceClass.AudioVideo.CarAudio),
        "Leapmotor" to Identity("Leapmotor car", DeviceClass.AudioVideo.CarAudio),
        "Triones" to Identity("Smart light", DeviceClass.Unknown),
        "Oral-B" to Identity("Toothbrush", DeviceClass.Unknown),
        "Miofive" to Identity("Dash cam", DeviceClass.AudioVideo.VideoCamera),
        "OpenRun" to Identity("Headphones or earbuds", DeviceClass.AudioVideo.Headphones), // Shokz
        "LE_ULT FIELD" to Identity("Speaker", DeviceClass.AudioVideo.Loudspeaker), // Sony
        "IOS-Vlink" to Identity("Car diagnostic adapter", DeviceClass.Unknown),
        "8BitDo" to Identity("Game controller", DeviceClass.Unknown),
        "Sonicare" to Identity("Electric toothbrush", DeviceClass.Health.Uncategorised),
    )

    /** They are parts of ordinary words, for example "Spencer", "Liverpool" and "cooled" */
    private val WHOLE_WORDS = setOf("SPEN", "POOL", "BYD", "JBL", "PWS", "Beats", "Bose", "OLED", "QLED")

    private val NAME_RULES = NAMES.map { (part, identity) ->
        val pattern = Regex.escape(part)
        Regex(if (part in WHOLE_WORDS) "(?<![A-Za-z0-9])$pattern(?![A-Za-z])" else pattern, RegexOption.IGNORE_CASE) to identity
    }

    private val IPHONE_FLAGS = setOf(0x19, 0x1A, 0x1B, 0x1E, 0x1F)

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
        val byAdvertisement = raw?.let(::getByAdvertisement)
        if (byAdvertisement in GENERAL_IDENTITIES) return name?.let(::getByName) ?: byAdvertisement

        return byAdvertisement ?: name?.let(::getByName) ?: raw?.let(::getByService)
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
        val txPower = GetBleRecordFramesFromRawInteractor().execute(raw)
            .firstOrNull { it.type == TYPE_TX_POWER }?.data?.firstOrNull()?.toInt()
        val apple = frames.filter { it.first == ManufacturerInfo.APPLE_ID }.flatMap { parseAppleMessages(it.second, txPower) }
        if (apple.isNotEmpty()) {
            // Models of AirPods are not in the list, they are as specific as possible
            val identity = apple.minBy { APPLE_PRIORITY.indexOf(it) }
            // A watch has no overflow area, so it's an iPhone with similar flags
            return if (identity == APPLE_WATCH && IOS_DEVICE in apple) IPHONE else identity
        }

        return frames.firstNotNullOfOrNull { (companyId, payload) ->
            when (companyId) {
                MICROSOFT_ID -> parseMicrosoft(payload)
                SAMSUNG_ID -> SAMSUNG_PREFIXES.firstOrNull { (prefix, _) -> payload.take(prefix.size) == prefix }?.second
                IROBOT_ID -> Identity("Robot cleaner", DeviceClass.Toy.Robot)
                TUYA_ID -> Identity("Smart home device", DeviceClass.Unknown)
                ECOFLOW_ID -> Identity("EcoFlow power equipment", DeviceClass.Unknown)
                GARMIN_ID -> GARMIN
                HAIER_ID -> Identity("Home appliance", DeviceClass.Unknown)
                GOPRO_ID -> Identity("GoPro camera", DeviceClass.AudioVideo.VideoCamera)
                SHOKZ_ID -> Identity("Headphones or earbuds", DeviceClass.AudioVideo.Headphones)
                WELLINGTON_ID -> Identity("Commercial fridge", DeviceClass.Unknown)
                DYSON_ID -> Identity("Dyson appliance", DeviceClass.Unknown)
                HOLMAN_ID -> Identity("Irrigation controller", DeviceClass.Unknown)
                EPSON_ID -> Identity("Epson printer", DeviceClass.Unknown)
                NINTENDO_ID -> Identity("Nintendo console or controller", DeviceClass.AudioVideo.VideoGamingToy)
                MIDEA_ID -> Identity("Home appliance", DeviceClass.Unknown)
                DOMETIC_ID -> Identity("Portable fridge", DeviceClass.Unknown)
                DJI_ID -> DJI
                FUJIFILM_ID -> Identity("Fujifilm camera", DeviceClass.AudioVideo.VideoCamera)
                CANON_ID -> Identity("Canon camera", DeviceClass.AudioVideo.VideoCamera)
                    .takeIf { getServiceUuids(raw).any { it.startsWith(CANON_CAMERA_SERVICE) } }
                NINEBOT_ID -> Identity("Segway-Ninebot scooter", DeviceClass.Unknown)
                TBS_ID, VICTRON_ID -> Identity("Solar or battery equipment", DeviceClass.Unknown)
                FABTRONICS_ID -> Identity("Pool equipment", DeviceClass.Unknown)
                GOODWE_ID -> Identity("Solar inverter", DeviceClass.Unknown)
                ORBIT_ID -> Identity("Orbit B-hyve irrigation", DeviceClass.Unknown)
                META_ID, LUXOTTICA_ID -> Identity("Smart glasses or VR headset", DeviceClass.Wearable.Glasses)
                // Ultimate Ears (Logitech) speakers use the identifier of IBM
                IBM_ID -> Identity("Ultimate Ears speaker", DeviceClass.AudioVideo.Loudspeaker).takeIf { LOGITECH_SERVICE in getServiceUuids(raw) }
                else -> null
            }
        }
    }

    private fun getByService(raw: ByteArray): Identity? {
        val frames = GetBleRecordFramesFromRawInteractor().execute(raw)
        // Google Find Hub network uses the service of Eddystone beacons with its own frame types
        val isFindHub = frames.any { frame ->
            frame.type == TYPE_SERVICE_DATA_16 && frame.data.size > 3 && frame.data[0] == 0xAA.toByte() && frame.data[1] == 0xFE.toByte()
                    && (frame.data[2] == 0x40.toByte() || frame.data[2] == 0x41.toByte())
        }
        if (isFindHub) return Identity("Google Find Hub tracker or accessory", DeviceClass.Beacon.Uncategorised)
        // Quick Share uses the same service as Fast Pair headphones
        if (frames.any { it.type == TYPE_SERVICE_DATA_16 && it.data.toList().take(QUICK_SHARE_PREFIX.size) == QUICK_SHARE_PREFIX }) return ANDROID_PHONE
        if (frames.any { it.type == TYPE_MESH_BEACON }) return Identity("Bluetooth mesh device", DeviceClass.Unknown)

        val services = getServiceUuids(raw)
        return SERVICES.firstOrNull { (uuid, _) -> services.any { isSameService(it, uuid) } }?.second
    }

    /**
     * @return 16-bit UUIDs as 4 digits and 128-bit ones as 32 digits, both declared and used in the service data.
     */
    fun getServiceUuids(raw: ByteArray): List<String> {
        return getServiceDataUuids(raw) + GetBleRecordFramesFromRawInteractor().execute(raw).flatMap { frame ->
            val size = when (frame.type) {
                in TYPES_UUID_16 -> 2
                in TYPES_UUID_128 -> 16
                else -> return@flatMap emptyList()
            }
            frame.data.toList().chunked(size).filter { it.size == size }
                .map { uuid -> uuid.reversed().joinToString("") { "%02x".format(it) } }
        }
    }

    /** 16-bit identifiers must match completely, a random 128-bit one may begin with the same digits */
    fun isSameService(uuid: String, expected: String): Boolean {
        return if (expected.length == 4) uuid == expected else uuid.startsWith(expected)
    }

    private fun hexToInts(hex: String): List<Int> = hex.chunked(2).map { it.toInt(16) }

    /** Apple payload is a sequence of type-length-value messages */
    private fun parseAppleMessages(payload: List<Int>, txPower: Int?): List<Identity> {
        val result = mutableListOf<Identity>()
        var position = 0
        while (position + 1 < payload.size) {
            val type = payload[position]
            // The overflow area has no length and always takes the rest of the message
            val length = if (type == APPLE_OVERFLOW_AREA) payload.size - position - 2 else payload[position + 1]
            val value = payload.drop(position + 2).take(length)

            result += when (type) {
                APPLE_OVERFLOW_AREA -> IOS_DEVICE // iOS apps advertising in background
                APPLE_IBEACON -> when {
                    length != APPLE_IBEACON_LENGTH -> APPLE_DEVICE
                    value.take(TESLA_IBEACON_UUID.size) == TESLA_IBEACON_UUID -> TESLA
                    else -> IBEACON
                }
                APPLE_PROXIMITY_PAIRING -> parseAirPods(value)
                APPLE_WATCH_CONNECTION -> APPLE_WATCH
                APPLE_HANDOFF -> APPLE_PERSONAL
                APPLE_NEARBY_INFO -> parseNearbyInfo(value, txPower)
                APPLE_FIND_MY -> parseFindMy(value)
                else -> APPLE_DEVICE
            }
            position += 2 + length
        }
        return result
    }

    /**
     * The model is not declared, but it can be resolved by the flags and the transmission power. The rules were checked
     * on devices with known names. The strongest sign is the primary device flag, usually only iPhones have it.
     */
    private fun parseNearbyInfo(value: List<Int>, txPower: Int?): Identity {
        val isPrimary = (value.firstOrNull() ?: 0) and 0x10 != 0
        val flags = value.getOrNull(1)
        return when {
            flags == 0x98 || (flags == 0x18 && !isPrimary) -> APPLE_WATCH
            txPower == 0x11 -> IPAD
            isPrimary || flags in IPHONE_FLAGS || txPower == 0x07 || txPower == 0x08 -> IPHONE
            flags == 0x1D -> IPAD_OR_MAC
            else -> APPLE_PERSONAL
        }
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
            BATTERY_MONITOR_REGEX.containsMatchIn(name) || LITHIUM_BATTERY_REGEX.matches(name)
                    || LITHIUM_PACK_REGEX.containsMatchIn(name) -> Identity("Battery monitor", DeviceClass.Unknown)
            VEHICLE_TRACKER_REGEX.containsMatchIn(name) -> Identity("Vehicle GPS unit", DeviceClass.AudioVideo.CarAudio)
            GALAXY_BUDS_REGEX.containsMatchIn(name) -> Identity("Samsung Galaxy Buds", DeviceClass.AudioVideo.Headphones)
            BATTERY_CAPACITY_REGEX.containsMatchIn(name) -> Identity("Battery", DeviceClass.Unknown)
            else -> NAME_RULES.firstOrNull { (regex, _) -> regex.containsMatchIn(name) }?.second
        }
    }
}
