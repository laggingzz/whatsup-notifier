package com.example.util

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.service.WhatsAppAccessibilityService

data class ReliabilityStatus(
  val accessibilityEnabled: Boolean,
  val notificationAccessGranted: Boolean,
  val postNotificationsGranted: Boolean,
  val fullScreenIntentAllowed: Boolean,
  val batteryOptimizationIgnored: Boolean,
  val whatsAppInstalled: Boolean,
  val whatsAppBusinessInstalled: Boolean,
) {
  val anyWhatsAppMonitorEnabled: Boolean
    get() = accessibilityEnabled || notificationAccessGranted

  val allCriticalReady: Boolean
    get() =
      anyWhatsAppMonitorEnabled && postNotificationsGranted && fullScreenIntentAllowed
}

object SystemStatusHelper {

  fun inspect(context: Context): ReliabilityStatus {
    val accessibilityEnabled = isAccessibilityServiceEnabled(context)

    val listenerPackages = NotificationManagerCompat.getEnabledListenerPackages(context)
    val notificationAccess = listenerPackages.contains(context.packageName)

    val postNotifications =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      } else {
        true
      }

    val fullScreenAllowed =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.canUseFullScreenIntent()
      } else {
        true
      }

    val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    val batteryIgnored = powerManager.isIgnoringBatteryOptimizations(context.packageName)

    val pm = context.packageManager
    val waInstalled = isPackageInstalled(pm, "com.whatsapp")
    val wabInstalled = isPackageInstalled(pm, "com.whatsapp.w4b")

    return ReliabilityStatus(
      accessibilityEnabled = accessibilityEnabled,
      notificationAccessGranted = notificationAccess,
      postNotificationsGranted = postNotifications,
      fullScreenIntentAllowed = fullScreenAllowed,
      batteryOptimizationIgnored = batteryIgnored,
      whatsAppInstalled = waInstalled,
      whatsAppBusinessInstalled = wabInstalled,
    )
  }

  private fun isAccessibilityServiceEnabled(context: Context): Boolean {
    val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    val expectedComponent = ComponentName(context, WhatsAppAccessibilityService::class.java)
    val enabledList =
      runCatching {
        am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
      }.getOrNull().orEmpty()
    if (enabledList.any { info ->
      val si = info.resolveInfo?.serviceInfo
      si != null && si.packageName == context.packageName && si.name == expectedComponent.className
    }) {
      return true
    }

    val setting =
      runCatching {
        Settings.Secure.getString(
          context.contentResolver,
          Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        )
      }.getOrNull().orEmpty()
    return setting.contains(expectedComponent.flattenToString(), ignoreCase = true) ||
      setting.contains(expectedComponent.flattenToShortString(), ignoreCase = true)
  }

  private fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean {
    return try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
      } else {
        @Suppress("DEPRECATION")
        pm.getPackageInfo(pkg, 0)
      }
      true
    } catch (_: Exception) {
      false
    }
  }

  fun openAccessibilitySettings(context: Context) {
    val intent =
      Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    runCatching { context.startActivity(intent) }
      .onFailure { openAppDetailsSettings(context) }
  }

  fun openNotificationListenerSettings(context: Context) {
    val intent =
      Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    runCatching { context.startActivity(intent) }
  }

  fun openFullScreenIntentSettings(context: Context) {
    val intent =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
          data = Uri.parse("package:${context.packageName}")
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      } else {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
          putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      }
    runCatching { context.startActivity(intent) }
      .onFailure { openAppDetailsSettings(context) }
  }

  fun openBatteryOptimizationSettings(context: Context) {
    val intent =
      Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    runCatching { context.startActivity(intent) }
      .onFailure { openAppDetailsSettings(context) }
  }

  fun openAppDetailsSettings(context: Context) {
    val intent =
      Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.parse("package:${context.packageName}")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    runCatching { context.startActivity(intent) }
  }

  fun openWhatsApp(context: Context): Boolean {
    val pm = context.packageManager
    val launchIntent =
      pm.getLaunchIntentForPackage("com.whatsapp")
        ?: pm.getLaunchIntentForPackage("com.whatsapp.w4b")
        ?: return false
    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching {
      context.startActivity(launchIntent)
      true
    }.getOrDefault(false)
  }
}
