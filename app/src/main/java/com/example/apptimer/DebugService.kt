package com.example.apptimer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DebugService : Service() {

    private val job = SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.Default + job)

    private lateinit var notificationManager: NotificationManager

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, createNotification("Debug service is running..."))
        scope.launch {
            while (isActive) {
                val debugInfo = getUsageStats()
                updateNotification(debugInfo)
                delay(5000) // Update every 5 seconds
            }
        }
        return START_NOT_STICKY
    }

    private fun hasLaunchIntent(packageName: String): Boolean {
        val mainIntent = Intent(Intent.ACTION_MAIN, null)
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER)
        mainIntent.setPackage(packageName)
        val activities = packageManager.queryIntentActivities(mainIntent, 0)
        return activities.isNotEmpty()
    }

    private fun getUsageStats(): String {
        val usageStatsManager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val time = System.currentTimeMillis()
        val stats = usageStatsManager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, time - 1000 * 60, time)

        if (stats.isNullOrEmpty()) {
            return "DEBUG: No stats from UsageStatsManager"
        }

        val sortedStats = stats.sortedByDescending { it.lastTimeUsed }
        val dateFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

        return sortedStats.take(5).joinToString("\n") { 
            val pkg = it.packageName
            val hasIntent = hasLaunchIntent(pkg)
            val lastTimeUsed = dateFormat.format(Date(it.lastTimeUsed))
            "$pkg\n  lastUsed: $lastTimeUsed, intent: $hasIntent"
        }
    }

    private fun createNotification(contentText: String): Notification {
        val style = NotificationCompat.BigTextStyle().bigText(contentText)

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("RAW USAGE DATA v2")
            .setContentText(contentText)
            .setStyle(style)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setOngoing(true)

        return builder.build()
    }

    private fun updateNotification(contentText: String) {
        val notification = createNotification(contentText)
        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Debug Service", NotificationManager.IMPORTANCE_HIGH)
        notificationManager.createNotificationChannel(channel)
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onDestroy() {
        super.onDestroy()
        job.cancel()
    }

    companion object {
        const val CHANNEL_ID = "DebugServiceChannel"
        const val NOTIFICATION_ID = 2
    }
}
