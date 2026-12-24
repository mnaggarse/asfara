package com.mnaggarse.kotoby.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.mnaggarse.kotoby.core.designsystem.R

val IbmPlexSansArabic = FontFamily(
    Font(R.font.ibm_plex_sans_arabic_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_arabic_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_sans_arabic_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_sans_arabic_bold, FontWeight.Bold),
)

private val BaseTypography = Typography()

val KotobyTypography = Typography(
    displayLarge = BaseTypography.displayLarge.copy(fontFamily = IbmPlexSansArabic),
    displayMedium = BaseTypography.displayMedium.copy(fontFamily = IbmPlexSansArabic),
    displaySmall = BaseTypography.displaySmall.copy(fontFamily = IbmPlexSansArabic),
    headlineLarge = BaseTypography.headlineLarge.copy(fontFamily = IbmPlexSansArabic),
    headlineMedium = BaseTypography.headlineMedium.copy(fontFamily = IbmPlexSansArabic),
    headlineSmall = BaseTypography.headlineSmall.copy(fontFamily = IbmPlexSansArabic),
    titleLarge = BaseTypography.titleLarge.copy(fontFamily = IbmPlexSansArabic, lineHeight = 30.sp),
    titleMedium = BaseTypography.titleMedium.copy(fontFamily = IbmPlexSansArabic, lineHeight = 26.sp),
    titleSmall = BaseTypography.titleSmall.copy(fontFamily = IbmPlexSansArabic),
    bodyLarge = BaseTypography.bodyLarge.copy(fontFamily = IbmPlexSansArabic, lineHeight = 26.sp),
    bodyMedium = BaseTypography.bodyMedium.copy(fontFamily = IbmPlexSansArabic, lineHeight = 22.sp),
    bodySmall = BaseTypography.bodySmall.copy(fontFamily = IbmPlexSansArabic),
    labelLarge = BaseTypography.labelLarge.copy(fontFamily = IbmPlexSansArabic),
    labelMedium = BaseTypography.labelMedium.copy(fontFamily = IbmPlexSansArabic),
    labelSmall = BaseTypography.labelSmall.copy(fontFamily = IbmPlexSansArabic),
    displayLargeEmphasized = BaseTypography.displayLargeEmphasized.copy(fontFamily = IbmPlexSansArabic, fontWeight = FontWeight.Bold),
    displayMediumEmphasized = BaseTypography.displayMediumEmphasized.copy(fontFamily = IbmPlexSansArabic, fontWeight = FontWeight.Bold),
    displaySmallEmphasized = BaseTypography.displaySmallEmphasized.copy(fontFamily = IbmPlexSansArabic, fontWeight = FontWeight.SemiBold),
    headlineLargeEmphasized = BaseTypography.headlineLargeEmphasized.copy(fontFamily = IbmPlexSansArabic, fontWeight = FontWeight.Bold),
    headlineMediumEmphasized = BaseTypography.headlineMediumEmphasized.copy(fontFamily = IbmPlexSansArabic, fontWeight = FontWeight.Bold),
    headlineSmallEmphasized = BaseTypography.headlineSmallEmphasized.copy(fontFamily = IbmPlexSansArabic, fontWeight = FontWeight.SemiBold),
    titleLargeEmphasized = BaseTypography.titleLargeEmphasized.copy(fontFamily = IbmPlexSansArabic, fontWeight = FontWeight.Bold),
    titleMediumEmphasized = BaseTypography.titleMediumEmphasized.copy(fontFamily = IbmPlexSansArabic, fontWeight = FontWeight.SemiBold),
    titleSmallEmphasized = BaseTypography.titleSmallEmphasized.copy(fontFamily = IbmPlexSansArabic, fontWeight = FontWeight.SemiBold),
    bodyLargeEmphasized = BaseTypography.bodyLargeEmphasized.copy(fontFamily = IbmPlexSansArabic, fontWeight = FontWeight.Medium),
    bodyMediumEmphasized = BaseTypography.bodyMediumEmphasized.copy(fontFamily = IbmPlexSansArabic, fontWeight = FontWeight.Medium),
    bodySmallEmphasized = BaseTypography.bodySmallEmphasized.copy(fontFamily = IbmPlexSansArabic, fontWeight = FontWeight.Medium),
    labelLargeEmphasized = BaseTypography.labelLargeEmphasized.copy(fontFamily = IbmPlexSansArabic, fontWeight = FontWeight.Bold),
    labelMediumEmphasized = BaseTypography.labelMediumEmphasized.copy(fontFamily = IbmPlexSansArabic, fontWeight = FontWeight.SemiBold),
    labelSmallEmphasized = BaseTypography.labelSmallEmphasized.copy(fontFamily = IbmPlexSansArabic, fontWeight = FontWeight.SemiBold),
)

val ReflowBodyStyle = TextStyle(
    fontFamily = IbmPlexSansArabic,
    fontWeight = FontWeight.Normal,
)
