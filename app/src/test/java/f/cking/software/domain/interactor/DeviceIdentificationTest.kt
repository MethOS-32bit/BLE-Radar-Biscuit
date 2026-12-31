package f.cking.software.domain.interactor

import f.cking.software.data.helpers.HardwareVendors
import f.cking.software.domain.model.DeviceClass
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceIdentificationTest {

    private val getManufacturerInfo = GetManufacturerInfoFromRawBleInteractor(GetBleRecordFramesFromRawInteractor(), GetAirdropInfoFromBleFrame())

    @Test
    fun `company id is little endian`() {
        checkManufacturer("4C 00 10", 0x004C, "Apple, Inc.")
        checkManufacturer("06 00 01", 0x0006, "Microsoft")
        checkManufacturer("E0 00 01", 0x00E0, "Google")
        checkManufacturer("57 01 01", 0x0157, "Anhui Huami Information Technology Co., Ltd.")
        checkManufacturer("8E 05 01", 0x058E, "Meta Platforms Technologies, LLC")
        checkManufacturer("C8 09 01", 0x09C8, "XUNTONG")
    }

    @Test
    fun `apple devices`() {
        checkClass("4C 00 02 15" + " 00".repeat(21), DeviceClass.Beacon.IBeacon)
        checkClass("4C 00 07 19 01" + " 00".repeat(24), DeviceClass.AudioVideo.Headphones)
        checkClass("4C 00 12 19 10" + " 00".repeat(24), DeviceClass.Beacon.AirTag)
        checkClass("4C 00 12 19 20" + " 00".repeat(24), DeviceClass.Beacon.Uncategorised)
        checkClass("4C 00 12 19 00" + " 00".repeat(24), DeviceClass.Unknown)
        checkClass("4C 00 10 05 01 02 03 04 05", DeviceClass.Phone.Uncategorised)
        checkClass("4C 00 10 02 01 02 0B 01 00", DeviceClass.Wearable.WristWatch) // second message
        checkClass("4C 00 10 FF 01", DeviceClass.Phone.Uncategorised) // damaged length
    }

    @Test
    fun `other devices`() {
        checkClass("06 00 01 09 20 02", DeviceClass.Computer.Desktop)
        checkClass("06 00 01 0F 20 02", DeviceClass.Computer.Laptop)
        checkClass("06 00 03 00 80", DeviceClass.Unknown) // swift pair
        checkClass("8E 05 01", DeviceClass.Wearable.Glasses)
        checkClass("75 00 42", DeviceClass.Unknown)
    }

    @Test
    fun `words that look like product names are not matched`() {
        listOf("Logitech MX Keys", "Spencer's Flip 7", "Liverpool FC", "Cooled seat", "iTech Fusion").forEach {
            assertEquals(it, null, GetDeviceIdentity.execute(null, it)?.label)
        }
        assertEquals("Samsung S Pen", GetDeviceIdentity.execute(null, "SPEN NA")?.label)
        assertEquals("Battery monitor", GetDeviceIdentity.execute(null, "iTECH120X-04517")?.label)
        listOf("LT15BX3725A2525E60166", "LTACX1626A0226C60066").forEach {
            assertEquals(it, "Battery monitor", GetDeviceIdentity.execute(null, it)?.label)
        }
        assertEquals(null, GetDeviceIdentity.execute(null, "LTX100")?.label)
        assertEquals("Pool equipment", GetDeviceIdentity.execute(null, "POOL01")?.label)
        assertEquals("BYD car", GetDeviceIdentity.execute(null, "BYD-01B6ECE18576")?.label)
    }

    @Test
    fun `devices from the drive are identified`() {
        assertEquals("Phone or tablet with Spotify", GetDeviceIdentity.execute(hex("020102110724e67fa88ab71c8e7d423e7ecd501d3e"), null)?.label)
        mapOf(
            "FMC230_0000000_LE" to "Vehicle GPS unit",
            "TFT_BLE_000000000000000" to "Vehicle GPS unit",
            "Buds4 Pro" to "Samsung Galaxy Buds",
            "SPB20240611010483" to "Battery monitor",
            "SPB-20250725-177" to "Battery monitor",
            "AL12105BT260118077" to "Battery monitor",
            "SP105E" to "Smart light",
            "LE_WF-C710N" to "Headphones or earbuds",
        ).forEach { (name, label) -> assertEquals(name, label, GetDeviceIdentity.execute(null, name)?.label) }
        assertEquals(null, GetDeviceIdentity.execute(null, "Earbuds4")?.label)
    }

    @Test
    fun `name is preferred to a general brand label`() {
        assertEquals("DJI Osmo Mobile 8 gimbal", GetDeviceIdentity.execute(frame("AA 08 01"), "OM8-103G2M")?.label)
        assertEquals("DJI device", GetDeviceIdentity.execute(frame("AA 08 01"), "Power1000Mini-1102T4")?.label)
        assertEquals("Garmin device", GetDeviceIdentity.execute(frame("87 00 01"), "PowerSwitch-D78F")?.label)
        assertEquals("Samsung Galaxy Watch", GetDeviceIdentity.execute(hex("030369FD"), "Galaxy Watch Ultra (FXMZ)")?.label)
    }

    @Test
    fun `service data uuids`() {
        assertEquals(listOf("fd5a"), GetDeviceIdentity.getServiceDataUuids(hex("02 01 06 05 16 5A FD 01 02")))
    }

    @Test
    fun `labels of real devices`() {
        checkLabel("02011a0aff4c0010052498ab696c020a00", "Apple Watch")
        checkLabel("02011a020a0c0bff4c0010060c1dfc4eee38", "iPad or Mac")
        checkLabel("02011a020a080cff4c001007731f1fa95a802814ff4c000100000000000000000000000080000000", "iPhone")
        checkLabel("1aff4c0012026e000711061b1d92385b3e843d25c77290b7b5f1da", "AirPods or Beats")
        checkLabel("1eff4c0012196ab7f1250c1ee477d3859efc72a1f253280cbd90cfb99d0126", "Find My accessory")
        checkLabel("07ff4c0012020001", "Apple device")
        checkLabel("1bff750042040180666c70cb9a133b6e70cb9a133a01000000000000", "Samsung TV")
        checkLabel("02011a0cff4c001007261fd7d8fd2008020a0014ff4c000100000000000000000000000080000000", "iPhone")
        checkLabel("02011a020a110bff4c001006071d65e03848", "iPad")
        checkLabel("02011a1bff4c000c0e00d31f0dced54b3e2a5462c4e47310067e1d9c2f9e08", "iPhone")
        checkLabel("0201061aff4c00021574278bdab64445208f0c720eaf0599350000b73dc5", "Tesla car")
        checkLabel("02010611069ecadc240ee5a9e04f545541204459420909425944", "BYD car")
        checkLabel("02011a020a0c0bff4c001006011d1249db38", "iPad or Mac") // is a Mac
        checkLabel("030378fe", "HP printer")
        checkLabel("02011a020a0c0aff4c0010052318bdc09714ff4c000100000000000000000000000080000000", "iPhone") // not a watch
        checkLabel("02011a020a0c0bff4c001006301d9f8c4f68", "iPhone") // not an iPad
        checkLabel("02011a1bff4c000c0e0053e02c25990389479b6379322e10064d1dff77bb78", "iPad or Mac") // is a Mac
        checkLabel("02011a1bff4c000c0e002a20c76b7aa904586bb2b4e5871006761d948b5e58", "iPhone")
        checkLabel("11071bc5d5a50200a685e5113539a0bb5afd", null)
        checkLabel("03035afd", "Samsung SmartTag")
        checkLabel("1bffb5b513524634355a553142314839353032343164000100003ef611", "EcoFlow power equipment")
        checkLabel("02011a1a1600fe016bbcd5310943082c0a8e9b665044507630300302001f", "Amazon Echo or other Amazon device")
        checkLabel("020106020a03110712a24d2efe14488e93d2173cffe00000", "Solar inverter")
        checkLabel("0201061916aafe40e000de1bc59b0de1273e2ead39093ff8b1ca5e091e", "Google Find Hub tracker or accessory")
        checkLabel("172b010080f97b8afca6d03d00000000c2ea47dadceb1d4a", "Bluetooth mesh device")
        checkLabel("020106030201a2", "Smart home device")
        checkLabel("02010605ff87000c36", "Garmin device")
        assertEquals("Smart light", GetDeviceIdentity.execute(null, "OLED gradient lightstrip")?.label)
        assertEquals("TV", GetDeviceIdentity.execute(null, "65 OLED")?.label)
        assertEquals("Garmin watch", GetDeviceIdentity.execute(hex("05ff87000c36"), "Forerunner 265")?.label)
        checkLabel("02010a11ffab01800a013704a4cc7ee852f1af505d03035ffd", "Smart glasses or VR headset")
        checkLabel("02010403031ffe16161ffe2006440c04", "Garmin device")
        val iBeacon = frame("4C 00 02 15" + " 00".repeat(21))
        assertEquals("DJI Osmo Mobile 8 gimbal", GetDeviceIdentity.execute(iBeacon, "OM8-ABC123")?.label)
        assertEquals("iBeacon", GetDeviceIdentity.execute(iBeacon, "Something")?.label)
        assertEquals("Battery", GetDeviceIdentity.execute(null, "Ranger125ah")?.label)
        assertEquals("UHF CB radio", GetDeviceIdentity.execute(null, "XRS-375C_1")?.label)
        checkLabel("0A162CFEFC128E0142000000".take(22), "Android phone or tablet")
        checkLabel("06162CFE00F1F2", "Headphones or earbuds")
        checkLabel("07ff474f4f445745", "Solar inverter")
        checkLabel("07ffe1021000f0a3", "Solar or battery equipment")
        checkLabel("02011819ff7500021834a113abdb7bc5a1031cfc7e9f52f813fcbd6a67", "Samsung TV")
        checkLabel("0716b2fc01011402", "Tracker tag")
        checkLabel("02011a020800030361fe10ff030001162d0000068007947a08e622", "Ultimate Ears speaker")
        checkLabel("0201060302f0ff", null)
        assertEquals("LG refrigerator", GetDeviceIdentity.execute(null, "AD_101_2REFTBDII4P_U_95c0")?.label)
        assertEquals("AirPods Pro 2", GetDeviceIdentity.execute(frame("4C 00 07 19 01 14 20" + " 00".repeat(22)), null)?.label)
    }

    @Test
    fun `manufacturer is combined with the hardware vendor`() {
        val orbit = hex("020106 05ff7f041610")
        assertEquals("Orbit Irrigation", GetManufacturerName.execute("44:67:55:00:00:01", null, orbit))
        assertEquals("Victron Energy BV (hardware: Texas Instruments)", GetManufacturerName.execute("6C:79:B8:00:00:01", null, frame("E1 02 10")))
        // 128-bit service which begins like the 16-bit one of Samsung
        assertEquals("iRobot Corporation", GetManufacturerName.execute("C6:00:00:00:00:01", null, hex("11071bc5d5a50200a685e5113539a0bb5afd09ff0006d6b2f005f0f8")))
        assertEquals("GoodWe", GetManufacturerName.execute("5B:E1:03:00:00:01", null, hex("07ff474f4f445745")))
        assertEquals("Samsung Electronics Co. Ltd.", GetManufacturerName.execute("2C:99:75:00:00:01", null, frame("75 00 42")))
        assertEquals("Texas Instruments", GetManufacturerName.execute("6c:79:b8:00:00:01", null, null))
        assertEquals("Espressif Inc.", GetManufacturerName.execute("30:C9:22:00:00:01", null, frame("FF FF 01")))
        assertEquals("Apple, Inc.", GetManufacturerName.execute("44:67:55:00:00:01", null, frame("4C 00 10")))
        assertEquals("Logitech", GetManufacturerName.execute("10:94:97:00:00:01", null, hex("030361fe04ff030001")))
        assertEquals("Bose Corporation", GetManufacturerName.execute("2C:41:A1:00:00:01", null, hex("0303befe07ff100340100130")))
        // The company identifier is a part of the address
        assertEquals(null, GetManufacturerName.execute("06:00:01:00:00:01", null, frame("06 00 01 09 20 02")))
        // Random addresses may match the registry by accident
        assertEquals("Texas Instruments", GetManufacturerName.execute("6C:79:B8:00:00:01", null, null, addressType = 0))
        assertEquals(null, GetManufacturerName.execute("6C:79:B8:00:00:01", null, null, addressType = 1))
        assertEquals(null, GetManufacturerName.execute("6C:79:B8:00:00:01", null, hex("0416F1FC04")))
        assertEquals(null, GetManufacturerName.execute("F4:2C:C1:00:00:01", null, null))
    }

    @Test
    fun `every hardware vendor can be found`() {
        val lines = HardwareVendors::class.java.getResource("/oui.tsv")!!.readText().trim().lines().filter { it.indexOf('\t') == 9 || it.hashCode() % 20 == 0 }
        assertEquals(true, lines.size > 1000)
        lines.filter { !it.startsWith("000000") }.forEach { line ->
            val (prefix, vendor) = line.split('\t')
            // The tail is F to not get into the first sub-block of a shared prefix by accident
            if (prefix.length == 9) assertEquals(vendor, HardwareVendors.find(prefix.padEnd(12, 'F').chunked(2).joinToString(":")))
            else assertEquals(true, HardwareVendors.find(prefix.padEnd(12, 'F').chunked(2).joinToString(":")) != null)
        }
    }

    private fun checkLabel(raw: String, expected: String?) {
        assertEquals(raw, expected, GetDeviceIdentity.execute(hex(raw), null)?.label)
    }

    private fun checkManufacturer(data: String, id: Int, name: String) {
        val info = getManufacturerInfo.execute(frame(data), 0)
        assertEquals(id, info?.id)
        assertEquals(name, info?.name)
    }

    private fun checkClass(data: String, expected: DeviceClass) {
        assertEquals(data, expected, GetDeviceIdentity.execute(frame(data), null)?.deviceClass ?: DeviceClass.Unknown)
    }

    private fun frame(data: String): ByteArray = hex(data).let { byteArrayOf((it.size + 1).toByte(), 0xFF.toByte()) + it }

    private fun hex(value: String): ByteArray = value.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
