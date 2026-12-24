package com.mnaggarse.kotoby.feature.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mnaggarse.kotoby.core.datastore.SettingsRepository
import com.mnaggarse.kotoby.core.model.AppLanguage
import com.mnaggarse.kotoby.core.model.AppSettings
import com.mnaggarse.kotoby.core.model.PageColorMode
import com.mnaggarse.kotoby.core.model.PageScrollMode
import com.mnaggarse.kotoby.core.model.PalettePreset
import com.mnaggarse.kotoby.core.model.ReadingDirection
import com.mnaggarse.kotoby.core.model.ThemeMode
import com.mnaggarse.kotoby.core.readerengine.PdfEngineManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val cacheSizeBytes: Long = 0L,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val pdfEngineManager: PdfEngineManager,
) : ViewModel() {

    private val cacheBytes = MutableStateFlow(pdfEngineManager.getCacheSizeBytes())

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settings,
        cacheBytes,
    ) { settings, bytes ->
        SettingsUiState(settings = settings, cacheSizeBytes = bytes)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun refreshCacheSize() {
        cacheBytes.value = pdfEngineManager.getCacheSizeBytes()
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setDynamicColor(enabled) }
    }

    fun setPalettePreset(preset: PalettePreset) {
        viewModelScope.launch { settingsRepository.setPalettePreset(preset) }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            settingsRepository.setLanguage(language)
            val locales = if (language.tag.isEmpty()) {
                LocaleListCompat.getEmptyLocaleList()
            } else {
                LocaleListCompat.forLanguageTags(language.tag)
            }
            AppCompatDelegate.setApplicationLocales(locales)
        }
    }

    fun setDefaultScrollMode(mode: PageScrollMode) {
        viewModelScope.launch { settingsRepository.setDefaultScrollMode(mode) }
    }

    fun setDefaultDirection(direction: ReadingDirection) {
        viewModelScope.launch { settingsRepository.setDefaultDirection(direction) }
    }

    fun setDefaultAutoCrop(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setDefaultAutoCrop(enabled) }
    }

    fun setDefaultColorMode(mode: PageColorMode) {
        viewModelScope.launch { settingsRepository.setDefaultColorMode(mode) }
    }

    fun setDefaultInvertImages(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setDefaultInvertImages(enabled) }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setKeepScreenOn(enabled) }
    }

    fun setVolumeKeysPaging(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setVolumeKeysPaging(enabled) }
    }

    suspend fun clearCache(): Long {
        val freed = pdfEngineManager.clearTemporaryCache()
        cacheBytes.value = pdfEngineManager.getCacheSizeBytes()
        return freed
    }
}
