package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.repository.AppSettings
import com.example.data.repository.DecryptedAlertHistoryItem
import com.example.domain.AlertMode
import com.example.domain.RuleTargetType
import com.example.ui.MainUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceAndLogsScreen(
  state: MainUiState,
  onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
  onPreviewVoice: () -> Unit,
  onClearHistory: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val settings = state.settings
  val dateFormatter = remember { SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault()) }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    item {
      Text(
        text = "ALARM & TEXT-TO-SPEECH SETTINGS",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    item {
      Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Default Alert Action for New Rules", style = MaterialTheme.typography.titleMedium)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
              AlertMode.entries.forEachIndexed { idx, mode ->
                SegmentedButton(
                  selected = settings.defaultAlertMode == mode,
                  onClick = { onUpdateSettings { it.copy(defaultAlertMode = mode) } },
                  shape = SegmentedButtonDefaults.itemShape(idx, AlertMode.entries.size),
                ) {
                  Text(mode.shortLabel, maxLines = 1)
                }
              }
            }
          }

          // Alarm Volume Slider
          Column {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("Alarm & Speech Volume", style = MaterialTheme.typography.titleMedium)
              Text(
                "${settings.alarmVolumePercent}%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            Slider(
              value = settings.alarmVolumePercent.toFloat(),
              onValueChange = { v ->
                onUpdateSettings { it.copy(alarmVolumePercent = v.roundToInt()) }
              },
              valueRange = 15f..100f,
            )
          }

          // TTS Speech Rate Slider
          Column {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("Read Aloud Speed", style = MaterialTheme.typography.titleMedium)
              Text(
                String.format(Locale.US, "%.1fx", settings.ttsSpeechRate),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            Slider(
              value = settings.ttsSpeechRate,
              onValueChange = { v ->
                val snapped = ((v * 10f).roundToInt() / 10f).coerceIn(0.6f, 1.8f)
                onUpdateSettings { it.copy(ttsSpeechRate = snapped) }
              },
              valueRange = 0.6f..1.8f,
            )
          }

          // Repeat Pause Interval
          Column {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("Pause Between Repeats", style = MaterialTheme.typography.titleMedium)
              Text(
                "${settings.repeatPauseSeconds}s",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            Slider(
              value = settings.repeatPauseSeconds.toFloat(),
              onValueChange = { v ->
                onUpdateSettings { it.copy(repeatPauseSeconds = v.roundToInt().coerceIn(1, 15)) }
              },
              valueRange = 1f..15f,
            )
          }

          OutlinedButton(
            onClick = onPreviewVoice,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_preview_tts_voice"),
            shape = RoundedCornerShape(12.dp),
          ) {
            Icon(Icons.Default.RecordVoiceOver, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Preview Read Aloud Voice")
          }

          SettingsToggleRow(
            title = "Vibrate on Priority Alert",
            subtitle = "Pulse vibration even if device ringer is silent",
            checked = settings.vibrateEnabled,
            onCheckedChange = { checked -> onUpdateSettings { it.copy(vibrateEnabled = checked) } },
          )

          SettingsToggleRow(
            title = "Wake Screen Over Lock Screen",
            subtitle = "Show Turn Off screen automatically when locked",
            checked = settings.wakeScreenOnLock,
            onCheckedChange = { checked -> onUpdateSettings { it.copy(wakeScreenOnLock = checked) } },
          )

          SettingsToggleRow(
            title = "Persistent Background Monitor",
            subtitle = "Silent notification prevents OS from sleeping listener",
            checked = settings.persistentMonitorNotification,
            onCheckedChange = { checked ->
              onUpdateSettings { it.copy(persistentMonitorNotification = checked) }
            },
          )

          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Safety Auto-Timeout", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              listOf(0 to "Never (Until Turned Off)", 2 to "2 min", 5 to "5 min", 10 to "10 min")
                .forEach { (mins, label) ->
                  FilterChip(
                    selected = settings.autoTimeoutMinutes == mins,
                    onClick = { onUpdateSettings { it.copy(autoTimeoutMinutes = mins) } },
                    label = { Text(label) },
                  )
                }
            }
          }
        }
      }
    }

    // Encrypted Local Alert Log
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            Icons.Default.History,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = "ENCRYPTED LOCAL ALERT LOG",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (state.history.isNotEmpty()) {
          OutlinedButton(
            onClick = onClearHistory,
            modifier = Modifier.height(48.dp).testTag("btn_clear_history"),
            contentPadding = PaddingValues(horizontal = 12.dp),
          ) {
            Icon(
              Icons.Default.DeleteSweep,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text("Clear")
          }
        }
      }
    }

    if (state.history.isEmpty()) {
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          shape = RoundedCornerShape(18.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(
              Icons.AutoMirrored.Filled.VolumeUp,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Text(
              text =
                if (settings.zeroLogMode) {
                  "Zero-Log Privacy Mode is ON. Triggered alerts are never saved to history."
                } else {
                  "No alerts triggered yet. Matching WhatsApp messages will be encrypted with AES-256-GCM locally."
                },
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    } else {
      items(state.history, key = { it.id }) { item ->
        HistoryCard(item = item, dateFormatter = dateFormatter)
      }
    }
  }
}

@Composable
private fun SettingsToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(title, style = MaterialTheme.typography.titleMedium)
      Text(
        subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}

@Composable
private fun HistoryCard(
  item: DecryptedAlertHistoryItem,
  dateFormatter: SimpleDateFormat,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    shape = RoundedCornerShape(16.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector =
              if (item.targetType == RuleTargetType.GROUP) Icons.Default.Groups
              else Icons.Default.Person,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
          )
          Text(item.senderOrGroup, style = MaterialTheme.typography.titleMedium)
        }
        Surface(
          color = MaterialTheme.colorScheme.primaryContainer,
          shape = RoundedCornerShape(8.dp),
        ) {
          Text(
            text = item.alertMode.shortLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }
      if (item.messagePreview.isNotBlank()) {
        Text(
          text = item.messagePreview,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      } else {
        Text(
          text = "Message content omitted (Privacy Mode / Zero-Log)",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Text(
        text =
          buildString {
            append(dateFormatter.format(Date(item.triggeredAt)))
            item.dismissedAt?.let {
              append(" • Turned off after ${(it - item.triggeredAt) / 1000}s")
            }
          },
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
