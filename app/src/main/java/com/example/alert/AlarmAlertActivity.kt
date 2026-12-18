package com.example.alert

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.PingGuardApp
import com.example.domain.AlertMode
import com.example.domain.RuleTargetType
import com.example.service.ActiveAlertBus
import com.example.service.ActiveAlertSession
import com.example.service.AlertForegroundService
import com.example.ui.theme.PingGuardTheme
import com.example.ui.theme.PureBlack
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SirenCrimson
import com.example.ui.theme.SoftMintSurface
import com.example.ui.theme.WhatsUpGreen
import kotlinx.coroutines.launch

class AlarmAlertActivity : ComponentActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle =
        androidx.activity.SystemBarStyle.light(
          android.graphics.Color.TRANSPARENT,
          android.graphics.Color.TRANSPARENT,
        ),
      navigationBarStyle =
        androidx.activity.SystemBarStyle.light(
          android.graphics.Color.TRANSPARENT,
          android.graphics.Color.TRANSPARENT,
        ),
    )
    configureLockScreenWindow()

    lifecycleScope.launch {
      val settings = (application as PingGuardApp).repository.getSettingsSnapshot()
      if (settings.flagSecureEnabled) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
      }
    }

    setContent {
      PingGuardTheme(darkTheme = false) {
        val session by ActiveAlertBus.activeSession.collectAsStateWithLifecycle()

        LaunchedEffect(session) {
          if (session == null) {
            finish()
          }
        }

        session?.let { active ->
          LockScreenAlarmView(
            session = active,
            onTurnOffAll = {
              AlertForegroundService.stopAlert(this)
              finish()
            },
            onToggleAlarmMute = { AlertForegroundService.toggleAlarmMute(this) },
            onToggleTtsMute = { AlertForegroundService.toggleTtsMute(this) },
          )
        }
      }
    }
  }

  private fun configureLockScreenWindow() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
      setShowWhenLocked(true)
      setTurnScreenOn(true)
      val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
      // Keep screen interactive over lock screen without forcing unlock just to silence the alarm
      if (km.isKeyguardLocked) {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      }
    } else {
      @Suppress("DEPRECATION")
      window.addFlags(
        WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
          WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
          WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
      )
    }
  }
}

