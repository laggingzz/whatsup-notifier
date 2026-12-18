package com.example.ui

import android.app.Application
import android.content.ComponentName
import android.os.Build
import android.service.notification.NotificationListenerService
import android.speech.tts.TextToSpeech
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.PingGuardApp
import com.example.data.local.DiscoveredChatEntity
import com.example.data.local.WatchRuleEntity
import com.example.data.repository.AppSettings
import com.example.data.repository.DecryptedAlertHistoryItem
import com.example.domain.AlertMode
import com.example.domain.MatchMode
import com.example.domain.MatchedAlert
import com.example.domain.RuleTargetType
import com.example.security.SecurityAuditReport
import com.example.service.ActiveAlertBus
import com.example.service.ActiveAlertSession
import com.example.service.AlertForegroundService
import com.example.service.ObservedWhatsAppEvent
import com.example.service.WhatsAppNotificationListenerService
import com.example.util.ReliabilityStatus
import com.example.util.SystemStatusHelper
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
  val settings: AppSettings = AppSettings(),
  val rules: List<WatchRuleEntity> = emptyList(),
  val discoveredChats: List<DiscoveredChatEntity> = emptyList(),
  val history: List<DecryptedAlertHistoryItem> = emptyList(),
  val reliability: ReliabilityStatus =
    ReliabilityStatus(
      accessibilityEnabled = false,
      notificationAccessGranted = false,
      postNotificationsGranted = true,
      fullScreenIntentAllowed = true,
      batteryOptimizationIgnored = false,
      whatsAppInstalled = false,
      whatsAppBusinessInstalled = false,
    ),
  val securityAudit: SecurityAuditReport =
    SecurityAuditReport(
      noInternetPermission = true,
      cloudBackupBlocked = true,
      keystoreAesGcmActive = true,
      screenCaptureShielded = false,
      zeroLogModeActive = false,
      appLockActive = false,
    ),
  val activeAlert: ActiveAlertSession? = null,
  val listenerServiceBound: Boolean = false,
  val accessibilityServiceBound: Boolean = false,
  val lastScanMessage: String? = null,
  val lastObservedEvent: ObservedWhatsAppEvent? = null,
  val isPinUnlocked: Boolean = true,
)

class PingGuardViewModel(application: Application) : AndroidViewModel(application) {

  private val app = application as PingGuardApp
  private val repository = app.repository

  private val _reliability = MutableStateFlow(SystemStatusHelper.inspect(application))
  private val _isPinUnlocked = MutableStateFlow(false)
  private var previewTts: TextToSpeech? = null
  private var previewTtsReady = false

  private val _localDataTuple =
    combine(
      repository.settings,
      repository.rules,
      repository.discoveredChats,
      repository.history,
    ) { settings, rules, chats, history ->
      Quad(settings, rules, chats, history)
    }

  private val _runtimeTuple =
    combine(
      _reliability,
      ActiveAlertBus.activeSession,
      ActiveAlertBus.listenerConnected,
      ActiveAlertBus.accessibilityConnected,
      ActiveAlertBus.lastScanResult,
      ActiveAlertBus.lastObservedEvent,
      _isPinUnlocked,
    ) { args ->
      @Suppress("UNCHECKED_CAST")
      RuntimeTuple(
        reliability = args[0] as ReliabilityStatus,
        activeAlert = args[1] as ActiveAlertSession?,
        bound = args[2] as Boolean,
        a11yBound = args[3] as Boolean,
        scanMessage = args[4] as String?,
        observedEvent = args[5] as ObservedWhatsAppEvent?,
        unlocked = args[6] as Boolean,
      )
    }

  val uiState: StateFlow<MainUiState> =
    combine(_localDataTuple, _runtimeTuple) { data, runtime ->
        val settings = data.first
        val audit =
          repository.cryptoVault.runSecurityAudit(
            flagSecureEnabled = settings.flagSecureEnabled,
            zeroLogMode = settings.zeroLogMode,
            appLockEnabled = settings.appLockEnabled,
          )
        MainUiState(
          settings = settings,
          rules = data.second,
          discoveredChats = data.third,
          history = data.fourth,
          reliability = runtime.reliability,
          securityAudit = audit,
          activeAlert = runtime.activeAlert,
          listenerServiceBound = runtime.bound,
          accessibilityServiceBound = runtime.a11yBound,
          lastScanMessage = runtime.scanMessage,
          lastObservedEvent = runtime.observedEvent,
          isPinUnlocked = !settings.appLockEnabled || runtime.unlocked,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState(),
      )

  private val _pinError = MutableStateFlow<String?>(null)
  val pinError: StateFlow<String?> = _pinError.asStateFlow()

  init {
    previewTts =
      TextToSpeech(application) { status ->
        if (status == TextToSpeech.SUCCESS) {
          previewTts?.let { engine ->
            val res = engine.setLanguage(Locale.getDefault())
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
              engine.setLanguage(Locale.US)
            }
            previewTtsReady = true
          }
        }
      }
  }

