package com.example

import com.example.data.local.WatchRuleEntity
import com.example.domain.AlertMode
import com.example.domain.IncomingWhatsAppMessage
import com.example.domain.MatchMode
import com.example.domain.RuleMatcher
import com.example.domain.RuleTargetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleMatcherTest {

  @Test
  fun matchesContactExactAndContains() {
    val msg =
      IncomingWhatsAppMessage(
        packageName = "com.whatsapp",
        isBusiness = false,
        isGroup = false,
        chatTitle = "Mom Mobile",
        senderName = "Mom Mobile",
        messageBody = "Call me now",
        timestampMs = 1000L,
        notificationKey = "k1",
      )

    val containsRule =
      WatchRuleEntity(
        id = 1L,
        displayName = "mom",
        targetType = RuleTargetType.CONTACT,
        matchMode = MatchMode.CONTAINS,
        alertMode = AlertMode.ALARM_AND_TTS,
      )
    val exactMismatch =
      WatchRuleEntity(
        id = 2L,
        displayName = "mom",
        targetType = RuleTargetType.CONTACT,
        matchMode = MatchMode.EXACT,
      )

    assertNull(RuleMatcher.findMatch(msg, listOf(exactMismatch)))
    val matched = RuleMatcher.findMatch(msg, listOf(containsRule))
    assertNotNull(matched)
    assertEquals(AlertMode.ALARM_AND_TTS, matched?.alertMode)
  }

  @Test
  fun matchesGroupAndFiltersKeywords() {
    val groupMsg =
      IncomingWhatsAppMessage(
        packageName = "com.whatsapp",
        isBusiness = false,
        isGroup = true,
        chatTitle = "Ops Emergency",
        senderName = "Alex",
        messageBody = "Server DOWN in region 1",
        timestampMs = 2000L,
        notificationKey = "k2",
      )

    val unrelatedContactRule =
      WatchRuleEntity(
        id = 1L,
        displayName = "Bob",
        targetType = RuleTargetType.CONTACT,
      )
    val groupRuleWithKeyword =
      WatchRuleEntity(
        id = 2L,
        displayName = "Ops Emergency",
        targetType = RuleTargetType.GROUP,
        keywordFilter = "urgent, down, outage",
        alertMode = AlertMode.TTS_ONLY,
      )

    assertNull(RuleMatcher.findMatch(groupMsg, listOf(unrelatedContactRule)))

    val matched = RuleMatcher.findMatch(groupMsg, listOf(unrelatedContactRule, groupRuleWithKeyword))
    assertNotNull(matched)
    assertEquals(RuleTargetType.GROUP, matched?.targetType)
    assertEquals(AlertMode.TTS_ONLY, matched?.alertMode)
    val speech = RuleMatcher.buildSpeechPhrase(matched!!)
    assertTrue(speech.contains("Ops Emergency"))
    assertTrue(speech.contains("Alex"))
    assertTrue(speech.contains("Server DOWN"))
  }

  @Test
  fun privacyModeOmitsMessageBodyFromSpeech() {
    val msg =
      IncomingWhatsAppMessage(
        packageName = "com.whatsapp.w4b",
        isBusiness = true,
        isGroup = false,
        chatTitle = "Bank Alert",
        senderName = "Bank Alert",
        messageBody = "Your secret OTP is 994411",
        timestampMs = 3000L,
        notificationKey = "k3",
      )
    val rule =
      WatchRuleEntity(
        id = 3L,
        displayName = "Bank Alert",
        targetType = RuleTargetType.CONTACT,
        readMessageBody = false,
        includeWhatsAppBusiness = true,
      )
    val matched = RuleMatcher.findMatch(msg, listOf(rule))!!
    val speech = RuleMatcher.buildSpeechPhrase(matched)
    assertTrue(!speech.contains("994411"))
    assertTrue(speech.contains("Bank Alert"))
  }

  @Test
  fun matchesContactWithInvisibleUnicodeMarksAndGroupSender() {
    val msgWithRtlMarks =
      IncomingWhatsAppMessage(
        packageName = "com.whatsapp",
        isBusiness = false,
        isGroup = true,
        chatTitle = "\u2068Family\u00A0Urgent\u2069",
        senderName = "\u200EMom\u200F",
        messageBody = "Please call",
        timestampMs = 4000L,
        notificationKey = "k4",
      )

    val momContactRule =
      WatchRuleEntity(
        id = 4L,
        displayName = "Mom",
        targetType = RuleTargetType.CONTACT,
        matchMode = MatchMode.EXACT,
      )
    val familyGroupRule =
      WatchRuleEntity(
        id = 5L,
        displayName = "Family Urgent",
        targetType = RuleTargetType.GROUP,
        matchMode = MatchMode.EXACT,
      )

    assertNotNull(RuleMatcher.findMatch(msgWithRtlMarks, listOf(momContactRule)))
    assertNotNull(RuleMatcher.findMatch(msgWithRtlMarks, listOf(familyGroupRule)))
  }

  @Test
  fun matchesFormattedPhoneNumbersTildePrefixAndPunctuation() {
    val phoneMsg =
      IncomingWhatsAppMessage(
        packageName = "com.whatsapp",
        isBusiness = false,
        isGroup = false,
        chatTitle = "+91 98765 43210",
        senderName = "+91 98765 43210",
        messageBody = "Arrived",
        timestampMs = 5000L,
        notificationKey = "k5",
      )
    val phoneRule =
      WatchRuleEntity(
        id = 6L,
        displayName = "9876543210",
        targetType = RuleTargetType.CONTACT,
        matchMode = MatchMode.EXACT,
      )
    assertNotNull(RuleMatcher.findMatch(phoneMsg, listOf(phoneRule)))

    val tildeMsg =
      IncomingWhatsAppMessage(
        packageName = "com.whatsapp",
        isBusiness = false,
        isGroup = true,
        chatTitle = "Team Chat",
        senderName = "~José.Silva",
        messageBody = "Check this",
        timestampMs = 6000L,
        notificationKey = "k6",
      )
    val joseRule =
      WatchRuleEntity(
        id = 7L,
        displayName = "Jose Silva",
        targetType = RuleTargetType.CONTACT,
        matchMode = MatchMode.CONTAINS,
      )
    assertNotNull(RuleMatcher.findMatch(tildeMsg, listOf(joseRule)))
  }
}
