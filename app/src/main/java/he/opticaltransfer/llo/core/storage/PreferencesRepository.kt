package he.opticaltransfer.llo.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import he.opticaltransfer.llo.core.protocol.SendPreset
import he.opticaltransfer.llo.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "optical_prefs")

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val autoShowReceived: Boolean = true,
    val defaultSendPreset: SendPreset = SendPreset.BALANCED,
    val autoMaxBrightness: Boolean = true,
    val hapticsEnabled: Boolean = true,
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val AUTO_SHOW = booleanPreferencesKey("auto_show_received")
        val DEFAULT_PRESET = stringPreferencesKey("default_send_preset")
        val AUTO_BRIGHTNESS = booleanPreferencesKey("auto_max_brightness")
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
    }

    val preferences: Flow<UserPreferences> = context.dataStore.data.map { p ->
        UserPreferences(
            themeMode = runCatching { ThemeMode.valueOf(p[Keys.THEME_MODE] ?: "") }
                .getOrDefault(ThemeMode.SYSTEM),
            dynamicColor = p[Keys.DYNAMIC_COLOR] ?: true,
            autoShowReceived = p[Keys.AUTO_SHOW] ?: true,
            defaultSendPreset = runCatching { SendPreset.valueOf(p[Keys.DEFAULT_PRESET] ?: "") }
                .getOrDefault(SendPreset.BALANCED),
            autoMaxBrightness = p[Keys.AUTO_BRIGHTNESS] ?: true,
            hapticsEnabled = p[Keys.HAPTICS] ?: true,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setAutoShowReceived(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SHOW] = enabled }
    }

    suspend fun setDefaultSendPreset(preset: SendPreset) {
        context.dataStore.edit { it[Keys.DEFAULT_PRESET] = preset.name }
    }

    suspend fun setAutoMaxBrightness(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_BRIGHTNESS] = enabled }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HAPTICS] = enabled }
    }
}
