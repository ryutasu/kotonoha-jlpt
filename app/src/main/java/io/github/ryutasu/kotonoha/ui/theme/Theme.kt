package io.github.ryutasu.kotonoha.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.Font as ResFont
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.Font
import androidx.compose.ui.text.googlefonts.GoogleFont
import androidx.compose.ui.unit.sp
import io.github.ryutasu.kotonoha.R

// Palette from the design canvas: paper, leaf green, vermilion.
object Kc {
    val Paper = Color(0xFFF7F5EF)
    val Card = Color(0xFFFFFFFF)
    val Ink = Color(0xFF1C1F1D)
    val Muted = Color(0xFF5F6661)
    val Subtle = Color(0xFF4A504C)
    val Line = Color(0xFFE4E0D5)
    val Divider = Color(0xFFEEEBE3)
    val Leaf = Color(0xFF2F6B4F)
    val LeafDark = Color(0xFF1F4A36)
    val LeafTint = Color(0xFFE6EFE9)
    val Chip = Color(0xFFF1EEE6)
    val Vermilion = Color(0xFFC8553D)
    val Forget = Color(0xFF8E3526)
    val ForgetBg = Color(0xFFFBF1EE)
    val ForgetLine = Color(0xFFE8C9C1)
    val Highlight = Color(0xFFFBE7A1)
    val Grid = Color(0xFFE4D8C2)
}

private val provider = GoogleFont.Provider(
    providerAuthority = "com.google.android.gms.fonts",
    providerPackage = "com.google.android.gms",
    certificates = R.array.com_google_android_gms_fonts_certs,
)

/** Japanese serif for headwords and example sentences, bundled (variable font, see tools/subset_font.py). */
val SerifJp = FontFamily(
    ResFont(R.font.noto_serif_jp, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    ResFont(R.font.noto_serif_jp, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
)

/** Traditional Chinese UI text. */
val SansTc = FontFamily(
    Font(GoogleFont("Noto Sans TC"), provider, FontWeight.Normal),
    Font(GoogleFont("Noto Sans TC"), provider, FontWeight.Medium),
    Font(GoogleFont("Noto Sans TC"), provider, FontWeight.Bold),
)

private fun t(size: Int, weight: FontWeight = FontWeight.Normal, line: Int = (size * 1.5).toInt()) =
    TextStyle(fontFamily = SansTc, fontSize = size.sp, fontWeight = weight, lineHeight = line.sp)

private val typography = Typography(
    headlineMedium = TextStyle(fontFamily = SerifJp, fontSize = 26.sp, fontWeight = FontWeight.Bold),
    titleLarge = t(20, FontWeight.Bold),
    titleMedium = t(18, FontWeight.Bold),
    bodyLarge = t(15, FontWeight.Medium),
    bodyMedium = t(14),
    bodySmall = t(13),
    labelLarge = t(15, FontWeight.Bold),
    labelMedium = t(12, FontWeight.Medium),
    labelSmall = t(12),
)

@Composable
fun KotonohaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Kc.Leaf,
            onPrimary = Kc.Paper,
            primaryContainer = Kc.LeafTint,
            onPrimaryContainer = Kc.LeafDark,
            secondary = Kc.Vermilion,
            background = Kc.Paper,
            onBackground = Kc.Ink,
            surface = Kc.Paper,
            onSurface = Kc.Ink,
            surfaceVariant = Kc.Chip,
            onSurfaceVariant = Kc.Muted,
            surfaceContainer = Kc.Card,
            outline = Kc.Line,
            outlineVariant = Kc.Divider,
            error = Kc.Forget,
        ),
        typography = typography,
        content = content,
    )
}
