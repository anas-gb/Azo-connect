package io.aznorix.connect

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.IBinder

val Context.settings get() = getSharedPreferences("pairing", Context.MODE_PRIVATE)

class BridgeService : Service() {
    private val refresh: () -> Unit = {
        requireNotNull(getSystemService(NotificationManager::class.java)).notify(1, notification())
    }

    private fun notification(): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), flags)
        val stop = PendingIntent.getService(this, 1, Intent(this, BridgeService::class.java).setAction("stop"), flags)
        return Notification.Builder(this, "bridge").setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("Azo Connect").setContentText(Link.status).setOnlyAlertOnce(true)
            .setContentIntent(open).setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop forwarding", stop).build()).build()
    }

    override fun onCreate() {
        super.onCreate()
        requireNotNull(getSystemService(NotificationManager::class.java)).createNotificationChannel(
            NotificationChannel("bridge", "PC forwarding", NotificationManager.IMPORTANCE_LOW))
        Link.terminal = { stopSelf() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != "start") {
            if (Link.running) Link.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(1, notification())
        if (!Link.running) {
            Link.observers.add(refresh)
            try {
                Link.start(Pairing(settings.getString("profile", "")!!), settings.getString("keyboard", "")!!)
            } catch (e: Exception) {
                Link.stop("Invalid pairing file. Import it again.")
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        Link.observers.remove(refresh)
        Link.terminal = null
        if (Link.running) Link.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
