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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.core.DeviceTelemetryReader
import com.example.core.PanelController
import com.example.core.PanelFeature
import com.example.core.PanelLiveState
import com.example.core.PulseNotificationHelper
import com.example.core.SystemShortcuts
import com.example.overlay.FloatingPanelService
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.JjGold
import com.example.ui.theme.JjGoldGlow
import com.example.ui.theme.JjGreen
import com.example.ui.theme.JjGreenSoft
import com.example.ui.theme.JjObsidian
import com.example.ui.theme.JjOrange
import com.example.ui.theme.JjOutline
import com.example.ui.theme.JjRed
import com.example.ui.theme.JjRedSoft
import com.example.ui.theme.JjSurface
import com.example.ui.theme.JjSurfaceElevated
import com.example.ui.theme.JjTextPrimary
import com.example.ui.theme.JjTextSecondary
import com.example.ui.theme.PulseHudTheme
import kotlinx.coroutines.delay
import java.util.Locale

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        PanelController.initialize(this)
        PulseNotificationHelper.ensureChannels(this)

        setContent {
            val state by PanelController.state.collectAsStateWithLifecycle()
            val lifecycleOwner = LocalLifecycleOwner.current
            var showOverlayPrompt by remember { mutableStateOf(!SystemShortcuts.canDrawOverlays(this)) }

            val notificationLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                PanelController.refresh(this@MainActivity)
                if (granted) {
                    PanelController.pushStatusMessage(
                        this@MainActivity,
                        "Alertas ativada com sucesso",
                        isPositive = true,
                        sendNotification = true
                    )
                }
            }

            // Re-check overlay, DND, and notification permissions every time user returns to app
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        PanelController.refresh(this@MainActivity)
                        val granted = SystemShortcuts.canDrawOverlays(this@MainActivity)
                        if (granted && showOverlayPrompt) {
                            showOverlayPrompt = false
                            PanelController.pushStatusMessage(
                                this@MainActivity,
                                "Permissão de sobreposição ativada com sucesso",
                                isPositive = true,
                                sendNotification = true
                            )
                        }
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            // Live hardware telemetry polling while app is open
            LaunchedEffect(Unit) {
                while (true) {
                    delay(3000L)
                    PanelController.refresh(this@MainActivity)
                }
            }

            // Real FLAG_KEEP_SCREEN_ON linked to Otimização Turbo
            LaunchedEffect(state.turboEnabled) {
                if (state.turboEnabled) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            // Real OS refresh-rate request linked to 60 FPS / 120 FPS checkboxes
            LaunchedEffect(state.preferredRefreshHz) {
                val modeId = DeviceTelemetryReader.findPreferredDisplayModeId(
                    this@MainActivity,
                    state.preferredRefreshHz
                )
                if (modeId != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    val params = window.attributes
                    if (params.preferredDisplayModeId != modeId) {
                        params.preferredDisplayModeId = modeId
                        window.attributes = params
                    }
                }
                PanelController.refresh(this@MainActivity)
            }

            PulseHudTheme {
                JjMainScreen(
                    state = state,
                    showOverlayPrompt = showOverlayPrompt,
                    onDismissOverlayPrompt = { showOverlayPrompt = false },
                    onOpenOverlayPrompt = { showOverlayPrompt = true },
                    onGrantOverlay = {
                        SystemShortcuts.openOverlayPermission(this@MainActivity)
                    },
                    onRequestNotifications = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !PulseNotificationHelper.hasNotificationPermission(this@MainActivity)
                        ) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            SystemShortcuts.openNotificationSettings(this@MainActivity)
                        }
                    },
                    onOpenDndSettings = {
                        SystemShortcuts.openDndPolicySettings(this@MainActivity)
                    },
                    onPowerClick = {
                        if (!SystemShortcuts.canDrawOverlays(this@MainActivity)) {
                            showOverlayPrompt = true
                            return@JjMainScreen
                        }
                        if (state.isOverlayRunning) {
                            FloatingPanelService.stop(this@MainActivity)
                            PanelController.pushStatusMessage(
                                this@MainActivity,
                                "Painel flutuante desativada com sucesso",
                                isPositive = false,
                                sendNotification = true
                            )
                        } else {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !PulseNotificationHelper.hasNotificationPermission(this@MainActivity)
                            ) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            FloatingPanelService.start(this@MainActivity, expandOnStart = false)
                            PanelController.pushStatusMessage(
                                this@MainActivity,
                                "Painel flutuante ativada com sucesso",
                                isPositive = true,
                                sendNotification = true
                            )
                        }
                    },
                    onOpenExpandedOverlay = {
                        if (!SystemShortcuts.canDrawOverlays(this@MainActivity)) {
                            showOverlayPrompt = true
                        } else {
                            FloatingPanelService.start(this@MainActivity, expandOnStart = true)
                        }
                    },
                    onToggleFeature = { feature ->
                        PanelController.toggleFeature(this@MainActivity, feature)
                    }
                )
            }
        }
    }
}