  fun refreshSystemStatus() {
    val status = SystemStatusHelper.inspect(app)
    _reliability.value = status
    if (
      status.notificationAccessGranted &&
        !ActiveAlertBus.listenerConnected.value &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
    ) {
      runCatching {
        NotificationListenerService.requestRebind(
          ComponentName(app, WhatsAppNotificationListenerService::class.java)
        )
      }
    }
    viewModelScope.launch {
      val settings = repository.getSettingsSnapshot()
      if (
        settings.monitoringEnabled &&
          settings.persistentMonitorNotification &&
          status.anyWhatsAppMonitorEnabled &&
          ActiveAlertBus.activeSession.value == null
      ) {
        AlertForegroundService.startStandby(app)
      }
    }
  }

  fun toggleMonitoring(enabled: Boolean) {
    viewModelScope.launch {
      repository.updateSettings { it.copy(monitoringEnabled = enabled) }
      val settings = repository.getSettingsSnapshot()
      if (enabled && settings.persistentMonitorNotification) {
        AlertForegroundService.startStandby(app)
      } else if (!enabled && ActiveAlertBus.activeSession.value == null) {
        AlertForegroundService.stopStandby(app)
      }
    }
  }

  fun addRule(
    namesRaw: String,
    selectedDiscovered: Set<DiscoveredChatEntity>,
    targetType: RuleTargetType,
    matchMode: MatchMode,
    alertMode: AlertMode,
    readMessageBody: Boolean,
    repeatUntilDismissed: Boolean,
    keywordFilter: String,
    includeWhatsAppBusiness: Boolean,
  ) {
    viewModelScope.launch {
      val newRules = mutableListOf<WatchRuleEntity>()

      val typedNames =
        namesRaw
          .split(',', '\n', ';')
          .map { it.trim() }
          .filter { it.isNotEmpty() }
          .distinctBy { it.lowercase() }

      typedNames.forEach { name ->
        newRules.add(
          WatchRuleEntity(
            displayName = name,
            targetType = targetType,
            matchMode = matchMode,
            alertMode = alertMode,
            readMessageBody = readMessageBody,
            repeatUntilDismissed = repeatUntilDismissed,
            keywordFilter = keywordFilter.trim(),
            includeWhatsAppBusiness = includeWhatsAppBusiness,
            isEnabled = true,
          )
        )
      }

      selectedDiscovered.forEach { chat ->
        if (typedNames.none { it.equals(chat.displayName, ignoreCase = true) }) {
          newRules.add(
            WatchRuleEntity(
              displayName = chat.displayName,
              targetType = chat.targetType,
              matchMode = matchMode,
              alertMode = alertMode,
              readMessageBody = readMessageBody,
              repeatUntilDismissed = repeatUntilDismissed,
              keywordFilter = keywordFilter.trim(),
              includeWhatsAppBusiness = includeWhatsAppBusiness,
              isEnabled = true,
            )
          )
        }
      }

      if (newRules.isNotEmpty()) {
        repository.addMultipleRules(newRules)
        refreshStandbyIfNeeded()
      }
    }
  }

  fun updateRule(rule: WatchRuleEntity) {
    viewModelScope.launch {
      repository.updateRule(rule)
      refreshStandbyIfNeeded()
    }
  }

  fun setRuleEnabled(id: Long, enabled: Boolean) {
    viewModelScope.launch {
      repository.setRuleEnabled(id, enabled)
      refreshStandbyIfNeeded()
    }
  }

  fun deleteRule(id: Long) {
    viewModelScope.launch {
      repository.deleteRule(id)
      refreshStandbyIfNeeded()
    }
  }

  private suspend fun refreshStandbyIfNeeded() {
    val settings = repository.getSettingsSnapshot()
    if (
      settings.monitoringEnabled &&
        settings.persistentMonitorNotification &&
        ActiveAlertBus.activeSession.value == null
    ) {
      AlertForegroundService.startStandby(app)
    }
  }

  fun triggerTestAlert(mode: AlertMode) {
    val sampleRule = uiState.value.rules.firstOrNull { it.isEnabled }
    val targetType = sampleRule?.targetType ?: RuleTargetType.CONTACT
    val name = sampleRule?.displayName ?: "Family Urgent"
    val alert =
      MatchedAlert(
        ruleId = sampleRule?.id ?: 0L,
        ruleDisplayName = name,
        targetType = targetType,
        alertMode = mode,
        readMessageBody = sampleRule?.readMessageBody ?: true,
        repeatUntilDismissed = true,
        chatTitle = name,
        senderName = if (targetType == RuleTargetType.GROUP) "Mom" else name,
        messageBody = "Please call me right away, urgent update!",
        isBusiness = false,
        timestampMs = System.currentTimeMillis(),
      )
    AlertForegroundService.triggerAlert(app, alert, isTest = true)
  }

