package com.example.service

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.PingGuardApp
import com.example.alert.AlarmAlertActivity
import com.example.domain.IncomingWhatsAppMessage
import com.example.domain.RuleTargetType
import com.example.domain.WhatsAppParser
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Offline-only AccessibilityService scoped strictly to WhatsApp / WhatsApp Business.
 * Supports both WhatsApp resource IDs and a structural UI-tree fallback when view IDs vary.
 */
class WhatsAppAccessibilityService : AccessibilityService() {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var scanJob: Job? = null

  private val chatListBaseline = ConcurrentHashMap<String, ChatRowSnapshot>()
  private val openChatLastIncoming = ConcurrentHashMap<String, String>()
  @Volatile private var lastScreenScanMs = 0L

  override fun onServiceConnected() {
    super.onServiceConnected()
    instance = this
    ActiveAlertBus.setAccessibilityConnected(true)

    scanJob?.cancel()
    scanJob =
      scope.launch {
        ActiveAlertBus.scanRequests.collect {
          val root = runCatching { rootInActiveWindow }.getOrNull() ?: return@collect
          val pkg = root.packageName?.toString().orEmpty()
          if (WhatsAppParser.isSupportedWhatsAppPackage(pkg)) {
            processWhatsAppWindowSnapshot(root, pkg, isManualScan = true)
          }
        }
      }

    scope.launch {
      val app = application as? PingGuardApp ?: return@launch
      val settings = app.repository.getSettingsSnapshot()
      if (settings.monitoringEnabled && settings.persistentMonitorNotification) {
        AlertForegroundService.startStandby(applicationContext)
      }
    }
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    if (event == null) return
    val pkg = event.packageName?.toString().orEmpty()
    if (!WhatsAppParser.isSupportedWhatsAppPackage(pkg)) return

    if (event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) {
      handleNotificationStateEvent(event, pkg)
      return
    }

    val isWindowChange = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
    if (isWindowChange || event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
      val now = System.currentTimeMillis()
      if (!isWindowChange && now - lastScreenScanMs < SCREEN_SCAN_THROTTLE_MS) return
      lastScreenScanMs = now

      val root = runCatching { rootInActiveWindow }.getOrNull() ?: return
      val rootPkg = root.packageName?.toString().orEmpty()
      if (WhatsAppParser.isSupportedWhatsAppPackage(rootPkg)) {
        processWhatsAppWindowSnapshot(root, rootPkg, isManualScan = false)
      }
    }
  }

  private fun handleNotificationStateEvent(event: AccessibilityEvent, pkg: String) {
    val now = System.currentTimeMillis()
    val notification = event.parcelableData as? Notification
    if (notification != null) {
      val parsed =
        WhatsAppParser.parseNotification(
          packageName = pkg,
          notification = notification,
          notificationKey = "a11y_${pkg}_$now",
          postTimeMs = now,
        )
      if (parsed.isNotEmpty()) {
        WhatsAppEventDispatcher.handleIncomingMessages(
          context = applicationContext,
          messages = parsed,
          source = "WhatsApp Direct",
        )
        return
      }
    }

    val isBusiness = pkg == WhatsAppParser.WHATSAPP_BUSINESS_PACKAGE
    val lines =
      event.text
        ?.mapNotNull { it?.toString()?.let(WhatsAppParser::normalizeText) }
        ?.filter { it.isNotBlank() }
        .orEmpty()
    val fromLines =
      lines.mapNotNull { line ->
        WhatsAppParser.parseInboxLine(
          packageName = pkg,
          isBusiness = isBusiness,
          line = line,
          postTimeMs = now,
          notificationKey = "a11y_text_$now",
        )
      }
    if (fromLines.isNotEmpty()) {
      WhatsAppEventDispatcher.handleIncomingMessages(
        context = applicationContext,
        messages = fromLines,
        source = "WhatsApp Direct",
      )
    } else if (lines.isNotEmpty()) {
      val joined = lines.joinToString(" • ").take(80)
      if (joined.lowercase() !in WhatsAppParser.IGNORED_SYSTEM_TITLES) {
        ActiveAlertBus.setLastObservedEvent(
          ObservedWhatsAppEvent(
            chatTitle = lines.first().take(40),
            senderName = lines.first().take(40),
            isGroup = false,
            isBusiness = isBusiness,
            matchStatus = "Seen WhatsApp toast ($joined)",
            matched = false,
            timestampMs = now,
            source = "WhatsApp Direct",
          )
        )
      }
    }
  }

