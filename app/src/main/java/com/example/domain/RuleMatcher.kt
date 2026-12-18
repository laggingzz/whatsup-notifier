package com.example.domain

import com.example.data.local.WatchRuleEntity
import java.text.Normalizer

object RuleMatcher {

  private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
  private val PHONE_LIKE_REGEX = Regex("^[+\\d\\s().-]+$")

  fun findMatch(
    message: IncomingWhatsAppMessage,
    rules: List<WatchRuleEntity>,
  ): MatchedAlert? {
    val enabledRules = rules.filter { it.isEnabled }
    for (rule in enabledRules) {
      if (message.isBusiness && !rule.includeWhatsAppBusiness) continue

      val targetMatches =
        when (rule.targetType) {
          RuleTargetType.CONTACT -> {
            matchesPattern(message.senderName, rule.displayName, rule.matchMode) ||
              ((!message.isGroup ||
                message.senderName.equals(message.chatTitle, ignoreCase = true)) &&
                matchesPattern(message.chatTitle, rule.displayName, rule.matchMode)) ||
              (message.isGroup &&
                matchesPattern(
                  "${message.chatTitle}: ${message.senderName}",
                  rule.displayName,
                  rule.matchMode,
                ))
          }
          RuleTargetType.GROUP -> {
            matchesPattern(message.chatTitle, rule.displayName, rule.matchMode)
          }
        }

      if (!targetMatches) continue

      if (rule.keywordFilter.isNotBlank()) {
        val keywords =
          rule.keywordFilter
            .split(',', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (keywords.isNotEmpty()) {
          val bodyLower = message.messageBody.lowercase()
          val anyKeywordFound = keywords.any { bodyLower.contains(it.lowercase()) }
          if (!anyKeywordFound) continue
        }
      }

      return MatchedAlert(
        ruleId = rule.id,
        ruleDisplayName = rule.displayName,
        targetType = rule.targetType,
        alertMode = rule.alertMode,
        readMessageBody = rule.readMessageBody,
        repeatUntilDismissed = rule.repeatUntilDismissed,
        chatTitle = message.chatTitle,
        senderName = message.senderName,
        messageBody = sanitizeForSpeech(message.messageBody),
        isBusiness = message.isBusiness,
        timestampMs = message.timestampMs,
      )
    }
    return null
  }

  internal fun matchesPattern(candidate: String, target: String, mode: MatchMode): Boolean {
    val cleanCandidate = normalizeForMatch(candidate)
    val cleanTarget = normalizeForMatch(target)
    if (cleanCandidate.isEmpty() || cleanTarget.isEmpty()) return false

    val directMatch =
      when (mode) {
        MatchMode.EXACT -> cleanCandidate.equals(cleanTarget, ignoreCase = true)
        MatchMode.CONTAINS -> cleanCandidate.contains(cleanTarget, ignoreCase = true)
      }
    if (directMatch) return true

    // Phone-number resilient matching (e.g., "9876543210" vs "+91 98765 43210")
    if (PHONE_LIKE_REGEX.matches(cleanTarget)) {
      val targetDigits = cleanTarget.filter { it.isDigit() }
      val candidateDigits = cleanCandidate.filter { it.isDigit() }
      if (targetDigits.length >= 6 && candidateDigits.length >= 6) {
        if (mode == MatchMode.EXACT) {
          if (candidateDigits == targetDigits || candidateDigits.endsWith(targetDigits) || targetDigits.endsWith(candidateDigits)) {
            return true
          }
        } else {
          if (candidateDigits.contains(targetDigits) || targetDigits.contains(candidateDigits)) {
            return true
          }
        }
      }
    }

    // Punctuation/emoji-tolerant match for CONTAINS (e.g., "John Doe" vs "John.Doe" or "Mom ❤️")
    if (mode == MatchMode.CONTAINS) {
      val alnumTarget = cleanTarget.filter { it.isLetterOrDigit() }.lowercase()
      val alnumCandidate = cleanCandidate.filter { it.isLetterOrDigit() }.lowercase()
      if (alnumTarget.length >= 3 && alnumCandidate.contains(alnumTarget)) {
        return true
      }
    }

    return false
  }

  private fun normalizeForMatch(raw: String): String {
    val basic = WhatsAppParser.normalizeText(raw).removePrefix("~").trim()
    val decomposed = Normalizer.normalize(basic, Normalizer.Form.NFD)
    return DIACRITICS_REGEX.replace(decomposed, "").trim()
  }

  fun sanitizeForSpeech(raw: String): String {
    return WhatsAppParser.normalizeText(
      raw.replace(Regex("[\\p{Cntrl}&&[^\n\t]]"), " ")
    ).take(320)
  }

  fun buildSpeechPhrase(alert: MatchedAlert): String {
    val sourceLabel =
      if (alert.targetType == RuleTargetType.GROUP) {
        if (alert.senderName.isNotBlank() &&
          !alert.senderName.equals(alert.chatTitle, ignoreCase = true)
        ) {
          "WhatsApp group ${alert.chatTitle}, from ${alert.senderName}"
        } else {
          "WhatsApp group ${alert.chatTitle}"
        }
      } else {
        "WhatsApp message from ${alert.senderName}"
      }

    return if (alert.readMessageBody && alert.messageBody.isNotBlank()) {
      "$sourceLabel. ${alert.messageBody}"
    } else {
      "$sourceLabel. Priority alert."
    }
  }
}
