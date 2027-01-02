package com.mnaggarse.asfar.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.mnaggarse.asfar.core.model.AnnotationPreferences
import com.mnaggarse.asfar.core.model.AppLanguage
import com.mnaggarse.asfar.core.model.AppSettings
import com.mnaggarse.asfar.core.model.LibrarySourceMode
import com.mnaggarse.asfar.core.model.PageColorMode
import com.mnaggarse.asfar.core.model.PageScrollMode
import com.mnaggarse.asfar.core.model.PalettePreset
import com.mnaggarse.asfar.core.model.ReadingDirection
import com.mnaggarse.asfar.core.model.SortOption
import com.mnaggarse.asfar.core.model.ThemeMode
import com.mnaggarse.asfar.core.model.ViewMode
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.asfarDataStore: DataStore<Preferences> by preferencesDataStore(name = "asfar_settings")

interface SettingsRepository {
    val settings: Flow<AppSettings>
    val annotationPrefs: Flow<AnnotationPreferences>
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setDynamicColor(enabled: Boolean)
    suspend fun setPalettePreset(preset: PalettePreset)
    suspend fun setLanguage(language: AppLanguage)
    suspend fun setViewMode(mode: ViewMode)
    suspend fun setSortOption(option: SortOption)
    suspend fun setDefaultScrollMode(mode: PageScrollMode)
    suspend fun setDefaultDirection(direction: ReadingDirection)
    suspend fun setDefaultAutoCrop(enabled: Boolean)
    suspend fun setDefaultColorMode(mode: PageColorMode)
    suspend fun setDefaultInvertImages(enabled: Boolean)
    suspend fun setKeepScreenOn(enabled: Boolean)
    suspend fun setStraightenHighlighter(enabled: Boolean)
    suspend fun setAnnotationAuthor(author: String)
    suspend fun setLibrarySourceMode(mode: LibrarySourceMode)
    suspend fun setLibraryFolderUri(uri: String?)
    suspend fun saveAnnotationPrefs(prefs: AnnotationPreferences)
}

