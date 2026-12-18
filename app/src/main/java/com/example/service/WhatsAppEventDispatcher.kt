package com.example.service

import android.content.Context
import com.example.PingGuardApp
import com.example.domain.IncomingWhatsAppMessage
import com.example.domain.RuleMatcher
import com.example.domain.RuleTargetType
import com.example.domain.WhatsAppParser
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Unified, offline-only WhatsApp event processor shared by both:
 * 1) WhatsAppAccessibilityService (direct WhatsApp screen & event control)
 * 2) WhatsAppNotificationListenerService (system notification listener)
 *
 * Deduplicates identical events across both engines so alerts never double-trigger.
 */
object WhatsAppEventDispatcher {

  private const val DEDUP_WINDOW_MS = 4500L
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val recentFingerprints = ConcurrentHashMap<String, Long>()

  fun handleIncomingMessages(
    context: Context,
    messages: List<IncomingWhatsAppMessage>,
    source: String,
  ) {
    if (messages.isEmpty()) return
    val ctx = context.applicationContext
    val now = System.currentTimeMillis()

    val freshMessages =
      messages.filter { msg ->
        val normChat = WhatsAppParser.normalizeText(msg.chatTitle).lowercase()
        val normSender = WhatsAppParser.normalizeText(msg.senderName).lowercase()
        val normBody = WhatsAppParser.normalizeText(msg.messageBody).lowercase()
        val fingerprint = "${msg.packageName}|$normChat|$normSender|$normBody"
        val prev = recentFingerprints[fingerprint]
        if (prev != null && (now - prev) < DEDUP_WINDOW_MS) {
          false
        } else {
          recentFingerprints[fingerprint] = now
          true
        }
      }

    pruneOldFingerprints(now)
    if (freshMessages.isEmpty()) return

    scope.launch {
      val app = ctx as? PingGuardApp ?: return@launch
      val repo = app.repository
      val settings = repo.getSettingsSnapshot()
      val enabledRules = repo.getEnabledRulesSnapshot()

      for (parsed in freshMessages) {
        if (settings.autoDiscoverChats) {
          val discoveredName = if (parsed.isGroup) parsed.chatTitle else parsed.senderName
          repo.recordDiscoveredChat(
            displayName = discoveredName,
            targetType = if (parsed.isGroup) RuleTargetType.GROUP else RuleTargetType.CONTACT,
            isBusiness = parsed.isBusiness,
            timestampMs = now,
          )
        }

        if (!settings.monitoringEnabled) {
          ActiveAlertBus.setLastObservedEvent(
            ObservedWhatsAppEvent(
              chatTitle = parsed.chatTitle,
              senderName = parsed.senderName,
              isGroup = parsed.isGroup,
              isBusiness = parsed.isBusiness,
              matchStatus = "Ignored (Master Monitor is Paused)",
              matched = false,
              timestampMs = now,
              source = source,
            )
          )
          continue
        }

        val matched = RuleMatcher.findMatch(parsed, enabledRules)
        ActiveAlertBus.setLastObservedEvent(
          ObservedWhatsAppEvent(
            chatTitle = parsed.chatTitle,
            senderName = parsed.senderName,
            isGroup = parsed.isGroup,
            isBusiness = parsed.isBusiness,
            matchStatus =
              if (matched != null) "Matched rule: ${matched.ruleDisplayName}"
              else if (enabledRules.isEmpty()) "No active rules — tap Add Rule to alarm"
              else "No matching rule — tap Add Rule to watch this chat",
            matched = matched != null,
            timestampMs = now,
            source = source,
          )
        )

        if (matched != null) {
          PriorityAlertEngine.triggerAlert(ctx, matched, isTest = false)
        }
      }
    }
  }

  fun recordDiscoveredChats(
    context: Context,
    chats: List<DiscoveredWhatsAppChat>,
  ) {
    if (chats.isEmpty()) return
    val ctx = context.applicationContext
    val now = System.currentTimeMillis()
    scope.launch {
      val app = ctx as? PingGuardApp ?: return@launch
      val settings = app.repository.getSettingsSnapshot()
      if (!settings.autoDiscoverChats) return@launch
      for (chat in chats) {
        app.repository.recordDiscoveredChat(
          displayName = chat.displayName,
          targetType = chat.targetType,
          isBusiness = chat.isBusiness,
          timestampMs = now,
        )
      }
    }
  }

  private fun pruneOldFingerprints(now: Long) {
    if (recentFingerprints.size < 60) return
    val iterator = recentFingerprints.entries.iterator()
    while (iterator.hasNext()) {
      val entry = iterator.next()
      if (now - entry.value > DEDUP_WINDOW_MS * 3) {
        iterator.remove()
      }
    }
  }
}

data class DiscoveredWhatsAppChat(
  val displayName: String,
  val targetType: RuleTargetType,
  val isBusiness: Boolean,
)
