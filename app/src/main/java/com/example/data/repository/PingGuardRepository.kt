package com.example.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.local.AlertHistoryDao
import com.example.data.local.AlertHistoryEntity
import com.example.data.local.DiscoveredChatDao
import com.example.data.local.DiscoveredChatEntity
import com.example.data.local.WatchRuleDao
import com.example.data.local.WatchRuleEntity
import com.example.domain.AlertMode
import com.example.domain.RuleTargetType
import com.example.security.LocalCryptoVault
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "pingguard_prefs")

data class AppSettings(
  val monitoringEnabled: Boolean = true,
  val persistentMonitorNotification: Boolean = true,
  val defaultAlertMode: AlertMode = AlertMode.ALARM_AND_TTS,
  val ttsSpeechRate: Float = 1.0f,
  val ttsPitch: Float = 1.0f,
  val repeatPauseSeconds: Int = 2,
  val alarmVolumePercent: Int = 95,
  val vibrateEnabled: Boolean = true,
  val wakeScreenOnLock: Boolean = true,
  val flagSecureEnabled: Boolean = false,
  val zeroLogMode: Boolean = false,
  val autoDiscoverChats: Boolean = true,
  val appLockEnabled: Boolean = false,
  val pinHash: String = "",
  val pinSalt: String = "",
  val autoTimeoutMinutes: Int = 0, // 0 = continuous until manually turned off
)

data class DecryptedAlertHistoryItem(
  val id: Long,
  val senderOrGroup: String,
  val targetType: RuleTargetType,
  val alertMode: AlertMode,
  val messagePreview: String,
  val triggeredAt: Long,
  val dismissedAt: Long?,
)

