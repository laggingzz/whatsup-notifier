package com.example.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import com.example.PingGuardApp
import com.example.R
import com.example.alert.AlarmAlertActivity
import com.example.domain.AlertMode
import com.example.domain.MatchedAlert
import com.example.domain.RuleMatcher
import com.example.domain.RuleTargetType
import com.example.receiver.AlertActionReceiver
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Process-wide engine that executes alarm audio, vibration, Text-to-Speech looping,
 * wake locks, and full-screen lock-screen notifications directly—even if OEM background
 * foreground-service restrictions block startForegroundService().
 */
object PriorityAlertEngine {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val mainHandler = Handler(Looper.getMainLooper())

  private var appContext: Context? = null
  private var wakeLock: PowerManager.WakeLock? = null
  private var mediaPlayer: MediaPlayer? = null
  private var toneGenerator: ToneGenerator? = null
  private var toneLoopJob: Job? = null
  private var vibrator: Vibrator? = null
  private var audioManager: AudioManager? = null
  private var audioFocusRequest: AudioFocusRequest? = null

  private var tts: TextToSpeech? = null
  private var ttsReady = false
  private var ttsFailed = false
  private var pendingSpeechStart = false

  private var loopJob: Job? = null
  private var timeoutJob: Job? = null
  private var ttsWatchdogJob: Job? = null
  private var useMediaStreamFallback = false

  @Volatile var currentAlert: MatchedAlert? = null
    private set

  private var currentHistoryId: Long = 0L
  private var currentIsTest: Boolean = false
  private var alarmMuted = false
  private var ttsMuted = false
  private var repeatCount = 0
  private var startedAtMs = 0L

  private var speechRate = 1.0f
  private var speechPitch = 1.0f
  private var repeatPauseSec = 2
  private var alarmVolumePercent = 95
  private var vibrateEnabled = true
  private var wakeScreenOnLock = true
  private var autoTimeoutMinutes = 0

  fun triggerAlert(context: Context, alert: MatchedAlert, isTest: Boolean = false) {
    val ctx = context.applicationContext
    appContext = ctx
    NotificationChannels.ensureCreated(ctx)
    ensureSystemServices(ctx)

    // Set currentAlert synchronously BEFORE starting AlertForegroundService so onStartCommand
    // never sees null and never risks ForegroundServiceDidNotStartInTimeException.
    currentAlert = alert
    currentIsTest = isTest
    alarmMuted = false
    ttsMuted = false
    repeatCount = 0
    startedAtMs = System.currentTimeMillis()

    scope.launch {
      ensureTtsInitialized(ctx)

      val app = ctx as? PingGuardApp
      val settings = app?.repository?.getSettingsSnapshot()
      if (settings != null) {
        speechRate = settings.ttsSpeechRate
        speechPitch = settings.ttsPitch
        repeatPauseSec = settings.repeatPauseSeconds
        alarmVolumePercent = settings.alarmVolumePercent
        vibrateEnabled = settings.vibrateEnabled
        wakeScreenOnLock = settings.wakeScreenOnLock
        autoTimeoutMinutes = settings.autoTimeoutMinutes
      }

      stopCurrentLoopsOnly()

      currentAlert = alert
      currentIsTest = isTest

      currentHistoryId =
        if (isTest || app == null || settings == null) {
          0L
        } else {
          app.repository.logTriggeredAlert(
            senderOrGroup =
              if (alert.targetType == RuleTargetType.GROUP) alert.chatTitle else alert.senderName,
            targetType = alert.targetType,
            alertMode = alert.alertMode,
            rawPreview = if (alert.readMessageBody) alert.messageBody else "",
            triggeredAt = startedAtMs,
            zeroLogMode = settings.zeroLogMode,
          )
        }

      acquireWakeLock(ctx)
      requestAlarmAudioFocus()
      ensureAudibleAlarmStream()

      val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      runCatching {
        nm.notify(
          AlertForegroundService.ALARM_NOTIFICATION_ID,
          buildActiveAlarmNotification(ctx, alert, isTest),
        )
      }

      // Promote to foreground service when allowed by OS
      AlertForegroundService.attachActiveAlert(ctx)

      if (wakeScreenOnLock) {
        launchLockScreenActivity(ctx)
      }

      publishSessionState()

      if (alert.alertMode != AlertMode.ALARM_ONLY && !ttsReady && !ttsFailed) {
        pendingSpeechStart = true
        if (alert.alertMode == AlertMode.ALARM_AND_TTS) {
          playShortAlarmPulse(ctx, 2200L)
        }
        mainHandler.postDelayed({
          if (pendingSpeechStart && currentAlert != null && !ttsReady) {
            pendingSpeechStart = false
            startContinuousAlarmSound(ctx)
            startContinuousVibration()
          }
        }, 3000L)
      } else {
        startActiveLoop(ctx)
      }

      scheduleOptionalTimeout()
    }
  }

