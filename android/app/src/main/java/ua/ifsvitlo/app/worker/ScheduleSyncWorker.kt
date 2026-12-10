package ua.ifsvitlo.app.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ua.ifsvitlo.app.data.LightStatus
import ua.ifsvitlo.app.data.ScheduleRepository
import ua.ifsvitlo.app.widget.SvitloWidget
import java.util.concurrent.TimeUnit

class ScheduleSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val ok = performSync(applicationContext)
        return if (ok) Result.success() else Result.retry()
    }

    companion object {
        private const val CHANNEL_ID = "svitlo_updates_high"
        private const val WORK_NAME = "svitlo_periodic_sync"

        suspend fun performSync(context: Context): Boolean {
            val repo = ScheduleRepository(context)
            if (repo.shouldSkipBackgroundSync()) {
                SvitloWidget().updateAll(context)
                return true
            }
            val queue = repo.getSelectedQueue()
            val oldSchedule = repo.loadCache(queue)

            val newSchedule = repo.fetchSchedule(queue).getOrNull() ?: return false
            SvitloWidget().updateAll(context)

            if (repo.hasScheduleChanged(oldSchedule, newSchedule)) {
                val offSlots = newSchedule.today.intervals
                    .filter { it.status != LightStatus.ON }
                    .joinToString(", ") { "${it.start}-${it.end}" }
                    .ifEmpty { "без відключень" }

                showNotification(
                    context = context,
                    queue = queue,
                    body = "Графік на ${newSchedule.today.date} оновлено: $offSlots"
                )
            }
            return true
        }

        private fun showNotification(context: Context, queue: String, body: String) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }

            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Оновлення графіка",
                NotificationManager.IMPORTANCE_HIGH
            )
            manager.createNotificationChannel(channel)

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Оновлення графіка: черга $queue")
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()

            NotificationManagerCompat.from(context).notify(1001, notification)
        }

        fun enqueue(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<ScheduleSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
