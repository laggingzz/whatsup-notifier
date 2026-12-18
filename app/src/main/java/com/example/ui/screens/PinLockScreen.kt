package com.example.ui.screens

import android.app.KeyguardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun PinLockScreen(
  pinError: String?,
  onSubmitPin: (String) -> Unit,
  onDeviceCredentialUnlocked: () -> Unit,
) {
  val context = LocalContext.current
  var pin by remember { mutableStateOf("") }

  val km = remember { context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager }
  val canUseDeviceAuth = remember { km.isDeviceSecure }

  val credentialLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      if (result.resultCode == android.app.Activity.RESULT_OK) {
        onDeviceCredentialUnlocked()
      }
    }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().widthIn(max = 400.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Icon(
        imageVector = Icons.Default.Lock,
        contentDescription = "App locked",
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(56.dp),
      )
      Text("WhatsUp Notifier Locked", style = MaterialTheme.typography.headlineMedium)
      Text(
        text = "Enter your local PIN to view or modify WhatsApp priority alarm rules.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )

      OutlinedTextField(
        value = pin,
        onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) pin = it },
        label = { Text("Enter PIN") },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        singleLine = true,
        isError = pinError != null,
        supportingText = pinError?.let { err -> { Text(err) } },
        modifier = Modifier.fillMaxWidth().testTag("input_unlock_pin"),
      )

      Button(
        onClick = { onSubmitPin(pin) },
        enabled = pin.length >= 4,
        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("btn_unlock_pin"),
        shape = RoundedCornerShape(14.dp),
      ) {
        Text("Unlock")
      }

      if (canUseDeviceAuth) {
        @Suppress("DEPRECATION")
        OutlinedButton(
          onClick = {
            val intent =
              km.createConfirmDeviceCredentialIntent(
                "Unlock WhatsUp Notifier",
                "Verify device screen lock to access priority rules",
              )
            if (intent != null) {
              credentialLauncher.launch(intent)
            }
          },
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_device_unlock"),
          shape = RoundedCornerShape(14.dp),
        ) {
          Icon(Icons.Default.Fingerprint, contentDescription = null)
          Spacer(Modifier.size(8.dp))
          Text("Unlock with Device Biometric / Screen Lock")
        }
      }
    }
  }
}
