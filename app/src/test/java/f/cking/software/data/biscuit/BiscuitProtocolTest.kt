package f.cking.software.data.biscuit

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

class BiscuitProtocolTest {

    @Test
    fun `parse detections`() {
        checkDetection("DATA:BT:MyHeadphones,11:22:33:44:55:66,-72,BLE", "MyHeadphones", "11:22:33:44:55:66", -72)
        checkDetection("DATA:BT:Popup,AA:BB:CC:DD:EE:FF,-62,BLE,,SF=01", "Popup", "AA:BB:CC:DD:EE:FF", -62)
        checkDetection("DATA:BT:X,aa:bb:cc:dd:ee:ff,-5,BLE,4C001005,SF=10", "X", "AA:BB:CC:DD:EE:FF", -5, payload = "4c001005")
        checkDetection("DATA:BT:Car, Audio,AA:BB:CC:DD:EE:FF,-80,Classic", "Car, Audio", "AA:BB:CC:DD:EE:FF", -80, isClassic = true)
        checkDetection("DATA:BT:Unknown,AA:BB:CC:DD:EE:FF,-80,Unknown", null, "AA:BB:CC:DD:EE:FF", -80)
        checkDetection("DATA:BT:,AA:BB:CC:DD:EE:FF,-80,BLE", null, "AA:BB:CC:DD:EE:FF", -80)
        checkDetection("DATA:BT:New,AA:BB:CC:DD:EE:FF,-80,BLE,4C00,SF=01,X=2", "New", "AA:BB:CC:DD:EE:FF", -80, payload = "4c00") // future fields
        checkDetection("DATA:BT:Odd,AA:BB:CC:DD:EE:FF,-80,BLE,4C0", "Odd", "AA:BB:CC:DD:EE:FF", -80)
    }

    @Test
    fun `damaged detections are ignored`() {
        listOf(
            "DATA:BT:Name,AA:BB:CC:DD:EE,-80,BLE",
            "DATA:BT:Name,AA:BB:CC:DD:EE:FF,,BLE",
            "DATA:BT:Name,AA:BB:CC:DD:EE:FF,-300,BLE",
            "DATA:AP:Home,AA:BB:CC:DD:EE:FF,6,-40,[WPA2_PSK]",
        ).forEach { assertTrue(it, BiscuitProtocol.parse(it) is BiscuitMessage.Unknown) }
    }

    @Test
    fun `parse service messages`() {
        assertEquals(BiscuitMessage.Status(1), BiscuitProtocol.parse("STATUS:1:Ready"))
        assertEquals(BiscuitMessage.Status(2), BiscuitProtocol.parse("STATUS:2:Scan started: all"))
        assertEquals(BiscuitMessage.Response("sniffbt", true, "OK"), BiscuitProtocol.parse("RSP:sniffbt:OK"))
        assertEquals(BiscuitMessage.Response("sniffbt", false, "ERROR:busy"), BiscuitProtocol.parse("RSP:sniffbt:ERROR:busy"))
        assertEquals(BiscuitMessage.TimeRequest, BiscuitProtocol.parse("TIME:REQUEST:"))
    }

    @Test
    fun `time sync has a numeric offset`() {
        val time = ZonedDateTime.of(2026, 5, 1, 14, 30, 0, 999, ZoneOffset.ofHours(-4))
        assertEquals("TIME:SYNC:2026-05-01T14:30:00-04:00\n", BiscuitProtocol.timeSyncCommand(time))
        assertEquals("TIME:SYNC:2026-05-01T18:30:00+00:00\n", BiscuitProtocol.timeSyncCommand(time.withZoneSameInstant(ZoneOffset.UTC)))
    }

    @Test
    fun `lines are restored from any notification split`() {
        val expected = listOf("DATA:BT:Café ☕,AA:BB:CC:DD:EE:FF,-1,BLE", "STATUS:1:Ready")
        val bytes = expected.joinToString("") { "$it\n" }.toByteArray()
        for (chunk in 1..bytes.size) {
            val buffer = BiscuitLineBuffer()
            val actual = bytes.toList().chunked(chunk).flatMap { buffer.append(it.toByteArray()) }
            assertEquals("chunk size $chunk", expected, actual)
        }
    }

    private fun checkDetection(line: String, name: String?, address: String, rssi: Int, isClassic: Boolean = false, payload: String? = null) {
        val detection = BiscuitProtocol.parse(line) as BiscuitMessage.Detection
        assertEquals(name, detection.name)
        assertEquals(address, detection.address)
        assertEquals(rssi, detection.rssi)
        assertEquals(isClassic, detection.isClassic)
        if (payload == null) assertNull(detection.payload) else assertArrayEquals(hex(payload), detection.payload)
    }
}

internal fun hex(value: String): ByteArray = value.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
