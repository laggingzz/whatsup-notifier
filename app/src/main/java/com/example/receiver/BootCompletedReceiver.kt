package com.example.receiver

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.notification.NotificationListenerService
import com.example.PingGuardApp
import com.example.service.AlertForegroundService
import com.example.service.WhatsAppNotificationListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    if (
      action != Intent.ACTION_BOOT_COMPLETED &&
        action != Intent.ACTION_MY_PACKAGE_REPLACED
    ) {
      return
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      runCatching {
        NotificationListenerService.requestRebind(
          ComponentName(context, WhatsAppNotificationListenerService::class.java)
        )
      }
    }

    val pendingResult = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
      try {
        val app = context.applicationContext as? PingGuardApp
        val settings = app?.repository?.getSettingsSnapshot()
        if (settings != null && settings.monitoringEnabled && settings.persistentMonitorNotification) {
          AlertForegroundService.startStandby(context.applicationContext)
        }
      } finally {
        pendingResult.finish()
      }
    }
  }
}
