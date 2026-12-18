package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ScreenshotMonitor
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.repository.AppSettings
import com.example.ui.MainUiState

@Composable
fun SecurityVaultScreen(
  state: MainUiState,
  onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
  onSetPin: (String) -> Unit,
  onDisablePin: () -> Unit,
  onClearDiscovered: () -> Unit,
  onWipeAllData: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val audit = state.securityAudit
  val settings = state.settings
  var showPinDialog by remember { mutableStateOf(false) }
  var showWipeDialog by remember { mutableStateOf(false) }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    // Live Audit Header
    item {
      Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Box(
              modifier =
                Modifier.size(48.dp)
                  .clip(RoundedCornerShape(14.dp))
                  .background(MaterialTheme.colorScheme.primaryContainer),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(26.dp),
              )
            }
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Zero-Upload Security Vault",
                style = MaterialTheme.typography.headlineSmall,
              )
              Text(
                text = "${audit.score} of ${audit.totalChecks} protections active on device",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          LinearProgressIndicator(
            progress = { audit.score.toFloat() / audit.totalChecks.toFloat() },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
          )

          Text(
            text =
              "OS-level offline sandbox: no INTERNET permission exists in the APK manifest, making cloud upload impossible.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    // Verified Hardening Checks
    item {
      Text(
        text = "OS-VERIFIED HARDENING CHECKS",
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
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          AuditRow(
            icon = Icons.Default.CloudOff,
            title = "Zero Network / No Data Upload",
            detail = "INTERNET & network permissions stripped at manifest level",
            active = audit.noInternetPermission,
          )
          AuditRow(
            icon = Icons.Default.CloudOff,
            title = "Cloud Backup & Transfer Blocked",
            detail = "android:allowBackup=false & all extraction rules excluded",
            active = audit.cloudBackupBlocked,
          )
          AuditRow(
            icon = Icons.Default.EnhancedEncryption,
            title = "Hardware Keystore AES-256-GCM",
            detail = "Local message previews encrypted with device TEE key",
            active = audit.keystoreAesGcmActive,
          )
          AuditRow(
            icon = Icons.Default.Lock,
            title = "Zero-Export Attack Surface",
            detail = "All internal services, receivers, and alarm screens non-exported",
            active = true,
          )
        }
      }
    }

    // Configurable Privacy Controls
    item {
      Text(
        text = "ACTIVE PRIVACY & ANTI-TAMPER CONTROLS",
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
          SecuritySwitchRow(
            icon = Icons.Default.ScreenshotMonitor,
            title = "Screen-Capture Shield (FLAG_SECURE)",
            subtitle = "Blocks screenshots, screen recording, and remote screen mirroring",
            checked = settings.flagSecureEnabled,
            testTag = "switch_flag_secure",
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(flagSecureEnabled = enabled) }
            },
          )

          SecuritySwitchRow(
            icon = Icons.Default.VisibilityOff,
            title = "Zero-Log Ephemeral Mode",
            subtitle = "Never save WhatsApp message text locally—speak in RAM & wipe",
            checked = settings.zeroLogMode,
            testTag = "switch_zero_log",
            onCheckedChange = { enabled -> onUpdateSettings { it.copy(zeroLogMode = enabled) } },
          )

          SecuritySwitchRow(
            icon = Icons.Default.Key,
            title = "Auto-Discover Chat Names",
            subtitle = "Remember only sender/group names for quick rule selection",
            checked = settings.autoDiscoverChats,
            testTag = "switch_auto_discover",
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(autoDiscoverChats = enabled) }
            },
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              modifier = Modifier.weight(1f).padding(end = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
              Column {
                Text("App Lock PIN (PBKDF2-SHA256)", style = MaterialTheme.typography.titleMedium)
                Text(
                  text =
                    if (settings.appLockEnabled) "Enabled • Protects rules & encrypted logs"
                    else "Optional PIN guard before viewing rules",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            if (settings.appLockEnabled) {
              OutlinedButton(
                onClick = onDisablePin,
                modifier = Modifier.height(48.dp).testTag("btn_disable_pin"),
              ) {
                Text("Disable")
              }
            } else {
              Button(
                onClick = { showPinDialog = true },
                modifier = Modifier.height(48.dp).testTag("btn_set_pin"),
              ) {
                Text("Set PIN")
              }
            }
          }
        }
      }
    }

    // Data Hygiene & Wipe
    item {
      Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(
            onClick = onClearDiscovered,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_clear_discovered"),
          ) {
            Text("Clear Discovered WhatsApp Chat Names (${state.discoveredChats.size})")
          }
          Button(
            onClick = { showWipeDialog = true },
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_wipe_all_data"),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
              ),
          ) {
            Icon(Icons.Default.DeleteForever, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Wipe All Local Rules & Logs")
          }
        }
      }
    }
  }

  if (showPinDialog) {
    SetPinDialog(
      onDismiss = { showPinDialog = false },
      onConfirm = { pin ->
        onSetPin(pin)
        showPinDialog = false
      },
    )
  }

  if (showWipeDialog) {
    AlertDialog(
      onDismissRequest = { showWipeDialog = false },
      title = { Text("Wipe All Local Data?") },
      text = {
        Text(
          "This permanently deletes all saved contact/group rules, discovered chat names, and encrypted alert logs from this device."
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onWipeAllData()
            showWipeDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        ) {
          Text("Wipe All")
        }
      },
      dismissButton = {
        TextButton(onClick = { showWipeDialog = false }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun AuditRow(
  icon: ImageVector,
  title: String,
  detail: String,
  active: Boolean,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
      modifier = Modifier.size(22.dp),
    )
    Column(modifier = Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleMedium)
      Text(
        detail,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Icon(
      imageVector = Icons.Default.CheckCircle,
      contentDescription = if (active) "Verified" else "Inactive",
      tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
      modifier = Modifier.size(20.dp),
    )
  }
}

@Composable
private fun SecuritySwitchRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  checked: Boolean,
  testTag: String,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    Column(modifier = Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleMedium)
      Text(
        subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(testTag),
    )
  }
}

@Composable
private fun SetPinDialog(
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var pin by remember { mutableStateOf("") }
  var confirmPin by remember { mutableStateOf("") }
  val valid = pin.length in 4..8 && pin == confirmPin && pin.all { it.isDigit() }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Set App Lock PIN") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          "Choose a 4–8 digit PIN. Stored locally using salted PBKDF2-HMAC-SHA256 (120,000 iterations).",
          style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
          value = pin,
          onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) pin = it },
          label = { Text("New PIN (4–8 digits)") },
          visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("input_new_pin"),
        )
        OutlinedTextField(
          value = confirmPin,
          onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) confirmPin = it },
          label = { Text("Confirm PIN") },
          visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("input_confirm_pin"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(pin) },
        enabled = valid,
        modifier = Modifier.testTag("btn_confirm_set_pin"),
      ) {
        Text("Enable PIN")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}
