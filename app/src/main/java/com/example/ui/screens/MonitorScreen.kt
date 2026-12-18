package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsPaused
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.AlertMode
import com.example.domain.RuleTargetType
import com.example.ui.MainUiState
import com.example.util.SystemStatusHelper

@Composable
fun MonitorScreen(
  state: MainUiState,
  onToggleMonitoring: (Boolean) -> Unit,
  onOpenAccessibilitySettings: () -> Unit,
  onOpenNotificationAccess: () -> Unit,
  onRequestPostNotifications: () -> Unit,
  onOpenFullScreenIntentSettings: () -> Unit,
  onOpenBatterySettings: () -> Unit,
  onTestAlert: (AlertMode) -> Unit,
  onQuickWatchObserved: (com.example.service.ObservedWhatsAppEvent) -> Unit,
  onNavigateToRules: () -> Unit,
  onNavigateToSecurity: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val enabledRules = state.rules.filter { it.isEnabled }
  val contactCount = enabledRules.count { it.targetType == RuleTargetType.CONTACT }
  val groupCount = enabledRules.count { it.targetType == RuleTargetType.GROUP }
  val isArmed = state.settings.monitoringEnabled && state.reliability.anyWhatsAppMonitorEnabled

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    // Hero Shield Status Card
    item {
      ShieldHeroCard(
        isArmed = isArmed,
        monitoringEnabled = state.settings.monitoringEnabled,
        accessibilityGranted = state.reliability.accessibilityEnabled,
        accessibilityBound = state.accessibilityServiceBound,
        listenerGranted = state.reliability.notificationAccessGranted,
        listenerBound = state.listenerServiceBound,
        contactCount = contactCount,
        groupCount = groupCount,
        auditScore = state.securityAudit.score,
        auditTotal = state.securityAudit.totalChecks,
        onToggleMonitoring = onToggleMonitoring,
        onNavigateToSecurity = onNavigateToSecurity,
      )
    }

    // Prompt if no rules added yet
    item {
      AnimatedVisibility(visible = state.rules.isEmpty()) {
        Card(
          colors =
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
          shape = RoundedCornerShape(18.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Groups,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.size(28.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Choose Contacts & Groups",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
              Text(
                text =
                  "Add the WhatsApp contacts or groups that should trigger an alarm and read aloud.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
              )
            }
            FilledTonalButton(
              onClick = onNavigateToRules,
              modifier = Modifier.testTag("empty_rules_cta"),
            ) {
              Text("Add")
            }
          }
        }
      }
    }

    // Always-visible Live WhatsApp Capture & Rule Match Diagnostic
    item {
      val event = state.lastObservedEvent
      val watchedSummary =
        if (enabledRules.isEmpty()) "None active"
        else enabledRules.take(4).joinToString(", ") { it.displayName } +
          if (enabledRules.size > 4) " +${enabledRules.size - 4} more" else ""

      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border =
          BorderStroke(
            1.dp,
            when {
              event == null -> MaterialTheme.colorScheme.outlineVariant
              event.matched -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
              else -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)
            },
          ),
        shape = RoundedCornerShape(18.dp),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "LIVE WHATSAPP DETECTION",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = "Watching: $watchedSummary",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (event != null) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                imageVector =
                  if (event.matched) Icons.Default.CheckCircle
                  else Icons.Default.NotificationsActive,
                contentDescription = null,
                tint =
                  if (event.matched) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.tertiary,
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text =
                    if (event.isGroup)
                      "Last Group: ${event.chatTitle} (${event.senderName})"
                    else "Last Contact: ${event.senderName}",
                  style = MaterialTheme.typography.titleMedium,
                )
                Text(
                  text = "${event.source} • ${event.matchStatus}",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              if (!event.matched) {
                FilledTonalButton(
                  onClick = { onQuickWatchObserved(event) },
                  modifier = Modifier.height(48.dp).testTag("btn_quick_watch_observed"),
                ) {
                  Text("Add Rule")
                }
              }
            }
          } else {
            Text(
              text =
                "Waiting for a WhatsApp message. When one arrives (or when you open WhatsApp), the exact sender/group name appears here so you can verify why it matched or tap Add Rule.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    // System Reliability & Lock-Screen Checklist
    item {
      Text(
        text = "BACKGROUND & LOCK-SCREEN READINESS",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(20.dp),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          ReadinessRow(
            icon = Icons.Default.Shield,
            title = "Direct WhatsApp Control",
            subtitle =
              if (state.reliability.accessibilityEnabled) {
                if (state.accessibilityServiceBound) {
                  "Taking direct control of WhatsApp chats & screen"
                } else {
                  "Enabled • Connecting to WhatsApp"
                }
              } else {
                "Recommended: reads WhatsApp chats directly, auto-captures contacts/groups, and triggers even if notifications fail"
              },
            granted = state.reliability.accessibilityEnabled,
            actionLabel = if (state.reliability.accessibilityEnabled) "Open" else "Enable",
            testTag = "btn_accessibility_control",
            onAction = onOpenAccessibilitySettings,
          )

          ReadinessRow(
            icon = Icons.Default.NotificationsActive,
            title = "WhatsApp Notification Access",
            subtitle =
              if (state.reliability.notificationAccessGranted) {
                if (state.listenerServiceBound) "Connected & listening offline"
                else "Granted • Service binding"
              } else {
                "Backup listener for lock-screen & background notifications"
              },
            granted = state.reliability.notificationAccessGranted,
            actionLabel = if (state.reliability.notificationAccessGranted) "Open" else "Enable",
            testTag = "btn_notification_access",
            onAction = onOpenNotificationAccess,
          )

          if (!state.reliability.accessibilityEnabled || !state.reliability.notificationAccessGranted) {
            OutlinedButton(
              onClick = { SystemStatusHelper.openAppDetailsSettings(context) },
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_open_app_info"),
              shape = RoundedCornerShape(12.dp),
            ) {
              Text("If Toggle Is Grayed Out: App Info -> Allow Restricted Settings")
            }
          }

          ReadinessRow(
            icon = Icons.Default.NotificationsPaused,
            title = "Alert & Foreground Permission",
            subtitle =
              if (state.reliability.postNotificationsGranted) {
                "Active for background reliability"
              } else {
                "Needed to show persistent monitor & alarm controls"
              },
            granted = state.reliability.postNotificationsGranted,
            actionLabel = "Grant",
            testTag = "btn_post_notifications",
            onAction = onRequestPostNotifications,
          )

          ReadinessRow(
            icon = Icons.Default.LockOpen,
            title = "Screen-Off & Lock-Screen Alert",
            subtitle =
              if (state.reliability.fullScreenIntentAllowed) {
                "Allowed to wake screen over lock screen"
              } else {
                "Allow full-screen alarms when device is locked"
              },
            granted = state.reliability.fullScreenIntentAllowed,
            actionLabel = if (state.reliability.fullScreenIntentAllowed) "Check" else "Allow",
            testTag = "btn_fullscreen_intent",
            onAction = onOpenFullScreenIntentSettings,
          )

          ReadinessRow(
            icon = Icons.Default.BatteryChargingFull,
            title = "Unrestricted Background Battery",
            subtitle =
              if (state.reliability.batteryOptimizationIgnored) {
                "Protected from Android battery sleep"
              } else {
                "Recommended so OS won't pause alerts overnight"
              },
            granted = state.reliability.batteryOptimizationIgnored,
            actionLabel = if (state.reliability.batteryOptimizationIgnored) "View" else "Optimize",
            testTag = "btn_battery_optimization",
            onAction = onOpenBatterySettings,
          )

          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            shape = RoundedCornerShape(12.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(12.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Person,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text =
                    buildString {
                      append("Targets: ")
                      append(if (state.reliability.whatsAppInstalled) "WhatsApp ✓" else "WhatsApp (ready)")
                      append(" • ")
                      append(
                        if (state.reliability.whatsAppBusinessInstalled) "Business ✓"
                        else "Business (ready)"
                      )
                    },
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              if (state.reliability.whatsAppInstalled || state.reliability.whatsAppBusinessInstalled) {
                FilledTonalButton(
                  onClick = { SystemStatusHelper.openWhatsApp(context) },
                  modifier = Modifier.height(48.dp).testTag("btn_monitor_open_whatsapp"),
                ) {
                  Text("Open WhatsApp")
                }
              }
            }
          }
        }
      }
    }

    // Quick Test Console
    item {
      Text(
        text = "VERIFY ALARM & TEXT-TO-SPEECH",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(20.dp),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text(
            text = "Run a live test to verify loud alarm playback, spoken message readout, and lock-screen Turn Off controls.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(
            onClick = { onTestAlert(AlertMode.ALARM_AND_TTS) },
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("btn_test_alarm_tts"),
            shape = RoundedCornerShape(14.dp),
          ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Test Alarm + Read Aloud")
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            OutlinedButton(
              onClick = { onTestAlert(AlertMode.ALARM_ONLY) },
              modifier = Modifier.weight(1f).height(48.dp).testTag("btn_test_alarm_only"),
              shape = RoundedCornerShape(14.dp),
            ) {
              Icon(
                Icons.Default.NotificationsActive,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text("Alarm Only")
            }
            OutlinedButton(
              onClick = { onTestAlert(AlertMode.TTS_ONLY) },
              modifier = Modifier.weight(1f).height(48.dp).testTag("btn_test_tts_only"),
              shape = RoundedCornerShape(14.dp),
            ) {
              Icon(
                Icons.Default.RecordVoiceOver,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text("Read Aloud")
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ShieldHeroCard(
  isArmed: Boolean,
  monitoringEnabled: Boolean,
  accessibilityGranted: Boolean,
  accessibilityBound: Boolean,
  listenerGranted: Boolean,
  listenerBound: Boolean,
  contactCount: Int,
  groupCount: Int,
  auditScore: Int,
  auditTotal: Int,
  onToggleMonitoring: (Boolean) -> Unit,
  onNavigateToSecurity: () -> Unit,
) {
  val primary = MaterialTheme.colorScheme.primary
  val warning = MaterialTheme.colorScheme.tertiary
  val accentColor = if (isArmed) primary else warning

  val infiniteTransition = rememberInfiniteTransition(label = "shield_pulse")
  val pulse by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(2200, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "pulse",
    )

  Card(
    shape = RoundedCornerShape(24.dp),
    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .background(
            Brush.radialGradient(
              colors = listOf(accentColor.copy(alpha = 0.16f), Color.Transparent)
            )
          )
          .padding(18.dp)
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Box(modifier = Modifier.size(56.dp), contentAlignment = Alignment.Center) {
              if (isArmed) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                  val r = (size.minDimension / 2f) * (0.5f + 0.5f * pulse)
                  drawCircle(
                    color = primary.copy(alpha = (1f - pulse) * 0.45f),
                    radius = r,
                    style = Stroke(width = 2.dp.toPx()),
                  )
                }
              }
              Box(
                modifier =
                  Modifier.size(44.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Default.Shield,
                  contentDescription = "Monitor shield status",
                  tint = accentColor,
                  modifier = Modifier.size(24.dp),
                )
              }
            }

            Column {
              Text(
                text =
                  when {
                    !monitoringEnabled -> "Monitor Paused"
                    !accessibilityGranted && !listenerGranted -> "Enable WhatsApp Control"
                    accessibilityBound && listenerBound -> "Dual Shield Armed"
                    accessibilityBound -> "Direct Control Armed"
                    listenerBound -> "Shield Armed"
                    else -> "Ready (Standby)"
                  },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = "$contactCount contacts • $groupCount groups watched",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          Switch(
            checked = monitoringEnabled,
            onCheckedChange = onToggleMonitoring,
            modifier =
              Modifier.testTag("switch_master_monitoring").semantics {
                contentDescription = "Toggle WhatsApp monitoring"
              },
          )
        }

        // Security Guarantee Strip
        Surface(
          onClick = onNavigateToSecurity,
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth().testTag("hero_security_pill"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Default.VerifiedUser,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = "0 BYTES UPLOADED • OFFLINE SANDBOX",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = Icons.Default.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
              )
              Text(
                text = "$auditScore/$auditTotal",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ReadinessRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  granted: Boolean,
  actionLabel: String,
  testTag: String,
  onAction: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Box(
      modifier =
        Modifier.size(40.dp)
          .clip(RoundedCornerShape(12.dp))
          .background(
            if (granted) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.tertiaryContainer
          ),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint =
          if (granted) MaterialTheme.colorScheme.onPrimaryContainer
          else MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = Modifier.size(20.dp),
      )
    }

    Column(modifier = Modifier.weight(1f)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Icon(
          imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Warning,
          contentDescription = if (granted) "Ready" else "Action needed",
          tint =
            if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
          modifier = Modifier.size(16.dp),
        )
      }
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    if (granted) {
      OutlinedButton(
        onClick = onAction,
        modifier = Modifier.height(48.dp).testTag(testTag),
        contentPadding = PaddingValues(horizontal = 12.dp),
        shape = RoundedCornerShape(12.dp),
      ) {
        Text(actionLabel)
      }
    } else {
      Button(
        onClick = onAction,
        modifier = Modifier.height(48.dp).testTag(testTag),
        contentPadding = PaddingValues(horizontal = 14.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.tertiary,
            contentColor = MaterialTheme.colorScheme.onTertiary,
          ),
        shape = RoundedCornerShape(12.dp),
      ) {
        Text(actionLabel)
      }
    }
  }
}