@Composable
private fun JjMainScreen(
    state: PanelLiveState,
    showOverlayPrompt: Boolean,
    onDismissOverlayPrompt: () -> Unit,
    onOpenOverlayPrompt: () -> Unit,
    onGrantOverlay: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenDndSettings: () -> Unit,
    onPowerClick: () -> Unit,
    onOpenExpandedOverlay: () -> Unit,
    onToggleFeature: (PanelFeature) -> Unit
) {
    val context = LocalContext.current
    val infiniteTransition = rememberInfiniteTransition(label = "jj_glow")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(1700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.55f,
        animationSpec = infiniteRepeatable(
            animation = tween(1700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_alpha"
    )

    val powerAccent by animateColorAsState(
        targetValue = if (state.isOverlayRunning) JjGreen else JjGold,
        animationSpec = tween(260),
        label = "power_accent"
    )

    val previewLogo = if (LocalInspectionMode.current) painterResource(R.drawable.jj_logo) else null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        if (state.isOverlayRunning) JjGreen.copy(alpha = 0.14f) else JjOrange.copy(alpha = 0.18f),
                        JjObsidian,
                        Color(0xFF040407)
                    ),
                    radius = 900f
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .widthIn(max = 520.dp)
                .align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Futuristic Header with JJ Emblem
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, JjGold, CircleShape)
                    ) {
                        AsyncImage(
                            model = R.drawable.jj_logo,
                            contentDescription = stringResource(R.string.cd_jj_logo),
                            placeholder = previewLogo,
                            error = previewLogo,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.app_name).uppercase(),
                            style = MaterialTheme.typography.titleLarge,
                            color = JjGoldGlow,
                            letterSpacing = 1.4.sp
                        )
                        Text(
                            text = stringResource(R.string.brand_subtitle),
                            style = MaterialTheme.typography.labelSmall,
                            color = JjTextSecondary
                        )
                    }
                }

                // Live status badge
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (state.isOverlayRunning) JjGreenSoft else JjSurfaceElevated)
                        .border(
                            1.dp,
                            if (state.isOverlayRunning) JjGreen else JjOutline,
                            RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (state.isOverlayRunning) JjGreen else JjGold)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (state.isOverlayRunning) "ATIVO" else "OFF",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.isOverlayRunning) JjGreen else JjGold
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Real permission status pills (Overlay, DND, Notifications)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PermissionChip(
                    label = "Sobreposição",
                    granted = state.hasOverlayPermission,
                    icon = Icons.Rounded.Layers,
                    onClick = onOpenOverlayPrompt,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("perm_chip_overlay")
                )
                PermissionChip(
                    label = stringResource(R.string.perm_dnd_label),
                    granted = state.hasDndPermission,
                    icon = Icons.Rounded.NotificationsOff,
                    onClick = onOpenDndSettings,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("perm_chip_dnd")
                )
                PermissionChip(
                    label = stringResource(R.string.perm_notif_label),
                    granted = state.hasNotificationPermission,
                    icon = Icons.Rounded.NotificationsActive,
                    onClick = onRequestNotifications,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("perm_chip_notif")
                )
            }

            Spacer(modifier = Modifier.height(26.dp))

            // GIANT FUTURISTIC "LIGAR" / "DESLIGAR" BUTTON
            Box(
                modifier = Modifier.size(228.dp),
                contentAlignment = Alignment.Center
            ) {
                // Pulsing outer neon halo
                Box(
                    modifier = Modifier
                        .size(214.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    powerAccent.copy(alpha = glowAlpha),
                                    Color.Transparent
                                )
                            )
                        )
                )

                // Outer orbital ring
                Box(
                    modifier = Modifier
                        .size(198.dp)
                        .clip(CircleShape)
                        .border(
                            width = 1.5.dp,
                            brush = Brush.sweepGradient(
                                listOf(
                                    powerAccent.copy(alpha = 0.2f),
                                    powerAccent,
                                    JjOrange.copy(alpha = 0.7f),
                                    powerAccent.copy(alpha = 0.2f)
                                )
                            ),
                            shape = CircleShape
                        )
                )

                // Giant tappable power core button
                Surface(
                    modifier = Modifier
                        .size(172.dp)
                        .shadow(
                            elevation = 24.dp,
                            shape = CircleShape,
                            ambientColor = powerAccent,
                            spotColor = powerAccent
                        )
                        .clip(CircleShape)
                        .border(
                            width = 2.5.dp,
                            brush = Brush.linearGradient(
                                if (state.isOverlayRunning) {
                                    listOf(JjGreen, Color(0xFF00C2FF))
                                } else {
                                    listOf(JjGoldGlow, JjOrange)
                                }
                            ),
                            shape = CircleShape
                        )
                        .clickable(onClick = onPowerClick)
                        .testTag("giant_power_button"),
                    shape = CircleShape,
                    color = Color.Transparent
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    if (state.isOverlayRunning) {
                                        listOf(Color(0xFF0D2D21), Color(0xFF061610))
                                    } else {
                                        listOf(Color(0xFF28190E), Color(0xFF100C16))
                                    }
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Rounded.PowerSettingsNew,
                                contentDescription = if (state.isOverlayRunning) "Desligar painel" else "Ligar painel",
                                tint = powerAccent,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (state.isOverlayRunning) {
                                    stringResource(R.string.btn_power_off)
                                } else {
                                    stringResource(R.string.btn_power_on)
                                },
                                style = MaterialTheme.typography.headlineSmall,
                                color = if (state.isOverlayRunning) JjGreen else JjGoldGlow,
                                letterSpacing = 2.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (state.isOverlayRunning) "PAINEL NO AR" else "ABRIR JJ",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = JjTextSecondary
                            )
                        }
                    }
                }
            }

            // Optional shortcut when overlay is active
            AnimatedVisibility(visible = state.isOverlayRunning) {
                OutlinedButton(
                    onClick = onOpenExpandedOverlay,
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .height(48.dp)
                        .testTag("open_expanded_overlay_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, JjGreen.copy(alpha = 0.7f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInNew,
                        contentDescription = null,
                        tint = JjGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Expandir painel flutuante",
                        color = JjGreen,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Real confirmation message banner ("ativada com sucesso" / "desativada com sucesso")
            AnimatedVisibility(
                visible = state.lastMessage != null,
                enter = fadeIn(tween(220)),
                exit = fadeOut(tween(180))
            ) {
                val positive = state.lastMessageIsPositive
                val accent = if (positive) JjGreen else JjRed
                val bg = if (positive) JjGreenSoft else JjRedSoft
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(bg)
                        .border(1.dp, accent.copy(alpha = 0.75f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = state.lastMessage.orEmpty(),
                        style = MaterialTheme.typography.titleSmall,
                        color = accent
                    )
                }
            }

            // Live device stats bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MiniHardwareCard(
                    label = "RAM",
                    value = "${state.telemetry.ramUsagePercent}%",
                    sub = "${state.telemetry.ramFreeMb} MB livre",
                    accent = JjGreen,
                    modifier = Modifier.weight(1f)
                )
                MiniHardwareCard(
                    label = "TELA",
                    value = "${state.telemetry.displayRefreshHz} Hz",
                    sub = "Máx ${state.telemetry.maxSupportedHz} Hz",
                    accent = Color(0xFF00E5FF),
                    modifier = Modifier.weight(1f)
                )
                MiniHardwareCard(
                    label = "TEMP",
                    value = "${String.format(Locale.US, "%.1f", state.telemetry.batteryTempC)}°C",
                    sub = "${state.telemetry.batteryPercent}% bat.",
                    accent = JjGold,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Synced futuristic panel card with the 5 checkboxes (✓)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            listOf(JjGold.copy(alpha = 0.7f), JjOutline, JjOrange.copy(alpha = 0.6f))
                        ),
                        shape = RoundedCornerShape(22.dp)
                    ),
                shape = RoundedCornerShape(22.dp),
                color = JjSurface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Funções do Painel",
                                style = MaterialTheme.typography.titleMedium,
                                color = JjGoldGlow
                            )
                            Text(
                                text = "Sincronizado com o botão flutuante JJ",
                                style = MaterialTheme.typography.bodySmall,
                                color = JjTextSecondary
                            )
                        }
                        Text(
                            text = "${state.activeCount}/5",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelMedium,
                            color = JjGreen,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(JjGreenSoft)
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }

                    PanelFeature.entries.forEach { feature ->
                        FeatureCheckboxRow(
                            feature = feature,
                            checked = state.isEnabled(feature),
                            onClick = { onToggleFeature(feature) }
                        )
                    }

                    TextButton(
                        onClick = { SystemShortcuts.openDisplaySettings(context) },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .height(48.dp)
                    ) {
                        Text(
                            text = "Abrir taxa de atualização real do celular",
                            color = JjGold,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        // Overlay Permission Modal shown right on entry if not yet granted
        if (showOverlayPrompt) {
            OverlayPermissionDialog(
                onGrant = onGrantOverlay,
                onDismiss = onDismissOverlayPrompt
            )
        }
    }
}

