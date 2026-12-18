package com.example.service

import com.example.domain.MatchedAlert
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveAlertSession(
  val alert: MatchedAlert,
  val historyId: Long,
  val isAlarmSounding: Boolean,
  val isTtsSpeaking: Boolean,
  val isTtsMuted: Boolean,
  val isAlarmMuted: Boolean,
  val repeatCount: Int,
  val startedAtMs: Long,
  val isTestAlert: Boolean,
)

data class ObservedWhatsAppEvent(
  val chatTitle: String,
  val senderName: String,
  val isGroup: Boolean,
  val isBusiness: Boolean,
  val matchStatus: String,
  val matched: Boolean,
  val timestampMs: Long,
  val source: String = "Notification",
)

object ActiveAlertBus {
  private val _activeSession = MutableStateFlow<ActiveAlertSession?>(null)
  val activeSession: StateFlow<ActiveAlertSession?> = _activeSession.asStateFlow()

  private val _listenerConnected = MutableStateFlow(false)
  val listenerConnected: StateFlow<Boolean> = _listenerConnected.asStateFlow()

  private val _accessibilityConnected = MutableStateFlow(false)
  val accessibilityConnected: StateFlow<Boolean> = _accessibilityConnected.asStateFlow()

  private val _scanRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
  val scanRequests: SharedFlow<Unit> = _scanRequests.asSharedFlow()

  private val _lastScanResult = MutableStateFlow<String?>(null)
  val lastScanResult: StateFlow<String?> = _lastScanResult.asStateFlow()

  private val _lastObservedEvent = MutableStateFlow<ObservedWhatsAppEvent?>(null)
  val lastObservedEvent: StateFlow<ObservedWhatsAppEvent?> = _lastObservedEvent.asStateFlow()

  fun updateSession(session: ActiveAlertSession?) {
    _activeSession.value = session
  }

  fun setListenerConnected(connected: Boolean) {
    _listenerConnected.value = connected
  }

  fun setAccessibilityConnected(connected: Boolean) {
    _accessibilityConnected.value = connected
  }

  fun requestWhatsAppScan() {
    _scanRequests.tryEmit(Unit)
  }

  fun setLastScanResult(message: String?) {
    _lastScanResult.value = message
  }

  fun setLastObservedEvent(event: ObservedWhatsAppEvent) {
    _lastObservedEvent.value = event
  }
}
