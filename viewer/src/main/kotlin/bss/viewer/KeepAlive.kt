// Keeps the macro of this phone alive without anybody opening the app: looks every 15 minutes and after a reboot, and starts it if it is gone or stuck.
// Entry points: KeepAlive.on (from the first start that worked), KeepAlive.renew, KeepAliveJob, BootReceiver.
package bss.viewer

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import kotlin.concurrent.thread

object KeepAlive {
    const val EVERY = 1
    private const val NOW = 2
    private const val NOTE = 2
    private const val PERIOD_MS = 15 * 60_000L // Android allows no shorter one
    private fun prefs(c: Context) = c.getSharedPreferences("viewer", Context.MODE_PRIVATE)

    /** Phones that were started before this version have already given the app its permission. */
    private fun kept(c: Context) = prefs(c).getBoolean("keep", c.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == android.content.pm.PackageManager.PERMISSION_GRANTED)

    /** This phone runs clones, so look after it from now on. */
    fun on(c: Context) { prefs(c).edit().putBoolean("keep", true).apply(); renew(c) }

    @SuppressLint("MissingPermission") // RECEIVE_BOOT_COMPLETED is in the manifest
    fun renew(c: Context) {
        val jobs = c.getSystemService(JobScheduler::class.java)
        if (kept(c) && jobs.getPendingJob(EVERY) == null) jobs.schedule(job(c, EVERY).setPeriodic(PERIOD_MS).setPersisted(true).build())
    }

    fun soon(c: Context, ms: Long) {
        if (kept(c)) c.getSystemService(JobScheduler::class.java).schedule(job(c, NOW).setMinimumLatency(ms).setOverrideDeadline(ms * 2).build())
    }

    private fun job(c: Context, id: Int) = JobInfo.Builder(id, ComponentName(c, KeepAliveJob::class.java))

    /** Tells the user what to do, or takes the message away when all is well. */
    fun tell(c: Context, problem: String?) {
        val manager = c.getSystemService(NotificationManager::class.java)
        if (problem == null) return manager.cancel(NOTE)
        manager.createNotificationChannel(NotificationChannel("keep", c.getString(R.string.keep_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(c, 0, Intent(c, StartActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(NOTE, Notification.Builder(c, "keep").setSmallIcon(R.drawable.icon_start_front).setContentTitle(c.getString(R.string.keep_title))
            .setContentText(problem).setStyle(Notification.BigTextStyle().bigText(problem)).setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true).build())
    }
}

class KeepAliveJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread {
            val problem = try { if (!Starter.dashboardHere()) Starter(this) {}.here("check"); null } catch (e: Exception) { e.message ?: e.javaClass.simpleName }
            KeepAlive.tell(this, problem)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = false // the next round comes anyway
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        KeepAlive.renew(context)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) KeepAlive.soon(context, 45_000) // Wi-Fi and Tailscale first
    }
}