@Composable
private fun LockScreenAlarmView(
  session: ActiveAlertSession,
  onTurnOffAll: () -> Unit,
  onToggleAlarmMute: () -> Unit,
  onToggleTtsMute: () -> Unit,
) {
  val alert = session.alert
  val infiniteTransition = rememberInfiniteTransition(label = "alarm_pulse")
  val pulseProgress by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1600, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "ring_expand",
    )

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(
          Brush.verticalGradient(
            colors = listOf(PureWhite, SoftMintSurface, PureWhite)
          )
        )
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(horizontal = 24.dp, vertical = 20.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .widthIn(max = 520.dp)
          .verticalScroll(rememberScrollState()),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
      // Security & Mode pill
      Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(50),
        border = androidx.compose.foundation.BorderStroke(1.dp, WhatsUpGreen.copy(alpha = 0.55f)),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Default.Lock,
            contentDescription = null,
            tint = WhatsUpGreen,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text =
              if (session.isTestAlert) {
                "TEST PRIORITY ALERT • OFFLINE"
              } else {
                "WHATSUP NOTIFIER • LOCK SCREEN ALARM"
              },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
      }

      // Pulsing Radar Emblem
      Box(modifier = Modifier.size(144.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
          val maxRadius = size.minDimension / 2f
          for (i in 0..2) {
            val phase = (pulseProgress + i / 3f) % 1f
            val radius = maxRadius * (0.35f + 0.65f * phase)
            val alpha = (1f - phase) * 0.55f
            drawCircle(
              color = WhatsUpGreen.copy(alpha = alpha),
              radius = radius,
              style = Stroke(width = 3.dp.toPx()),
            )
          }
        }
        Box(
          modifier =
            Modifier.size(82.dp)
              .clip(CircleShape)
              .background(WhatsUpGreen),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector =
              if (alert.targetType == RuleTargetType.GROUP) {
                Icons.Default.Groups
              } else {
                Icons.Default.Person
              },
            contentDescription = "Priority sender icon",
            tint = PureWhite,
            modifier = Modifier.size(40.dp),
          )
        }
      }

      // Sender / Group Heading
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
          text =
            if (alert.targetType == RuleTargetType.GROUP) {
              "WHATSAPP GROUP${if (alert.isBusiness) " BUSINESS" else ""}"
            } else {
              "WHATSAPP CONTACT${if (alert.isBusiness) " BUSINESS" else ""}"
            },
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Text(
          text =
            if (alert.targetType == RuleTargetType.GROUP) alert.chatTitle else alert.senderName,
          style = MaterialTheme.typography.displaySmall,
          color = PureBlack,
          textAlign = TextAlign.Center,
        )
        if (
          alert.targetType == RuleTargetType.GROUP &&
            alert.senderName.isNotBlank() &&
            !alert.senderName.equals(alert.chatTitle, ignoreCase = true)
        ) {
          Spacer(Modifier.height(4.dp))
          Text(
            text = "Sent by ${alert.senderName}",
            style = MaterialTheme.typography.titleMedium,
            color = WhatsUpGreen,
          )
        }
      }

      // Message Preview Card
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border =
          androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
          ),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Default.RecordVoiceOver,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text =
                when {
                  alert.alertMode == AlertMode.ALARM_ONLY -> "Alarm Sounding Until Turned Off"
                  session.isTtsMuted -> "Voice Paused"
                  session.repeatCount > 0 ->
                    "Reading Aloud • Repeat #${session.repeatCount}"
                  else -> "Preparing Speech..."
                },
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
          }

          Text(
            text =
              if (alert.readMessageBody && alert.messageBody.isNotBlank()) {
                "\"${alert.messageBody}\""
              } else {
                "Message preview hidden by Privacy Mode. Only sender identity is announced."
              },
            style = MaterialTheme.typography.bodyLarge,
            color = PureBlack,
          )
        }
      }

      // Individual mute toggles when applicable
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (alert.alertMode != AlertMode.TTS_ONLY) {
          OutlinedButton(
            onClick = onToggleAlarmMute,
            modifier =
              Modifier.weight(1f).height(52.dp).testTag("lock_toggle_alarm_mute"),
            shape = RoundedCornerShape(14.dp),
          ) {
            Icon(
              imageVector =
                if (session.isAlarmMuted) Icons.Default.NotificationsActive
                else Icons.Default.NotificationsOff,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(if (session.isAlarmMuted) "Unmute Alarm" else "Mute Alarm")
          }
        }
        if (alert.alertMode != AlertMode.ALARM_ONLY) {
          OutlinedButton(
            onClick = onToggleTtsMute,
            modifier =
              Modifier.weight(1f).height(52.dp).testTag("lock_toggle_tts_mute"),
            shape = RoundedCornerShape(14.dp),
          ) {
            Icon(
              imageVector =
                if (session.isTtsMuted) Icons.AutoMirrored.Filled.VolumeUp
                else Icons.AutoMirrored.Filled.VolumeOff,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(if (session.isTtsMuted) "Resume Voice" else "Stop Speaking")
          }
        }
      }

      // Primary giant Turn Off button
      Button(
        onClick = onTurnOffAll,
        modifier =
          Modifier.fillMaxWidth()
            .height(68.dp)
            .testTag("lock_turn_off_alarm_button")
            .semantics { contentDescription = "Turn off alarm and stop reading aloud" },
        colors =
          ButtonDefaults.buttonColors(
            containerColor = SirenCrimson,
            contentColor = Color.White,
          ),
        shape = RoundedCornerShape(18.dp),
      ) {
        Icon(
          imageVector = Icons.Default.Stop,
          contentDescription = null,
          modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
          text = "TURN OFF ALARM",
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        )
      }
    }
  }
}
