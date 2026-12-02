package com.example.data.local

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.vaultDataStore by preferencesDataStore(name = "vault_preferences")

class VaultPreferences(private val context: Context) {
    private val appContext = context.applicationContext

    private object Keys {
        val THEME_PREF = stringPreferencesKey("theme_preference")
        val WIFI_ONLY_CLOUD = booleanPreferencesKey("wifi_only_cloud")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val TRANSFER_PIN = stringPreferencesKey("transfer_pin")
    }

    val themePreference: Flow<ThemePreference> = appContext.vaultDataStore.data.map { prefs ->
        val raw = prefs[Keys.THEME_PREF]
        ThemePreference.entries.firstOrNull { it.name == raw } ?: ThemePreference.DARK
    }

    val wifiOnlyCloud: Flow<Boolean> = appContext.vaultDataStore.data.map { prefs ->
        prefs[Keys.WIFI_ONLY_CLOUD] ?: true
    }

    val deviceName: Flow<String> = appContext.vaultDataStore.data.map { prefs ->
        prefs[Keys.DEVICE_NAME]?.takeIf { it.isNotBlank() } ?: defaultDeviceName()
    }

    val transferPin: Flow<String> = appContext.vaultDataStore.data.map { prefs ->
        prefs[Keys.TRANSFER_PIN]?.takeIf { it.length == 6 } ?: "482910"
    }

    suspend fun setThemePreference(pref: ThemePreference) {
        appContext.vaultDataStore.edit { it[Keys.THEME_PREF] = pref.name }
    }

    suspend fun setWifiOnlyCloud(enabled: Boolean) {
        appContext.vaultDataStore.edit { it[Keys.WIFI_ONLY_CLOUD] = enabled }
    }

    suspend fun setDeviceName(name: String) {
        val clean = name.trim().take(60)
        if (clean.isNotEmpty()) {
            appContext.vaultDataStore.edit { it[Keys.DEVICE_NAME] = clean }
        }
    }

    suspend fun setTransferPin(pin: String) {
        val digits = pin.filter { it.isDigit() }.take(6)
        if (digits.length == 6) {
            appContext.vaultDataStore.edit { it[Keys.TRANSFER_PIN] = digits }
        }
    }

    suspend fun getOrCreateDeviceId(): String {
        var existingId: String? = null
        appContext.vaultDataStore.edit { prefs ->
            existingId = prefs[Keys.DEVICE_ID]
            if (existingId.isNullOrBlank()) {
                val created = "dev_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                prefs[Keys.DEVICE_ID] = created
                existingId = created
            }
        }
        return existingId ?: "dev_android_default"
    }

    companion object {
        fun defaultDeviceName(): String {
            val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
            val model = Build.MODEL?.trim().orEmpty()
            val combined = if (model.startsWith(manufacturer, ignoreCase = true)) {
                model
            } else {
                "$manufacturer $model".trim()
            }
            return combined.ifBlank { "Android Device" }.take(60)
        }
    }
}
