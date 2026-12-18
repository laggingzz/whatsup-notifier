package com.example.domain

enum class RuleTargetType(val label: String) {
  CONTACT("Contact"),
  GROUP("Group"),
}

enum class MatchMode(val label: String) {
  CONTAINS("Contains"),
  EXACT("Exact match"),
}

enum class AlertMode(val label: String, val shortLabel: String) {
  ALARM_AND_TTS("Alarm + Read Aloud", "Alarm + TTS"),
  ALARM_ONLY("Alarm Only", "Alarm"),
  TTS_ONLY("Read Aloud Only (TTS)", "Read Aloud"),
}

data class IncomingWhatsAppMessage(
  val packageName: String,
  val isBusiness: Boolean,
  val isGroup: Boolean,
  val chatTitle: String,
  val senderName: String,
  val messageBody: String,
  val timestampMs: Long,
  val notificationKey: String,
)

data class MatchedAlert(
  val ruleId: Long,
  val ruleDisplayName: String,
  val targetType: RuleTargetType,
  val alertMode: AlertMode,
  val readMessageBody: Boolean,
  val repeatUntilDismissed: Boolean,
  val chatTitle: String,
  val senderName: String,
  val messageBody: String,
  val isBusiness: Boolean,
  val timestampMs: Long,
)
