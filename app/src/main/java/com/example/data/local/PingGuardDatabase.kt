package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
  entities = [WatchRuleEntity::class, DiscoveredChatEntity::class, AlertHistoryEntity::class],
  version = 1,
  exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class PingGuardDatabase : RoomDatabase() {
  abstract fun watchRuleDao(): WatchRuleDao

  abstract fun discoveredChatDao(): DiscoveredChatDao

  abstract fun alertHistoryDao(): AlertHistoryDao

  companion object {
    @Volatile private var instance: PingGuardDatabase? = null

    fun getInstance(context: Context): PingGuardDatabase {
      return instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                PingGuardDatabase::class.java,
                "pingguard_local.db",
              )
              .fallbackToDestructiveMigration(dropAllTables = true)
              .build()
              .also { instance = it }
        }
    }
  }
}
