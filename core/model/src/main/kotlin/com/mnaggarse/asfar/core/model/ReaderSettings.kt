package com.mnaggarse.asfar.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    OLED,
}

@Serializable
enum class PalettePreset {
    WARM_LITERARY,
    SLATE_INDIGO,
    FOREST_SAGE,
    PLUM_BERRY,
    OCEAN_TEAL,
}

@Serializable
enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    ARABIC("ar"),
    ENGLISH("en"),
}

@Serializable
enum class PageScrollMode {
    VERTICAL_CONTINUOUS,
    HORIZONTAL_PAGING,
}

@Serializable
enum class ReadingDirection {
    RTL,
    LTR,
}

@Serializable
enum class PageColorMode(
    val twilightEnabled: Boolean,
    val defaultFontRgb: Int,
    val defaultBgRgb: Int,
) {
    DAY(false, 0x1E1B18, 0xFFFFFF),
    SEPIA(true, 0x2B1E15, 0xF3E3C6),
    NIGHT(true, 0xD8CFC2, 0x1B1917),
    OLED(true, 0xCFC8BC, 0x000000),
    CUSTOM(true, 0xE6DED2, 0x201D1A),
}

@Serializable
data class CropSettings(
    val autoCrop: Boolean = false,
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
) {
    val isManualCropped: Boolean
        get() = left > 0.001f || top > 0.001f || right > 0.001f || bottom > 0.001f

    val safeRect: NormalizedRect
        get() {
            val l = left.coerceIn(0f, 0.42f)
            val t = top.coerceIn(0f, 0.42f)
            val r = (1f - right.coerceIn(0f, 0.42f)).coerceAtLeast(l + 0.16f)
            val b = (1f - bottom.coerceIn(0f, 0.42f)).coerceAtLeast(t + 0.16f)
            return NormalizedRect(l, t, r, b)
        }
}

@Serializable
data class ReaderThemeConfig(
    val colorMode: PageColorMode = PageColorMode.DAY,
    val invertImages: Boolean = false,
    val customFontRgb: Int = 0xE6DED2,
    val customBgRgb: Int = 0x201D1A,
) {
    val effectiveFontRgb: Int
        get() = if (colorMode == PageColorMode.CUSTOM) customFontRgb else colorMode.defaultFontRgb

    val effectiveBgRgb: Int
        get() = if (colorMode == PageColorMode.CUSTOM) customBgRgb else colorMode.defaultBgRgb
}

@Serializable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val palettePreset: PalettePreset = PalettePreset.WARM_LITERARY,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val viewMode: ViewMode = ViewMode.GRID,
    val sortOption: SortOption = SortOption.RECENT,
    val defaultScrollMode: PageScrollMode = PageScrollMode.VERTICAL_CONTINUOUS,
    val defaultDirection: ReadingDirection = ReadingDirection.RTL,
    val defaultAutoCrop: Boolean = false,
    val defaultColorMode: PageColorMode = PageColorMode.DAY,
    val defaultInvertImages: Boolean = false,
    val keepScreenOn: Boolean = true,
    val straightenHighlighter: Boolean = true,
    val annotationAuthor: String = "Asfar",
    val librarySourceMode: LibrarySourceMode = LibrarySourceMode.MANUAL,
    val libraryFolderUri: String? = null,
)