  private fun processWhatsAppWindowSnapshot(
    root: AccessibilityNodeInfo,
    pkg: String,
    isManualScan: Boolean,
  ) {
    val isBusiness = pkg == WhatsAppParser.WHATSAPP_BUSINESS_PACKAGE
    val now = System.currentTimeMillis()

    // 1a. Try known WhatsApp Chats list IDs
    val chatNameNodes =
      findNodesByIds(
        root,
        pkg,
        listOf("conversations_row_contact_name", "contact_name", "row_contact_name"),
      )
    if (chatNameNodes.isNotEmpty()) {
      val rows =
        chatNameNodes.mapNotNull { nameNode ->
          val chatName = WhatsAppParser.normalizeText(nameNode.text?.toString().orEmpty())
          if (!isValidChatTitle(chatName)) return@mapNotNull null
          val rowNode = findRowParent(nameNode)
          val snippet =
            rowNode
              ?.let { findFirstTextByIds(it, pkg, listOf("single_msg_tv", "conversations_row_snippet")) }
              .orEmpty()
          val unreadText = rowNode?.let { findUnreadText(it, pkg) }.orEmpty()
          ExtractedChatRow(chatName, snippet, parseUnreadCount(unreadText))
        }
      handleExtractedChatRows(rows, pkg, isBusiness, now, isManualScan)
      return
    }

    // 1b. Check open WhatsApp conversation (known ID or top toolbar fallback)
    val convTitle =
      findFirstTextByIds(root, pkg, listOf("conversation_contact_name"))
        .let(WhatsAppParser::normalizeText)
    if (isValidChatTitle(convTitle)) {
      val convSubtitle =
        findFirstTextByIds(root, pkg, listOf("conversation_contact_status"))
          .let(WhatsAppParser::normalizeText)
      handleOpenConversation(root, pkg, isBusiness, convTitle, convSubtitle, now, isManualScan)
      return
    }

    // 2. Structural fallback when WhatsApp updated or obfuscated resource IDs:
    // Inspect RecyclerView/ListView chat rows on screen.
    val structuralRows = extractChatRowsStructurally(root)
    if (structuralRows.isNotEmpty()) {
      handleExtractedChatRows(structuralRows, pkg, isBusiness, now, isManualScan)
      return
    }

    // 3. Structural fallback for an open chat without known conversation_contact_name ID
    val fallbackOpen = extractOpenChatStructurally(root)
    if (fallbackOpen != null && isValidChatTitle(fallbackOpen.first)) {
      handleOpenConversation(
        root = root,
        pkg = pkg,
        isBusiness = isBusiness,
        convTitle = fallbackOpen.first,
        convSubtitle = fallbackOpen.second,
        now = now,
        isManualScan = isManualScan,
      )
    }
  }

  private fun handleExtractedChatRows(
    rows: List<ExtractedChatRow>,
    pkg: String,
    isBusiness: Boolean,
    now: Long,
    isManualScan: Boolean,
  ) {
    val discovered = mutableListOf<DiscoveredWhatsAppChat>()
    val incomingMessages = mutableListOf<IncomingWhatsAppMessage>()

    for (row in rows) {
      val isGroup = looksLikeGroupRow(row.snippet)
      discovered.add(
        DiscoveredWhatsAppChat(
          displayName = row.chatName,
          targetType = if (isGroup) RuleTargetType.GROUP else RuleTargetType.CONTACT,
          isBusiness = isBusiness,
        )
      )

      val baselineKey = "$pkg|${row.chatName}"
      val previous = chatListBaseline[baselineKey]
      val currentSnap = ChatRowSnapshot(unreadCount = row.unreadCount, snippet = row.snippet)
      chatListBaseline[baselineKey] = currentSnap

      if (previous != null) {
        val unreadIncreased = row.unreadCount > previous.unreadCount
        val newUnreadSnippet =
          row.unreadCount > 0 && row.snippet.isNotBlank() && row.snippet != previous.snippet
        if (unreadIncreased || newUnreadSnippet) {
          val (sender, body) = splitSnippetForChat(row.chatName, row.snippet, isGroup)
          incomingMessages.add(
            IncomingWhatsAppMessage(
              packageName = pkg,
              isBusiness = isBusiness,
              isGroup = isGroup,
              chatTitle = row.chatName,
              senderName = sender,
              messageBody = body.ifBlank { "New WhatsApp message" },
              timestampMs = now,
              notificationKey = "a11y_list_${row.chatName}_$now",
            )
          )
        }
      }
    }

    if (discovered.isNotEmpty()) {
      WhatsAppEventDispatcher.recordDiscoveredChats(applicationContext, discovered)
      if (isManualScan) {
        ActiveAlertBus.setLastScanResult(
          "Captured ${discovered.size} WhatsApp chat(s) directly from WhatsApp screen"
        )
      }
    }
    if (incomingMessages.isNotEmpty()) {
      WhatsAppEventDispatcher.handleIncomingMessages(
        context = applicationContext,
        messages = incomingMessages,
        source = "WhatsApp Direct",
      )
    }
  }

