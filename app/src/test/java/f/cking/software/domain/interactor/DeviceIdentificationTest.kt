package f.cking.software.domain.interactor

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
        checkClass("4C 00 10 05 01 02 03 04 05", DeviceClass.Unknown)
        checkClass("4C 00 10 02 01 02 0B 01 00", DeviceClass.Wearable.WristWatch) // second message
        checkClass("4C 00 10 FF 01", DeviceClass.Unknown) // damaged length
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
    fun `service data uuids`() {
        assertEquals(listOf("fd5a"), GetDeviceClassFromAdvertisement.getServiceDataUuids(hex("02 01 06 05 16 5A FD 01 02")))
    }

    private fun checkManufacturer(data: String, id: Int, name: String) {
        val info = getManufacturerInfo.execute(frame(data), 0)
        assertEquals(id, info?.id)
        assertEquals(name, info?.name)
    }

    private fun checkClass(data: String, expected: DeviceClass) {
        assertEquals(data, expected, GetDeviceClassFromAdvertisement.execute(frame(data)))
    }

    private fun frame(data: String): ByteArray = hex(data).let { byteArrayOf((it.size + 1).toByte(), 0xFF.toByte()) + it }

    private fun hex(value: String): ByteArray = value.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
