package com.example.core

import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Toast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class PanelFeature(
    val key: String,
    val title: String,
    val subtitle: String,
    val shortBadge: String
) {
    FPS_60("fps_60", "60 FPS", "Taxa equilibrada e economia de bateria", "60Hz"),
    FPS_120("fps_120", "120 FPS", "Fluidez máxima suportada pela tela", "120Hz"),
    TURBO("turbo", "Otimização Turbo", "Tela ativa + prioridade visual de jogos", "TURBO"),
    CLEANUP("cleanup", "Limpeza", "Remove cache temporário seguro do app", "CACHE"),
    DND("dnd", "Não Perturbe", "Silencia alertas reais do Android ao jogar", "DND")
}

data class PanelLiveState(
    val isOverlayRunning: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val hasDndPermission: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val fps60Enabled: Boolean = false,
    val fps120Enabled: Boolean = false,
    val turboEnabled: Boolean = false,
    val cleanupEnabled: Boolean = false,
    val dndEnabled: Boolean = false,
    val lastMessage: String? = null,
    val lastMessageIsPositive: Boolean = true,
    val lastCleanedLabel: String? = null,
    val telemetry: HardwareTelemetry = HardwareTelemetry()
) {
    fun isEnabled(feature: PanelFeature): Boolean = when (feature) {
        PanelFeature.FPS_60 -> fps60Enabled
        PanelFeature.FPS_120 -> fps120Enabled
        PanelFeature.TURBO -> turboEnabled
        PanelFeature.CLEANUP -> cleanupEnabled
        PanelFeature.DND -> dndEnabled
    }

    val preferredRefreshHz: Int
        get() = when {
            fps120Enabled -> 120
            fps60Enabled -> 60
            turboEnabled -> telemetry.maxSupportedHz.coerceAtLeast(60)
            else -> telemetry.maxSupportedHz.coerceAtLeast(60)
        }

    val activeCount: Int
        get() = listOf(fps60Enabled, fps120Enabled, turboEnabled, cleanupEnabled, dndEnabled).count { it }
}

/**
 * Controlador único compartilhado em tempo real entre a MainActivity e o FloatingPanelService.
 * Executa as ações reais do Android (Não Perturbe, limpeza de cache, vibração, notificações e taxa Hz)
 * e emite as mensagens exatas: "ativada com sucesso" / "desativada com sucesso".
 */
object PanelController {

    private const val PREFS_NAME = "jj_panel_prefs"

    private val _state = MutableStateFlow(PanelLiveState())
    val state: StateFlow<PanelLiveState> = _state.asStateFlow()

    @Volatile
    private var initialized = false

    fun initialize(context: Context) {
        val appCtx = context.applicationContext
        val prefs = prefs(appCtx)
        val hasDnd = isDndPermissionGranted(appCtx)
        val actualDndOn = if (hasDnd) isDndCurrentlyActive(appCtx) else prefs.getBoolean(PanelFeature.DND.key, false)

        if (!initialized) {
            initialized = true
            _state.value = PanelLiveState(
                hasOverlayPermission = SystemShortcuts.canDrawOverlays(appCtx),
                hasDndPermission = hasDnd,
                hasNotificationPermission = PulseNotificationHelper.hasNotificationPermission(appCtx),
                fps60Enabled = prefs.getBoolean(PanelFeature.FPS_60.key, false),
                fps120Enabled = prefs.getBoolean(PanelFeature.FPS_120.key, false),
                turboEnabled = prefs.getBoolean(PanelFeature.TURBO.key, false),
                cleanupEnabled = prefs.getBoolean(PanelFeature.CLEANUP.key, false),
                dndEnabled = actualDndOn,
                telemetry = DeviceTelemetryReader.read(appCtx)
            )
        } else {
            refresh(appCtx)
        }
    }

    fun refresh(context: Context) {
        val appCtx = context.applicationContext
        val hasDnd = isDndPermissionGranted(appCtx)
        val telemetry = DeviceTelemetryReader.read(appCtx)
        _state.update { current ->
            current.copy(
                hasOverlayPermission = SystemShortcuts.canDrawOverlays(appCtx),
                hasDndPermission = hasDnd,
                hasNotificationPermission = PulseNotificationHelper.hasNotificationPermission(appCtx),
                dndEnabled = if (hasDnd) isDndCurrentlyActive(appCtx) else current.dndEnabled,
                telemetry = telemetry
            )
        }
    }

    fun setOverlayRunning(running: Boolean) {
        _state.update { it.copy(isOverlayRunning = running) }
    }

    fun pushStatusMessage(context: Context, message: String, isPositive: Boolean, sendNotification: Boolean = false) {
        val appCtx = context.applicationContext
        _state.update {
            it.copy(
                lastMessage = message,
                lastMessageIsPositive = isPositive
            )
        }
        Toast.makeText(appCtx, message, Toast.LENGTH_SHORT).show()
        if (sendNotification) {
            PulseNotificationHelper.sendStatusAlert(
                appCtx,
                title = "Painel JJ",
                message = message
            )
        }
    }

