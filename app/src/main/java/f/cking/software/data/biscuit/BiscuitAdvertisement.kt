package f.cking.software.data.biscuit

import java.util.UUID

/**
 * Converts the payload reported by a Biscuit to the raw advertisement format (a sequence of length-type-data
 * structures) that the rest of the app expects.
 *
 * The protocol describes the payload as manufacturer data (or a bare 22 bytes public key for AirTags) but does not
 * specify it strictly. So complete advertisements are supported as well.
 */
class BiscuitAdvertisement private constructor(
    val raw: ByteArray,
    val name: String?,
    val serviceUuids: List<String>,
) {

    private class Structure(val type: Int, val data: ByteArray)

    companion object {
        private const val TYPE_FLAGS = 0x01
        private const val TYPE_SHORT_NAME = 0x08
        private const val TYPE_COMPLETE_NAME = 0x09
        private const val TYPE_MANUFACTURER = 0xFF
        private val TYPES_UUID_16 = setOf(0x02, 0x03)
        private val TYPES_UUID_32 = setOf(0x04, 0x05)
        private val TYPES_UUID_128 = setOf(0x06, 0x07)
        private val KNOWN_TYPES = (0x01..0x30).toSet() + setOf(0x3D, TYPE_MANUFACTURER)

        private const val COMPANY_ID_LENGTH = 2
        private const val MAX_STRUCTURE_DATA = 0xFE

        private const val AIRTAG_NAME = "AirTag"
        private const val AIRTAG_KEY_LENGTH = 22
        private val APPLE_COMPANY_ID = byteArrayOf(0x4C, 0x00)
        private const val APPLE_TYPE_FIND_MY: Byte = 0x12
        private const val FIND_MY_STATUS_AIRTAG: Byte = 0x10

        fun fromPayload(payload: ByteArray, deviceName: String?): BiscuitAdvertisement? {
            val structures = parseStructures(payload)
            return when {
                structures != null -> build(structures)

                // A bare Find My key has no company id. Without it the key would be decoded as a random manufacturer
                deviceName == AIRTAG_NAME && payload.size == AIRTAG_KEY_LENGTH -> {
                    val data = APPLE_COMPANY_ID + byteArrayOf(APPLE_TYPE_FIND_MY, (payload.size + 1).toByte(), FIND_MY_STATUS_AIRTAG) + payload
                    build(listOf(Structure(TYPE_MANUFACTURER, data)))
                }

                payload.size in COMPANY_ID_LENGTH..MAX_STRUCTURE_DATA -> build(listOf(Structure(TYPE_MANUFACTURER, payload)))

                else -> null
            }
        }

        /**
         * @return null if the payload is not an advertisement.
         */
        private fun parseStructures(payload: ByteArray): List<Structure>? {
            val structures = mutableListOf<Structure>()
            var position = 0
            var isTruncated = false

            while (position < payload.size) {
                val length = payload[position].toInt() and 0xFF
                if (length == 0) {
                    // The advertisement is padded with zeros, a scan response may follow after them
                    if (structures.isEmpty()) return null
                    position++
                    continue
                }
                val end = position + 1 + length
                if (end > payload.size) {
                    isTruncated = true
                    break
                }
                val type = payload[position + 1].toInt() and 0xFF
                if (type !in KNOWN_TYPES) return null
                structures.add(Structure(type, payload.copyOfRange(position + 2, end)))
                position = end
            }

            // A cut advertisement is still recognizable by the leading flags
            val startsWithFlags = structures.firstOrNull()?.let { it.type == TYPE_FLAGS && it.data.size == 1 } == true
            return structures.takeIf { it.isNotEmpty() && (!isTruncated || startsWithFlags) }
        }

        private fun build(structures: List<Structure>): BiscuitAdvertisement {
            val raw = structures.fold(byteArrayOf()) { result, structure ->
                result + byteArrayOf((structure.data.size + 1).toByte(), structure.type.toByte()) + structure.data
            }
            val name = structures.firstOrNull { it.type == TYPE_COMPLETE_NAME } ?: structures.firstOrNull { it.type == TYPE_SHORT_NAME }
            return BiscuitAdvertisement(
                raw = raw,
                name = name?.data?.decodeToString()?.trim('\u0000', ' ')?.takeIf { it.isNotEmpty() },
                serviceUuids = structures.flatMap(::parseServiceUuids).distinct(),
            )
        }

        private fun parseServiceUuids(structure: Structure): List<String> {
            val uuidSize = when (structure.type) {
                in TYPES_UUID_16 -> 2
                in TYPES_UUID_32 -> 4
                in TYPES_UUID_128 -> 16
                else -> return emptyList()
            }
            return structure.data.toList().chunked(uuidSize)
                .filter { it.size == uuidSize }
                .map { littleEndian ->
                    val hex = littleEndian.reversed().joinToString("") { "%02x".format(it) }
                    if (uuidSize == 16) {
                        UUID(hex.take(16).toULong(16).toLong(), hex.drop(16).toULong(16).toLong()).toString()
                    } else {
                        "${hex.padStart(8, '0')}-0000-1000-8000-00805f9b34fb"
                    }
                }
        }
    }
}
