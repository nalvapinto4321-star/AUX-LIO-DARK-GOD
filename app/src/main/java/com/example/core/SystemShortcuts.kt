package com.example.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/**
 * Abre telas reais de permissão e configuração do Android para sobreposição, Não Perturbe e alertas.
 */
object SystemShortcuts {

    fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun openOverlayPermission(context: Context): Boolean = launch(
        context,
        Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ),
        fallback = Intent(Settings.ACTION_SETTINGS)
    )

    fun openDndPolicySettings(context: Context): Boolean = launch(
        context,
        Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
        fallback = Intent(Settings.ACTION_SOUND_SETTINGS)
    )

    fun openDisplaySettings(context: Context): Boolean = launch(
        context,
        Intent(Settings.ACTION_DISPLAY_SETTINGS),
        fallback = Intent(Settings.ACTION_SETTINGS)
    )

    fun openNotificationSettings(context: Context): Boolean = launch(
        context,
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        },
        fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
    )

    private fun launch(context: Context, intent: Intent, fallback: Intent): Boolean {
        return runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrElse {
            runCatching {
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(fallback)
                true
            }.getOrDefault(false)
        }
    }
}
