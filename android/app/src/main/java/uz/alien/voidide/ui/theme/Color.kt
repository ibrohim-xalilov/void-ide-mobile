package uz.alien.voidide.ui.theme

import androidx.compose.ui.graphics.Color

/*
 * Void IDE's palette, built from the brand: charcoal, near-white and orange (the launcher icon,
 * the splash and the welcome screen use the same values from res/values(-night)/colors.xml;
 * BrandColorsTest keeps the two in step).
 *
 * The interface is monochrome: charcoal ink on near-white by day, near-white ink on charcoal by
 * night. Orange is the signature and is used sparingly, so it keeps meaning something: the Run
 * button, the cursor, the running state, the current item. A brand colour everywhere stops
 * being one.
 *
 * Surfaces step away from the background in the background's own (slightly cool) hue.
 * The code editor has its own themes and does not use these colours.
 */

/** The brand orange. Charcoal text on it reads at about 7.6:1. */
val BrandOrange = Color(0xFFFD9000)

/** Brand charcoal: the day ink and the night background. */
val BrandCharcoal = Color(0xFF181A1F)

/** Brand near-white: the day background. */
val BrandPaper = Color(0xFFFAFAFA)

/** Brand near-white ink of the night (the icon's night glyph). */
val BrandPaperNight = Color(0xFFF5F5F4)

// Day: near-white background (= splash), white cards, hairline borders, charcoal ink.
internal val DayBackground = BrandPaper
internal val DaySurfaceLow = Color(0xFFFFFFFF)          // cards
internal val DaySurface = Color(0xFFF3F4F5)
internal val DaySurfaceHigh = Color(0xFFECEDEF)
internal val DaySurfaceHighest = Color(0xFFE4E5E8)
internal val DayOnSurface = BrandCharcoal
internal val DayOnSurfaceVariant = Color(0xFF62656D)    // 5.6:1 on the background
internal val DayOutline = Color(0xFFCFD1D6)
internal val DayOutlineVariant = Color(0xFFE3E4E7)
/** Orange dark enough to be read as text on the day background (5.3:1). */
internal val DayBrandText = Color(0xFFA35200)
internal val DayError = Color(0xFFC62828)

// Night: charcoal background (= splash), cards a step lighter, hairline borders, near-white ink.
internal val NightBackground = BrandCharcoal
internal val NightSurfaceLow = Color(0xFF1F2127)        // cards
internal val NightSurface = Color(0xFF24262D)
internal val NightSurfaceHigh = Color(0xFF2B2E35)
internal val NightSurfaceHighest = Color(0xFF33363E)
internal val NightOnSurface = BrandPaperNight
internal val NightOnSurfaceVariant = Color(0xFF9A9DA6)  // 6.4:1 on the background
internal val NightOutline = Color(0xFF3D4048)
internal val NightOutlineVariant = Color(0xFF2C2F36)
internal val NightBrandText = BrandOrange
internal val NightError = Color(0xFFFF6B6B)
