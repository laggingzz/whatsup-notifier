package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.service.AlertForegroundService

class AlertActionReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    if (intent?.action == ACTION_STOP) {
      AlertForegroundService.stopAlert(context.applicationContext)
    }
  }

  companion object {
    const val ACTION_STOP = "com.example.receiver.ACTION_STOP_ALARM"
  }
}
