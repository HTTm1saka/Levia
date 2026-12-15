// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.android

import android.app.*
import android.content.Intent
import android.os.IBinder
import java.util.Locale
import kotlinx.coroutines.*
import org.ravenmedia.core.*

class TransferService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var observer: Job? = null
    private val active = setOf(Stage.QUEUED, Stage.RESOLVING, Stage.READY, Stage.DOWNLOADING,
        Stage.MERGING, Stage.CONVERTING, Stage.FINALIZING, Stage.RETRY_WAIT)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val strings = Strings(Locale.getDefault().language == "zh")
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("downloads", strings[Label.SERVICE], NotificationManager.IMPORTANCE_LOW))
        val launch = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, "downloads").setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(getString(R.string.app_name)).setContentText(strings[Label.ACTIVE])
            .setOngoing(true).setContentIntent(launch)
        startForeground(10, notification.build())
        observer?.cancel()
        observer = scope.launch {
            val queue = (application as RavenApplication).queue.await()
            queue.states.collect { tasks ->
                val state = tasks.firstOrNull { it.stage in active }
                if (state == null) {
                    stopSelf(startId)
                } else {
                    val progress = state.progress?.fraction
                    notification.setContentText(strings.stage(state.stage))
                        .setProgress(100, progress?.let { (it * 100).toInt() } ?: 0, progress == null)
                    manager.notify(10, notification.build())
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        scope.launch {
            val queue = (application as RavenApplication).queue.await()
            queue.states.value.filter { it.stage in active }.forEach { queue.stop(it.spec.id, false) }
            stopSelf()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
