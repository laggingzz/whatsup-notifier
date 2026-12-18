package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchRuleDao {
  @Query("SELECT * FROM watch_rules ORDER BY isEnabled DESC, createdAt DESC")
  fun observeAllRules(): Flow<List<WatchRuleEntity>>

  @Query("SELECT * FROM watch_rules WHERE isEnabled = 1")
  suspend fun getEnabledRulesSnapshot(): List<WatchRuleEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertRule(rule: WatchRuleEntity): Long

  @Update suspend fun updateRule(rule: WatchRuleEntity)

  @Query("UPDATE watch_rules SET isEnabled = :enabled WHERE id = :id")
  suspend fun setRuleEnabled(id: Long, enabled: Boolean)

  @Query("DELETE FROM watch_rules WHERE id = :id")
  suspend fun deleteRuleById(id: Long)

  @Query("DELETE FROM watch_rules")
  suspend fun deleteAllRules()
}

@Dao
interface DiscoveredChatDao {
  @Query("SELECT * FROM discovered_chats ORDER BY lastSeenAt DESC LIMIT 50")
  fun observeDiscoveredChats(): Flow<List<DiscoveredChatEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertChat(chat: DiscoveredChatEntity)

  @Query("DELETE FROM discovered_chats")
  suspend fun clearAll()
}

@Dao
interface AlertHistoryDao {
  @Query("SELECT * FROM alert_history ORDER BY triggeredAt DESC LIMIT 100")
  fun observeHistory(): Flow<List<AlertHistoryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertHistory(entry: AlertHistoryEntity): Long

  @Query("UPDATE alert_history SET dismissedAt = :dismissedAt WHERE id = :id")
  suspend fun markDismissed(id: Long, dismissedAt: Long)

  @Query("DELETE FROM alert_history")
  suspend fun clearHistory()
}
