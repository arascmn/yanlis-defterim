package tr.yanlisdefterim

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

private const val CHANNEL = "daily_review"
private const val WORK = "daily-review-reminder"
private const val NOTIFICATION_ID = 41
private enum class ReminderAccess { ALLOWED, APP_BLOCKED, CHANNEL_BLOCKED }

internal fun nextReminder(now: ZonedDateTime, time: LocalTime = LocalTime.of(19, 0)): ZonedDateTime {
    val today = now.toLocalDate().atTime(time).atZone(now.zone)
    return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(time).atZone(now.zone)
}

private class ReviewReminders(private val context: Context) {
    private val prefs = context.getSharedPreferences("review-reminders", Context.MODE_PRIVATE)
    val enabled: Boolean get() = prefs.getBoolean("enabled", false)
    val time: LocalTime get() = LocalTime.ofSecondOfDay(prefs.getLong("time", 19 * 3600L))

    fun changeTime(value: LocalTime) {
        if (value == time) return
        prefs.edit { putLong("time", value.toSecondOfDay().toLong()) }
        if (enabled) schedule(ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE)
    }

    fun notificationAccess(): ReminderAccess {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return ReminderAccess.APP_BLOCKED
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return ReminderAccess.APP_BLOCKED
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL)
            if (channel?.importance == NotificationManager.IMPORTANCE_NONE) return ReminderAccess.CHANNEL_BLOCKED
        }
        return ReminderAccess.ALLOWED
    }

    fun settingsIntent(): Intent = when {
        Build.VERSION.SDK_INT >= 26 && notificationAccess() == ReminderAccess.CHANNEL_BLOCKED ->
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL)
        Build.VERSION.SDK_INT >= 26 ->
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        else -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    }

    fun setEnabled(value: Boolean) {
        prefs.edit { putBoolean("enabled", value) }
        if (value) {
            schedule(ExistingPeriodicWorkPolicy.KEEP)
        } else {
            WorkManager.getInstance(context).cancelUniqueWork(WORK)
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }
    }

    private fun schedule(policy: ExistingPeriodicWorkPolicy) {
        createChannel()
        val now = ZonedDateTime.now()
        val delay = Duration.between(now, nextReminder(now, time)).toMillis()
        val request = PeriodicWorkRequestBuilder<ReviewReminderWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, policy, request)
    }

    fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, "Tekrar hatırlatmaları", NotificationManager.IMPORTANCE_DEFAULT)
            channel.description = "Günlük çalışma hatırlatması"
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

class ReviewReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    @SuppressLint("MissingPermission")
    override suspend fun doWork(): Result {
        val reminders = ReviewReminders(applicationContext)
        if (!reminders.enabled || reminders.notificationAccess() != ReminderAccess.ALLOWED) return Result.success()
        val notebook = (applicationContext as NotebookApplication).notebook
        val ready = notebook.countDue()
        if (!reminders.enabled) return Result.success()

        reminders.createChannel()
        val openApp = PendingIntent.getActivity(
            applicationContext,
            NOTIFICATION_ID,
            Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Çalışma zamanı")
            .setContentText(
                if (ready > 0) "Bugün $ready soru kartın tekrar bekliyor."
                else "Önceki kartlarını çalışabilir veya defterine yeni bir soru ekleyebilirsin.",
            )
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Android may revoke notification permission after the check above.
        }
        return Result.success()
    }
}

@Composable
fun ReminderCard() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val reminders = remember(context) { ReviewReminders(context.applicationContext) }
    var time by remember { mutableStateOf(reminders.time) }
    var enabled by remember { mutableStateOf(reminders.enabled) }
    var access by remember { mutableStateOf(reminders.notificationAccess()) }
    val allowed = access == ReminderAccess.ALLOWED
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        access = reminders.notificationAccess()
        if (access == ReminderAccess.ALLOWED) {
            reminders.setEnabled(true)
            enabled = true
        }
        showSettings = access != ReminderAccess.ALLOWED
    }

    DisposableEffect(lifecycle, reminders) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                access = reminders.notificationAccess()
                if (access == ReminderAccess.ALLOWED) showSettings = false
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                    value = enabled,
                    role = Role.Switch,
                    onValueChange = { turnOn ->
                        if (!turnOn) {
                            reminders.setEnabled(false)
                            enabled = false
                            showSettings = false
                        } else if (allowed) {
                            reminders.setEnabled(true)
                            enabled = true
                        } else if (Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                            PackageManager.PERMISSION_GRANTED
                        ) {
                            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            showSettings = true
                        }
                    },
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Günlük çalışma hatırlatması",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                Switch(checked = enabled, onCheckedChange = null)
            }
            Text(
                "Açıkken her gün seçtiğin saat civarında çalışma bildirimi gönderir.",
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = {
                TimePickerDialog(context, { _, hour, minute ->
                    time = LocalTime.of(hour, minute)
                    reminders.changeTime(time)
                }, time.hour, time.minute, true).show()
            }) { Text("Hatırlatma saati · ${time.format(DateTimeFormatter.ofPattern("HH:mm"))}") }
            if (showSettings || (enabled && !allowed)) {
                val blockedChannel = access == ReminderAccess.CHANNEL_BLOCKED
                Text(
                    if (blockedChannel) "Android’de tekrar hatırlatmaları kapalı." else "Bildirimleri Android ayarlarından açabilirsin.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = {
                    context.startActivity(reminders.settingsIntent())
                }) { Text(if (blockedChannel) "Hatırlatma bildirim ayarları" else "Bildirim ayarları") }
            }
        }
    }
}
