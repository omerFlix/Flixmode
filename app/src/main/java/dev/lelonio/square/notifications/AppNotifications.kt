package dev.lelonio.square.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.lelonio.square.R
import dev.lelonio.square.ui.MainActivity
import dev.lelonio.square.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Notification channels and the two user-visible alerts. */
object AppNotifications {
    const val UPDATE_CHANNEL = "flixmode_updates"
    const val PRAYER_CHANNEL = "flixmode_prayer_times"

    private const val UPDATE_ID = 841

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                UPDATE_CHANNEL,
                context.getString(R.string.update_channel),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.notification_update_body)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                PRAYER_CHANNEL,
                context.getString(R.string.prayer_notifications),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.prayer_notifications_toggle)
                enableVibration(true)
            },
        )
    }

    private fun canPost(context: Context): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun showUpdate(context: Context, version: String, notes: String): Boolean {
        if (!canPost(context)) return false
        createChannels(context)
        val body = notes.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("#") && it != "---" }
            .take(5)
            .joinToString(" • ")
            .take(900)
            .ifBlank { context.getString(R.string.notification_update_body) }

        val openRelease = PendingIntent.getActivity(
            context,
            UPDATE_ID,
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://github.com/omerFlix/Flixmode/releases/latest"),
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, UPDATE_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_update_title, version))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openRelease)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        return runCatching {
            NotificationManagerCompat.from(context).notify(UPDATE_ID, notification)
            true
        }.getOrDefault(false)
    }

    fun showPrayer(context: Context, prayer: String, notificationId: Int) {
        if (!canPost(context)) return
        createChannels(context)
        val openApp = PendingIntent.getActivity(
            context,
            notificationId,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, PRAYER_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_prayer_title))
            .setContentText(context.getString(R.string.notification_prayer_body, prayer))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }.onFailure {
            android.util.Log.w(TAG, "Could not show prayer notification", it)
        }
    }

    private const val TAG = "AppNotifications"
}

/** Persistent user choice for prayer-time alerts. */
object PrayerNotifications {
    private const val PREFS = "prayer_notifications"
    private const val ENABLED = "enabled"

    private val _enabled = kotlinx.coroutines.flow.MutableStateFlow(false)
    val enabled: kotlinx.coroutines.flow.StateFlow<Boolean> = _enabled

    fun load(context: Context) {
        _enabled.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(ENABLED, false)
    }

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(ENABLED, enabled)
            .apply()
        _enabled.value = enabled

        if (enabled) {
            // Exact-alarm access is requested only after the listener turns the
            // feature on. The scheduler still has an inexact fallback.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val alarmManager = context.getSystemService(AlarmManager::class.java)
                if (!alarmManager.canScheduleExactAlarms()) {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:${context.packageName}"),
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }
            }
            AppBackgroundWork.enqueueNow(context)
        } else {
            PrayerAlarmScheduler.cancelScheduled(context)
        }
    }
}

/** Runs update checks and refreshes the next two days of prayer alarms. */
class AppMaintenanceWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        AppNotifications.createChannels(context)
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()

        if (now - preferences.getLong(LAST_UPDATE_CHECK, 0L) >= UPDATE_INTERVAL_MS) {
            val updater = Updater(context)
            updater.check()
            when (val state = updater.state.value) {
                is Updater.State.Available -> {
                    val lastNotified = preferences.getString(LAST_NOTIFIED_VERSION, null)
                    if (lastNotified != state.version &&
                        AppNotifications.showUpdate(context, state.version, state.notes)
                    ) {
                        preferences.edit().putString(LAST_NOTIFIED_VERSION, state.version).apply()
                    }
                    preferences.edit().putLong(LAST_UPDATE_CHECK, now).apply()
                }
                Updater.State.UpToDate -> {
                    preferences.edit().putLong(LAST_UPDATE_CHECK, now).apply()
                }
                is Updater.State.Failed -> {
                    android.util.Log.w(TAG, "Automatic update check failed: ${state.reason}")
                }
                else -> Unit
            }
        }

        if (PrayerNotifications.isEnabled(context) &&
            now - preferences.getLong(LAST_PRAYER_SYNC, 0L) >= PRAYER_SYNC_INTERVAL_MS
        ) {
            try {
                PrayerAlarmScheduler.scheduleUpcoming(context)
                preferences.edit().putLong(LAST_PRAYER_SYNC, System.currentTimeMillis()).apply()
            } catch (error: Exception) {
                android.util.Log.w(TAG, "Could not refresh prayer times", error)
                return Result.retry()
            }
        }

        return Result.success()
    }

    private companion object {
        const val TAG = "AppMaintenanceWorker"
        const val PREFS = "background_notifications"
        const val LAST_UPDATE_CHECK = "last_update_check_ms"
        const val LAST_NOTIFIED_VERSION = "last_notified_version"
        const val LAST_PRAYER_SYNC = "last_prayer_sync_ms"
        const val UPDATE_INTERVAL_MS = 12L * 60L * 60L * 1000L
        const val PRAYER_SYNC_INTERVAL_MS = 6L * 60L * 60L * 1000L
    }
}

