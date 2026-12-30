package f.cking.software.data.biscuit

import java.io.ByteArrayOutputStream
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Text protocol spoken by Biscuit scanners (Pro, Ultra, Crumb, DIY...).
 * Reference: https://codehedge.github.io/Biscuit-Wiki/3rd-party-integration/
 *
 * Every message is a `TYPE:SUBTYPE:PAYLOAD` line terminated by a single LF.
 */
object BiscuitProtocol {

    const val SERVICE_UUID = "4fafc201-1fb5-459e-8fcc-c5c9c331914b"
    const val COMMAND_CHARACTERISTIC_UUID = "beb5483e-36e1-4688-b7f5-ea07361b26a8"
    const val RESPONSE_CHARACTERISTIC_UUID = "beb5483e-36e1-4688-b7f5-ea07361b26a9"

    const val COMMAND_START_BLUETOOTH_SCAN = "CMD:sniffbt:type=all\n"
    const val COMMAND_STOP_SCAN = "CMD:stopscan:\n"

    const val STATUS_READY = 1

    private const val PREFIX_DETECTION = "DATA:BT:"
    private const val PREFIX_STATUS = "STATUS:"
    private const val PREFIX_RESPONSE = "RSP:"
    private const val PREFIX_ERROR = "ERROR:"
    private const val PREFIX_TIME_REQUEST = "TIME:REQUEST"

    /**
     * `Name,MAC,RSSI,Type[,PayloadHex][,SF=XX]`, unknown fields after that are ignored to work with newer firmware.
     * It is anchored on the MAC address because the name is free text and may contain commas.
     */
    private val DETECTION_REGEX = Regex(
        "^(.*?),?((?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}),(-?\\d{1,3}),([A-Za-z]+)(?:,([0-9A-Fa-f]*))?(?:,.*)?$"
    )
    private val TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx", Locale.US)

    fun timeSyncCommand(time: ZonedDateTime): String = "TIME:SYNC:${time.format(TIME_FORMAT)}\n"

    fun parse(line: String): BiscuitMessage {
        return when {
            line.startsWith(PREFIX_DETECTION) -> parseDetection(line.removePrefix(PREFIX_DETECTION))
            line.startsWith(PREFIX_STATUS) -> {
                line.removePrefix(PREFIX_STATUS).substringBefore(':').toIntOrNull()
                    ?.let { BiscuitMessage.Status(it) }
            }
            line.startsWith(PREFIX_RESPONSE) -> {
                val parts = line.removePrefix(PREFIX_RESPONSE).split(':', limit = 2)
                val result = parts.getOrNull(1).orEmpty()
                BiscuitMessage.Response(command = parts[0], isAccepted = !result.startsWith("ERROR"), details = result)
            }
            line.startsWith(PREFIX_ERROR) -> BiscuitMessage.Error(line.removePrefix(PREFIX_ERROR))
            line.startsWith(PREFIX_TIME_REQUEST) -> BiscuitMessage.TimeRequest
            else -> null
        } ?: BiscuitMessage.Unknown(line)
    }

    private fun parseDetection(body: String): BiscuitMessage? {
        val (name, address, rssiText, type, payloadHex) = DETECTION_REGEX.find(body)?.destructured ?: return null
        // The protocol always reports RSSI, a value out of range means that the row is damaged
        val rssi = rssiText.toInt().takeIf { it in -128..127 } ?: return null

        return BiscuitMessage.Detection(
            name = name.trim().takeIf { it.isNotEmpty() && !it.equals(UNKNOWN_NAME, ignoreCase = true) },
            address = address.uppercase(Locale.US), // Android always uses upper case addresses
            rssi = rssi,
            isClassic = type.equals("Classic", ignoreCase = true),
            payload = decodeHex(payloadHex),
        )
    }

    private fun decodeHex(hex: String): ByteArray? {
        if (hex.isEmpty() || hex.length % 2 != 0) return null
        return ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    private const val UNKNOWN_NAME = "Unknown"
}

sealed interface BiscuitMessage {

    class Detection(
        val name: String?,
        val address: String,
        val rssi: Int,
        val isClassic: Boolean,
        val payload: ByteArray?,
    ) : BiscuitMessage

    data class Status(val code: Int) : BiscuitMessage

    data class Response(val command: String, val isAccepted: Boolean, val details: String) : BiscuitMessage

    data class Error(val details: String) : BiscuitMessage

    data object TimeRequest : BiscuitMessage

    data class Unknown(val line: String) : BiscuitMessage
}

/**
 * Restores lines from notifications. One notification may contain several lines, and one line may be split
 * between notifications, even in the middle of a UTF-8 character. That's why it buffers bytes, not strings.
 */
class BiscuitLineBuffer {

    private val buffer = ByteArrayOutputStream()

    @Synchronized
    fun append(bytes: ByteArray): List<String> {
        val lines = mutableListOf<String>()
        bytes.forEach { byte ->
            if (byte == LINE_FEED) {
                buffer.toByteArray().decodeToString().trimEnd('\r').takeIf { it.isNotBlank() }?.let(lines::add)
                buffer.reset()
            } else if (buffer.size() < MAX_LINE_LENGTH) {
                buffer.write(byte.toInt())
            }
        }
        return lines
    }

    companion object {
        private const val LINE_FEED = '\n'.code.toByte()
        private const val MAX_LINE_LENGTH = 4096
    }
}
