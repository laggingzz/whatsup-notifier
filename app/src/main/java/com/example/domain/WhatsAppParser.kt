package com.example.domain

import android.app.Notification
import android.os.Build
import android.os.Bundle
import android.service.notification.StatusBarNotification

object WhatsAppParser {
  const val WHATSAPP_PACKAGE = "com.whatsapp"
  const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"

  val SUPPORTED_PACKAGES = setOf(WHATSAPP_PACKAGE, WHATSAPP_BUSINESS_PACKAGE)

  internal val IGNORED_SYSTEM_TITLES =
    setOf(
      "whatsapp",
      "whatsapp business",
      "checking for new messages",
      "whatsapp web",
      "backup in progress",
      "restoring media",
    )

  private val IGNORED_TEXT_PREFIXES =
    listOf(
      "checking for new messages",
      "whatsapp web is currently active",
      "backup in progress",
      "finished backup",
      "incoming voice call",
      "incoming video call",
      "ongoing voice call",
      "ongoing video call",
    )

  private val MULTI_CHAT_SUMMARY_REGEX =
    Regex("""^\d+\s+messages?\s+from\s+\d+\s+chats?$""", RegexOption.IGNORE_CASE)
  private val COUNT_SUFFIX_REGEX = Regex("""\s*\(\d+\s+messages?\)$""", RegexOption.IGNORE_CASE)
  private val COUNT_BEFORE_COLON_REGEX =
    Regex("""\s*\(\d+\s+messages?\)\s*(?=:\s)""", RegexOption.IGNORE_CASE)
  private val NEW_MESSAGES_SUMMARY_REGEX =
    Regex("""^\d+\s+new\s+messages?$""", RegexOption.IGNORE_CASE)
  private val INVISIBLE_CHARS_REGEX =
    Regex("""[\u200B-\u200F\u202A-\u202E\u2066-\u2069\uFEFF]""")

  fun normalizeText(raw: String): String {
    return INVISIBLE_CHARS_REGEX.replace(raw, "")
      .replace('\u00A0', ' ')
      .replace(Regex("\\s+"), " ")
      .trim()
  }

  fun isSupportedWhatsAppPackage(packageName: String): Boolean {
    if (packageName in SUPPORTED_PACKAGES || packageName.startsWith("com.whatsapp")) return true
    return packageName.contains("whatsapp", ignoreCase = true) &&
      !packageName.startsWith("com.aistudio.pingguard") &&
      packageName != "com.example"
  }

  fun parse(sbn: StatusBarNotification): IncomingWhatsAppMessage? {
    return parseAll(sbn).firstOrNull()
  }

  fun parseAll(sbn: StatusBarNotification): List<IncomingWhatsAppMessage> {
    if (!isSupportedWhatsAppPackage(sbn.packageName)) return emptyList()
    val notification = sbn.notification ?: return emptyList()
    return parseNotification(
      packageName = sbn.packageName,
      notification = notification,
      notificationKey = sbn.key,
      postTimeMs = sbn.postTime,
    )
  }

  fun parseNotification(
    packageName: String,
    notification: Notification,
    notificationKey: String,
    postTimeMs: Long,
  ): List<IncomingWhatsAppMessage> {
    if (!isSupportedWhatsAppPackage(packageName)) return emptyList()
    // Ignore ongoing calls/backups, but DO inspect FLAG_GROUP_SUMMARY extras for embedded messages
    if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return emptyList()
    val extras = notification.extras ?: return emptyList()
    val isSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
    return parseAllFromExtras(
      packageName = packageName,
      notificationKey = notificationKey,
      postTimeMs = postTimeMs,
      extras = extras,
      isGroupSummary = isSummary,
    )
  }

  internal fun parseFromExtras(
    packageName: String,
    notificationKey: String,
    postTimeMs: Long,
    extras: Bundle,
    isGroupSummary: Boolean = false,
  ): IncomingWhatsAppMessage? {
    return parseAllFromExtras(packageName, notificationKey, postTimeMs, extras, isGroupSummary)
      .firstOrNull()
  }

  internal fun parseAllFromExtras(
    packageName: String,
    notificationKey: String,
    postTimeMs: Long,
    extras: Bundle,
    isGroupSummary: Boolean = false,
  ): List<IncomingWhatsAppMessage> {
    val isBusiness = packageName == WHATSAPP_BUSINESS_PACKAGE
    val rawTitle =
      normalizeText(extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty())
    val rawConvTitle =
      normalizeText(
        extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString().orEmpty()
      )
    val isGroupFlag = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)

