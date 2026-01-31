package com.example.apptimer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import java.util.concurrent.TimeUnit

class TimerService : Service() {

    private val job = SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.Default + job)

    private var timerJob: Job? = null
    private val totalAppUsage = mutableMapOf<String, Long>()
    private val sessionAppUsage = mutableMapOf<String, Long>()
    private var currentForegroundApp: String? = null

    private lateinit var notificationManager: NotificationManager
    private lateinit var packageManager: PackageManager

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "onCreate: TimerService is being created.")
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        packageManager = applicationContext.packageManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startTimer()
            ACTION_STOP -> stopTimer()
            ACTION_RESET -> resetTimer()
        }
        return START_NOT_STICKY
    }

    private fun startTimer() {
        if (timerJob?.isActive == true) return

        timerJob = scope.launch {
            while(isActive) {
                Log.d(TAG, "startTimer: Timer is running.")
                val foregroundApp = getForegroundApp()

                if (currentForegroundApp != foregroundApp) {
                    if (foregroundApp != null) {
                        sessionAppUsage[foregroundApp] = 0L
                    }
                    currentForegroundApp = foregroundApp
                }

                if (currentForegroundApp != null) {
                    val sessionTime = sessionAppUsage.getOrDefault(currentForegroundApp!!, 0L) + 1
                    sessionAppUsage[currentForegroundApp!!] = sessionTime

                    val totalTime = totalAppUsage.getOrDefault(currentForegroundApp!!, 0L) + 1
                    totalAppUsage[currentForegroundApp!!] = totalTime

                    val appName = getAppName(currentForegroundApp!!)
                    updateNotification(appName, sessionTime, totalTime)
                } else {
                    updateNotification("App Usage Tracker", 0, 0)
                }

                delay(1000)
            }
        }
        startForeground(NOTIFICATION_ID, createNotification("App Usage Tracker", 0, 0))
    }

    private fun getLauncherPackageName(): String {
        val intent = Intent(Intent.ACTION_MAIN)
        intent.addCategory(Intent.CATEGORY_HOME)
        val resolveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.resolveActivity(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        return resolveInfo?.activityInfo?.packageName ?: ""
    }

    private fun getForegroundApp(): String? {
        val usageStatsManager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val time = System.currentTimeMillis()
        val stats = usageStatsManager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, time - 1000 * 60, time)

        val sortedStats = stats?.sortedByDescending { it.lastTimeUsed }
        val launcherPackage = getLauncherPackageName()

        return sortedStats?.firstNotNullOfOrNull { usageStats ->
            val packageName = usageStats.packageName
            try {
                if (packageName != applicationContext.packageName && packageName != launcherPackage) {
                     if (packageManager.getLaunchIntentForPackage(packageName) != null) {
                        // It has a launch intent, so it's a user-facing app. Track it.
                        return@firstNotNullOfOrNull packageName
                    }
                }
            } catch (e: PackageManager.NameNotFoundException) {
                // Ignore this package
            }
            null
        }
    }

    private fun getAppName(packageName: String): String {
        return try {
            val appInfo = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            packageName
        }
    }

    private fun stopTimer() {
        timerJob?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun resetTimer() {
        totalAppUsage.clear()
        sessionAppUsage.clear()
    }

    private fun createNotification(appName: String, sessionTime: Long, totalTime: Long): Notification {
        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(this, 0, notificationIntent, PendingIntent.FLAG_IMMUTABLE)

        val stopIntent = Intent(this, TimerService::class.java).apply { action = ACTION_STOP }
        val stopPendingIntent = PendingIntent.getService(this, 0, stopIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stopAction = NotificationCompat.Action.Builder(0, "Stop", stopPendingIntent).build()

        val contentText = if (appName == "App Usage Tracker") {
            "Tracking is active."
        } else {
            val sessionUsageText = "Session: ${TimeUnit.SECONDS.toMinutes(sessionTime)}m ${sessionTime % 60}s"
            val totalUsageText = "Total: ${TimeUnit.SECONDS.toMinutes(totalTime)}m ${totalTime % 60}s"
            "$appName | $sessionUsageText | $totalUsageText"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("App Usage Tracker")
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(stopAction)

        return builder.build()
    }

    private fun updateNotification(appName: String, sessionTime: Long, totalTime: Long) {
        val notification = createNotification(appName, sessionTime, totalTime)
        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "Timer Service Channel"
            val descriptionText = "Channel for timer foreground service"
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onDestroy() {
        super.onDestroy()
        job.cancel()
    }

    companion object {
        private const val TAG = "TimerService"
        const val CHANNEL_ID = "TimerServiceChannel"
        const val NOTIFICATION_ID = 1
        const val ACTION_START = "ACTION_START"
        const val ACTION_STOP = "ACTION_STOP"
        const val ACTION_RESET = "ACTION_RESET"
    }
}
