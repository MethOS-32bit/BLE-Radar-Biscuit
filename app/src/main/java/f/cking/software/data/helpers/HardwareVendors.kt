package f.cking.software.data.helpers

/**
 * Resolves the vendor of the bluetooth hardware by the prefix of a public address.
 * The table is the IEEE registry, taken from https://github.com/royhills/arp-scan (GPLv3).
 */
object HardwareVendors {

    private const val RESOURCE = "/oui.tsv"
    private val PREFIX_LENGTHS = listOf(9, 7, 6) // more specific blocks go first

    /** Lines sorted by prefix. It's kept as bytes because 50 000 separate strings take much more memory */
    private val table: ByteArray by lazy {
        HardwareVendors::class.java.getResourceAsStream(RESOURCE)?.use { it.readBytes() } ?: byteArrayOf()
    }

    fun find(address: String): String? {
        val hex = address.replace(":", "").uppercase()
        // The zero prefix is registered, but in practice it means that the address was not set
        if (hex.length != 12 || hex.startsWith("000000")) return null
        return PREFIX_LENGTHS.firstNotNullOfOrNull { findPrefix(hex.take(it)) }
    }

    private fun findPrefix(prefix: String): String? {
        var low = 0
        var high = table.size
        while (low < high) {
            var start = (low + high) / 2
            while (start > low && table[start - 1] != LINE_FEED) start--
            var end = start
            while (end < high && table[end] != LINE_FEED) end++

            val line = table.decodeToString(start, end)
            val comparison = line.substringBefore('\t').compareTo(prefix)
            when {
                comparison == 0 -> return line.substringAfter('\t')
                comparison < 0 -> low = end + 1
                else -> high = start
            }
        }
        return null
    }

    private const val LINE_FEED = '\n'.code.toByte()
}