  fun stopAlert(context: Context) {
    val ctx = context.applicationContext
    val dismissedHistoryId = currentHistoryId
    stopCurrentLoopsOnly()
    currentAlert = null
    currentHistoryId = 0L
    currentIsTest = false
    ActiveAlertBus.updateSession(null)
    abandonAudioFocus()
    releaseWakeLock()

    val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    nm.cancel(AlertForegroundService.ALARM_NOTIFICATION_ID)

    AlertForegroundService.notifyAlertStopped(ctx)

    scope.launch {
      val app = ctx as? PingGuardApp ?: return@launch
      if (dismissedHistoryId > 0L) {
        app.repository.markHistoryDismissed(dismissedHistoryId, System.currentTimeMillis())
      }
    }
  }

  fun toggleAlarmMute(context: Context) {
    val ctx = context.applicationContext
    alarmMuted = !alarmMuted
    if (alarmMuted) {
      stopAlarmSound()
      stopVibration()
    } else if (currentAlert?.alertMode == AlertMode.ALARM_ONLY) {
      startContinuousAlarmSound(ctx)
    }
    publishSessionState()
  }

  fun toggleTtsMute(context: Context) {
    val ctx = context.applicationContext
    ttsMuted = !ttsMuted
    if (ttsMuted) {
      tts?.stop()
    } else if (currentAlert != null && currentAlert?.alertMode != AlertMode.ALARM_ONLY) {
      speakCurrentPhrase(ctx)
    }
    publishSessionState()
  }

