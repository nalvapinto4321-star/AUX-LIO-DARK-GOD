package com.example.core

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.view.Display
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class HardwareTelemetry(
    val displayRefreshHz: Int = 60,
    val maxSupportedHz: Int = 60,
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 1L,
    val cacheBytes: Long = 0L,
    val batteryPercent: Int = 0,
    val batteryTempC: Float = 0f,
    val isCharging: Boolean = false,
    val storageFreeGb: Float = 0f,
    val storageTotalGb: Float = 1f,
    val cpuCores: Int = 4,
    val deviceModel: String = "Android",
    val androidVersion: String = ""
) {
    val ramUsageFraction: Float
        get() = if (ramTotalMb > 0L) (ramUsedMb.toFloat() / ramTotalMb.toFloat()).coerceIn(0f, 1f) else 0f

    val ramUsagePercent: Int
        get() = (ramUsageFraction * 100f).roundToInt()

    val ramFreeMb: Long
        get() = (ramTotalMb - ramUsedMb).coerceAtLeast(0L)

    val storageUsageFraction: Float
        get() = if (storageTotalGb > 0f) {
            ((storageTotalGb - storageFreeGb) / storageTotalGb).coerceIn(0f, 1f)
        } else 0f

    val supports120Hz: Boolean
        get() = maxSupportedHz >= 115

    val cacheReadable: String
        get() = formatBytes(cacheBytes)

    val thermalStatusLabel: String
        get() = when {
            batteryTempC <= 0f -> "N/D"
            batteryTempC < 36f -> "Frio"
            batteryTempC < 41f -> "Normal"
            else -> "Aquecido"
        }

    companion object {
        fun formatBytes(bytes: Long): String = when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> "${(bytes / 1024f).roundToInt()} KB"
            else -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
        }
    }
}

object DeviceTelemetryReader {

    fun read(context: Context): HardwareTelemetry {
        val displayManager = context.getSystemService(DisplayManager::class.java)
        val display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        val currentHz = display?.refreshRate?.roundToInt()?.coerceAtLeast(30) ?: 60
        val maxHz = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && display != null) {
            display.supportedModes
                .maxOfOrNull { it.refreshRate.roundToInt() }
                ?.coerceAtLeast(currentHz)
                ?: currentHz
        } else {
            currentHz
        }

        // Real RAM via ActivityManager
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memoryInfo)
        val totalMb = (memoryInfo.totalMem / (1024L * 1024L)).coerceAtLeast(1L)
        val availMb = (memoryInfo.availMem / (1024L * 1024L)).coerceIn(0L, totalMb)
        val usedMb = (totalMb - availMb).coerceAtLeast(0L)

        // Real cache size inside app sandbox
        val cacheSize = computeDirectorySize(context.cacheDir)

        // Real battery percentage, temperature (°C), and charging status
        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPercent = if (level >= 0 && scale > 0) {
            ((level * 100f) / scale).roundToInt().coerceIn(0, 100)
        } else 0
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val batteryTempC = tempTenths / 10f
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        // Real internal storage stats via StatFs
        val (freeGb, totalGb) = readStorageGb()

        val manufacturer = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercaseChar() }
        val model = Build.MODEL.orEmpty()
        val fullModel = if (model.startsWith(manufacturer, ignoreCase = true)) {
            model
        } else {
            "$manufacturer $model".trim()
        }

        return HardwareTelemetry(
            displayRefreshHz = currentHz,
            maxSupportedHz = maxHz,
            ramUsedMb = usedMb,
            ramTotalMb = totalMb,
            cacheBytes = cacheSize,
            batteryPercent = batteryPercent,
            batteryTempC = batteryTempC,
            isCharging = isCharging,
            storageFreeGb = freeGb,
            storageTotalGb = totalGb,
            cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
            deviceModel = fullModel.ifEmpty { "Dispositivo Android" },
            androidVersion = "Android ${Build.VERSION.RELEASE ?: Build.VERSION.SDK_INT}"
        )
    }

    /**
     * Escolhe o modo físico de exibição real mais próximo do FPS alvo solicitado pelo usuário,
     * permitindo que o Android altere a taxa real da tela dentro do aplicativo quando o hardware suportar.
     */
    fun findPreferredDisplayModeId(context: Context, desiredHz: Int): Int? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null
        val displayManager = context.getSystemService(DisplayManager::class.java) ?: return null
        val display = displayManager.getDisplay(Display.DEFAULT_DISPLAY) ?: return null
        val modes = display.supportedModes ?: return null
        val activeMode = display.mode

        // Preserve current physical resolution to avoid blurry scaling
        val sameResModes = modes.filter {
            it.physicalWidth == activeMode.physicalWidth &&
                it.physicalHeight == activeMode.physicalHeight
        }
        val candidates = if (sameResModes.isNotEmpty()) sameResModes else modes.toList()
        return candidates.minByOrNull { abs(it.refreshRate - desiredHz.toFloat()) }?.modeId
    }

    /**
     * Limpa somente arquivos temporários seguros dentro do diretório de cache do próprio aplicativo.
     */
    fun cleanAppCache(context: Context): Long {
        val cacheDir = context.cacheDir ?: return 0L
        val before = computeDirectorySize(cacheDir)
        deleteChildrenSafe(cacheDir)
        System.gc()
        val after = computeDirectorySize(cacheDir)
        return (before - after).coerceAtLeast(0L)
    }

    private fun readStorageGb(): Pair<Float, Float> {
        return runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val totalBytes = stat.totalBytes.toDouble()
            val availBytes = stat.availableBytes.toDouble()
            val gb = 1024.0 * 1024.0 * 1024.0
            (availBytes / gb).toFloat() to (totalBytes / gb).toFloat().coerceAtLeast(1f)
        }.getOrDefault(0f to 1f)
    }

    private fun computeDirectorySize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        val children = dir.listFiles() ?: return 0L
        var total = 0L
        for (child in children) {
            total += computeDirectorySize(child)
        }
        return total
    }

    private fun deleteChildrenSafe(dir: File) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isDirectory) {
                deleteChildrenSafe(child)
                runCatching { child.delete() }
            } else {
                runCatching { child.delete() }
            }
        }
    }
}