class PingGuardRepository(
  private val context: Context,
  private val watchRuleDao: WatchRuleDao,
  private val discoveredChatDao: DiscoveredChatDao,
  private val alertHistoryDao: AlertHistoryDao,
  val cryptoVault: LocalCryptoVault,
) {
  private object Keys {
    val MONITORING_ENABLED = booleanPreferencesKey("monitoring_enabled")
    val PERSISTENT_MONITOR = booleanPreferencesKey("persistent_monitor")
    val DEFAULT_ALERT_MODE = stringPreferencesKey("default_alert_mode")
    val TTS_SPEECH_RATE = floatPreferencesKey("tts_speech_rate")
    val TTS_PITCH = floatPreferencesKey("tts_pitch")
    val REPEAT_PAUSE_SEC = intPreferencesKey("repeat_pause_sec")
    val ALARM_VOLUME_PERCENT = intPreferencesKey("alarm_volume_percent")
    val VIBRATE_ENABLED = booleanPreferencesKey("vibrate_enabled")
    val WAKE_SCREEN_ON_LOCK = booleanPreferencesKey("wake_screen_on_lock")
    val FLAG_SECURE_ENABLED = booleanPreferencesKey("flag_secure_enabled")
    val ZERO_LOG_MODE = booleanPreferencesKey("zero_log_mode")
    val AUTO_DISCOVER_CHATS = booleanPreferencesKey("auto_discover_chats")
    val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
    val PIN_HASH = stringPreferencesKey("pin_hash")
    val PIN_SALT = stringPreferencesKey("pin_salt")
    val AUTO_TIMEOUT_MINUTES = intPreferencesKey("auto_timeout_minutes")
  }

  val settings: Flow<AppSettings> =
    context.settingsDataStore.data.map { prefs ->
      AppSettings(
        monitoringEnabled = prefs[Keys.MONITORING_ENABLED] ?: true,
        persistentMonitorNotification = prefs[Keys.PERSISTENT_MONITOR] ?: true,
        defaultAlertMode =
          runCatching { AlertMode.valueOf(prefs[Keys.DEFAULT_ALERT_MODE] ?: "") }
            .getOrDefault(AlertMode.ALARM_AND_TTS),
        ttsSpeechRate = (prefs[Keys.TTS_SPEECH_RATE] ?: 1.0f).coerceIn(0.6f, 1.8f),
        ttsPitch = (prefs[Keys.TTS_PITCH] ?: 1.0f).coerceIn(0.7f, 1.5f),
        repeatPauseSeconds = (prefs[Keys.REPEAT_PAUSE_SEC] ?: 2).coerceIn(1, 15),
        alarmVolumePercent = (prefs[Keys.ALARM_VOLUME_PERCENT] ?: 95).coerceIn(10, 100),
        vibrateEnabled = prefs[Keys.VIBRATE_ENABLED] ?: true,
        wakeScreenOnLock = prefs[Keys.WAKE_SCREEN_ON_LOCK] ?: true,
        flagSecureEnabled = prefs[Keys.FLAG_SECURE_ENABLED] ?: false,
        zeroLogMode = prefs[Keys.ZERO_LOG_MODE] ?: false,
        autoDiscoverChats = prefs[Keys.AUTO_DISCOVER_CHATS] ?: true,
        appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
        pinHash = prefs[Keys.PIN_HASH] ?: "",
        pinSalt = prefs[Keys.PIN_SALT] ?: "",
        autoTimeoutMinutes = prefs[Keys.AUTO_TIMEOUT_MINUTES] ?: 0,
      )
    }

  suspend fun getSettingsSnapshot(): AppSettings = settings.first()

  val rules: Flow<List<WatchRuleEntity>> = watchRuleDao.observeAllRules()

  val discoveredChats: Flow<List<DiscoveredChatEntity>> = discoveredChatDao.observeDiscoveredChats()

  val history: Flow<List<DecryptedAlertHistoryItem>> =
    alertHistoryDao.observeHistory().map { list ->
      list.map { item ->
        val decoded =
          if (item.encryptedPreview.isBlank()) {
            ""
          } else {
            cryptoVault.decryptText(item.encryptedPreview)
          }
        DecryptedAlertHistoryItem(
          id = item.id,
          senderOrGroup = item.senderOrGroup,
          targetType = item.targetType,
          alertMode = item.alertMode,
          messagePreview = decoded,
          triggeredAt = item.triggeredAt,
          dismissedAt = item.dismissedAt,
        )
      }
    }

  suspend fun getEnabledRulesSnapshot(): List<WatchRuleEntity> =
    watchRuleDao.getEnabledRulesSnapshot()

  suspend fun addRule(rule: WatchRuleEntity): Long = watchRuleDao.insertRule(rule)

  suspend fun addMultipleRules(rules: List<WatchRuleEntity>) {
    rules.forEach { watchRuleDao.insertRule(it) }
  }

  suspend fun updateRule(rule: WatchRuleEntity) = watchRuleDao.updateRule(rule)

  suspend fun setRuleEnabled(id: Long, enabled: Boolean) =
    watchRuleDao.setRuleEnabled(id, enabled)

  suspend fun deleteRule(id: Long) = watchRuleDao.deleteRuleById(id)

  suspend fun recordDiscoveredChat(
    displayName: String,
    targetType: RuleTargetType,
    isBusiness: Boolean,
    timestampMs: Long,
  ) {
    val clean = displayName.trim()
    if (clean.isBlank()) return
    val key = "${targetType.name}:${clean.lowercase()}"
    discoveredChatDao.upsertChat(
      DiscoveredChatEntity(
        normalizedKey = key,
        displayName = clean,
        targetType = targetType,
        isBusiness = isBusiness,
        lastSeenAt = timestampMs,
      )
    )
  }

  suspend fun clearDiscoveredChats() = discoveredChatDao.clearAll()

  suspend fun logTriggeredAlert(
    senderOrGroup: String,
    targetType: RuleTargetType,
    alertMode: AlertMode,
    rawPreview: String,
    triggeredAt: Long,
    zeroLogMode: Boolean,
  ): Long {
    val encrypted =
      if (zeroLogMode || rawPreview.isBlank()) {
        ""
      } else {
        cryptoVault.encryptText(rawPreview.take(240))
      }
    return alertHistoryDao.insertHistory(
      AlertHistoryEntity(
        senderOrGroup = senderOrGroup,
        targetType = targetType,
        alertMode = alertMode,
        encryptedPreview = encrypted,
        triggeredAt = triggeredAt,
      )
    )
  }

  suspend fun markHistoryDismissed(id: Long, dismissedAt: Long) {
    if (id > 0) alertHistoryDao.markDismissed(id, dismissedAt)
  }

  suspend fun clearAlertHistory() = alertHistoryDao.clearHistory()

  suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
    context.settingsDataStore.edit { prefs ->
      val current =
        AppSettings(
          monitoringEnabled = prefs[Keys.MONITORING_ENABLED] ?: true,
          persistentMonitorNotification = prefs[Keys.PERSISTENT_MONITOR] ?: true,
          defaultAlertMode =
            runCatching { AlertMode.valueOf(prefs[Keys.DEFAULT_ALERT_MODE] ?: "") }
              .getOrDefault(AlertMode.ALARM_AND_TTS),
          ttsSpeechRate = prefs[Keys.TTS_SPEECH_RATE] ?: 1.0f,
          ttsPitch = prefs[Keys.TTS_PITCH] ?: 1.0f,
          repeatPauseSeconds = prefs[Keys.REPEAT_PAUSE_SEC] ?: 2,
          alarmVolumePercent = prefs[Keys.ALARM_VOLUME_PERCENT] ?: 95,
          vibrateEnabled = prefs[Keys.VIBRATE_ENABLED] ?: true,
          wakeScreenOnLock = prefs[Keys.WAKE_SCREEN_ON_LOCK] ?: true,
          flagSecureEnabled = prefs[Keys.FLAG_SECURE_ENABLED] ?: false,
          zeroLogMode = prefs[Keys.ZERO_LOG_MODE] ?: false,
          autoDiscoverChats = prefs[Keys.AUTO_DISCOVER_CHATS] ?: true,
          appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
          pinHash = prefs[Keys.PIN_HASH] ?: "",
          pinSalt = prefs[Keys.PIN_SALT] ?: "",
          autoTimeoutMinutes = prefs[Keys.AUTO_TIMEOUT_MINUTES] ?: 0,
        )
      val next = transform(current)
      prefs[Keys.MONITORING_ENABLED] = next.monitoringEnabled
      prefs[Keys.PERSISTENT_MONITOR] = next.persistentMonitorNotification
      prefs[Keys.DEFAULT_ALERT_MODE] = next.defaultAlertMode.name
      prefs[Keys.TTS_SPEECH_RATE] = next.ttsSpeechRate
      prefs[Keys.TTS_PITCH] = next.ttsPitch
      prefs[Keys.REPEAT_PAUSE_SEC] = next.repeatPauseSeconds
      prefs[Keys.ALARM_VOLUME_PERCENT] = next.alarmVolumePercent
      prefs[Keys.VIBRATE_ENABLED] = next.vibrateEnabled
      prefs[Keys.WAKE_SCREEN_ON_LOCK] = next.wakeScreenOnLock
      prefs[Keys.FLAG_SECURE_ENABLED] = next.flagSecureEnabled
      prefs[Keys.ZERO_LOG_MODE] = next.zeroLogMode
      prefs[Keys.AUTO_DISCOVER_CHATS] = next.autoDiscoverChats
      prefs[Keys.APP_LOCK_ENABLED] = next.appLockEnabled
      prefs[Keys.PIN_HASH] = next.pinHash
      prefs[Keys.PIN_SALT] = next.pinSalt
      prefs[Keys.AUTO_TIMEOUT_MINUTES] = next.autoTimeoutMinutes
    }
  }

  suspend fun enablePinLock(pin: String) {
    val (hash, salt) = cryptoVault.createPinHash(pin)
    updateSettings { it.copy(appLockEnabled = true, pinHash = hash, pinSalt = salt) }
  }

  suspend fun disablePinLock() {
    updateSettings { it.copy(appLockEnabled = false, pinHash = "", pinSalt = "") }
  }

  suspend fun wipeAllLocalData() {
    watchRuleDao.deleteAllRules()
    discoveredChatDao.clearAll()
    alertHistoryDao.clearHistory()
  }
}
