package com.mskashef.gatewatch.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.mskashef.gatewatch.R

val ShabnamFontFamily = FontFamily(
    Font(R.font.shabnam_light, FontWeight.Light),
    Font(R.font.shabnam_regular, FontWeight.Normal),
    Font(R.font.shabnam_medium, FontWeight.Medium),
    Font(R.font.shabnam_bold, FontWeight.Bold)
)

private val BaseTypography = Typography()

val GateWatchTypography = Typography(
    displayLarge = BaseTypography.displayLarge.copy(fontFamily = ShabnamFontFamily),
    displayMedium = BaseTypography.displayMedium.copy(fontFamily = ShabnamFontFamily),
    displaySmall = BaseTypography.displaySmall.copy(fontFamily = ShabnamFontFamily),
    headlineLarge = BaseTypography.headlineLarge.copy(fontFamily = ShabnamFontFamily),
    headlineMedium = BaseTypography.headlineMedium.copy(fontFamily = ShabnamFontFamily),
    headlineSmall = BaseTypography.headlineSmall.copy(fontFamily = ShabnamFontFamily),
    titleLarge = BaseTypography.titleLarge.copy(fontFamily = ShabnamFontFamily),
    titleMedium = BaseTypography.titleMedium.copy(fontFamily = ShabnamFontFamily),
    titleSmall = BaseTypography.titleSmall.copy(fontFamily = ShabnamFontFamily),
    bodyLarge = BaseTypography.bodyLarge.copy(fontFamily = ShabnamFontFamily),
    bodyMedium = BaseTypography.bodyMedium.copy(fontFamily = ShabnamFontFamily),
    bodySmall = BaseTypography.bodySmall.copy(fontFamily = ShabnamFontFamily),
    labelLarge = BaseTypography.labelLarge.copy(fontFamily = ShabnamFontFamily),
    labelMedium = BaseTypography.labelMedium.copy(fontFamily = ShabnamFontFamily),
    labelSmall = BaseTypography.labelSmall.copy(fontFamily = ShabnamFontFamily)
)
