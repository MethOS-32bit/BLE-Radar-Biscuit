package f.cking.software.domain.model

import android.content.Context
import f.cking.software.dateTimeStringFormatLocalized
import f.cking.software.domain.interactor.BuildDeviceClassFromSystemInfo
import f.cking.software.domain.interactor.BuildExtendedAddressInfoInteractor
import f.cking.software.domain.interactor.GetDeviceIdentity
import f.cking.software.domain.interactor.GetManufacturerName
import f.cking.software.fromBase64
import f.cking.software.getTimePeriodStr
import java.time.format.FormatStyle

data class DeviceData(
    val address: String,
    val name: String?,
    val lastDetectTimeMs: Long,
    val firstDetectTimeMs: Long,
    val manufacturerInfo: ManufacturerInfo?,
    val detectCount: Int,
    val customName: String?,
    val favorite: Boolean,
    val tags: Set<String>,
    val lastFollowingDetectionTimeMs: Long?,
    val rssi: Int?,
    val systemAddressType: Int?,
    val deviceClass: Int?,
    val isPaired: Boolean,
    val servicesUuids: List<String>,
    val rowDataEncoded: String?,
    val metadata: DeviceMetadata?,
    val isConnectable: Boolean,
) {

    val resolvedDeviceClass: DeviceClass by lazy {
        BuildDeviceClassFromSystemInfo.execute(this)
    }

    /** Some devices fill the name with invisible characters */
    private val readableName: String? by lazy {
        name?.filterNot { it.isISOControl() }?.takeIf { it.isNotBlank() }
    }

    val resolvedName: String? by lazy {
        metadata?.buildDisplayName()?.takeIf { it.isNotBlank() } ?: readableName
    }

    val resolvedManufacturerName by lazy {
        metadata?.manufacturerName?.takeIf { it.isNotBlank() }
            ?: GetManufacturerName.execute(address, manufacturerInfo, rowDataEncoded?.fromBase64(), systemAddressType)
    }

    /** A guess about the product. It should not be used as a name because it's not unique */
    val identity: GetDeviceIdentity.Identity? by lazy {
        GetDeviceIdentity.execute(rowDataEncoded?.fromBase64(), resolvedName)
    }

    fun knownLifetime(): Long {
        return lastDetectTimeMs - firstDetectTimeMs
    }

    fun buildDisplayName(): String {
        return customName?.takeIf { it.isNotBlank() }
            ?: readableName
            ?: metadata?.buildDisplayName()?.takeIf { it.isNotBlank() }
            ?: identity?.let { "${it.label} ($address)" }
            ?: address
    }

    fun firstDetectionPeriod(context: Context): String {
        return (System.currentTimeMillis() - firstDetectTimeMs).getTimePeriodStr(context)
    }

    fun firstDetectionExactTime(context: Context, formatStyle: FormatStyle = FormatStyle.SHORT): String {
        return firstDetectTimeMs.dateTimeStringFormatLocalized(formatStyle)
    }

    fun lastDetectionPeriod(context: Context): String {
        return (System.currentTimeMillis() - lastDetectTimeMs).getTimePeriodStr(context)
    }

    fun lastDetectionExactTime(context: Context, formatStyle: FormatStyle = FormatStyle.SHORT): String {
        return lastDetectTimeMs.dateTimeStringFormatLocalized(formatStyle)
    }

    fun hasBeenSeenTimeAgo(): Long {
        return System.currentTimeMillis() - lastDetectTimeMs
    }

    fun extendedAddressInfo(): ExtendedAddressInfo {
        return BuildExtendedAddressInfoInteractor.execute(this)
    }

    fun distance(): Float? {
        return if (rssi != null) {
            val txPower = -59 //hard coded power value. Usually ranges between -59 to -65
            val ratio = rssi * 1.0 / txPower
            val distance = if (ratio < 1.0) {
                Math.pow(ratio, 10.0)
            } else {
                (0.89976) * Math.pow(ratio, 7.7095) + 0.111
            }
            distance.toFloat()
        } else {
            null
        }
    }

    fun mergeWithNewDetected(new: DeviceData): DeviceData {
        return this.copy(
            detectCount = detectCount + 1,
            lastDetectTimeMs = new.lastDetectTimeMs,
            name = new.name,
            manufacturerInfo = new.manufacturerInfo,
            rssi = new.rssi,
            systemAddressType = new.systemAddressType,
            isPaired = new.isPaired,
            deviceClass = new.deviceClass,
            servicesUuids = new.servicesUuids,
            rowDataEncoded = new.rowDataEncoded,
            isConnectable = new.isConnectable,
        )
    }

    /**
     * Unlike the phone, Biscuit does not always report a name and a payload, and it knows nothing about the pairing and
     * the device class. A missing value means "not reported", so it should not erase what is already known.
     */
    fun mergeWithNewDetectedByBiscuit(new: DeviceData): DeviceData {
        return mergeWithNewDetected(new).copy(
            name = new.name ?: name,
            manufacturerInfo = new.manufacturerInfo ?: manufacturerInfo,
            systemAddressType = new.systemAddressType ?: systemAddressType,
            isPaired = isPaired,
            deviceClass = new.deviceClass ?: deviceClass,
            servicesUuids = new.servicesUuids.ifEmpty { servicesUuids },
            rowDataEncoded = new.rowDataEncoded ?: rowDataEncoded,
        )
    }
}