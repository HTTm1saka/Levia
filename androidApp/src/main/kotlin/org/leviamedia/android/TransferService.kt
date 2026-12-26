// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.android

import android.app.*
import android.content.Intent
import android.os.IBinder
import java.util.Locale
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.leviamedia.core.*

class TransferService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var observer: Job? = null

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
            val queue = (application as LeviaApplication).queue.await()
            queue.states.map { it.queueActivity() }.distinctUntilChanged().collect { state ->
                if (state == null) {
                    stopSelf(startId)
                } else {
                    notification.setContentText(strings.stage(state.stage))
                        .setProgress(100, state.percent ?: 0, state.percent == null)
                    manager.notify(10, notification.build())
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        scope.launch {
            val queue = (application as LeviaApplication).queue.await()
            queue.states.value.filter { it.stage.isActive }.forEach { queue.stop(it.spec.id, false) }
            stopSelf()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