    val allMessagingEntries = extractAllMessagingStyle(extras)
    val messagingResult = allMessagingEntries.lastOrNull()
    val directText =
      normalizeText(
        extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
          ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
      )
    val textLines =
      extras
        .getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        ?.mapNotNull { it?.toString()?.let(::normalizeText)?.takeIf { line -> line.isNotEmpty() } }
        .orEmpty()
    val textLinesLast = textLines.lastOrNull().orEmpty()

    val rawText =
      when {
        messagingResult != null && messagingResult.second.isNotBlank() -> messagingResult.second
        directText.isNotBlank() &&
          (!NEW_MESSAGES_SUMMARY_REGEX.matches(directText) || textLinesLast.isBlank()) -> directText
        textLinesLast.isNotBlank() -> textLinesLast
        else -> directText
      }

    val lowerText = rawText.lowercase()
    if (IGNORED_TEXT_PREFIXES.any { lowerText.startsWith(it) }) return emptyList()

    val cleanTitleRaw =
      COUNT_SUFFIX_REGEX.replace(COUNT_BEFORE_COLON_REGEX.replace(rawTitle, ""), "").trim()
    val cleanConvTitle = COUNT_SUFFIX_REGEX.replace(rawConvTitle, "").trim()
    val titleIsSystemPlaceholder = cleanTitleRaw.lowercase() in IGNORED_SYSTEM_TITLES

    // Handle WhatsApp summary/multi-chat notifications where EXTRA_TITLE is "WhatsApp"
    // but real messages live in EXTRA_MESSAGES or EXTRA_TEXT_LINES!
    if ((titleIsSystemPlaceholder || cleanTitleRaw.isBlank()) && cleanConvTitle.isBlank()) {
      val fromMessaging =
        allMessagingEntries.mapNotNull { (sender, body) ->
          val cleanSender = cleanParticipantName(sender)
          if (cleanSender.isBlank() || cleanSender.lowercase() in IGNORED_SYSTEM_TITLES) {
            null
          } else {
            val split = splitGroupAndSender(cleanSender)
            val hasGroupSplit = cleanSender.contains(": ") || cleanSender.contains(" @ ")
            IncomingWhatsAppMessage(
              packageName = packageName,
              isBusiness = isBusiness,
              isGroup = hasGroupSplit,
              chatTitle = split.first,
              senderName = split.second,
              messageBody = body.ifBlank { "New WhatsApp message" },
              timestampMs = postTimeMs,
              notificationKey = notificationKey,
            )
          }
        }
      if (fromMessaging.isNotEmpty()) return fromMessaging

      val fromInboxLines =
        textLines.mapNotNull { line ->
          parseInboxLine(packageName, isBusiness, line, postTimeMs, notificationKey)
        }
      if (fromInboxLines.isNotEmpty()) return fromInboxLines

      if (titleIsSystemPlaceholder || cleanTitleRaw.isBlank()) return emptyList()
    }

    if (MULTI_CHAT_SUMMARY_REGEX.matches(rawText)) return emptyList()
    if (isGroupSummary && NEW_MESSAGES_SUMMARY_REGEX.matches(rawText) && cleanTitleRaw.isBlank()) {
      return emptyList()
    }

    val effectiveRawTitle =
      if (titleIsSystemPlaceholder || cleanTitleRaw.isBlank()) {
        messagingResult?.first.orEmpty()
      } else {
        cleanTitleRaw
      }
    val cleanTitle = cleanParticipantName(effectiveRawTitle)
    if (cleanTitle.lowercase() in IGNORED_SYSTEM_TITLES && cleanConvTitle.isBlank()) {
      return emptyList()
    }
    if (cleanTitle.isBlank() && cleanConvTitle.isBlank()) return emptyList()

    val isGroup: Boolean
    val chatTitle: String
    val senderName: String

    when {
      cleanConvTitle.isNotBlank() && (isGroupFlag || cleanConvTitle != cleanTitle) -> {
        isGroup = true
        chatTitle = cleanConvTitle
        senderName =
          messagingResult?.first?.let(::cleanParticipantName)?.takeIf { it.isNotBlank() }
            ?: cleanTitle.removePrefix("$cleanConvTitle:").trim().ifBlank { cleanConvTitle }
      }
      isGroupFlag -> {
        isGroup = true
        val split = splitGroupAndSender(cleanTitle)
        chatTitle = split.first
        senderName =
          messagingResult?.first?.let(::cleanParticipantName)?.takeIf { it.isNotBlank() }
            ?: split.second
      }
      cleanTitle.contains(": ") -> {
        isGroup = true
        chatTitle = cleanTitle.substringBefore(": ").trim()
        senderName =
          messagingResult?.first?.let(::cleanParticipantName)?.takeIf { it.isNotBlank() }
            ?: cleanTitle.substringAfter(": ").trim()
      }
      cleanTitle.contains(" @ ") -> {
        isGroup = true
        senderName = cleanTitle.substringBefore(" @ ").trim()
        chatTitle = cleanTitle.substringAfter(" @ ").trim()
      }
      else -> {
        isGroup = false
        chatTitle = cleanTitle
        senderName =
          messagingResult?.first?.let(::cleanParticipantName)?.takeIf { it.isNotBlank() }
            ?: cleanTitle
      }
    }