  private fun handleOpenConversation(
    root: AccessibilityNodeInfo,
    pkg: String,
    isBusiness: Boolean,
    convTitle: String,
    convSubtitle: String,
    now: Long,
    isManualScan: Boolean,
  ) {
    val isGroup =
      convSubtitle.contains("group info", ignoreCase = true) || convSubtitle.contains(",")

    WhatsAppEventDispatcher.recordDiscoveredChats(
      applicationContext,
      listOf(
        DiscoveredWhatsAppChat(
          displayName = convTitle,
          targetType = if (isGroup) RuleTargetType.GROUP else RuleTargetType.CONTACT,
          isBusiness = isBusiness,
        )
      ),
    )

    if (isManualScan) {
      ActiveAlertBus.setLastScanResult("Captured open WhatsApp chat: $convTitle")
    }

    val msgNodes = findNodesByIds(root, pkg, listOf("message_text"))
    val lastMsgNode = msgNodes.lastOrNull()
    val lastText: String
    val isOutgoing: Boolean
    val senderInGroup: String

    if (lastMsgNode != null) {
      lastText = WhatsAppParser.normalizeText(lastMsgNode.text?.toString().orEmpty())
      val bubbleParent = findRowParent(lastMsgNode)
      isOutgoing = bubbleParent != null && hasOutgoingStatusIndicator(bubbleParent, pkg)
      senderInGroup =
        bubbleParent
          ?.let { findFirstTextByIds(it, pkg, listOf("name_in_group_tv")) }
          ?.let(WhatsAppParser::normalizeText)
          .orEmpty()
    } else {
      val listNode = findScrollableListNode(root) ?: return
      val lastChild =
        if (listNode.childCount > 0) listNode.getChild(listNode.childCount - 1) else null
      if (lastChild == null) return
      val texts = collectLeafTexts(lastChild, maxNodes = 12)
      lastText = texts.firstOrNull { !TIME_REGEX.matches(it) }.orEmpty()
      isOutgoing = containsStatusDescription(lastChild, depth = 0)
      senderInGroup = ""
    }

    val chatKey = "$pkg|$convTitle"
    val prevText = openChatLastIncoming[chatKey]
    if (lastText.isNotBlank()) {
      if (isOutgoing) {
        openChatLastIncoming[chatKey] = lastText
      } else if (prevText == null) {
        openChatLastIncoming[chatKey] = lastText
      } else if (lastText != prevText) {
        openChatLastIncoming[chatKey] = lastText
        WhatsAppEventDispatcher.handleIncomingMessages(
          context = applicationContext,
          messages =
            listOf(
              IncomingWhatsAppMessage(
                packageName = pkg,
                isBusiness = isBusiness,
                isGroup = isGroup || senderInGroup.isNotBlank(),
                chatTitle = convTitle,
                senderName = senderInGroup.ifBlank { convTitle },
                messageBody = lastText,
                timestampMs = now,
                notificationKey = "a11y_chat_${convTitle}_$now",
              )
            ),
          source = "WhatsApp Open Chat",
        )
      }
    }
  }

