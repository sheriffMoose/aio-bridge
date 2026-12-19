package com.mosherif.aiobridge.wear

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.provider.Settings
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import org.json.JSONObject

/** Sends this watch's battery to AIO Bridge on the phone: {name, percent, charging} on /aio/battery. */
object Battery {
    private const val PATH = "/aio/battery"
    private const val JOB = 1

    fun send(context: Context): Task<*> {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val body =
            JSONObject()
                .put("name", Settings.Global.getString(context.contentResolver, "device_name") ?: "Watch")
                .put("percent", if (level < 0 || scale <= 0) return Tasks.forResult(null) else level * 100 / scale)
                .put("charging", (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0)
                .toString()
                .toByteArray()
        return Wearable.getNodeClient(context).connectedNodes.onSuccessTask { nodes ->
            Tasks.whenAll(nodes.map { Wearable.getMessageClient(context).sendMessage(it.id, PATH, body) })
        }
    }

    /** Every 15 minutes (the shortest periodic job), kept across reboots by [BootReceiver]. */
    fun schedule(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(JOB) != null) return
        jobs.schedule(
            JobInfo.Builder(JOB, ComponentName(context, SendJob::class.java))
                .setPeriodic(15 * 60_000L)
                .setPersisted(true)
                .build(),
        )
    }
}

class SendJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Battery.send(this).addOnCompleteListener { jobFinished(params, false) }
        return true
    }

    override fun onStopJob(params: JobParameters) = false
}

class AskListener : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        Battery.send(this)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Battery.schedule(context)
}
