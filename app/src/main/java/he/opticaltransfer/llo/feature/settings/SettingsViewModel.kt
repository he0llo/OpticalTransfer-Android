package he.opticaltransfer.llo.feature.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import he.opticaltransfer.llo.core.protocol.SendPreset
import he.opticaltransfer.llo.core.storage.PreferencesRepository
import he.opticaltransfer.llo.core.storage.TempMediaCache
import he.opticaltransfer.llo.core.storage.UserPreferences
import he.opticaltransfer.llo.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val prefs: UserPreferences = UserPreferences(),
    val cacheSizeBytes: Long = 0L,
)

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val prefsRepo = PreferencesRepository(app)
    private val mediaCache = TempMediaCache(app)
    private val cacheSize = MutableStateFlow(mediaCache.cacheSizeBytes())

    val uiState: StateFlow<SettingsUiState> = combine(prefsRepo.preferences, cacheSize) { prefs, size ->
        SettingsUiState(prefs = prefs, cacheSizeBytes = size)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(cacheSizeBytes = mediaCache.cacheSizeBytes()),
    )

    fun refreshCacheSize() {
        cacheSize.value = mediaCache.cacheSizeBytes()
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { prefsRepo.setDynamicColor(enabled) }
    fun setDefaultSendPreset(preset: SendPreset) = viewModelScope.launch { prefsRepo.setDefaultSendPreset(preset) }
    fun setAutoMaxBrightness(enabled: Boolean) = viewModelScope.launch { prefsRepo.setAutoMaxBrightness(enabled) }
    fun setHapticsEnabled(enabled: Boolean) = viewModelScope.launch { prefsRepo.setHapticsEnabled(enabled) }
    fun setAutoShowReceived(enabled: Boolean) = viewModelScope.launch { prefsRepo.setAutoShowReceived(enabled) }

    fun clearCache() {
        mediaCache.clearCache()
        cacheSize.value = 0L
    }
}
