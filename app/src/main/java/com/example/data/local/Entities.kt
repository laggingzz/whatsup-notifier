package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.example.domain.AlertMode
import com.example.domain.MatchMode
import com.example.domain.RuleTargetType

@Entity(tableName = "watch_rules")
data class WatchRuleEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val displayName: String,
  val targetType: RuleTargetType = RuleTargetType.CONTACT,
  val matchMode: MatchMode = MatchMode.CONTAINS,
  val alertMode: AlertMode = AlertMode.ALARM_AND_TTS,
  val readMessageBody: Boolean = true,
  val repeatUntilDismissed: Boolean = true,
  val keywordFilter: String = "",
  val includeWhatsAppBusiness: Boolean = true,
  val isEnabled: Boolean = true,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "discovered_chats")
data class DiscoveredChatEntity(
  @PrimaryKey val normalizedKey: String,
  val displayName: String,
  val targetType: RuleTargetType,
  val isBusiness: Boolean,
  val lastSeenAt: Long,
)

@Entity(tableName = "alert_history")
data class AlertHistoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val senderOrGroup: String,
  val targetType: RuleTargetType,
  val alertMode: AlertMode,
  val encryptedPreview: String,
  val triggeredAt: Long,
  val dismissedAt: Long? = null,
)

class Converters {
  @TypeConverter fun fromTargetType(v: RuleTargetType): String = v.name

  @TypeConverter
  fun toTargetType(v: String): RuleTargetType =
    runCatching { RuleTargetType.valueOf(v) }.getOrDefault(RuleTargetType.CONTACT)

  @TypeConverter fun fromMatchMode(v: MatchMode): String = v.name

  @TypeConverter
  fun toMatchMode(v: String): MatchMode =
    runCatching { MatchMode.valueOf(v) }.getOrDefault(MatchMode.CONTAINS)

  @TypeConverter fun fromAlertMode(v: AlertMode): String = v.name

  @TypeConverter
  fun toAlertMode(v: String): AlertMode =
    runCatching { AlertMode.valueOf(v) }.getOrDefault(AlertMode.ALARM_AND_TTS)
}
