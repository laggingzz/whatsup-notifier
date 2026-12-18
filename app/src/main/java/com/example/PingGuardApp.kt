package com.example

import android.app.Application
import com.example.data.local.PingGuardDatabase
import com.example.data.repository.PingGuardRepository
import com.example.security.LocalCryptoVault
import com.example.service.NotificationChannels

class PingGuardApp : Application() {
  lateinit var repository: PingGuardRepository
    private set

  override fun onCreate() {
    super.onCreate()
    NotificationChannels.ensureCreated(this)
    val db = PingGuardDatabase.getInstance(this)
    val vault = LocalCryptoVault(this)
    repository =
      PingGuardRepository(
        context = this,
        watchRuleDao = db.watchRuleDao(),
        discoveredChatDao = db.discoveredChatDao(),
        alertHistoryDao = db.alertHistoryDao(),
        cryptoVault = vault,
      )
  }
}
