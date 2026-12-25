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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val cacheSizeBytes: Long = 0L,
    val isClearingCache: Boolean = false,
)

sealed interface SettingsEvent {
    data class CacheCleared(val freedBytes: Long) : SettingsEvent
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val pdfEngineManager: PdfEngineManager,
) : ViewModel() {

    private val cacheSizeBytes = MutableStateFlow(0L)
    private val isClearingCache = MutableStateFlow(false)
    private val _events = MutableSharedFlow<SettingsEvent>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settings,
        cacheSizeBytes,
        isClearingCache,
    ) { settings, cacheBytes, clearing ->
        SettingsUiState(
            settings = settings,
            cacheSizeBytes = cacheBytes,
            isClearingCache = clearing,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    init {
        refreshCacheSize()
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) { pdfEngineManager.getCacheSizeBytes() }
            cacheSizeBytes.value = bytes
        }
    }

    fun clearTemporaryCache() {
        if (isClearingCache.value) return
        viewModelScope.launch {
            isClearingCache.value = true
            try {
                val freed = pdfEngineManager.clearTemporaryCache()
                cacheSizeBytes.value = withContext(Dispatchers.IO) { pdfEngineManager.getCacheSizeBytes() }
                _events.tryEmit(SettingsEvent.CacheCleared(freed))
            } finally {
                isClearingCache.value = false
            }
        }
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

    fun setStraightenHighlighter(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setStraightenHighlighter(enabled) }
    }

    fun setAnnotationAuthor(author: String) {
        viewModelScope.launch { settingsRepository.setAnnotationAuthor(author.take(64)) }
    }
}
