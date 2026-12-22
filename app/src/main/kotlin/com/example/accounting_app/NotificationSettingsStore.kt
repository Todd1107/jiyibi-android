package com.example.accounting_app

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.content.ComponentName
import android.app.NotificationManager
import android.os.Build

class NotificationSettingsStore(private val context: Context) {
    companion object {
        private const val PREFS_NAME = "notification_import_settings"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_BACKGROUND_ENABLED = "background_enabled"
        private const val KEY_ALLOWED_PACKAGES = "allowed_packages"
    }

    private val preferences = context.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    var enabled: Boolean
        get() = preferences.getBoolean(KEY_ENABLED, false)
        set(value) {
            preferences.edit().putBoolean(KEY_ENABLED, value).apply()
        }

    var backgroundEnabled: Boolean
        get() = preferences.getBoolean(KEY_BACKGROUND_ENABLED, false)
        set(value) {
            preferences.edit().putBoolean(KEY_BACKGROUND_ENABLED, value).apply()
        }

    fun allowedPackages(): Set<String> {
        return preferences.getStringSet(KEY_ALLOWED_PACKAGES, emptySet())
            ?.toSet()
            .orEmpty()
    }

    fun setAllowedPackages(packages: Set<String>) {
        preferences.edit()
            .putStringSet(KEY_ALLOWED_PACKAGES, packages.toSet())
            .apply()
    }

    fun systemAccessEnabled(): Boolean {
        val listener = ComponentName(context, PaymentNotificationListenerService::class.java)
        return if (Build.VERSION.SDK_INT >= 27) {
            context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(listener)
        } else {
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == listener }
        }
    }

    fun openSystemAccessSettings() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
