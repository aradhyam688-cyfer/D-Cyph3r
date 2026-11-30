package com.pocketai.app
import android.app.*; import android.content.*; import android.os.Build; import androidx.core.app.NotificationCompat

class ScheduledMessageReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val person = intent.getStringExtra("person").orEmpty()
        val msg = intent.getStringExtra("message").orEmpty()
        if (person.isBlank() || msg.isBlank()) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("dcypher_sched", "Scheduled Messages", NotificationManager.IMPORTANCE_HIGH))
        val open = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("run_sched_now", true)
        }
        val pi = PendingIntent.getActivity(context, 404, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, "dcypher_sched")
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle("Scheduled WhatsApp due: $person")
            .setContentText(msg.take(80))
            .setContentIntent(pi).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH).build()
        nm.notify((System.currentTimeMillis() % 10000).toInt(), n)
    }
}