object AppBackgroundWork {
    private const val PERIODIC_NAME = "flixmode-background-notifications"
    private const val IMMEDIATE_NAME = "flixmode-background-notifications-now"

    fun schedule(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val periodic = PeriodicWorkRequestBuilder<AppMaintenanceWorker>(12, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            periodic,
        )
        enqueueNow(context)
    }

    fun enqueueNow(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<AppMaintenanceWorker>()
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            IMMEDIATE_NAME,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }
}

/** Fetches Diyanet-method times for Istanbul and places future alarms in Android. */
private object PrayerAlarmScheduler {
    private val zone = ZoneId.of("Europe/Istanbul")
    private val dateFormat = DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.US)
    private val client = OkHttpClient.Builder()
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    private val prayers = listOf(
        "Fajr" to "Sabah",
        "Dhuhr" to "Öğle",
        "Asr" to "İkindi",
        "Maghrib" to "Akşam",
        "Isha" to "Yatsı",
    )

    suspend fun scheduleUpcoming(context: Context) = withContext(Dispatchers.IO) {
        val today = LocalDate.now(zone)
        for (offset in 0..1) {
            val date = today.plusDays(offset.toLong())
            val request = Request.Builder()
                .url(
                    "https://api.aladhan.com/v1/timings/${date.format(dateFormat)}" +
                        "?latitude=41.0082&longitude=28.9784&method=13",
                )
                .header("Accept", "application/json")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("Prayer times HTTP ${response.code}")
                val body = response.body?.string() ?: throw IOException("Empty prayer-times response")
                val timings = JSONObject(body)
                    .getJSONObject("data")
                    .getJSONObject("timings")
                prayers.forEachIndexed { index, (key, label) ->
                    val raw = timings.optString(key)
                    if (raw.isBlank()) return@forEachIndexed
                    val time = LocalTime.parse(raw.substringBefore(' ').take(5))
                    val trigger = LocalDateTime.of(date, time).atZone(zone).toInstant()
                    if (trigger.isAfter(Instant.now().plusSeconds(10))) {
                        scheduleAlarm(context, date, key, label, index, trigger.toEpochMilli())
                    }
                }
            }
        }
    }

    fun cancelScheduled(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val today = LocalDate.now(zone)
        for (offset in 0..2) {
            val date = today.plusDays(offset.toLong())
            prayers.forEachIndexed { index, (key, _) ->
                val pending = pendingIntent(context, date, key, index)
                alarmManager.cancel(pending)
                pending.cancel()
            }
        }
    }

    private fun scheduleAlarm(
        context: Context,
        date: LocalDate,
        key: String,
        label: String,
        index: Int,
        triggerAtMillis: Long,
    ) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val pending = pendingIntent(context, date, key, index, label)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pending,
            )
        } else {
            // Android can revoke exact-alarm access. Keep alerts working, with
            // system-managed timing, rather than silently losing them.
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pending,
            )
        }
    }

    private fun pendingIntent(
        context: Context,
        date: LocalDate,
        key: String,
        index: Int,
        label: String? = null,
    ): PendingIntent {
        val dateKey = date.toString()
        val intent = Intent(context, PrayerAlarmReceiver::class.java)
            .setAction(ACTION_PRAYER)
            .setData(Uri.parse("flixmode://prayer/$dateKey/$key"))
            .putExtra(EXTRA_DATE, dateKey)
            .putExtra(EXTRA_PRAYER, label ?: prayers[index].second)
            .putExtra(EXTRA_ID, ((date.toEpochDay() % 100_000L) * 10L + index).toInt())
        val requestCode = ((date.toEpochDay() % 100_000L) * 10L + index).toInt()
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private const val ACTION_PRAYER = "dev.lelonio.square.PRAYER_TIME"
    const val EXTRA_PRAYER = "prayer"
    const val EXTRA_ID = "notification_id"
    private const val EXTRA_DATE = "date"
}

/** Delivers a scheduled prayer-time notification. */
class PrayerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "dev.lelonio.square.PRAYER_TIME" ||
            !PrayerNotifications.isEnabled(context)
        ) return

        val prayer = intent.getStringExtra(PrayerAlarmScheduler.EXTRA_PRAYER) ?: return
        val id = intent.getIntExtra(PrayerAlarmScheduler.EXTRA_ID, 0)
        AppNotifications.showPrayer(context, prayer, id)
    }
}

/** Restore alarms after reboot or after exact-alarm access is granted. */
class NotificationBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if ((intent.action == Intent.ACTION_BOOT_COMPLETED ||
                intent.action == "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED") &&
            PrayerNotifications.isEnabled(context)
        ) {
            AppBackgroundWork.enqueueNow(context)
        }
    }
}
