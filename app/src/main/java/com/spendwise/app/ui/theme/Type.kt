package com.spendwise.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val baseTypography = Typography()

val SpendWiseTypography = Typography(
    displayLarge = baseTypography.displayLarge.copy(
        fontSize = 48.sp,
        lineHeight = 56.sp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum"
    ),
    displayMedium = baseTypography.displayMedium.copy(
        fontSize = 40.sp,
        lineHeight = 48.sp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum"
    ),
    displaySmall = baseTypography.displaySmall.copy(
        fontSize = 34.sp,
        lineHeight = 42.sp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum"
    ),
    headlineLarge = baseTypography.headlineLarge.copy(fontSize = 32.sp, lineHeight = 40.sp),
    headlineMedium = baseTypography.headlineMedium.copy(fontSize = 28.sp, lineHeight = 36.sp),
    headlineSmall = baseTypography.headlineSmall.copy(fontSize = 24.sp, lineHeight = 32.sp),
    titleLarge = baseTypography.titleLarge.copy(fontSize = 20.sp, lineHeight = 28.sp),
    titleMedium = baseTypography.titleMedium.copy(fontSize = 16.sp, lineHeight = 24.sp),
    bodyLarge = baseTypography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = baseTypography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = baseTypography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = baseTypography.labelLarge.copy(fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = baseTypography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = baseTypography.labelSmall.copy(fontSize = 11.sp, lineHeight = 16.sp)
)
