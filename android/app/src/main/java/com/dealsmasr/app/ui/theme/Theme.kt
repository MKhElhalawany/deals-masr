package com.dealsmasr.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dealsmasr.app.R
import com.dealsmasr.app.data.ThemeMode

/*
 * Visual identity v3 — «نيل نوار» (Nile Noir)
 * Night ink background, Nile gold for money and highlights, royal violet as the brand colour, coral for discounts.
 * One Arabic typeface everywhere: Cairo (SIL Open Font License, assets/licenses/Cairo-OFL.txt).
 */
val Brand = Color(0xFF6D5BFF)        // royal violet
val BrandDark = Color(0xFF1B1446)
val Gold = Color(0xFFE9B949)         // Nile gold
val GoldLight = Color(0xFFF6D77F)
val Coral = Color(0xFFFF5A5F)        // discount
val Ink = Color(0xFF14121F)
val Night = Color(0xFF09080F)
val SheinBlack = Color(0xFF111111)
val Success = Color(0xFF22C27A)

/** Signature gradients. */
object Aurora {
    val brand = Brush.linearGradient(listOf(Color(0xFF7B61FF), Color(0xFF4F46E5), Color(0xFF2B1B7A)))
    val gold = Brush.linearGradient(listOf(Color(0xFFF6D77F), Color(0xFFE9B949), Color(0xFFC98B1E)))
    val deal = Brush.linearGradient(listOf(Color(0xFFFF7A59), Color(0xFFFF3D6E)))
    val hot = Brush.linearGradient(listOf(Color(0xFFFF3D6E), Color(0xFFB5179E)))
}

/** Badge colour per tier key: ميجا = gold, سوبر = magenta, ساخن = coral, خصم = green. */
fun tierColor(key: String?): Color = when (key) {
    "mega" -> Color(0xFFD49A1E)
    "super" -> Color(0xFFC2185B)
    "hot" -> Coral
    "deal" -> Color(0xFF1E9E63)
    else -> Color(0xFF5F6B85)
}

val Cairo = FontFamily(
    Font(R.font.cairo, FontWeight.Normal),
    Font(R.font.cairo, FontWeight.Medium),
    Font(R.font.cairo, FontWeight.SemiBold),
    Font(R.font.cairo, FontWeight.Bold),
    Font(R.font.cairo, FontWeight.ExtraBold),
    Font(R.font.cairo, FontWeight.Black),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF5B48F2),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE9E5FF),
    onPrimaryContainer = BrandDark,
    secondary = Color(0xFFB7801A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFF1CF),
    onSecondaryContainer = Color(0xFF3B2A00),
    tertiary = Coral,
    background = Color(0xFFF7F6FC),
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = Color(0xFFF0EEF8),
    onSurfaceVariant = Color(0xFF615C74),
    outline = Color(0xFFDEDAEE),
    error = Color(0xFFC62828),
)

private val DarkColors = darkColorScheme(
    primary = Gold,
    onPrimary = Color(0xFF2A1C00),
    primaryContainer = Color(0xFF3A2C0C),
    onPrimaryContainer = Color(0xFFFCEBC2),
    secondary = Color(0xFFA89CFF),
    onSecondary = BrandDark,
    secondaryContainer = Color(0xFF241D55),
    onSecondaryContainer = Color(0xFFE4E0FF),
    tertiary = Color(0xFFFF8A80),
    background = Night,
    onBackground = Color(0xFFF1EFF8),
    surface = Color(0xFF13121C),
    onSurface = Color(0xFFF1EFF8),
    surfaceVariant = Color(0xFF1D1B2B),
    onSurfaceVariant = Color(0xFFB4AFC8),
    surfaceContainer = Color(0xFF16151F),
    surfaceContainerHigh = Color(0xFF1D1B2B),
    surfaceContainerLow = Color(0xFF110F18),
    outline = Color(0xFF2E2B44),
    outlineVariant = Color(0xFF242236),
)

private fun TextStyle.cairo(weight: FontWeight? = null, size: Int? = null) =
    copy(fontFamily = Cairo, fontWeight = weight ?: fontWeight, fontSize = size?.sp ?: fontSize, letterSpacing = 0.sp)

private val AppTypography = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.cairo(FontWeight.Black), displayMedium = t.displayMedium.cairo(FontWeight.Black),
        displaySmall = t.displaySmall.cairo(FontWeight.Black),
        headlineLarge = t.headlineLarge.cairo(FontWeight.Black), headlineMedium = t.headlineMedium.cairo(FontWeight.Black),
        headlineSmall = t.headlineSmall.cairo(FontWeight.ExtraBold),
        titleLarge = t.titleLarge.cairo(FontWeight.ExtraBold), titleMedium = t.titleMedium.cairo(FontWeight.Bold),
        titleSmall = t.titleSmall.cairo(FontWeight.Bold),
        bodyLarge = t.bodyLarge.cairo(), bodyMedium = t.bodyMedium.cairo(), bodySmall = t.bodySmall.cairo(),
        labelLarge = t.labelLarge.cairo(FontWeight.SemiBold), labelMedium = t.labelMedium.cairo(FontWeight.SemiBold),
        labelSmall = t.labelSmall.cairo(FontWeight.Medium, 11),
    )
}

private val AppShapes = androidx.compose.material3.Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(26.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(32.dp),
)

@Composable
fun DealsTheme(mode: ThemeMode = ThemeMode.SYSTEM, language: String = "ar", content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    // Arabic-first: RTL regardless of the device language; English (chosen in Settings) is LTR.
    CompositionLocalProvider(
        LocalLayoutDirection provides if (language == "en") LayoutDirection.Ltr else LayoutDirection.Rtl,
        com.dealsmasr.app.ui.i18n.LocalLang provides language,
    ) {
        MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = AppTypography, shapes = AppShapes, content = content)
    }
}