@Composable
private fun PermissionChip(
    label: String,
    granted: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (granted) JjGreen else JjGold
    Surface(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(
                1.dp,
                accent.copy(alpha = if (granted) 0.65f else 0.45f),
                RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (granted) JjGreenSoft.copy(alpha = 0.7f) else JjSurfaceElevated
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (granted) JjGreen else JjTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MiniHardwareCard(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.border(
            1.dp,
            accent.copy(alpha = 0.35f),
            RoundedCornerShape(14.dp)
        ),
        shape = RoundedCornerShape(14.dp),
        color = JjSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = JjTextSecondary
            )
            Text(
                text = value,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                color = accent,
                maxLines = 1
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = JjTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FeatureCheckboxRow(
    feature: PanelFeature,
    checked: Boolean,
    onClick: () -> Unit
) {
    val borderColor = if (checked) JjGreen else JjOutline
    val bgColor = if (checked) JjGreenSoft.copy(alpha = 0.72f) else JjSurfaceElevated
    val badgeColor = if (checked) JjGreen else JjGold

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("checkbox_row_${feature.key}"),
        shape = RoundedCornerShape(14.dp),
        color = bgColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Square checkbox with crisp ✓ when enabled
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (checked) JjGreen else Color(0xFF1D1A2B))
                    .border(
                        width = 1.6.dp,
                        color = if (checked) JjGreen else JjGold.copy(alpha = 0.75f),
                        shape = RoundedCornerShape(8.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (checked) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Ativado",
                        tint = JjObsidian,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = feature.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = JjTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = feature.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = JjTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = feature.shortBadge,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelSmall,
                color = badgeColor,
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(badgeColor.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun OverlayPermissionDialog(
    onGrant: () -> Unit,
    onDismiss: () -> Unit
) {
    val previewLogo = if (LocalInspectionMode.current) painterResource(R.drawable.jj_logo) else null

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .border(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(listOf(JjGoldGlow, JjOrange)),
                    shape = RoundedCornerShape(26.dp)
                ),
            shape = RoundedCornerShape(26.dp),
            color = JjSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .border(2.dp, JjGold, CircleShape)
                ) {
                    AsyncImage(
                        model = R.drawable.jj_logo,
                        contentDescription = stringResource(R.string.cd_jj_logo),
                        placeholder = previewLogo,
                        error = previewLogo,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = stringResource(R.string.perm_overlay_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = JjGoldGlow,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.perm_overlay_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = JjTextSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(18.dp))

                Button(
                    onClick = onGrant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("grant_overlay_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JjGold,
                        contentColor = JjObsidian
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.perm_overlay_grant),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("skip_overlay_button")
                ) {
                    Text(
                        text = "Agora não",
                        color = JjTextSecondary,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
