package com.example.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.PingGuardApp
import com.example.domain.MatchedAlert
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class AlertForegroundService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  override fun onCreate() {
    super.onCreate()
    NotificationChannels.ensureCreated(this)
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    // Always call startForeground synchronously on any foreground-started intent to prevent ANR/ForegroundServiceDidNotStartInTimeException
    val active = PriorityAlertEngine.currentAlert
    when (intent?.action) {
      ACTION_START_STANDBY -> {
        if (active == null) {
          startForegroundCompat(MONITOR_NOTIFICATION_ID, buildStandbyNotification(0))
          enterStandbyMode()
        }
      }
      ACTION_STOP_STANDBY -> {
        if (active == null) {
          stopForeground(STOP_FOREGROUND_REMOVE)
          stopSelf()
        }
      }
      ACTION_ATTACH_ACTIVE -> {
        if (active != null) {
          startForegroundCompat(
            ALARM_NOTIFICATION_ID,
            PriorityAlertEngine.buildActiveAlarmNotification(this, active, isTest = false),
          )
        } else {
          startForegroundCompat(MONITOR_NOTIFICATION_ID, buildStandbyNotification(0))
          enterStandbyMode()
        }
      }
      ACTION_ALERT_STOPPED -> {
        startForegroundCompat(MONITOR_NOTIFICATION_ID, buildStandbyNotification(0))
        enterStandbyMode()
      }
      else -> {
        if (active != null) {
          startForegroundCompat(
            ALARM_NOTIFICATION_ID,
            PriorityAlertEngine.buildActiveAlarmNotification(this, active, isTest = false),
          )
        } else {
          startForegroundCompat(MONITOR_NOTIFICATION_ID, buildStandbyNotification(0))
          enterStandbyMode()
        }
      }
    }
    return START_STICKY
  }

  private fun enterStandbyMode() {
    if (PriorityAlertEngine.currentAlert != null) return
    serviceScope.launch {
      val app = application as PingGuardApp
      val settings = app.repository.getSettingsSnapshot()
      if (!settings.monitoringEnabled || !settings.persistentMonitorNotification) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        return@launch
      }
      val rulesCount = app.repository.getEnabledRulesSnapshot().size
      startForegroundCompat(MONITOR_NOTIFICATION_ID, buildStandbyNotification(rulesCount))
    }
  }

  private fun buildStandbyNotification(rulesCount: Int): Notification {
    val openIntent =
      PendingIntent.getActivity(
        this,
        101,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    return NotificationCompat.Builder(this, NotificationChannels.CHANNEL_MONITOR_ID)
      .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
      .setContentTitle("WhatsUp Notifier Active")
      .setContentText(
        if (rulesCount > 0) "Offline monitor watching $rulesCount priority rule(s)"
        else "Offline monitor ready • Add contacts or groups"
      )
      .setContentIntent(openIntent)
      .setOngoing(true)
      .setSilent(true)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .build()
  }

  private fun startForegroundCompat(id: Int, notification: Notification) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
    } else {
      startForeground(id, notification)
    }
  }

  override fun onDestroy() {
    serviceScope.cancel()
    super.onDestroy()
  }

  companion object {
    const val MONITOR_NOTIFICATION_ID = 1001
    const val ALARM_NOTIFICATION_ID = 1002

    const val ACTION_START_STANDBY = "com.example.action.START_STANDBY"
    const val ACTION_STOP_STANDBY = "com.example.action.STOP_STANDBY"
    const val ACTION_ATTACH_ACTIVE = "com.example.action.ATTACH_ACTIVE"
    const val ACTION_ALERT_STOPPED = "com.example.action.ALERT_STOPPED"

    fun startStandby(context: Context) {
      val intent =
        Intent(context, AlertForegroundService::class.java).apply { action = ACTION_START_STANDBY }
      runCatching { ContextCompat.startForegroundService(context, intent) }
    }

    fun stopStandby(context: Context) {
      val intent =
        Intent(context, AlertForegroundService::class.java).apply { action = ACTION_STOP_STANDBY }
      runCatching { context.startService(intent) }
    }

    fun attachActiveAlert(context: Context) {
      val intent =
        Intent(context, AlertForegroundService::class.java).apply { action = ACTION_ATTACH_ACTIVE }
      runCatching { ContextCompat.startForegroundService(context, intent) }
    }

    fun notifyAlertStopped(context: Context) {
      val intent =
        Intent(context, AlertForegroundService::class.java).apply { action = ACTION_ALERT_STOPPED }
      runCatching { context.startService(intent) }
    }

    fun triggerAlert(context: Context, alert: MatchedAlert, isTest: Boolean = false) {
      PriorityAlertEngine.triggerAlert(context, alert, isTest)
    }

    fun stopAlert(context: Context) {
      PriorityAlertEngine.stopAlert(context)
    }

    fun toggleAlarmMute(context: Context) {
      PriorityAlertEngine.toggleAlarmMute(context)
    }

    fun toggleTtsMute(context: Context) {
      PriorityAlertEngine.toggleTtsMute(context)
    }
  }
}