  fun buildActiveAlarmNotification(
    context: Context,
    alert: MatchedAlert,
    isTest: Boolean,
  ): Notification {
    val fullScreenIntent =
      Intent(context, AlarmAlertActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
      }
    val fullScreenPendingIntent =
      PendingIntent.getActivity(
        context,
        201,
        fullScreenIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val stopIntent =
      Intent(context, AlertActionReceiver::class.java).apply {
        action = AlertActionReceiver.ACTION_STOP
      }
    val stopPendingIntent =
      PendingIntent.getBroadcast(
        context,
        202,
        stopIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val titlePrefix = if (isTest) "[Test] " else ""
    val title =
      if (alert.targetType == RuleTargetType.GROUP) {
        "${titlePrefix}WhatsApp Group: ${alert.chatTitle}"
      } else {
        "${titlePrefix}WhatsApp: ${alert.senderName}"
      }

    val bodyText =
      if (alert.readMessageBody && alert.messageBody.isNotBlank()) {
        alert.messageBody
      } else {
        "Priority alert active • Tap Turn Off to silence"
      }

    return NotificationCompat.Builder(context, NotificationChannels.CHANNEL_ALARM_ID)
      .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
      .setContentTitle(title)
      .setContentText(bodyText)
      .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
      .setPriority(NotificationCompat.PRIORITY_MAX)
      .setCategory(NotificationCompat.CATEGORY_ALARM)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setOngoing(true)
      .setAutoCancel(false)
      .setFullScreenIntent(fullScreenPendingIntent, true)
      .setContentIntent(fullScreenPendingIntent)
      .addAction(
        android.R.drawable.ic_menu_close_clear_cancel,
        context.getString(R.string.turn_off_alarm),
        stopPendingIntent,
      )
      .build()
  }

  private fun ensureSystemServices(ctx: Context) {
    if (audioManager == null) {
      audioManager = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    if (vibrator == null) {
      vibrator =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
          @Suppress("DEPRECATION")
          ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }
  }

  private fun ensureAudibleAlarmStream() {
    val am = audioManager ?: return
    useMediaStreamFallback = false
    runCatching {
      val currentAlarm = am.getStreamVolume(AudioManager.STREAM_ALARM)
      val maxAlarm = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
      if (currentAlarm == 0 && maxAlarm > 0 && alarmVolumePercent > 0) {
        val target = ((maxAlarm * alarmVolumePercent) / 100f).toInt().coerceIn(1, maxAlarm)
        am.setStreamVolume(AudioManager.STREAM_ALARM, target, 0)
      }
      val afterAlarm = am.getStreamVolume(AudioManager.STREAM_ALARM)
      if (afterAlarm == 0) {
        useMediaStreamFallback = true
        val currentMusic = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maxMusic = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (currentMusic == 0 && maxMusic > 0 && alarmVolumePercent > 0) {
          val targetMusic = ((maxMusic * alarmVolumePercent) / 100f).toInt().coerceIn(1, maxMusic)
          am.setStreamVolume(AudioManager.STREAM_MUSIC, targetMusic, 0)
        }
      }
    }
  }

  private fun ensureTtsInitialized(ctx: Context) {
    if (tts != null) return
    tts =
      TextToSpeech(ctx) { status ->
        mainHandler.post {
          if (status == TextToSpeech.SUCCESS) {
            tts?.let { engine ->
              val result = engine.setLanguage(Locale.getDefault())
              if (
                result == TextToSpeech.LANG_MISSING_DATA ||
                  result == TextToSpeech.LANG_NOT_SUPPORTED
              ) {
                engine.setLanguage(Locale.US)
              }
              val usage =
                if (useMediaStreamFallback) AudioAttributes.USAGE_MEDIA
                else AudioAttributes.USAGE_ALARM
              engine.setAudioAttributes(
                AudioAttributes.Builder()
                  .setUsage(usage)
                  .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                  .build()
              )
              engine.setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {
                  override fun onStart(utteranceId: String?) {}

                  override fun onDone(utteranceId: String?) {
                    mainHandler.post {
                      ttsWatchdogJob?.cancel()
                      onTtsUtteranceFinished()
                    }
                  }

                  @Deprecated("Deprecated in Java")
                  override fun onError(utteranceId: String?) {
                    mainHandler.post {
                      ttsWatchdogJob?.cancel()
                      appContext?.let { ctx ->
                        if (!alarmMuted) startContinuousAlarmSound(ctx)
                      }
                      onTtsUtteranceFinished()
                    }
                  }

                  override fun onError(utteranceId: String?, errorCode: Int) {
                    mainHandler.post {
                      ttsWatchdogJob?.cancel()
                      appContext?.let { ctx ->
                        if (!alarmMuted) startContinuousAlarmSound(ctx)
                      }
                      onTtsUtteranceFinished()
                    }
                  }
                }
              )
              ttsReady = true
              ttsFailed = false
              if (pendingSpeechStart && currentAlert != null) {
                pendingSpeechStart = false
                appContext?.let { startActiveLoop(it) }
              }
            }
          } else {
            ttsFailed = true
            if (pendingSpeechStart && currentAlert != null) {
              pendingSpeechStart = false
              appContext?.let { startContinuousAlarmSound(it) }
              startContinuousVibration()
            }
          }
        }
      }
  }

  private fun startActiveLoop(ctx: Context) {
    val alert = currentAlert ?: return
    loopJob?.cancel()
    when (alert.alertMode) {
      AlertMode.ALARM_ONLY -> {
        startContinuousAlarmSound(ctx)
        startContinuousVibration()
      }
      AlertMode.TTS_ONLY -> {
        if (vibrateEnabled) pulseVibration()
        if (ttsReady) {
          speakCurrentPhrase(ctx)
        } else {
          startContinuousAlarmSound(ctx)
        }
      }
      AlertMode.ALARM_AND_TTS -> {
        loopJob =
          scope.launch {
            if (!alarmMuted) {
              playShortAlarmPulse(ctx, 2200L)
              delay(2350L)
            }
            if (currentAlert != null && !ttsMuted && ttsReady) {
              speakCurrentPhrase(ctx)
            } else if (currentAlert != null && !alarmMuted) {
              startContinuousAlarmSound(ctx)
            }
          }
      }
    }
    publishSessionState()
  }

  private fun onTtsUtteranceFinished() {
    val ctx = appContext ?: return
    val alert = currentAlert ?: return
    if (ttsMuted || alert.alertMode == AlertMode.ALARM_ONLY) return
    if (!alert.repeatUntilDismissed) {
      if (alert.alertMode == AlertMode.TTS_ONLY) {
        stopAlert(ctx)
      } else if (!alarmMuted) {
        startContinuousAlarmSound(ctx)
      }
      return
    }

    loopJob?.cancel()
    loopJob =
      scope.launch {
        delay(repeatPauseSec * 1000L)
        if (currentAlert == null || ttsMuted) return@launch
        if (alert.alertMode == AlertMode.ALARM_AND_TTS && !alarmMuted) {
          playShortAlarmPulse(ctx, 1800L)
          delay(1950L)
        } else if (vibrateEnabled) {
          pulseVibration()
        }
        if (currentAlert != null && !ttsMuted) {
          speakCurrentPhrase(ctx)
        }
      }
  }

  private fun speakCurrentPhrase(ctx: Context) {
    val alert = currentAlert ?: return
    if (ttsMuted || !ttsReady) return
    stopAlarmSound()
    repeatCount++
    val phrase = RuleMatcher.buildSpeechPhrase(alert)
    val streamType =
      if (useMediaStreamFallback) AudioManager.STREAM_MUSIC else AudioManager.STREAM_ALARM
    val usage =
      if (useMediaStreamFallback) AudioAttributes.USAGE_MEDIA else AudioAttributes.USAGE_ALARM
    tts?.setAudioAttributes(
      AudioAttributes.Builder()
        .setUsage(usage)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    )
    tts?.setSpeechRate(speechRate)
    tts?.setPitch(speechPitch)
    val params =
      android.os.Bundle().apply {
        putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, streamType)
        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, (alarmVolumePercent / 100f).coerceIn(0.1f, 1f))
      }
    val speakCode =
      tts?.speak(phrase, TextToSpeech.QUEUE_FLUSH, params, UUID.randomUUID().toString())
        ?: TextToSpeech.ERROR
    if (speakCode == TextToSpeech.ERROR) {
      if (!alarmMuted) startContinuousAlarmSound(ctx)
    } else {
      ttsWatchdogJob?.cancel()
      ttsWatchdogJob =
        scope.launch {
          delay(12_000L)
          if (currentAlert != null && !ttsMuted) {
            onTtsUtteranceFinished()
          }
        }
    }
    publishSessionState()
  }

