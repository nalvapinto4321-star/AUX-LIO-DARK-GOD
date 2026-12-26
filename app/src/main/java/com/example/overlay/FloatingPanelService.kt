package com.example.overlay

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.core.DeviceTelemetryReader
import com.example.core.PanelController
import com.example.core.PanelFeature
import com.example.core.PanelLiveState
import com.example.core.PulseNotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

/**
 * Serviço real em primeiro plano que exibe o ícone flutuante JJ sobre outros aplicativos
 * e expande para o painel futurista 2026 com checkboxes (✓) totalmente funcionais.
 */
class FloatingPanelService : Service() {

    private lateinit var windowManager: WindowManager
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateCollectorJob: Job? = null
    private var telemetryLoopJob: Job? = null

    private var bubbleView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var panelView: View? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var isExpanded = false

    // Dynamic UI references inside expanded overlay panel
    private var tvHeaderSubtitle: TextView? = null
    private var tvStatRam: TextView? = null
    private var tvStatHz: TextView? = null
    private var tvStatTemp: TextView? = null
    private var tvMessageBanner: TextView? = null
    private val featureRowMap = mutableMapOf<PanelFeature, FeatureRowViews>()

    private var displayFont: Typeface? = null
    private var monoFont: Typeface? = null

    private data class FeatureRowViews(
        val container: LinearLayout,
        val checkBox: TextView,
        val title: TextView,
        val subtitle: TextView,
        val badge: TextView
    )

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        PanelController.initialize(this)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        displayFont = runCatching { ResourcesCompat.getFont(this, R.font.space_grotesk) }.getOrNull()
        monoFont = runCatching { ResourcesCompat.getFont(this, R.font.jetbrains_mono) }.getOrNull()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            PanelController.setOverlayRunning(false)
            PanelController.pushStatusMessage(
                this,
                "Ative a permissão de sobreposição primeiro",
                isPositive = false
            )
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground()
        PanelController.setOverlayRunning(true)

        if (bubbleView == null) {
            createAndAttachBubble()
        }
        if (panelView == null) {
            createPanelView()
        }

        observePanelState()
        startTelemetryUpdates()

        if (intent?.getBooleanExtra(EXTRA_EXPAND_ON_START, false) == true) {
            expandPanel()
        }

