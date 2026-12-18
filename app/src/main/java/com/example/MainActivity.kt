package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.service.ActiveAlertSession
import com.example.ui.MainUiState
import com.example.ui.PingGuardViewModel
import com.example.ui.screens.MonitorScreen
import com.example.ui.screens.PinLockScreen
import com.example.ui.screens.RulesScreen
import com.example.ui.screens.SecurityVaultScreen
import com.example.ui.screens.VoiceAndLogsScreen
import com.example.ui.theme.PingGuardTheme
import com.example.ui.theme.SirenCrimson
import com.example.util.SystemStatusHelper

object PingGuardRoutes {
  const val MONITOR = "monitor"
  const val RULES = "rules"
  const val AUDIO = "audio"
  const val SECURITY = "security"
}

private data class NavTab(
  val route: String,
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
)

private val NAV_TABS =
  listOf(
    NavTab(
      route = PingGuardRoutes.MONITOR,
      label = "Monitor",
      selectedIcon = Icons.Filled.Shield,
      unselectedIcon = Icons.Outlined.Shield,
    ),
    NavTab(
      route = PingGuardRoutes.RULES,
      label = "Contacts",
      selectedIcon = Icons.Filled.Groups,
      unselectedIcon = Icons.Outlined.Groups,
    ),
    NavTab(
      route = PingGuardRoutes.AUDIO,
      label = "Voice",
      selectedIcon = Icons.Filled.RecordVoiceOver,
      unselectedIcon = Icons.Outlined.RecordVoiceOver,
    ),
    NavTab(
      route = PingGuardRoutes.SECURITY,
      label = "Security",
      selectedIcon = Icons.Filled.Security,
      unselectedIcon = Icons.Outlined.Security,
    ),
  )

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
    )
    setContent {
      PingGuardTheme {
        val viewModel: PingGuardViewModel = viewModel()
        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
        val pinError by viewModel.pinError.collectAsStateWithLifecycle()

        // Dynamically enforce FLAG_SECURE screen-capture protection
        LaunchedEffect(uiState.settings.flagSecureEnabled) {
          if (uiState.settings.flagSecureEnabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
          } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
          }
        }

        // Refresh listener/battery/permission state whenever activity resumes
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner) {
          val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
              viewModel.refreshSystemStatus()
            }
          }
          lifecycleOwner.lifecycle.addObserver(observer)
          onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        if (!uiState.isPinUnlocked) {
          Surface(modifier = Modifier.fillMaxSize()) {
            PinLockScreen(
              pinError = pinError,
              onSubmitPin = viewModel::verifyAndUnlockPin,
              onDeviceCredentialUnlocked = viewModel::unlockViaDeviceCredential,
            )
          }
        } else {
          PingGuardMainShell(state = uiState, viewModel = viewModel)
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PingGuardMainShell(
  state: MainUiState,
  viewModel: PingGuardViewModel,
) {
  val context = LocalContext.current
  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = backStackEntry?.destination?.route ?: PingGuardRoutes.MONITOR

  val postNotificationLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
      viewModel.refreshSystemStatus()
    }

  val navigateToTab: (String) -> Unit = { route ->
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 600.dp

    Row(modifier = Modifier.fillMaxSize()) {
      if (useRail) {
        NavigationRail(
          containerColor = MaterialTheme.colorScheme.surface,
          windowInsets = WindowInsets.safeDrawing,
        ) {
          NAV_TABS.forEach { tab ->
            val selected = currentRoute == tab.route
            NavigationRailItem(
              selected = selected,
              onClick = { navigateToTab(tab.route) },
              icon = {
                Icon(
                  imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                  contentDescription = tab.label,
                )
              },
              label = { Text(tab.label) },
              modifier = Modifier.testTag("nav_${tab.route}"),
            )
          }
        }
      }

      Scaffold(
        modifier = Modifier.weight(1f),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
          TopAppBar(
            title = {
              Column {
                Text(
                  text = "WhatsUp Notifier",
                  style = MaterialTheme.typography.titleLarge,
                  color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                  text = "Offline WhatsApp Priority Sentinel",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
            },
            colors =
              TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
              ),
          )
        },
        bottomBar = {
          if (!useRail) {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
              NAV_TABS.forEach { tab ->
                val selected = currentRoute == tab.route
                NavigationBarItem(
                  selected = selected,
                  onClick = { navigateToTab(tab.route) },
                  icon = {
                    Icon(
                      imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                      contentDescription = tab.label,
                    )
                  },
                  label = { Text(tab.label) },
                  modifier = Modifier.testTag("nav_${tab.route}"),
                )
              }
            }
          }
        },
      ) { innerPadding ->
        Column(
          modifier = Modifier.fillMaxSize().padding(innerPadding),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          // Live Active Alert Banner so user can always Turn Off from inside the app
          AnimatedVisibility(visible = state.activeAlert != null) {
            state.activeAlert?.let { active ->
              ActiveAlarmBanner(
                session = active,
                onTurnOff = viewModel::stopActiveAlert,
              )
            }
          }

          NavHost(
            navController = navController,
            startDestination = PingGuardRoutes.MONITOR,
            modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
          ) {
            composable(PingGuardRoutes.MONITOR) {
              MonitorScreen(
                state = state,
                onToggleMonitoring = viewModel::toggleMonitoring,
                onOpenAccessibilitySettings = {
                  SystemStatusHelper.openAccessibilitySettings(context)
                },
                onOpenNotificationAccess = {
                  SystemStatusHelper.openNotificationListenerSettings(context)
                },
                onRequestPostNotifications = {
                  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    postNotificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                  } else {
                    SystemStatusHelper.openAppDetailsSettings(context)
                  }
                },
                onOpenFullScreenIntentSettings = {
                  SystemStatusHelper.openFullScreenIntentSettings(context)
                },
                onOpenBatterySettings = {
                  SystemStatusHelper.openBatteryOptimizationSettings(context)
                },
                onTestAlert = viewModel::triggerTestAlert,
                onQuickWatchObserved = viewModel::quickWatchObserved,
                onNavigateToRules = { navigateToTab(PingGuardRoutes.RULES) },
                onNavigateToSecurity = { navigateToTab(PingGuardRoutes.SECURITY) },
              )
            }

            composable(PingGuardRoutes.RULES) {
              RulesScreen(
                state = state,
                onAddRules = viewModel::addRule,
                onUpdateRule = viewModel::updateRule,
                onToggleRule = viewModel::setRuleEnabled,
                onDeleteRule = viewModel::deleteRule,
                onTestRule = viewModel::triggerTestForRule,
                onScanWhatsApp = viewModel::scanWhatsAppChats,
              )
            }

            composable(PingGuardRoutes.AUDIO) {
              VoiceAndLogsScreen(
                state = state,
                onUpdateSettings = viewModel::updateSettings,
                onPreviewVoice = viewModel::previewVoiceSettings,
                onClearHistory = viewModel::clearHistory,
              )
            }

            composable(PingGuardRoutes.SECURITY) {
              SecurityVaultScreen(
                state = state,
                onUpdateSettings = viewModel::updateSettings,
                onSetPin = viewModel::setPinLock,
                onDisablePin = viewModel::disablePinLock,
                onClearDiscovered = viewModel::clearDiscoveredChats,
                onWipeAllData = viewModel::wipeAllData,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ActiveAlarmBanner(
  session: ActiveAlertSession,
  onTurnOff: () -> Unit,
) {
  Surface(
    color = SirenCrimson,
    contentColor = Color.White,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    shape = RoundedCornerShape(16.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(Icons.Default.NotificationsActive, contentDescription = null)
        Column {
          Text(
            text = "ALERT ACTIVE: ${session.alert.chatTitle}",
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
          )
          Text(
            text =
              if (session.isTtsSpeaking) "Speaking aloud until turned off"
              else "Alarm sounding until turned off",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.9f),
          )
        }
      }
      Spacer(Modifier.width(8.dp))
      Button(
        onClick = onTurnOff,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = Color.White,
            contentColor = SirenCrimson,
          ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.testTag("banner_turn_off_alarm"),
      ) {
        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text("Turn Off")
      }
    }
  }
}