  private fun extractChatRowsStructurally(root: AccessibilityNodeInfo): List<ExtractedChatRow> {
    val listNode = findScrollableListNode(root) ?: return emptyList()
    val rows = mutableListOf<ExtractedChatRow>()
    val count = minOf(listNode.childCount, 20)
    for (i in 0 until count) {
      val row = listNode.getChild(i) ?: continue
      val texts = collectLeafTexts(row, maxNodes = 14)
      if (texts.size < 2) continue
      val candidateTitle =
        texts.firstOrNull { txt ->
          isValidChatTitle(txt) && !TIME_REGEX.matches(txt) && txt.toIntOrNull() == null
        } ?: continue
      val snippet =
        texts.firstOrNull { txt ->
          txt != candidateTitle && !TIME_REGEX.matches(txt) && txt.toIntOrNull() == null
        }.orEmpty()
      val badgeInt =
        texts.lastOrNull { it.toIntOrNull() != null && it.length <= 4 }?.toIntOrNull()
          ?: parseUnreadCount(row.contentDescription?.toString().orEmpty())
      rows.add(ExtractedChatRow(candidateTitle, snippet, badgeInt))
    }
    return rows
  }

  private fun extractOpenChatStructurally(root: AccessibilityNodeInfo): Pair<String, String>? {
    // Only consider an open chat if an EditText compose box exists near the bottom
    if (!hasEditTextNode(root, depth = 0)) return null
    val toolbar = findToolbarNode(root, depth = 0) ?: return null
    val headerTexts = collectLeafTexts(toolbar, maxNodes = 8).filter { isValidChatTitle(it) }
    val title = headerTexts.firstOrNull() ?: return null
    val subtitle = headerTexts.getOrNull(1).orEmpty()
    return title to subtitle
  }

  private fun findScrollableListNode(node: AccessibilityNodeInfo, depth: Int = 0): AccessibilityNodeInfo? {
    if (depth > 8) return null
    val cls = node.className?.toString().orEmpty()
    if (
      (cls.contains("RecyclerView") || cls.contains("ListView")) &&
        node.childCount >= 1
    ) {
      return node
    }
    for (i in 0 until node.childCount) {
      val child = node.getChild(i) ?: continue
      val found = findScrollableListNode(child, depth + 1)
      if (found != null) return found
    }
    return null
  }

  private fun findToolbarNode(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
    if (depth > 6) return null
    val cls = node.className?.toString().orEmpty()
    if (cls.contains("Toolbar") || cls.contains("ActionBar")) return node
    for (i in 0 until node.childCount) {
      val child = node.getChild(i) ?: continue
      val found = findToolbarNode(child, depth + 1)
      if (found != null) return found
    }
    return null
  }

  private fun hasEditTextNode(node: AccessibilityNodeInfo, depth: Int): Boolean {
    if (depth > 8) return false
    if (node.isEditable || node.className?.toString()?.contains("EditText") == true) return true
    for (i in 0 until node.childCount) {
      val child = node.getChild(i) ?: continue
      if (hasEditTextNode(child, depth + 1)) return true
    }
    return false
  }

  private fun collectLeafTexts(node: AccessibilityNodeInfo, maxNodes: Int): List<String> {
    val result = mutableListOf<String>()
    fun walk(cur: AccessibilityNodeInfo, depth: Int) {
      if (depth > 7 || result.size >= maxNodes) return
      val txt = cur.text?.toString()?.let(WhatsAppParser::normalizeText).orEmpty()
      if (txt.isNotBlank()) {
        result.add(txt)
      }
      for (i in 0 until cur.childCount) {
        val child = cur.getChild(i) ?: continue
        walk(child, depth + 1)
      }
    }
    walk(node, 0)
    return result
  }

  private fun isValidChatTitle(title: String): Boolean {
    if (title.isBlank()) return false
    val lower = title.lowercase()
    if (lower in WhatsAppParser.IGNORED_SYSTEM_TITLES) return false
    if (lower in IGNORED_UI_LABELS) return false
    return true
  }

