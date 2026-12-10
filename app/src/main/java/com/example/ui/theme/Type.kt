package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

val YekanBakhDisplayFontFamily = FontFamily(
    Font(R.font.yekanbakhfanum_extrablack, FontWeight.Bold),
    Font(R.font.yekanbakhfanum_extrablack, FontWeight.ExtraBold),
    Font(R.font.yekanbakhfanum_extrablack, FontWeight.Black)
)

val IranYekanXFontFamily = FontFamily(
    Font(R.font.iranyekanxfanum_medium, FontWeight.Thin),
    Font(R.font.iranyekanxfanum_medium, FontWeight.ExtraLight),
    Font(R.font.iranyekanxfanum_medium, FontWeight.Light),
    Font(R.font.iranyekanxfanum_medium, FontWeight.Normal),
    Font(R.font.iranyekanxfanum_medium, FontWeight.Medium),
    Font(R.font.iranyekanxfanum_bold, FontWeight.SemiBold),
    Font(R.font.iranyekanxfanum_bold, FontWeight.Bold),
    Font(R.font.yekanbakhfanum_extrablack, FontWeight.ExtraBold),
    Font(R.font.yekanbakhfanum_extrablack, FontWeight.Black)
)

val SfProDisplayFontFamily = FontFamily(
    Font(R.font.sfprodisplay_bold, FontWeight.Medium),
    Font(R.font.sfprodisplay_bold, FontWeight.SemiBold),
    Font(R.font.sfprodisplay_bold, FontWeight.Bold)
)

val RobotoNumericFontFamily = FontFamily(
    Font(R.font.roboto_medium, FontWeight.Normal),
    Font(R.font.roboto_medium, FontWeight.Medium)
)

val Typography = Typography(
    displayLarge = TextStyle(
        fontFamily = YekanBakhDisplayFontFamily,
        fontWeight = FontWeight.Black,
        fontSize = 34.sp,
        lineHeight = 44.sp
    ),
    displayMedium = TextStyle(
        fontFamily = YekanBakhDisplayFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 28.sp,
        lineHeight = 36.sp
    ),
    displaySmall = TextStyle(
        fontFamily = YekanBakhDisplayFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 24.sp,
        lineHeight = 32.sp
    ),
    headlineLarge = TextStyle(
        fontFamily = YekanBakhDisplayFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 24.sp,
        lineHeight = 32.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = YekanBakhDisplayFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 21.sp,
        lineHeight = 28.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 26.sp
    ),
    titleLarge = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 23.sp
    ),
    titleSmall = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 23.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp
    ),
    bodySmall = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelSmall = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp
    )
)
