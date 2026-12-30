package f.cking.software.domain.interactor

import f.cking.software.data.helpers.BluetoothSIG
import f.cking.software.data.helpers.HardwareVendors
import f.cking.software.domain.model.ManufacturerInfo

/**
 * Combines the company declared in the advertisement with the vendor of the hardware address. Companies often use
 * someone else's identifier, so when the two disagree both are shown.
 */
object GetManufacturerName {

    private const val UNASSIGNED_COMPANY_ID = 0xFFFF
    private const val MICROSOFT_ID = 0x0006
    private const val ADDRESS_TYPE_RANDOM = 1 // BluetoothDevice.ADDRESS_TYPE_RANDOM

    /** Phones with these services change their address regularly */
    private val ANDROID_SERVICES = setOf("fcf1", "fef3")

    /** Services which belong to a single vendor. Its devices often have a wrong company identifier */
    private val SERVICE_TO_VENDOR = listOf(
        "febe" to "Bose Corporation",
        "fe61" to "Logitech",
        "fe07" to "Sonos Inc",
        "425944204155544f" to "BYD Auto",
        "fd59" to "Samsung Electronics Co. Ltd.",
        "fd5a" to "Samsung Electronics Co. Ltd.",
        "fd69" to "Samsung Electronics Co. Ltd.",
        "4500000198b74e29a03f1601746430" to "Fabtronics Australia Pty Ltd",
    )

    /** Vendors which use an identifier that is not theirs */
    private val COMPANY_ID_TO_VENDOR = mapOf(
        GetDeviceIdentity.ORBIT_ID to "Orbit Irrigation",
        GetDeviceIdentity.ECOFLOW_ID to "EcoFlow",
        GetDeviceIdentity.GOODWE_ID to "GoodWe",
    )

    /**
     * @param addressType type reported by Android, null if it is unknown.
     */
    fun execute(address: String, info: ManufacturerInfo?, raw: ByteArray?, addressType: Int? = null): String? {
        val services = raw?.let(GetDeviceIdentity::getServiceUuids).orEmpty()
        SERVICE_TO_VENDOR.firstOrNull { (uuid, _) -> services.any { GetDeviceIdentity.isSameService(it, uuid) } }?.let { return it.second }

        raw?.let(GetDeviceIdentity::getCompanyIds)?.firstNotNullOfOrNull { COMPANY_ID_TO_VENDOR[it] }?.let { return it }

        val id = (info?.id ?: raw?.let(GetDeviceIdentity::getCompanyIds)?.firstOrNull { BluetoothSIG.bluetoothSIG.containsKey(it) })
            ?.takeIf { !isPartOfAddress(it, address) }
        val declared = id?.let { info?.name ?: BluetoothSIG.bluetoothSIG[it] }

        // A match of a random address with the registry would be a coincidence
        val isRandomAddress = addressType == ADDRESS_TYPE_RANDOM
                || id == ManufacturerInfo.APPLE_ID || id == MICROSOFT_ID
                || services.any { it in ANDROID_SERVICES }
        if (isRandomAddress) return declared

        val hardware = HardwareVendors.find(address)
        return when {
            hardware == null -> declared
            declared == null || id == UNASSIGNED_COMPANY_ID -> hardware
            firstWord(declared) == firstWord(hardware) -> declared
            else -> "$declared (hardware: $hardware)"
        }
    }

    /** Some devices send their address instead of the company identifier */
    private fun isPartOfAddress(companyId: Int, address: String): Boolean {
        val bytes = "%02X:%02X".format(companyId and 0xFF, companyId shr 8)
        return address.uppercase().let { it.startsWith(bytes) || it.endsWith(bytes) }
    }

    private fun firstWord(name: String): String = name.lowercase().split(' ', ',', '.').first()
}