  fun launchAlarmActivityFromAccessibility(): Boolean {
    return runCatching {
      val intent =
        Intent(this, AlarmAlertActivity::class.java).apply {
          addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
              Intent.FLAG_ACTIVITY_CLEAR_TOP or
              Intent.FLAG_ACTIVITY_SINGLE_TOP
          )
        }
      startActivity(intent)
      true
    }.getOrDefault(false)
  }

  private fun findNodesByIds(
    root: AccessibilityNodeInfo,
    pkg: String,
    idNames: List<String>,
  ): List<AccessibilityNodeInfo> {
    for (idName in idNames) {
      val found = runCatching { root.findAccessibilityNodeInfosByViewId("$pkg:id/$idName") }.getOrNull()
      if (!found.isNullOrEmpty()) return found
    }
    return emptyList()
  }

  private fun findFirstTextByIds(
    root: AccessibilityNodeInfo,
    pkg: String,
    idNames: List<String>,
  ): String {
    for (idName in idNames) {
      val found = runCatching { root.findAccessibilityNodeInfosByViewId("$pkg:id/$idName") }.getOrNull()
      val text = found?.firstOrNull()?.text?.toString()?.trim().orEmpty()
      if (text.isNotBlank()) return text
    }
    return ""
  }

  private fun findRowParent(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
    var cur: AccessibilityNodeInfo? = node.parent
    var steps = 0
    while (cur != null && steps < 4) {
      val cls = cur.className?.toString().orEmpty()
      if (cur.isClickable || cls.contains("RelativeLayout") || cls.contains("LinearLayout")) {
        if (steps >= 1) return cur
      }
      cur = cur.parent
      steps++
    }
    return node.parent
  }

  private fun findUnreadText(row: AccessibilityNodeInfo, pkg: String): String {
    val badgeText = findFirstTextByIds(row, pkg, listOf("conversations_row_message_count"))
    if (badgeText.isNotBlank()) return badgeText
    val desc = row.contentDescription?.toString().orEmpty()
    if (desc.contains("unread", ignoreCase = true)) return desc
    return ""
  }

  private fun parseUnreadCount(raw: String): Int {
    if (raw.isBlank()) return 0
    val digits = Regex("""\d+""").find(raw)?.value?.toIntOrNull()
    return digits ?: 0
  }

  private fun looksLikeGroupRow(snippet: String): Boolean {
    if (snippet.startsWith("~ ") || snippet.startsWith("~")) return true
    val colonIdx = snippet.indexOf(": ")
    return colonIdx in 1..32 && !snippet.startsWith("http", ignoreCase = true)
  }

  private fun splitSnippetForChat(
    chatName: String,
    snippet: String,
    isGroup: Boolean,
  ): Pair<String, String> {
    if (isGroup && snippet.contains(": ")) {
      val rawSender = snippet.substringBefore(": ").removePrefix("~").trim()
      val body = snippet.substringAfter(": ").trim()
      if (rawSender.isNotBlank()) return rawSender to body
    }
    return chatName to snippet
  }

  private fun hasOutgoingStatusIndicator(bubbleContainer: AccessibilityNodeInfo, pkg: String): Boolean {
    val statusNodes =
      runCatching { bubbleContainer.findAccessibilityNodeInfosByViewId("$pkg:id/status") }
        .getOrNull()
        .orEmpty()
    if (statusNodes.isNotEmpty()) return true
    return containsStatusDescription(bubbleContainer, depth = 0)
  }

  private fun containsStatusDescription(node: AccessibilityNodeInfo, depth: Int): Boolean {
    if (depth > 4) return false
    val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
    if (
      desc == "sent" ||
        desc == "delivered" ||
        desc == "read" ||
        desc == "pending" ||
        desc.contains("message delivered") ||
        desc.contains("message read")
    ) {
      return true
    }
    for (i in 0 until node.childCount) {
      val child = node.getChild(i) ?: continue
      if (containsStatusDescription(child, depth + 1)) return true
    }
    return false
  }

  override fun onInterrupt() {}

  override fun onUnbind(intent: Intent?): Boolean {
    instance = null
    ActiveAlertBus.setAccessibilityConnected(false)
    return super.onUnbind(intent)
  }

  override fun onDestroy() {
    instance = null
    ActiveAlertBus.setAccessibilityConnected(false)
    scanJob?.cancel()
    scope.cancel()
    super.onDestroy()
  }

  private data class ChatRowSnapshot(val unreadCount: Int, val snippet: String)

  private data class ExtractedChatRow(
    val chatName: String,
    val snippet: String,
    val unreadCount: Int,
  )

  companion object {
    private const val SCREEN_SCAN_THROTTLE_MS = 150L
    private val TIME_REGEX =
      Regex("""^(\d{1,2}:\d{2}(\s?[AP]M)?|yesterday|today)$""", RegexOption.IGNORE_CASE)
    private val IGNORED_UI_LABELS =
      setOf(
        "chats",
        "updates",
        "calls",
        "communities",
        "archived",
        "all",
        "unread",
        "favorites",
        "groups",
        "meta ai",
        "ask meta ai or search",
        "search",
        "type a message",
        "message",
        "locked chats",
      )

    @Volatile var instance: WhatsAppAccessibilityService? = null
      private set
  }
}
