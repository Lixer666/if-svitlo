package ua.ifsvitlo.app.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ua.ifsvitlo.app.widget.SvitloWidgetReceiver

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == "android.intent.action.QUICKBOOT_POWERON"
        ) {
            ScheduleSyncWorker.enqueue(context)
            SyncAlarmReceiver.schedule(context)
            SvitloWidgetReceiver.scheduleTick(context)
        }
    }
}
