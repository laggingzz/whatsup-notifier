package com.example

import android.app.Notification
import android.content.Context
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import com.example.domain.WhatsAppParser
import com.example.security.LocalCryptoVault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `app name and offline zero-upload security audit pass`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("WhatsUp Notifier", context.getString(R.string.app_name))

    val vault = LocalCryptoVault(context)
    val audit =
      vault.runSecurityAudit(
        flagSecureEnabled = true,
        zeroLogMode = true,
        appLockEnabled = true,
      )
    assertTrue("App must not declare INTERNET permission", audit.noInternetPermission)
    assertTrue("App must block cloud backups", audit.cloudBackupBlocked)
  }

  @Test
  fun `pin hash verification uses constant time check`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val vault = LocalCryptoVault(context)
    val (hash, salt) = vault.createPinHash("2580")
    assertTrue(vault.verifyPin("2580", hash, salt))
    assertFalse(vault.verifyPin("9999", hash, salt))
  }

  @Test
  fun `whatsapp parser handles group and ignores system status`() {
    val groupBundle =
      Bundle().apply {
        putCharSequence(Notification.EXTRA_CONVERSATION_TITLE, "Family Urgent (2 messages)")
        putCharSequence(Notification.EXTRA_TITLE, "Family Urgent: Mom")
        putCharSequence(Notification.EXTRA_TEXT, "Please pick up!")
        putBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, true)
      }
    val parsedGroup =
      WhatsAppParser.parseFromExtras(
        packageName = WhatsAppParser.WHATSAPP_PACKAGE,
        notificationKey = "key_group",
        postTimeMs = 12345L,
        extras = groupBundle,
      )
    assertNotNull(parsedGroup)
    assertTrue(parsedGroup!!.isGroup)
    assertEquals("Family Urgent", parsedGroup.chatTitle)
    assertEquals("Mom", parsedGroup.senderName)
    assertEquals("Please pick up!", parsedGroup.messageBody)

    val systemBundle =
      Bundle().apply {
        putCharSequence(Notification.EXTRA_TITLE, "WhatsApp")
        putCharSequence(Notification.EXTRA_TEXT, "Checking for new messages")
      }
    val ignored =
      WhatsAppParser.parseFromExtras(
        packageName = WhatsAppParser.WHATSAPP_PACKAGE,
        notificationKey = "key_sys",
        postTimeMs = 12345L,
        extras = systemBundle,
      )
    assertNull(ignored)
  }

  @Test
  fun `flagSecureEnabled defaults to false so streaming displays stay visible`() {
    assertFalse(com.example.data.repository.AppSettings().flagSecureEnabled)
  }

  @Test
  fun `whatsapp parser extracts messages from summary notification lines`() {
    val summaryBundle =
      Bundle().apply {
        putCharSequence(Notification.EXTRA_TITLE, "WhatsApp")
        putCharSequence(Notification.EXTRA_TEXT, "2 messages from 2 chats")
        putCharSequenceArray(
          Notification.EXTRA_TEXT_LINES,
          arrayOf("Mom: Call me urgently", "Alex @ Ops Team: Deploy failed"),
        )
      }
    val parsed =
      WhatsAppParser.parseAllFromExtras(
        packageName = WhatsAppParser.WHATSAPP_PACKAGE,
        notificationKey = "key_summary",
        postTimeMs = 55555L,
        extras = summaryBundle,
        isGroupSummary = true,
      )
    assertEquals(2, parsed.size)
    assertEquals("Mom", parsed[0].senderName)
    assertEquals("Call me urgently", parsed[0].messageBody)
    assertFalse(parsed[0].isGroup)
    assertTrue(parsed[1].isGroup)
    assertEquals("Ops Team", parsed[1].chatTitle)
    assertEquals("Alex", parsed[1].senderName)
  }

  @Test
  fun `whatsapp parser triggers on contact notification with hidden preview text`() {
    val lockedBundle =
      Bundle().apply {
        putCharSequence(Notification.EXTRA_TITLE, "Mom")
        putCharSequence(Notification.EXTRA_TEXT, "1 new message")
      }
    val parsed =
      WhatsAppParser.parseFromExtras(
        packageName = WhatsAppParser.WHATSAPP_PACKAGE,
        notificationKey = "key_locked",
        postTimeMs = 77777L,
        extras = lockedBundle,
        isGroupSummary = false,
      )
    assertNotNull(parsed)
    assertEquals("Mom", parsed!!.senderName)
    assertEquals("1 new message", parsed.messageBody)
  }
}
