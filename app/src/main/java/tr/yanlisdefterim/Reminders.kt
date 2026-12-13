package tr.yanlisdefterim

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

private const val CHANNEL = "daily_review"
private const val WORK = "daily-review-reminder"
private const val NOTIFICATION_ID = 41

internal fun nextReminder(now: ZonedDateTime): ZonedDateTime {
    val today = now.toLocalDate().atTime(19, 0).atZone(now.zone)
    return if (today.isAfter(now)) today else today.plusDays(1)
}

private class ReviewReminders(private val context: Context) {
    private val prefs = context.getSharedPreferences("review-reminders", Context.MODE_PRIVATE)
    val enabled: Boolean get() = prefs.getBoolean("enabled", false)

    fun systemAllowsNotifications(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL)
            if (channel?.importance == NotificationManager.IMPORTANCE_NONE) return false
        }
        return true
    }

    fun setEnabled(value: Boolean) {
        prefs.edit().putBoolean("enabled", value).apply()
        val manager = WorkManager.getInstance(context)
        if (value) {
            createChannel()
            val now = ZonedDateTime.now()
            val delay = Duration.between(now, nextReminder(now)).toMillis()
            val request = PeriodicWorkRequestBuilder<ReviewReminderWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build()
            manager.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        } else {
            manager.cancelUniqueWork(WORK)
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }
    }

    fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, "Tekrar hatırlatmaları", NotificationManager.IMPORTANCE_DEFAULT)
            channel.description = "Sırası gelen soru kartları için günlük hatırlatma"
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

class ReviewReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    @SuppressLint("MissingPermission")
    override suspend fun doWork(): Result {
        val reminders = ReviewReminders(applicationContext)
        if (!reminders.enabled || !reminders.systemAllowsNotifications()) return Result.success()
        val notebook = (applicationContext as NotebookApplication).notebook
        val ready = notebook.countDue()
        if (ready == 0 || !reminders.enabled) return Result.success()

        reminders.createChannel()
        val openApp = PendingIntent.getActivity(
            applicationContext,
            NOTIFICATION_ID,
            Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Tekrar kartların hazır")
            .setContentText("Bugün $ready soru kartın tekrar bekliyor.")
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
    var enabled by remember { mutableStateOf(reminders.enabled) }
    var allowed by remember { mutableStateOf(reminders.systemAllowsNotifications()) }
    var showSettings by remember { mutableStateOf(enabled && !allowed) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = reminders.systemAllowsNotifications()
        if (allowed) {
            reminders.setEnabled(true)
            enabled = true
        }
        showSettings = !allowed
    }

    DisposableEffect(lifecycle, reminders) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                allowed = reminders.systemAllowsNotifications()
                if (allowed) showSettings = false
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
            Text("Tekrar hatırlatması", style = MaterialTheme.typography.titleMedium)
            Text(
                "Hazır kartların varsa her gün 19.00 civarında bildirim alabilirsin.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Switch(
                checked = enabled && allowed,
                onCheckedChange = { turnOn ->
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
                modifier = Modifier.semantics { contentDescription = "Tekrar hatırlatması" },
            )
            if (showSettings) {
                Text("Bildirimleri Android ayarlarından açabilirsin.", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = {
                    val settings = if (Build.VERSION.SDK_INT >= 26) {
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    } else {
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    }
                    context.startActivity(settings)
                }) { Text("Bildirim ayarları") }
            }
        }
    }
}