  fun triggerTestForRule(rule: WatchRuleEntity) {
    val alert =
      MatchedAlert(
        ruleId = rule.id,
        ruleDisplayName = rule.displayName,
        targetType = rule.targetType,
        alertMode = rule.alertMode,
        readMessageBody = rule.readMessageBody,
        repeatUntilDismissed = rule.repeatUntilDismissed,
        chatTitle = rule.displayName,
        senderName =
          if (rule.targetType == RuleTargetType.GROUP) "Group Member" else rule.displayName,
        messageBody = "Test message for ${rule.displayName}. Please respond!",
        isBusiness = false,
        timestampMs = System.currentTimeMillis(),
      )
    AlertForegroundService.triggerAlert(app, alert, isTest = true)
  }

  fun stopActiveAlert() {
    AlertForegroundService.stopAlert(app)
  }

  fun previewVoiceSettings() {
    if (!previewTtsReady) return
    val settings = uiState.value.settings
    previewTts?.setSpeechRate(settings.ttsSpeechRate)
    previewTts?.setPitch(settings.ttsPitch)
    previewTts?.speak(
      "WhatsApp message from Priority Contact. Please call me right away.",
      TextToSpeech.QUEUE_FLUSH,
      null,
      "pingguard_voice_preview",
    )
  }

  fun updateSettings(transform: (AppSettings) -> AppSettings) {
    viewModelScope.launch {
      repository.updateSettings(transform)
      val next = repository.getSettingsSnapshot()
      if (next.monitoringEnabled && next.persistentMonitorNotification) {
        if (ActiveAlertBus.activeSession.value == null) {
          AlertForegroundService.startStandby(app)
        }
      } else if (ActiveAlertBus.activeSession.value == null) {
        AlertForegroundService.stopStandby(app)
      }
    }
  }

  fun verifyAndUnlockPin(pin: String) {
    val settings = uiState.value.settings
    val ok = repository.cryptoVault.verifyPin(pin, settings.pinHash, settings.pinSalt)
    if (ok) {
      _pinError.value = null
      _isPinUnlocked.value = true
    } else {
      _pinError.value = "Incorrect PIN. Try again."
    }
  }

  fun unlockViaDeviceCredential() {
    _pinError.value = null
    _isPinUnlocked.value = true
  }

  fun setPinLock(pin: String) {
    viewModelScope.launch {
      repository.enablePinLock(pin)
      _isPinUnlocked.value = true
    }
  }

  fun disablePinLock() {
    viewModelScope.launch {
      repository.disablePinLock()
      _isPinUnlocked.value = true
    }
  }

  fun clearHistory() {
    viewModelScope.launch { repository.clearAlertHistory() }
  }

  fun scanWhatsAppChats() {
    refreshSystemStatus()
    if (!uiState.value.reliability.anyWhatsAppMonitorEnabled) {
      ActiveAlertBus.setLastScanResult(
        "Enable Direct WhatsApp Control or Notification Access first to capture chats directly from WhatsApp."
      )
      return
    }
    ActiveAlertBus.requestWhatsAppScan()
  }

  fun clearDiscoveredChats() {
    viewModelScope.launch { repository.clearDiscoveredChats() }
  }

  fun wipeAllData() {
    viewModelScope.launch { repository.wipeAllLocalData() }
  }

  override fun onCleared() {
    previewTts?.stop()
    previewTts?.shutdown()
    previewTts = null
    super.onCleared()
  }

  fun quickWatchObserved(event: ObservedWhatsAppEvent) {
    viewModelScope.launch {
      val settings = repository.getSettingsSnapshot()
      val name = if (event.isGroup) event.chatTitle else event.senderName
      if (name.isBlank()) return@launch
      repository.addRule(
        WatchRuleEntity(
          displayName = name,
          targetType = if (event.isGroup) RuleTargetType.GROUP else RuleTargetType.CONTACT,
          matchMode = MatchMode.CONTAINS,
          alertMode = settings.defaultAlertMode,
          readMessageBody = true,
          repeatUntilDismissed = true,
          includeWhatsAppBusiness = true,
          isEnabled = true,
        )
      )
      refreshStandbyIfNeeded()
    }
  }

  private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

  private data class RuntimeTuple(
    val reliability: ReliabilityStatus,
    val activeAlert: ActiveAlertSession?,
    val bound: Boolean,
    val a11yBound: Boolean,
    val scanMessage: String?,
    val observedEvent: ObservedWhatsAppEvent?,
    val unlocked: Boolean,
  )
}