    if (chatTitle.isBlank() && senderName.isBlank()) return emptyList()

    return listOf(
      IncomingWhatsAppMessage(
        packageName = packageName,
        isBusiness = isBusiness,
        isGroup = isGroup,
        chatTitle = chatTitle.ifBlank { senderName },
        senderName = senderName.ifBlank { chatTitle },
        messageBody = rawText.ifBlank { "New WhatsApp message" },
        timestampMs = postTimeMs,
        notificationKey = notificationKey,
      )
    )
  }

  internal fun parseInboxLine(
    packageName: String,
    isBusiness: Boolean,
    line: String,
    postTimeMs: Long,
    notificationKey: String,
  ): IncomingWhatsAppMessage? {
    val cleanLine = normalizeText(line)
    if (cleanLine.isBlank() || !cleanLine.contains(": ")) return null
    val header = cleanParticipantName(cleanLine.substringBefore(": ").trim())
    val body = cleanLine.substringAfter(": ").trim()
    if (header.isBlank() || header.lowercase() in IGNORED_SYSTEM_TITLES) return null

    // Inside summary inbox lines:
    // "Family @ Mom: Call me" -> group "Family", sender "Mom", body "Call me"
    // "Family: Mom: Call me" -> group "Family", sender "Mom", body "Call me"
    // "Mom: Call me" -> contact "Mom", body "Call me"
    val isGroup: Boolean
    val chatTitle: String
    val senderName: String
    val finalBody: String

    when {
      header.contains(" @ ") -> {
        isGroup = true
        senderName = header.substringBefore(" @ ").trim()
        chatTitle = header.substringAfter(" @ ").trim()
        finalBody = body
      }
      body.contains(": ") && !body.startsWith("http", ignoreCase = true) -> {
        val possibleSender = body.substringBefore(": ").trim()
        if (possibleSender.length in 1..40) {
          isGroup = true
          chatTitle = header
          senderName = possibleSender
          finalBody = body.substringAfter(": ").trim()
        } else {
          isGroup = false
          chatTitle = header
          senderName = header
          finalBody = body
        }
      }
      else -> {
        isGroup = false
        chatTitle = header
        senderName = header
        finalBody = body
      }
    }

    return IncomingWhatsAppMessage(
      packageName = packageName,
      isBusiness = isBusiness,
      isGroup = isGroup,
      chatTitle = chatTitle.ifBlank { senderName },
      senderName = senderName.ifBlank { chatTitle },
      messageBody = finalBody.ifBlank { "New WhatsApp message" },
      timestampMs = postTimeMs,
      notificationKey = notificationKey,
    )
  }

  private fun cleanParticipantName(raw: String): String {
    return COUNT_SUFFIX_REGEX.replace(
      COUNT_BEFORE_COLON_REGEX.replace(normalizeText(raw), ""),
      "",
    ).trim()
  }

  private fun splitGroupAndSender(title: String): Pair<String, String> {
    return when {
      title.contains(": ") -> {
        val group = title.substringBefore(": ").trim()
        val sender = title.substringAfter(": ").trim()
        group to sender
      }
      title.contains(" @ ") -> {
        val sender = title.substringBefore(" @ ").trim()
        val group = title.substringAfter(" @ ").trim()
        group to sender
      }
      else -> title to title
    }
  }

  @Suppress("DEPRECATION")
  private fun extractAllMessagingStyle(extras: Bundle): List<Pair<String, String>> {
    val messages = runCatching { extras.getParcelableArray(Notification.EXTRA_MESSAGES) }.getOrNull()
      ?: return emptyList()
    return messages.mapNotNull { entry ->
      val bundle = entry as? Bundle ?: return@mapNotNull null
      val text = normalizeText(bundle.getCharSequence("text")?.toString().orEmpty())
      if (text.isBlank()) return@mapNotNull null

      val sender =
        bundle.getCharSequence("sender")?.toString()?.let(::normalizeText)
          ?: extractPersonName(bundle)
          ?: ""

      sender to text
    }
  }

  @Suppress("DEPRECATION")
  private fun extractPersonName(bundle: Bundle): String? {
    return runCatching {
      when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
          bundle.getParcelable("sender_person", android.app.Person::class.java)?.name?.toString()
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ->
          (bundle.getParcelable<android.os.Parcelable>("sender_person") as? android.app.Person)
            ?.name
            ?.toString()
        else -> null
      }
    }.getOrNull()?.let(::normalizeText)
  }
}
