package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.example.R

object NotificationChannels {
  const val CHANNEL_MONITOR_ID = "pingguard_monitor_standby"
  const val CHANNEL_ALARM_ID = "pingguard_priority_alarm"

  fun ensureCreated(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    val monitorChannel =
      NotificationChannel(
          CHANNEL_MONITOR_ID,
          context.getString(R.string.channel_monitor_name),
          NotificationManager.IMPORTANCE_LOW,
        )
        .apply {
          description = context.getString(R.string.channel_monitor_desc)
          setShowBadge(false)
          enableVibration(false)
          setSound(null, null)
        }

    // Channel sound is set to null because AlertForegroundService explicitly drives
    // USAGE_ALARM MediaPlayer + TextToSpeech without double-audio collisions.
    val alarmChannel =
      NotificationChannel(
          CHANNEL_ALARM_ID,
          context.getString(R.string.channel_alarm_name),
          NotificationManager.IMPORTANCE_HIGH,
        )
        .apply {
          description = context.getString(R.string.channel_alarm_desc)
          lockscreenVisibility = Notification.VISIBILITY_PUBLIC
          setBypassDnd(true)
          enableVibration(false)
          setSound(null, null)
        }

    nm.createNotificationChannel(monitorChannel)
    nm.createNotificationChannel(alarmChannel)
  }
}
