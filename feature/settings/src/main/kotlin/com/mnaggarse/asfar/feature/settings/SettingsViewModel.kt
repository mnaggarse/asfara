package com.mnaggarse.asfar.feature.settings

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mnaggarse.asfar.core.database.LibraryScanner
import com.mnaggarse.asfar.core.database.LibraryStoragePermissions
import com.mnaggarse.asfar.core.datastore.SettingsRepository
import com.mnaggarse.asfar.core.model.AppLanguage
import com.mnaggarse.asfar.core.model.AppSettings
import com.mnaggarse.asfar.core.model.LibrarySourceMode
import com.mnaggarse.asfar.core.model.PageColorMode
import com.mnaggarse.asfar.core.model.PageScrollMode
import com.mnaggarse.asfar.core.model.PalettePreset
import com.mnaggarse.asfar.core.model.ReadingDirection
import com.mnaggarse.asfar.core.model.ThemeMode
import com.mnaggarse.asfar.core.readerengine.PdfEngineManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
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
    val isScanningLibrary: Boolean = false,
    val hasAllFilesAccess: Boolean = false,
    val hasFolderAccess: Boolean = false,
    val folderDisplayName: String? = null,
)

sealed interface SettingsEvent {
    data class CacheCleared(val freedBytes: Long) : SettingsEvent
    data class LibrarySynced(val discoveredCount: Int, val permissionMissing: Boolean) : SettingsEvent
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val pdfEngineManager: PdfEngineManager,
    private val libraryScanner: LibraryScanner,
) : ViewModel() {

    private val cacheSizeBytes = MutableStateFlow(0L)
    private val isClearingCache = MutableStateFlow(false)
    private val storageAccessVersion = MutableStateFlow(0)
    private val _events = MutableSharedFlow<SettingsEvent>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settings,
        cacheSizeBytes,
        isClearingCache,
        libraryScanner.isScanning,
        storageAccessVersion,
    ) { settings, cacheBytes, clearing, scanning, _ ->
        val hasAllFiles = LibraryStoragePermissions.hasAllFilesAccess(context)
        val hasFolder = LibraryStoragePermissions.hasPersistedFolderReadAccess(context, settings.libraryFolderUri)
        val folderName = LibraryStoragePermissions.formatFolderDisplayName(context, settings.libraryFolderUri)
        SettingsUiState(
            settings = settings,
            cacheSizeBytes = cacheBytes,
            isClearingCache = clearing,
            isScanningLibrary = scanning,
            hasAllFilesAccess = hasAllFiles,
            hasFolderAccess = hasFolder,
            folderDisplayName = folderName,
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

    fun refreshStorageAccess() {
        storageAccessVersion.value++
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

    fun setLibrarySourceMode(mode: LibrarySourceMode) {
        viewModelScope.launch {
            settingsRepository.setLibrarySourceMode(mode)
            storageAccessVersion.value++
            if (mode != LibrarySourceMode.MANUAL) {
                val currentFolder = uiState.value.settings.libraryFolderUri
                val result = libraryScanner.syncSource(mode, currentFolder, force = true)
                _events.tryEmit(SettingsEvent.LibrarySynced(result.discoveredCount, result.permissionMissing))
            }
        }
    }

    fun selectLibraryFolder(treeUriString: String) {
        viewModelScope.launch {
            settingsRepository.setLibraryFolderUri(treeUriString)
            settingsRepository.setLibrarySourceMode(LibrarySourceMode.FOLDER)
            storageAccessVersion.value++
            val result = libraryScanner.syncFolder(treeUriString, force = true)
            _events.tryEmit(SettingsEvent.LibrarySynced(result.discoveredCount, result.permissionMissing))
        }
    }

    fun rescanCurrentSource() {
        val settings = uiState.value.settings
        if (settings.librarySourceMode == LibrarySourceMode.MANUAL) return
        viewModelScope.launch {
            val result = libraryScanner.syncSource(
                mode = settings.librarySourceMode,
                folderUri = settings.libraryFolderUri,
                force = true,
            )
            storageAccessVersion.value++
            _events.tryEmit(SettingsEvent.LibrarySynced(result.discoveredCount, result.permissionMissing))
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