  private fun startContinuousAlarmSound(ctx: Context) {
    if (alarmMuted) return
    stopAlarmSound()
    val player = createAlarmMediaPlayer(ctx, looping = true)
    if (player != null) {
      mediaPlayer = player
      player.start()
    } else {
      startToneGeneratorLoop(durationMs = null)
    }
  }

  private fun playShortAlarmPulse(ctx: Context, durationMs: Long) {
    if (alarmMuted) return
    if (vibrateEnabled) pulseVibration()
    stopAlarmSound()
    val player = createAlarmMediaPlayer(ctx, looping = true)
    if (player != null) {
      mediaPlayer = player
      player.start()
      mainHandler.postDelayed({
        if (mediaPlayer === player) {
          stopAlarmSound()
        }
      }, durationMs)
    } else {
      startToneGeneratorLoop(durationMs = durationMs)
    }
  }

  private fun startToneGeneratorLoop(durationMs: Long?) {
    stopToneGenerator()
    toneLoopJob =
      scope.launch {
        val streamType =
          if (useMediaStreamFallback) AudioManager.STREAM_MUSIC else AudioManager.STREAM_ALARM
        val gen =
          runCatching { ToneGenerator(streamType, alarmVolumePercent) }.getOrNull()
            ?: return@launch
        toneGenerator = gen
        val start = System.currentTimeMillis()
        while (currentAlert != null && !alarmMuted) {
          gen.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 600)
          delay(800L)
          if (durationMs != null && System.currentTimeMillis() - start >= durationMs) break
        }
        stopToneGenerator()
      }
  }

  private fun stopToneGenerator() {
    toneLoopJob?.cancel()
    toneLoopJob = null
    runCatching {
      toneGenerator?.stopTone()
      toneGenerator?.release()
    }
    toneGenerator = null
  }

  private fun createAlarmMediaPlayer(ctx: Context, looping: Boolean): MediaPlayer? {
    val uri: Uri =
      RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        ?: return null
    return try {
      val vol = (alarmVolumePercent / 100f).coerceIn(0.1f, 1.0f)
      val usage =
        if (useMediaStreamFallback) AudioAttributes.USAGE_MEDIA else AudioAttributes.USAGE_ALARM
      MediaPlayer().apply {
        setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(usage)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        )
        setDataSource(ctx, uri)
        isLooping = looping
        setVolume(vol, vol)
        prepare()
      }
    } catch (_: Exception) {
      null
    }
  }

  private fun stopAlarmSound() {
    stopToneGenerator()
    try {
      mediaPlayer?.let { player ->
        if (player.isPlaying) player.stop()
        player.release()
      }
    } catch (_: Exception) {}
    mediaPlayer = null
  }

  private fun startContinuousVibration() {
    if (!vibrateEnabled) return
    val pattern = longArrayOf(0, 500, 300, 500, 300)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
    } else {
      @Suppress("DEPRECATION")
      vibrator?.vibrate(pattern, 0)
    }
  }

  private fun pulseVibration() {
    if (!vibrateEnabled) return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      vibrator?.vibrate(VibrationEffect.createOneShot(450L, VibrationEffect.DEFAULT_AMPLITUDE))
    } else {
      @Suppress("DEPRECATION")
      vibrator?.vibrate(450L)
    }
  }

  private fun stopVibration() {
    vibrator?.cancel()
  }

  private fun scheduleOptionalTimeout() {
    timeoutJob?.cancel()
    if (autoTimeoutMinutes <= 0) return
    timeoutJob =
      scope.launch {
        delay(autoTimeoutMinutes * 60_000L)
        appContext?.let { stopAlert(it) }
      }
  }

  private fun stopCurrentLoopsOnly() {
    loopJob?.cancel()
    timeoutJob?.cancel()
    ttsWatchdogJob?.cancel()
    mainHandler.removeCallbacksAndMessages(null)
    pendingSpeechStart = false
    tts?.stop()
    stopAlarmSound()
    stopVibration()
  }

  private fun publishSessionState() {
    val alert = currentAlert ?: return ActiveAlertBus.updateSession(null)
    ActiveAlertBus.updateSession(
      ActiveAlertSession(
        alert = alert,
        historyId = currentHistoryId,
        isAlarmSounding = !alarmMuted && alert.alertMode != AlertMode.TTS_ONLY,
        isTtsSpeaking = !ttsMuted && alert.alertMode != AlertMode.ALARM_ONLY,
        isTtsMuted = ttsMuted,
        isAlarmMuted = alarmMuted,
        repeatCount = repeatCount,
        startedAtMs = startedAtMs,
        isTestAlert = currentIsTest,
      )
    )
  }

  private fun launchLockScreenActivity(ctx: Context) {
    val launchedViaA11y =
      WhatsAppAccessibilityService.instance?.launchAlarmActivityFromAccessibility() == true
    if (launchedViaA11y) return
    runCatching {
      val alertIntent =
        Intent(ctx, AlarmAlertActivity::class.java).apply {
          addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
              Intent.FLAG_ACTIVITY_CLEAR_TOP or
              Intent.FLAG_ACTIVITY_SINGLE_TOP
          )
        }
      ctx.startActivity(alertIntent)
    }
  }

  private fun acquireWakeLock(ctx: Context) {
    if (wakeLock?.isHeld == true) return
    val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
    wakeLock =
      pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PingGuard::PriorityAlertWakeLock").apply {
        setReferenceCounted(false)
        acquire(30 * 60 * 1000L)
      }
  }

  private fun releaseWakeLock() {
    try {
      if (wakeLock?.isHeld == true) wakeLock?.release()
    } catch (_: Exception) {}
    wakeLock = null
  }

  private fun requestAlarmAudioFocus() {
    val am = audioManager ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val req =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_ALARM)
              .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
              .build()
          )
          .setAcceptsDelayedFocusGain(false)
          .build()
      audioFocusRequest = req
      am.requestAudioFocus(req)
    } else {
      @Suppress("DEPRECATION")
      am.requestAudioFocus(null, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
    }
  }

  private fun abandonAudioFocus() {
    val am = audioManager ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
      audioFocusRequest = null
    } else {
      @Suppress("DEPRECATION")
      am.abandonAudioFocus(null)
    }
  }
}
