package f.cking.software.data.helpers

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationCompat
import f.cking.software.R
import f.cking.software.data.helpers.IntentHelper.ScreenNavigation
import f.cking.software.domain.interactor.CheckBatchForRadarMatchesInteractor
import f.cking.software.ui.MainActivity
import kotlin.random.Random

class NotificationsHelper(
    private val context: Context,
    private val powerModeHelper: PowerModeHelper,
    private val intentHelper: IntentHelper,
) {

    private val notificationManager by lazy { context.getSystemService(NotificationManager::class.java) }

    fun buildForegroundNotification(
        notificationContent: ServiceNotificationContent,
        cancelIntent: Intent,
        session: ScanSession,
    ): Notification {
        createServiceChannel()

        val cancelPendingIntent = PendingIntent.getService(
            context,
            0,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openAppPendingIntent = getOpenAppIntent()

        val body = when (notificationContent) {
            is ServiceNotificationContent.KnownDevicesAround -> context.getString(
                R.string.notification_devices_with_known,
                notificationContent.totalDeviceCount,
                notificationContent.knownDeviceCount,
                session.foundDevicesCount,
            )
            is ServiceNotificationContent.TotalDevicesAround -> context.getString(R.string.notification_devices, notificationContent.totalDeviceCount, session.foundDevicesCount)
            is ServiceNotificationContent.NoDataYet -> context.getString(R.string.ble_scanner_is_started_but_no_data)
            is ServiceNotificationContent.BluetoothIsTurnedOff -> context.getString(R.string.bluetooth_is_not_available_title)
            is ServiceNotificationContent.BiscuitCannotScan -> context.getString(R.string.biscuit_cannot_scan)
            is ServiceNotificationContent.BiscuitIsNotConnected -> context.getString(R.string.biscuit_is_not_connected)
            is ServiceNotificationContent.LocationIsTurnedOff -> context.getString(R.string.location_is_turned_off_title)
            is ServiceNotificationContent.BackgroundLocationIsRestricted -> context.getString(R.string.background_location_is_restricted)
        }

        val text = if (session.isLocationSaved) body else "$body · ${context.getString(R.string.notification_location_is_not_saved)}"

        val status = context.getString(
            when {
                !session.isBiscuit -> R.string.notification_title_scanning
                notificationContent is ServiceNotificationContent.BiscuitIsNotConnected -> R.string.notification_title_waiting_for_biscuit
                notificationContent is ServiceNotificationContent.BiscuitCannotScan -> R.string.notification_title_waiting_for_biscuit
                else -> R.string.notification_title_scanning_with_biscuit
            }
        )
        val title = if (powerModeHelper.powerMode() == PowerModeHelper.PowerMode.POWER_SAVING) {
            context.getString(R.string.app_service_title_power_saving, status)
        } else {
            status
        }

        return NotificationCompat.Builder(context, SERVICE_NOTIFICATION_CHANNEL)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            // Shows how long it's been running
            .setWhen(session.startTimeMs)
            .setShowWhen(true)
            .setUsesChronometer(true)
            // Android 12+ delays service notifications for 10 seconds by default
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setSmallIcon(R.drawable.ic_ble)
            .setContentIntent(openAppPendingIntent)
            .addAction(R.drawable.ic_cancel, context.getString(R.string.stop), cancelPendingIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setVibrate(null)
            .setSound(null)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    fun notifyRadarProfile(profiles: List<CheckBatchForRadarMatchesInteractor.ProfileResult>) {
        val title = if (profiles.count() == 1) {
            val profile = profiles.first()
            context.getString(R.string.notification_profile_is_near_you, profile.profile.name)
        } else {
            context.resources.getQuantityString(R.plurals.notification_profiles_are_near_you, profiles.count(), profiles.count())
        }

        val devicesList = profiles.flatMap { it.matched }
            .joinToString(separator = ", ") { it.buildDisplayName() }

        val content = context.getString(R.string.devices_matched_postfix, devicesList)

        val openAppPendingIntent = getOpenAppIntent()

        createDeviceFoundChannel()

        val notification = NotificationCompat.Builder(context, RADAR_PROFILE_CHANNEL)
            .setContentTitle(title)
            .setContentText(content)
            .setSmallIcon(R.drawable.ic_ble)
            .setContentIntent(openAppPendingIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setGroup(RADAR_PROFILE_GROUP)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_ALL)
            .build()

        notificationManager.notify(Random.nextInt(), notification)
    }

    fun notifyLocationIsTurnedOff() {
        notifyError(
            title = context.getString(R.string.location_is_turned_off_title),
            content = context.getString(R.string.location_is_turned_off_subtitle),
            button = NotificationButton(
                intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS),
                text = context.getString(R.string.turn_on),
            )
        )
    }

    fun notifyBackgroundLocationIsRestricted() {
        notifyError(
            title = context.getString(R.string.background_location_restricted_title),
            content = context.getString(R.string.background_location_restricted_content),
            button = NotificationButton(
                intent = intentHelper.openScreenIntent(ScreenNavigation.BACKGROUND_LOCATION_DESCRIPTION),
                text = context.getString(R.string.background_location_restricted_button),
            )
        )
    }

    fun notifyBluetoothIsTurnedOff() {
        notifyError(
            title = context.getString(R.string.bluetooth_is_not_available_title),
            content = context.getString(R.string.bluetooth_is_not_available_content),
            button = NotificationButton(
                intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE),
                text = context.getString(R.string.turn_on)
            )
        )
    }

    fun cancel(notificationId: Int) {
        notificationManager.cancel(notificationId)
    }

    private fun notifyError(title: String, content: String?, button: NotificationButton?) {
        val openAppPendingIntent = getOpenAppIntent()

        createErrorsNotificationChannel()

        val notification = NotificationCompat.Builder(context, ERRORS_CHANNEL)
            .setContentTitle(title)
            .setContentText(content)
            .setSmallIcon(R.drawable.ic_ble)
            .apply {
                if (button != null) {
                    val buttonIntent = PendingIntent.getActivity(
                        context,
                        0,
                        button.intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    addAction(R.drawable.ic_location, button.text, buttonIntent)
                }
            }
            .setContentIntent(openAppPendingIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .build()

        notificationManager.notify(Random.nextInt(), notification)
    }

    private fun getOpenAppIntent(): PendingIntent {
        val openAppIntent = Intent(context, MainActivity::class.java)
        return PendingIntent.getActivity(
            context,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun notifyScanningIsStopped() {
        notifyError(
            title = context.getString(R.string.scanning_is_stopped_title),
            content = context.getString(R.string.scanning_is_stopped_content),
            button = null,
        )
    }

    fun updateNotification(
        serviceNotificationContent: ServiceNotificationContent,
        cancelIntent: Intent,
        session: ScanSession,
    ) {
        val notification = buildForegroundNotification(serviceNotificationContent, cancelIntent, session)
        notificationManager.notify(FOREGROUND_NOTIFICATION_ID, notification)
    }

    private fun createServiceChannel() {
        val channel = NotificationChannel(
            SERVICE_NOTIFICATION_CHANNEL,
            context.getString(R.string.scanner_notification_channel_name),
            // It has no sound, but unlike the low importance the icon always stays in the status bar
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
        // The importance of an existing channel can't be raised, so it was replaced
        notificationManager.deleteNotificationChannel(OLD_SERVICE_NOTIFICATION_CHANNEL)
    }

    private fun createDeviceFoundChannel() {
        val channel = NotificationChannel(
            RADAR_PROFILE_CHANNEL,
            context.getString(R.string.device_found_notification_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply { enableVibration(true) }
        notificationManager.createNotificationChannel(channel)
    }

    private fun createErrorsNotificationChannel() {
        val channel = NotificationChannel(
            ERRORS_CHANNEL,
            context.getString(R.string.errors_notifications),
            NotificationManager.IMPORTANCE_HIGH
        ).apply { enableVibration(true) }
        notificationManager.createNotificationChannel(channel)
    }

    data class ScanSession(
        val startTimeMs: Long,
        val foundDevicesCount: Int,
        val isBiscuit: Boolean,
        val isLocationSaved: Boolean,
    )

    data class NotificationButton(
        val intent: Intent,
        val text: String,
    )

    sealed interface ServiceNotificationContent {

        object NoDataYet : ServiceNotificationContent

        data class TotalDevicesAround(val totalDeviceCount: Int) : ServiceNotificationContent

        data class KnownDevicesAround(val totalDeviceCount: Int, val knownDeviceCount: Int) : ServiceNotificationContent

        object BluetoothIsTurnedOff : ServiceNotificationContent

        object BiscuitCannotScan : ServiceNotificationContent

        object BiscuitIsNotConnected : ServiceNotificationContent

        object LocationIsTurnedOff : ServiceNotificationContent

        object BackgroundLocationIsRestricted : ServiceNotificationContent
    }

    companion object {
        private const val SERVICE_NOTIFICATION_CHANNEL = "scanner_status_channel"
        private const val OLD_SERVICE_NOTIFICATION_CHANNEL = "service_notification_channel"
        private const val RADAR_PROFILE_CHANNEL = "radar_profile_channel"
        private const val RADAR_PROFILE_GROUP = "radar_profile_group"
        private const val ERRORS_CHANNEL = "radar_errors_channel"

        const val FOREGROUND_NOTIFICATION_ID = 42
    }
}