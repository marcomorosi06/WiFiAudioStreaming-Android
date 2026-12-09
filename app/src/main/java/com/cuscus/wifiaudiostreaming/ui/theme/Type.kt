package com.cuscus.wifiaudiostreaming.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.unit.sp
import com.cuscus.wifiaudiostreaming.R

// Set of Material typography styles to start with
val Typography = Typography(
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp
    )
    /* Other default text styles to override
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    )
    */
)

/**
 * The display face of the settings' titles: res/font/title_flex.ttf, a subset
 * of Google Sans Flex (SIL OFL 1.1; licence in assets/licenses/
 * google-sans-flex/) made by scripts/make-title-font.py, SHA-256
 * 78a62ff65120a32eae1bfe430d93a37a2e38523db30cad80cd7b41d8bc2f6ec2. Fully
 * round, wide and heavy; weight (600..1000) and width (100..151) stay
 * variable, and each weight here sets its own width. Before Android 8 the
 * variations are not applied and the font's default instance is drawn.
 * Characters the subset does not hold fall back to the system font.
 */
val TitleFamily: FontFamily by lazy {
    FontFamily(
        titleFont(weight = 640, width = 108f),
        titleFont(weight = 760, width = 116f),
        titleFont(weight = 900, width = 130f),
    )
}

@OptIn(ExperimentalTextApi::class)
private fun titleFont(weight: Int, width: Float): Font = Font(
    resId = R.font.title_flex,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width)),
)

/** A settings page's title, large. */
val SettingsPageTitle = TextStyle(fontFamily = TitleFamily, fontWeight = FontWeight(900), fontSize = 40.sp, lineHeight = 44.sp)

/** A group's title, above its rows. */
val SettingsGroupTitle = TextStyle(fontFamily = TitleFamily, fontWeight = FontWeight(760), fontSize = 20.sp, lineHeight = 24.sp)

/** A row's title. */
val SettingsRowTitle = TextStyle(fontFamily = TitleFamily, fontWeight = FontWeight(640), fontSize = 17.sp, lineHeight = 22.sp)
