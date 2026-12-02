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
        val repo = ScheduleRepository(applicationContext)
        val queue = repo.getSelectedQueue()
        val oldSchedule = repo.loadCache(queue)

        val fetchResult = repo.fetchSchedule(queue)
        val newSchedule = fetchResult.getOrNull() ?: return Result.retry()

        SvitloWidget().updateAll(applicationContext)

        if (repo.hasScheduleChanged(oldSchedule, newSchedule)) {
            val offSlots = newSchedule.today.intervals
                .filter { it.status != LightStatus.ON }
                .joinToString(", ") { "${it.start}-${it.end}" }
                .ifEmpty { "без відключень" }

            showNotification(
                queue = queue,
                body = "Графік на ${newSchedule.today.date} оновлено: $offSlots"
            )
        }

        return Result.success()
    }

    private fun showNotification(queue: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Оновлення графіка",
            NotificationManager.IMPORTANCE_DEFAULT
        )
        manager.createNotificationChannel(channel)

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Оновлення графіка: черга $queue")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(applicationContext).notify(1001, notification)
    }

    companion object {
        private const val CHANNEL_ID = "svitlo_updates"
        private const val WORK_NAME = "svitlo_periodic_sync"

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
