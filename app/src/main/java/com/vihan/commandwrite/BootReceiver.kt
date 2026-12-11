package com.vihan.commandwrite

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * After reboot / unlock / app update, verify Spark is ready so the user
 * never has to reopen the app to "start" it.
 *
 * Honest limits: Android itself restarts an enabled Accessibility
 * service after boot/unlock — no app code (or foreground service, which
 * would drain battery) is needed for that, and no app may silently
 * enable its own Accessibility service. This receiver only checks that
 * the encrypted key is readable once credential storage is unlocked and
 * records a diagnostic. On shutdown Android stops the service cleanly;
 * there is nothing to persist at that point (keys are already committed
 * to the private DB at save time).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_USER_PRESENT,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val serviceOn = isServiceEnabled(context)
                val keyReady = SecurePrefs.hasApiKey(context)
                SecurePrefs.saveDiagnostic(
                    context,
                    when {
                        serviceOn && keyReady ->
                            "ready after unlock — service on, key saved"
                        serviceOn && SecurePrefs.apiKeyUnreadable(context) ->
                            "service on, saved key unreadable — paste key once in Spark"
                        serviceOn -> "service on, no API key saved yet"
                        else -> "service off — enable Spark in Accessibility settings"
                    }
                )
            }
            else -> Unit
        }
    }

    private fun isServiceEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val expected =
            "${context.packageName}/${CommandAccessibilityService::class.java.name}"
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }
}
