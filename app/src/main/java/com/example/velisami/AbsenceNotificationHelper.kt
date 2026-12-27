package com.example.velisami

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Smart offline repeating absence notification helper.
 * Sends a local reminder after 10 days without opening the app (when enabled),
 * showing the actual count of unwatched videos and the top unwatched folder.
 * Repeats every 10 days until the user opens the app again.
 */
object AbsenceNotificationHelper {

    const val CHANNEL_ID = "velisami_absence_channel"
    private const val NOTIFICATION_ID = 10010
    private const val REQUEST_CODE = 10010
    const val INTERVAL_MS: Long = 10L * 24L * 60L * 60L * 1000L

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.absence_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.absence_channel_desc)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun recordOpenAndScheduleNext(context: Context) {
        val appContext = context.applicationContext
        val settings = SettingsManager(appContext)
        val now = System.currentTimeMillis()
        settings.lastAppOpenMs = now
        if (!settings.absenceNotifEnabled) {
            cancelAlarm(appContext)
            return
        }
        ensureChannel(appContext)
        scheduleAt(appContext, now + INTERVAL_MS)
    }

    fun scheduleNextFromReceiver(context: Context) {
        val appContext = context.applicationContext
        if (!SettingsManager(appContext).absenceNotifEnabled) {
            cancelAlarm(appContext)
            return
        }
        ensureChannel(appContext)
        scheduleAt(appContext, System.currentTimeMillis() + INTERVAL_MS)
    }

    fun rescheduleAfterBoot(context: Context) {
        val appContext = context.applicationContext
        val settings = SettingsManager(appContext)
        if (!settings.absenceNotifEnabled) {
            cancelAlarm(appContext)
            return
        }
        ensureChannel(appContext)
        val lastOpen = settings.lastAppOpenMs
        val now = System.currentTimeMillis()
        val triggerAt = if (lastOpen <= 0L) {
            now + INTERVAL_MS
        } else {
            val elapsed = (now - lastOpen).coerceAtLeast(0L)
            val remainder = elapsed % INTERVAL_MS
            val waitMs = (INTERVAL_MS - remainder).coerceAtLeast(60_000L)
            now + waitMs
        }
        scheduleAt(appContext, triggerAt)
    }

    fun cancelAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, AbsenceNotificationReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching { alarmManager.cancel(pendingIntent) }
    }

    private fun scheduleAt(context: Context, triggerAtMs: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, AbsenceNotificationReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            alarmManager.cancel(pendingIntent)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
            }
        }
    }

    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    private fun hasReadVideoPermission(context: Context): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    private fun buildSmartMessage(context: Context): String {
        if (!hasReadVideoPermission(context)) {
            return context.getString(R.string.absence_notif_message)
        }
        return runCatching {
            val watchedSet = WatchedManager(context).getWatchedSet()
            val excludedIds = SettingsManager(context).getHiddenFolders().keys
            val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val projection = arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.BUCKET_ID,
                MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
                MediaStore.Video.Media.RELATIVE_PATH
            )
            var totalUnwatched = 0
            val folderUnwatched = HashMap<String, Int>()
            context.contentResolver.query(collection, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val bucketIdCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val relPathCol = cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameCol) ?: continue
                    val bucketName = if (bucketNameCol >= 0) cursor.getString(bucketNameCol) else null
                    val relPath = if (relPathCol >= 0) cursor.getString(relPathCol) ?: "" else ""
                    if (name.startsWith(".") ||
                        (!bucketName.isNullOrBlank() && bucketName.startsWith(".")) ||
                        relPath.split('/').any { it.startsWith(".") }
                    ) {
                        continue
                    }
                    val bucketId = if (bucketIdCol >= 0) cursor.getString(bucketIdCol) ?: "" else ""
                    if (excludedIds.contains(bucketId)) continue
                    val uriStr = ContentUris.withAppendedId(collection, cursor.getLong(idCol)).toString()
                    if (!watchedSet.contains(uriStr)) {
                        totalUnwatched++
                        val label = bucketName?.takeIf { it.isNotBlank() }
                        if (label != null) {
                            folderUnwatched[label] = (folderUnwatched[label] ?: 0) + 1
                        }
                    }
                }
            }
            val topFolder = folderUnwatched.maxByOrNull { it.value }
            when {
                topFolder != null && topFolder.value > 0 ->
                    context.getString(R.string.absence_notif_smart_message, topFolder.value, topFolder.key)
                totalUnwatched > 0 ->
                    context.getString(R.string.absence_notif_smart_message_no_folder, totalUnwatched)
                else ->
                    context.getString(R.string.absence_notif_message)
            }
        }.getOrDefault(context.getString(R.string.absence_notif_message))
    }

    fun showReminderNotification(context: Context) {
        if (!SettingsManager(context).absenceNotifEnabled) return
        if (!canPostNotifications(context)) return
        ensureChannel(context)

        val message = buildSmartMessage(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_velisami)
            .setColor(ContextCompat.getColor(context, R.color.accent_orange))
            .setContentTitle(context.getString(R.string.absence_notif_title))
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }
}

class AbsenceNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        if (action == Intent.ACTION_BOOT_COMPLETED) {
            AbsenceNotificationHelper.rescheduleAfterBoot(context)
            return
        }
        AbsenceNotificationHelper.showReminderNotification(context)
        AbsenceNotificationHelper.scheduleNextFromReceiver(context)
    }
}
