package com.example.service

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.PingGuardApp
import com.example.domain.RuleTargetType
import com.example.domain.WhatsAppParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class WhatsAppNotificationListenerService : NotificationListenerService() {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var scanJob: Job? = null

  override fun onListenerConnected() {
    super.onListenerConnected()
    ActiveAlertBus.setListenerConnected(true)

    scanJob?.cancel()
    scanJob =
      scope.launch {
        ActiveAlertBus.scanRequests.collect { scanActiveWhatsAppNotifications() }
      }

    scope.launch {
      val app = application as? PingGuardApp ?: return@launch
      val settings = app.repository.getSettingsSnapshot()
      if (settings.monitoringEnabled && settings.persistentMonitorNotification) {
        AlertForegroundService.startStandby(applicationContext)
      }
      scanActiveWhatsAppNotifications()
    }
  }

  override fun onListenerDisconnected() {
    ActiveAlertBus.setListenerConnected(false)
    scanJob?.cancel()
    super.onListenerDisconnected()
  }

  private suspend fun scanActiveWhatsAppNotifications() {
    val app = application as? PingGuardApp ?: return
    val repo = app.repository
    val now = System.currentTimeMillis()
    val notifications =
      try {
        activeNotifications
      } catch (_: Exception) {
        null
      } ?: emptyArray()

    var foundCount = 0
    for (sbn in notifications) {
      val parsedList = WhatsAppParser.parseAll(sbn)
      for (parsed in parsedList) {
        val discoveredName = if (parsed.isGroup) parsed.chatTitle else parsed.senderName
        if (discoveredName.isNotBlank()) {
          repo.recordDiscoveredChat(
            displayName = discoveredName,
            targetType = if (parsed.isGroup) RuleTargetType.GROUP else RuleTargetType.CONTACT,
            isBusiness = parsed.isBusiness,
            timestampMs = now,
          )
          foundCount++
        }
      }
    }

    if (foundCount > 0 || !ActiveAlertBus.accessibilityConnected.value) {
      ActiveAlertBus.setLastScanResult(
        if (foundCount > 0) {
          "Captured $foundCount active WhatsApp chat(s) from notifications"
        } else {
          "No unread WhatsApp notifications right now. Open WhatsApp or send a message to auto-capture."
        }
      )
    }
  }

  override fun onNotificationPosted(sbn: StatusBarNotification?) {
    if (sbn == null) return
    val pkg = sbn.packageName.orEmpty()
    if (!WhatsAppParser.isSupportedWhatsAppPackage(pkg)) return

    val parsedList = WhatsAppParser.parseAll(sbn)
    if (parsedList.isEmpty()) {
      // Surface diagnostic only if a non-ongoing WhatsApp notification had no extractable sender/text
      val n = sbn.notification
      if (n != null && (n.flags and android.app.Notification.FLAG_ONGOING_EVENT) == 0) {
        val title = n.extras?.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = n.extras?.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isNotBlank() || text.isNotBlank()) {
          ActiveAlertBus.setLastObservedEvent(
            ObservedWhatsAppEvent(
              chatTitle = title.ifBlank { "WhatsApp" },
              senderName = title.ifBlank { "WhatsApp" },
              isGroup = false,
              isBusiness = pkg == WhatsAppParser.WHATSAPP_BUSINESS_PACKAGE,
              matchStatus =
                "WhatsApp notification hidden/summarized ($text). Enable Direct WhatsApp Control for full reading.",
              matched = false,
              timestampMs = System.currentTimeMillis(),
              source = "Notification",
            )
          )
        }
      }
      return
    }

    WhatsAppEventDispatcher.handleIncomingMessages(
      context = applicationContext,
      messages = parsedList,
      source = "Notification",
    )
  }

  override fun onDestroy() {
    ActiveAlertBus.setListenerConnected(false)
    scanJob?.cancel()
    scope.cancel()
    super.onDestroy()
  }
}