@Singleton
class DataStoreSettingsRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : SettingsRepository {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val PALETTE_PRESET = stringPreferencesKey("palette_preset")
        val LANGUAGE = stringPreferencesKey("language")
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val SORT_OPTION = stringPreferencesKey("sort_option")
        val SCROLL_MODE = stringPreferencesKey("default_scroll_mode")
        val DIRECTION = stringPreferencesKey("default_direction")
        val AUTO_CROP = booleanPreferencesKey("default_auto_crop")
        val COLOR_MODE = stringPreferencesKey("default_color_mode")
        val INVERT_IMAGES = booleanPreferencesKey("default_invert_images")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val STRAIGHTEN_HIGHLIGHTER = booleanPreferencesKey("straighten_highlighter")
        val ANNOT_AUTHOR = stringPreferencesKey("annotation_author")
        val LIBRARY_SOURCE_MODE = stringPreferencesKey("library_source_mode")
        val LIBRARY_FOLDER_URI = stringPreferencesKey("library_folder_uri")
        val ANNOT_PREFS_JSON = stringPreferencesKey("annotation_prefs_json")
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override val settings: Flow<AppSettings> = context.asfarDataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            AppSettings(
                themeMode = p[Keys.THEME_MODE].enumOr(ThemeMode.SYSTEM),
                dynamicColor = p[Keys.DYNAMIC_COLOR] ?: false,
                palettePreset = p[Keys.PALETTE_PRESET].enumOr(PalettePreset.WARM_LITERARY),
                language = p[Keys.LANGUAGE].enumOr(AppLanguage.SYSTEM),
                viewMode = p[Keys.VIEW_MODE].enumOr(ViewMode.GRID),
                sortOption = p[Keys.SORT_OPTION].enumOr(SortOption.RECENT),
                defaultScrollMode = p[Keys.SCROLL_MODE].enumOr(PageScrollMode.VERTICAL_CONTINUOUS),
                defaultDirection = p[Keys.DIRECTION].enumOr(ReadingDirection.RTL),
                defaultAutoCrop = p[Keys.AUTO_CROP] ?: false,
                defaultColorMode = p[Keys.COLOR_MODE].enumOr(PageColorMode.DAY),
                defaultInvertImages = p[Keys.INVERT_IMAGES] ?: false,
                keepScreenOn = p[Keys.KEEP_SCREEN_ON] ?: true,
                straightenHighlighter = p[Keys.STRAIGHTEN_HIGHLIGHTER] ?: true,
                annotationAuthor = p[Keys.ANNOT_AUTHOR]?.takeIf { it.isNotBlank() } ?: "Asfar",
                librarySourceMode = p[Keys.LIBRARY_SOURCE_MODE].enumOr(LibrarySourceMode.MANUAL),
                libraryFolderUri = p[Keys.LIBRARY_FOLDER_URI]?.takeIf { it.isNotBlank() },
            )
        }
        .distinctUntilChanged()

    override val annotationPrefs: Flow<AnnotationPreferences> = context.asfarDataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p -> p[Keys.ANNOT_PREFS_JSON] }
        .distinctUntilChanged()
        .map { raw ->
            if (raw.isNullOrBlank()) AnnotationPreferences()
            else runCatching { json.decodeFromString<AnnotationPreferences>(raw) }.getOrDefault(AnnotationPreferences())
        }

    override suspend fun setThemeMode(mode: ThemeMode) {
        context.asfarDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    override suspend fun setDynamicColor(enabled: Boolean) {
        context.asfarDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    override suspend fun setPalettePreset(preset: PalettePreset) {
        context.asfarDataStore.edit { it[Keys.PALETTE_PRESET] = preset.name }
    }

    override suspend fun setLanguage(language: AppLanguage) {
        context.asfarDataStore.edit { it[Keys.LANGUAGE] = language.name }
    }

    override suspend fun setViewMode(mode: ViewMode) {
        context.asfarDataStore.edit { it[Keys.VIEW_MODE] = mode.name }
    }

    override suspend fun setSortOption(option: SortOption) {
        context.asfarDataStore.edit { it[Keys.SORT_OPTION] = option.name }
    }

    override suspend fun setDefaultScrollMode(mode: PageScrollMode) {
        context.asfarDataStore.edit { it[Keys.SCROLL_MODE] = mode.name }
    }

    override suspend fun setDefaultDirection(direction: ReadingDirection) {
        context.asfarDataStore.edit { it[Keys.DIRECTION] = direction.name }
    }

    override suspend fun setDefaultAutoCrop(enabled: Boolean) {
        context.asfarDataStore.edit { it[Keys.AUTO_CROP] = enabled }
    }

    override suspend fun setDefaultColorMode(mode: PageColorMode) {
        context.asfarDataStore.edit { it[Keys.COLOR_MODE] = mode.name }
    }

    override suspend fun setDefaultInvertImages(enabled: Boolean) {
        context.asfarDataStore.edit { it[Keys.INVERT_IMAGES] = enabled }
    }

    override suspend fun setKeepScreenOn(enabled: Boolean) {
        context.asfarDataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    override suspend fun setStraightenHighlighter(enabled: Boolean) {
        context.asfarDataStore.edit { it[Keys.STRAIGHTEN_HIGHLIGHTER] = enabled }
    }

    override suspend fun setAnnotationAuthor(author: String) {
        val clean = author.trim().ifBlank { "Asfar" }
        context.asfarDataStore.edit { it[Keys.ANNOT_AUTHOR] = clean }
    }

    override suspend fun setLibrarySourceMode(mode: LibrarySourceMode) {
        context.asfarDataStore.edit { it[Keys.LIBRARY_SOURCE_MODE] = mode.name }
    }

    override suspend fun setLibraryFolderUri(uri: String?) {
        context.asfarDataStore.edit { prefs ->
            val clean = uri?.trim().orEmpty()
            if (clean.isEmpty()) prefs.remove(Keys.LIBRARY_FOLDER_URI)
            else prefs[Keys.LIBRARY_FOLDER_URI] = clean
        }
    }

    override suspend fun saveAnnotationPrefs(prefs: AnnotationPreferences) {
        context.asfarDataStore.edit { it[Keys.ANNOT_PREFS_JSON] = json.encodeToString(prefs) }
    }

    private inline fun <reified T : Enum<T>> String?.enumOr(fallback: T): T =
        this?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: fallback
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DataStoreModule {
    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: DataStoreSettingsRepository): SettingsRepository
}