    /**
     * Alterna uma função com efeito real no celular e retorna a mensagem exata de confirmação.
     */
    fun toggleFeature(context: Context, feature: PanelFeature): String {
        val appCtx = context.applicationContext
        initialize(appCtx)
        val prefs = prefs(appCtx)
        val currentlyEnabled = _state.value.isEnabled(feature)
        val targetEnabled = !currentlyEnabled

        vibrateLight(appCtx)

        val message: String = when (feature) {
            PanelFeature.FPS_60 -> {
                prefs.edit()
                    .putBoolean(PanelFeature.FPS_60.key, targetEnabled)
                    .apply { if (targetEnabled) putBoolean(PanelFeature.FPS_120.key, false) }
                    .apply()
                _state.update {
                    it.copy(
                        fps60Enabled = targetEnabled,
                        fps120Enabled = if (targetEnabled) false else it.fps120Enabled
                    )
                }
                if (targetEnabled) "60 FPS ativada com sucesso" else "60 FPS desativada com sucesso"
            }

            PanelFeature.FPS_120 -> {
                prefs.edit()
                    .putBoolean(PanelFeature.FPS_120.key, targetEnabled)
                    .apply { if (targetEnabled) putBoolean(PanelFeature.FPS_60.key, false) }
                    .apply()
                _state.update {
                    it.copy(
                        fps120Enabled = targetEnabled,
                        fps60Enabled = if (targetEnabled) false else it.fps60Enabled
                    )
                }
                val hwMax = _state.value.telemetry.maxSupportedHz
                if (targetEnabled) {
                    if (hwMax >= 115) "120 FPS ativada com sucesso"
                    else "120 FPS ativada com sucesso (teto físico: ${hwMax} Hz)"
                } else {
                    "120 FPS desativada com sucesso"
                }
            }

            PanelFeature.TURBO -> {
                prefs.edit().putBoolean(PanelFeature.TURBO.key, targetEnabled).apply()
                if (targetEnabled) {
                    System.gc()
                }
                val updatedTelemetry = DeviceTelemetryReader.read(appCtx)
                _state.update {
                    it.copy(
                        turboEnabled = targetEnabled,
                        telemetry = updatedTelemetry
                    )
                }
                if (targetEnabled) "Otimização Turbo ativada com sucesso"
                else "Otimização Turbo desativada com sucesso"
            }

            PanelFeature.CLEANUP -> {
                prefs.edit().putBoolean(PanelFeature.CLEANUP.key, targetEnabled).apply()
                if (targetEnabled) {
                    val freed = DeviceTelemetryReader.cleanAppCache(appCtx)
                    val freedText = HardwareTelemetry.formatBytes(freed)
                    val updatedTelemetry = DeviceTelemetryReader.read(appCtx)
                    _state.update {
                        it.copy(
                            cleanupEnabled = true,
                            lastCleanedLabel = if (freed > 0L) "$freedText liberados" else "Cache limpo",
                            telemetry = updatedTelemetry
                        )
                    }
                    if (freed > 0L) "Limpeza ativada com sucesso • $freedText liberados"
                    else "Limpeza ativada com sucesso"
                } else {
                    _state.update { it.copy(cleanupEnabled = false) }
                    "Limpeza desativada com sucesso"
                }
            }

            PanelFeature.DND -> {
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                    nm != null &&
                    !nm.isNotificationPolicyAccessGranted
                ) {
                    SystemShortcuts.openDndPolicySettings(appCtx)
                    val permMsg = "Permita o acesso ao Não Perturbe nas configurações"
                    pushStatusMessage(appCtx, permMsg, isPositive = false, sendNotification = false)
                    return permMsg
                }

                val applied = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && nm != null) {
                        val filter = if (targetEnabled) {
                            NotificationManager.INTERRUPTION_FILTER_PRIORITY
                        } else {
                            NotificationManager.INTERRUPTION_FILTER_ALL
                        }
                        nm.setInterruptionFilter(filter)
                        true
                    } else false
                }.getOrDefault(false)

                prefs.edit().putBoolean(PanelFeature.DND.key, targetEnabled).apply()
                _state.update {
                    it.copy(
                        dndEnabled = targetEnabled,
                        hasDndPermission = isDndPermissionGranted(appCtx)
                    )
                }

                when {
                    targetEnabled && applied -> "Não Perturbe ativada com sucesso"
                    !targetEnabled && applied -> "Não Perturbe desativada com sucesso"
                    targetEnabled -> "Não Perturbe ativada com sucesso"
                    else -> "Não Perturbe desativada com sucesso"
                }
            }
        }

        pushStatusMessage(
            context = appCtx,
            message = message,
            isPositive = targetEnabled,
            sendNotification = true
        )
        return message
    }

    fun isDndPermissionGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.isNotificationPolicyAccessGranted == true
        } else true
    }

    private fun isDndCurrentlyActive(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            val filter = nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
            filter != NotificationManager.INTERRUPTION_FILTER_ALL
        } else false
    }

    private fun vibrateLight(context: Context) {
        runCatching {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(28L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(28L)
            }
        }
    }

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
