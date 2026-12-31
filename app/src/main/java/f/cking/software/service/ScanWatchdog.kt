package f.cking.software.service

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.ApplicationExitInfo
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import f.cking.software.data.helpers.NotificationsHelper
import f.cking.software.data.repo.SettingsRepository
import f.cking.software.dateTimeStringFormat
import f.cking.software.domain.interactor.SaveReportInteractor
import f.cking.software.domain.model.JournalEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.java.KoinJavaComponent.inject
import timber.log.Timber

/**
 * Android may kill the app together with the scanner. The watchdog remembers that the user has not stopped scanning,
 * starts it again and writes the reason to the journal.
 */
class ScanWatchdog(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val saveReportInteractor: SaveReportInteractor,
    private val notificationsHelper: NotificationsHelper,
    private val scope: CoroutineScope,
) {

    private val alarmManager by lazy { context.getSystemService(AlarmManager::class.java) }

    /** Should be called before [onScannerStarted] */
    fun reportInterruption() {
        val lastAliveTime = settingsRepository.getScannerLastAliveTime()
        if (!isFirstStart || !settingsRepository.getScannerShouldRun() || lastAliveTime == 0L) return
        isFirstStart = false

        scope.launch(Dispatchers.IO) {
            val report = JournalEntry.Report.Error(
                title = "Scanning was interrupted after ${lastAliveTime.dateTimeStringFormat("dd.MM HH:mm")}: ${getInterruptionReason(lastAliveTime)}",
                stackTrace = getMainThreadTrace(lastAliveTime),
            )
            saveReportInteractor.execute(report)
        }
    }

    fun onScannerStarted() {
        isFirstStart = false
        settingsRepository.setScannerShouldRun(true)
        settingsRepository.setScannerLastAliveTime(System.currentTimeMillis())
        scheduleCheck()
    }

    fun onScannerAlive() {
        val now = System.currentTimeMillis()
        if (now - settingsRepository.getScannerLastAliveTime() >= ALIVE_UPDATE_INTERVAL_MS) {
            settingsRepository.setScannerLastAliveTime(now)
        }
    }

    /** The user has stopped it, or it's not possible to continue */
    fun onScannerStopped() {
        settingsRepository.setScannerShouldRun(false)
        alarmManager.cancel(checkIntent())
    }

    fun check() {
        if (!settingsRepository.getScannerShouldRun()) return
        scheduleCheck()

        val isStuck = System.currentTimeMillis() - settingsRepository.getScannerLastAliveTime() > STUCK_TIMEOUT_MS
        try {
            when {
                !BgScanService.isActive -> BgScanService.start(context)
                isStuck -> BgScanService.scan(context)
            }
        } catch (e: Exception) {
            // Android 12+ allows it from background only if the battery usage is unrestricted
            Timber.e(e)
            reportInterruption()
            notificationsHelper.notifyScanningIsStopped()
            onScannerStopped()
        }
    }

    /** Scanning is resumed after a restart only if it's enabled in the settings */
    fun onPhoneRestartedWithoutResuming() {
        if (!settingsRepository.getScannerShouldRun()) return
        reportInterruption()
        notificationsHelper.notifyScanningIsStopped()
        onScannerStopped()
    }

    private fun scheduleCheck() {
        // Inexact alarms don't need a permission. While idle Android limits them to one in about 9 minutes
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + CHECK_INTERVAL_MS,
            checkIntent(),
        )
    }

    private fun checkIntent(): PendingIntent {
        return PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ScanWatchdogReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun getExitInfo(lastAliveTime: Long): ApplicationExitInfo? {
        return context.getSystemService(ActivityManager::class.java)
            .getHistoricalProcessExitReasons(context.packageName, 0, 5)
            .firstOrNull { it.timestamp >= lastAliveTime - ALIVE_UPDATE_INTERVAL_MS }
    }

    /** Android keeps what the app was doing when it stopped responding */
    private fun getMainThreadTrace(lastAliveTime: Long): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return ""
        return try {
            getExitInfo(lastAliveTime)
                ?.takeIf { it.reason == ApplicationExitInfo.REASON_ANR }
                ?.traceInputStream
                ?.bufferedReader()
                ?.useLines { lines ->
                    lines.dropWhile { !it.startsWith("\"main\"") }
                        .takeWhile { it.isNotBlank() }
                        .take(MAX_TRACE_LINES)
                        .joinToString("\n")
                }
                .orEmpty()
        } catch (e: Exception) {
            Timber.e(e)
            ""
        }
    }

    private fun getInterruptionReason(lastAliveTime: Long): String {
        val bootTime = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        if (bootTime > lastAliveTime) return "the phone was turned off or restarted"
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return "unknown reason"

        val exit = getExitInfo(lastAliveTime) ?: return "unknown reason"

        val reason = when (exit.reason) {
            ApplicationExitInfo.REASON_LOW_MEMORY -> "Android closed the app, low memory"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Android closed the app, too much battery or processor usage"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "the app was closed by the user or by the phone's battery manager"
            ApplicationExitInfo.REASON_USER_STOPPED -> "the user was stopped"
            ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "the app crashed"
            ApplicationExitInfo.REASON_ANR -> "the app was not responding"
            ApplicationExitInfo.REASON_SIGNALED -> "the app was killed by the system, signal ${exit.status}"
            ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "the app was updated"
            ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permissions were changed"
            else -> "reason ${exit.reason}"
        }
        return listOfNotNull(reason, exit.description?.takeIf { it.isNotBlank() }).joinToString(". ")
    }

    companion object {
        private const val MAX_TRACE_LINES = 100
        /** The scanner can be interrupted only together with the process, so it's checked once per process */
        @Volatile
        private var isFirstStart = true

        private const val CHECK_INTERVAL_MS = 10 * 60 * 1000L
        private const val ALIVE_UPDATE_INTERVAL_MS = 60 * 1000L
        private const val STUCK_TIMEOUT_MS = 5 * 60 * 1000L
    }
}

class ScanWatchdogReceiver : BroadcastReceiver() {

    private val watchdog: ScanWatchdog by inject(ScanWatchdog::class.java)

    override fun onReceive(context: Context, intent: Intent) {
        watchdog.check()
    }
}