        return START_STICKY
    }

    private fun startAsForeground() {
        val stopIntent = Intent(this, FloatingPanelService::class.java).apply { action = ACTION_STOP }
        val notification = PulseNotificationHelper.buildServiceNotification(
            context = this,
            subtitle = "Toque no ícone JJ flutuante para abrir o painel",
            stopIntent = stopIntent
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                PulseNotificationHelper.SERVICE_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(PulseNotificationHelper.SERVICE_NOTIFICATION_ID, notification)
        }
    }

    private fun overlayWindowType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun createAndAttachBubble() {
        val sizePx = dp(64)
        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(18)
            y = dp(180)
        }

        val imageView = ImageView(this).apply {
            setImageBitmap(createCircularLogoBitmap(dp(60)))
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#CC14111C"))
                setStroke(dp(2), Color.parseColor("#FFFFB020"))
            }
            setPadding(dp(2), dp(2), dp(2), dp(2))
            elevation = dp(10).toFloat()
            contentDescription = "Abrir painel JJ"
        }

        // Smooth drag-or-tap touch handler
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var isDragging = false

        imageView.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > dp(6) || abs(dy) > dp(6)) {
                        isDragging = true
                    }
                    if (isDragging) {
                        params.x = initialX + dx
                        params.y = initialY + dy
                        runCatching { windowManager.updateViewLayout(imageView, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        expandPanel()
                    }
                    true
                }
                else -> false
            }
        }

        bubbleParams = params
        bubbleView = imageView
        runCatching { windowManager.addView(imageView, params) }
    }

    private fun createPanelView() {
        val widthPx = dp(304)
        val params = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#F50D0C16"),
                    Color.parseColor("#F507070D")
                )
            ).apply {
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1.5f), Color.parseColor("#CCFFB020"))
            }
            setPadding(dp(16), dp(14), dp(16), dp(14))
            elevation = dp(18).toFloat()
        }

        // Header: JJ icon + Title + Minimize button (top-right)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val headerLogo = ImageView(this).apply {
            setImageBitmap(createCircularLogoBitmap(dp(40)))
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(1.5f), Color.parseColor("#FFFFB020"))
            }
            setPadding(dp(1.5f), dp(1.5f), dp(1.5f), dp(1.5f))
        }
        header.addView(headerLogo)

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(10)
            }
        }
        val tvTitle = TextView(this).apply {
            text = "PAINEL JJ"
            setTextColor(Color.parseColor("#FFFFD166"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            letterSpacing = 0.06f
        }
        tvHeaderSubtitle = TextView(this).apply {
            text = "2026 • 0/5 ATIVAS"
            setTextColor(Color.parseColor("#FFA7A2B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.create(monoFont, Typeface.NORMAL)
        }
        titleCol.addView(tvTitle)
        titleCol.addView(tvHeaderSubtitle)
        header.addView(titleCol)

        // Minimize button (top-right)
        val btnMinimize = TextView(this).apply {
            text = "—"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#FFFFD166"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FF1D1A2C"))
                setStroke(dp(1), Color.parseColor("#99FFB020"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
            contentDescription = "Minimizar painel"
            setOnClickListener { collapsePanel() }
        }
        header.addView(btnMinimize)
        root.addView(header)

        // Dragging support directly from header
        var initX = 0
        var initY = 0
        var startRawX = 0f
        var startRawY = 0f
        header.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    startRawX = event.rawX
                    startRawY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initX + (event.rawX - startRawX).toInt()
                    params.y = initY + (event.rawY - startRawY).toInt()
                    runCatching { windowManager.updateViewLayout(root, params) }
                    true
                }
                else -> false
            }
        }

        // Live telemetry mini bar
        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
            }
        }
        tvStatRam = createMiniStatChip(statsRow, "RAM --%", "#FF00F08A", endMargin = dp(6))
        tvStatHz = createMiniStatChip(statsRow, "-- Hz", "#FF00E5FF", endMargin = dp(6))
        tvStatTemp = createMiniStatChip(statsRow, "--°C", "#FFFFB020", endMargin = 0)
        root.addView(statsRow)

        // Live confirmation banner ("ativada com sucesso" / "desativada com sucesso")
        tvMessageBanner = TextView(this).apply {
            visibility = View.GONE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(7), dp(10), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
            }
        }
        root.addView(tvMessageBanner)

        // Divider
        root.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#33FFB020"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1)
            ).apply {
                topMargin = dp(10)
                bottomMargin = dp(8)
            }
        })

        // The 5 Checkbox Rows with ✓
        featureRowMap.clear()
        for (feature in PanelFeature.entries) {
            val rowViews = createFeatureRow(feature)
            featureRowMap[feature] = rowViews
            root.addView(rowViews.container)
        }

        // Bottom actions row: Minimize & Stop
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
        }

        val btnMiniFooter = TextView(this).apply {
            text = "MINIMIZAR"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#FFFFD166"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#FF1B1927"))
                setStroke(dp(1), Color.parseColor("#66FFB020"))
            }
            setPadding(0, dp(10), 0, dp(10))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            setOnClickListener { collapsePanel() }
        }

        val btnStop = TextView(this).apply {
            text = "DESLIGAR"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#FFFF5C8A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#FF2A111B"))
                setStroke(dp(1), Color.parseColor("#88FF3366"))
            }
            setPadding(0, dp(10), 0, dp(10))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(6)
            }
            setOnClickListener {
                PanelController.pushStatusMessage(
                    this@FloatingPanelService,
                    "Painel flutuante desligado com sucesso",
                    isPositive = false,
                    sendNotification = true
                )
                stopSelf()
            }
        }

        footer.addView(btnMiniFooter)
        footer.addView(btnStop)
        root.addView(footer)

        panelParams = params
        panelView = root
    }

    private fun createMiniStatChip(parent: LinearLayout, initial: String, colorHex: String, endMargin: Int): TextView {
        val tv = TextView(this).apply {
            text = initial
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor(colorHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.create(monoFont, Typeface.BOLD)
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor("#FF161524"))
                setStroke(dp(1), Color.parseColor("#33FFFFFF"))
            }
            setPadding(dp(4), dp(5), dp(4), dp(5))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = endMargin
            }
        }
        parent.addView(tv)
        return tv
    }

    private fun createFeatureRow(feature: PanelFeature): FeatureRowViews {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(11), dp(9), dp(11), dp(9))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(7)
            }
            isClickable = true
            isFocusable = true
            setOnClickListener {
                PanelController.toggleFeature(this@FloatingPanelService, feature)
            }
        }

        val checkBox = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
        }
        container.addView(checkBox)

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(10)
                marginEnd = dp(8)
            }
        }
        val title = TextView(this).apply {
            text = feature.title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val subtitle = TextView(this).apply {
            text = feature.subtitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTextColor(Color.parseColor("#FFA7A2B8"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        textCol.addView(title)
        textCol.addView(subtitle)
        container.addView(textCol)

        val badge = TextView(this).apply {
            text = feature.shortBadge
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = Typeface.create(monoFont, Typeface.BOLD)
            setPadding(dp(7), dp(3), dp(7), dp(3))
        }
        container.addView(badge)

        return FeatureRowViews(container, checkBox, title, subtitle, badge)
    }

    private fun observePanelState() {
        stateCollectorJob?.cancel()
        stateCollectorJob = serviceScope.launch {
            PanelController.state.collectLatest { state ->
                updatePanelUi(state)
                applyRealWindowFlags(state)
            }
        }
    }

    private fun startTelemetryUpdates() {
        telemetryLoopJob?.cancel()
        telemetryLoopJob = serviceScope.launch {
            while (true) {
                delay(3000L)
                PanelController.refresh(this@FloatingPanelService)
            }
        }
    }

    private fun updatePanelUi(state: PanelLiveState) {
        tvHeaderSubtitle?.text = "2026 • ${state.activeCount}/5 ATIVAS"
        tvStatRam?.text = "RAM ${state.telemetry.ramUsagePercent}%"
        tvStatHz?.text = "${state.telemetry.displayRefreshHz} Hz"
        tvStatTemp?.text = "${String.format(Locale.US, "%.1f", state.telemetry.batteryTempC)}°C"

        val msg = state.lastMessage
        tvMessageBanner?.let { banner ->
            if (msg.isNullOrBlank()) {
                banner.visibility = View.GONE
            } else {
                banner.visibility = View.VISIBLE
                banner.text = msg
                val accent = if (state.lastMessageIsPositive) "#FF00F08A" else "#FFFF5C8A"
                val bg = if (state.lastMessageIsPositive) "#FF0A2A1E" else "#FF2B121C"
                banner.setTextColor(Color.parseColor(accent))
                banner.background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(Color.parseColor(bg))
                    setStroke(dp(1), Color.parseColor(accent))
                }
            }
        }

        for ((feature, row) in featureRowMap) {
            val enabled = state.isEnabled(feature)
            row.container.background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(
                    Color.parseColor(if (enabled) "#FF0C261D" else "#FF151422")
                )
                setStroke(
                    dp(if (enabled) 1.3f else 1f),
                    Color.parseColor(if (enabled) "#FF00F08A" else "#33FFFFFF")
                )
            }
            row.checkBox.text = if (enabled) "✓" else ""
            row.checkBox.setTextColor(Color.parseColor("#FF05130D"))
            row.checkBox.background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(
                    Color.parseColor(if (enabled) "#FF00F08A" else "#FF1E1B2B")
                )
                setStroke(
                    dp(1.5f),
                    Color.parseColor(if (enabled) "#FF00F08A" else "#AAFFB020")
                )
            }
            row.title.setTextColor(
                Color.parseColor(if (enabled) "#FFF6F5FA" else "#FFD3CFE0")
            )
            row.badge.setTextColor(
                Color.parseColor(if (enabled) "#FF00F08A" else "#FFFFB020")
            )
            row.badge.background = GradientDrawable().apply {
                cornerRadius = dp(7).toFloat()
                setColor(
                    Color.parseColor(if (enabled) "#2600F08A" else "#22FFB020")
                )
            }
        }
    }

    private fun applyRealWindowFlags(state: PanelLiveState) {
        val targetView = if (isExpanded) panelView else bubbleView
        val params = if (isExpanded) panelParams else bubbleParams
        if (targetView == null || params == null) return

        val beforeFlags = params.flags
        params.flags = if (state.turboEnabled) {
            params.flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        } else {
            params.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
        }

        val modeId = DeviceTelemetryReader.findPreferredDisplayModeId(this, state.preferredRefreshHz)
        val beforeMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) params.preferredDisplayModeId else 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && modeId != null) {
            params.preferredDisplayModeId = modeId
        }

        val modeChanged = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && beforeMode != params.preferredDisplayModeId
        if (beforeFlags != params.flags || modeChanged) {
            runCatching { windowManager.updateViewLayout(targetView, params) }
        }
    }

    private fun expandPanel() {
        if (isExpanded) return
        val b = bubbleView
        val p = panelView
        val pp = panelParams
        if (b != null) runCatching { windowManager.removeView(b) }
        if (p != null && pp != null) {
            runCatching { windowManager.addView(p, pp) }
            isExpanded = true
            updatePanelUi(PanelController.state.value)
        }
    }

    private fun collapsePanel() {
        if (!isExpanded) return
        val p = panelView
        val b = bubbleView
        val bp = bubbleParams
        if (p != null) runCatching { windowManager.removeView(p) }
        if (b != null && bp != null) {
            runCatching { windowManager.addView(b, bp) }
            isExpanded = false
        }
    }

    private fun createCircularLogoBitmap(sizePx: Int): Bitmap {
        val source = BitmapFactory.decodeResource(resources, R.drawable.jj_logo)
        val scaled = Bitmap.createScaledBitmap(source, sizePx, sizePx, true)
        val output = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        val radius = sizePx / 2f
        canvas.drawRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), radius, radius, paint)
        return output
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        resources.displayMetrics
    ).toInt()

    private fun dp(value: Float): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value,
        resources.displayMetrics
    ).toInt()

    override fun onDestroy() {
        stateCollectorJob?.cancel()
        telemetryLoopJob?.cancel()
        serviceScope.cancel()
        bubbleView?.let { if (it.isAttachedToWindow) runCatching { windowManager.removeView(it) } }
        panelView?.let { if (it.isAttachedToWindow) runCatching { windowManager.removeView(it) } }
        bubbleView = null
        panelView = null
        PanelController.setOverlayRunning(false)
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.overlay.START"
        const val ACTION_STOP = "com.example.overlay.STOP"
        const val EXTRA_EXPAND_ON_START = "expand_on_start"

        fun start(context: Context, expandOnStart: Boolean = false) {
            val intent = Intent(context, FloatingPanelService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_EXPAND_ON_START, expandOnStart)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingPanelService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
