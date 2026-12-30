package f.cking.software.data.biscuit

import f.cking.software.domain.interactor.GetAirdropInfoFromBleFrame
import f.cking.software.domain.interactor.GetBleRecordFramesFromRawInteractor
import f.cking.software.domain.interactor.GetDeviceIdentity
import f.cking.software.domain.interactor.GetManufacturerInfoFromRawBleInteractor
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BiscuitDetectionCollectorTest {

    private val getManufacturerInfo = GetManufacturerInfoFromRawBleInteractor(GetBleRecordFramesFromRawInteractor(), GetAirdropInfoFromBleFrame())

    @Test
    fun `manufacturer payload is resolved by the app`() {
        val raw = BiscuitAdvertisement.fromPayload(hex("4C 00 10 05 01 02 03 04 05"), null)!!.raw
        assertArrayEquals(hex("0A FF 4C 00 10 05 01 02 03 04 05"), raw)
        assertEquals("Apple, Inc.", getManufacturerInfo.execute(raw, 0)?.name)
    }

    @Test
    fun `airdrop contacts are resolved from the payload`() {
        val payload = hex("4C 00 05 12 00 00 00 00 00 00 00 00 01 AA BB CC DD 11 22 33 44 00")
        val raw = BiscuitAdvertisement.fromPayload(payload, null)!!.raw
        assertEquals(4, getManufacturerInfo.execute(raw, 0)?.airdrop?.contacts?.size)
    }

    @Test
    fun `complete advertisement is kept as is`() {
        val payload = hex("02 01 06 03 03 0D 18 05 09 42 61 6E 64 11 07 9E CA DC 24 0E E5 A9 E0 93 F3 A3 B5 01 00 40 6E")
        val result = BiscuitAdvertisement.fromPayload(payload, null)!!
        assertArrayEquals(payload, result.raw)
        assertEquals("Band", result.name)
        assertEquals(listOf("0000180d-0000-1000-8000-00805f9b34fb", "6e400001-b5a3-f393-e0a9-e50e24dcca9e"), result.serviceUuids)
    }

    @Test
    fun `padding and cut structures are dropped`() {
        assertArrayEquals(hex("02 01 06"), BiscuitAdvertisement.fromPayload(hex("02 01 06 00 00"), null)!!.raw)
        assertArrayEquals(hex("02 01 06"), BiscuitAdvertisement.fromPayload(hex("02 01 06 1A FF 4C 00"), null)!!.raw)
    }

    @Test
    fun `scan response after the padding is kept`() {
        val result = BiscuitAdvertisement.fromPayload(hex("020106 030200ff 0509 42415454 00000000000000 07ff7d6837c2a500 000000"), null)!!
        assertArrayEquals(hex("020106 030200ff 0509 42415454 07ff7d6837c2a500"), result.raw)
        assertEquals("BATT", result.name)
        // Manufacturer data is not an advertisement even if it has zeros
        assertArrayEquals(hex("05ff 75000100"), BiscuitAdvertisement.fromPayload(hex("75000100"), null)!!.raw)
    }

    @Test
    fun `bare airtag key is resolved as apple`() {
        val raw = BiscuitAdvertisement.fromPayload(ByteArray(22) { (it + 100).toByte() }, "AirTag")!!.raw
        assertEquals("AirTag", GetDeviceIdentity.execute(raw, null)?.label)
        assertEquals("Apple, Inc.", getManufacturerInfo.execute(raw, 0)?.name)
    }

    @Test
    fun `reports of the same device are merged`() {
        val collector = BiscuitDetectionCollector()
        listOf(
            "DATA:BT:Band,AA:BB:CC:DD:EE:FF,-70,BLE,02010603030D18",
            "DATA:BT:Unknown,AA:BB:CC:DD:EE:FF,-50,BLE",
            "DATA:BT:Car,11:22:33:44:55:66,-90,Classic",
        ).forEach { collector.add(BiscuitProtocol.parse(it) as BiscuitMessage.Detection) }

        val batch = collector.drain(scanTimeMs = 42).associateBy { it.address }
        assertEquals(2, batch.size)

        val band = batch.getValue("AA:BB:CC:DD:EE:FF")
        assertEquals("Band", band.name)
        assertEquals(-50, band.rssi)
        assertEquals(42L, band.scanTimeMs)
        assertEquals(listOf("0000180d-0000-1000-8000-00805f9b34fb"), band.serviceUuids)
        assertArrayEquals(hex("02 01 06 03 03 0D 18"), band.scanRecordRaw)
        assertNull(band.addressType)
        assertTrue(band.isFromBiscuit)

        assertEquals(0, batch.getValue("11:22:33:44:55:66").addressType) // public
        assertTrue(collector.drain(43).isEmpty())
    }
}
