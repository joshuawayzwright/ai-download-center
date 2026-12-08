package au.com.thesoloserviceprovider.solo.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import au.com.thesoloserviceprovider.solo.R

/**
 * SOLO brand lock palette: charcoal, weathered steel, burnished gold, electric blue. There is a
 * dark set (the original look) and a light set. Every text colour meets WCAG AA (4.5:1) on the
 * backgrounds it is used on; in the light set the gold used for text and icons is a deeper,
 * burnished gold, while the gold gradient (message bubbles, Send) stays the brand gold.
 */
@Immutable
data class SoloPalette(
  val isDark: Boolean,
  val Charcoal: Color,
  val Night: Color,
  val Surface: Color,
  val SurfaceHigh: Color,
  val Outline: Color,
  val Gold: Color,
  val GoldBright: Color,
  val GoldDeep: Color,
  val Blue: Color,
  val BlueGlow: Color,
  val Steel: Color,
  val Text: Color,
  val TextMuted: Color,
  val OnGold: Color,
  val Error: Color,
  val CodeBg: Color,
  val CodeText: Color,
) {
  /** The brand gold, the same in both themes; text on it uses [OnGold]. */
  val GoldGradient: Brush = Brush.linearGradient(listOf(BrandGold.Bright, BrandGold.Gold, BrandGold.Deep))
  val AuraGradient: Brush = Brush.sweepGradient(listOf(Blue, BrandGold.Gold, BlueGlow, BrandGold.Bright, Blue))
}

private object BrandGold {
  val Gold = Color(0xFFD4AF37)
  val Bright = Color(0xFFF2CF6A)
  val Deep = Color(0xFF9C7420)
}

val DarkSolo = SoloPalette(
  isDark = true,
  Charcoal = Color(0xFF0A0A0A),
  Night = Color(0xFF05080C),
  Surface = Color(0xFF11161C),
  SurfaceHigh = Color(0xFF19202A),
  Outline = Color(0xFF26303B),
  Gold = BrandGold.Gold,
  GoldBright = BrandGold.Bright,
  GoldDeep = BrandGold.Deep,
  Blue = Color(0xFF0087FF),
  BlueGlow = Color(0xFF39A7FF),
  Steel = Color(0xFF8A8F98),
  Text = Color(0xFFF2F3F5),
  TextMuted = Color(0xFFA9AEB6),
  OnGold = Color(0xFF141004),
  Error = Color(0xFFFF8A80),
  CodeBg = Color(0xFF0B1016),
  CodeText = Color(0xFFE8C766),
)

/** Warm paper background, white cards, charcoal text and burnished-gold accents. */
val LightSolo = SoloPalette(
  isDark = false,
  Charcoal = Color(0xFF0A0A0A),
  Night = Color(0xFFF6F4EF),
  Surface = Color(0xFFFFFFFF),
  SurfaceHigh = Color(0xFFECE7DC),
  Outline = Color(0xFFD9D2C3),
  Gold = Color(0xFF86620F),
  GoldBright = Color(0xFF7A5708),
  GoldDeep = Color(0xFFB08A2E),
  Blue = Color(0xFF0062C4),
  BlueGlow = Color(0xFF2F8BE6),
  Steel = Color(0xFF5C636D),
  Text = Color(0xFF16191E),
  TextMuted = Color(0xFF4B515A),
  OnGold = Color(0xFF141004),
  Error = Color(0xFFB3261E),
  CodeBg = Color(0xFFF3EFE6),
  CodeText = Color(0xFF6E4F0A),
)

val LocalSolo = staticCompositionLocalOf { DarkSolo }

/** The SOLO colours for the current theme (light or dark). */
val Solo: SoloPalette
  @Composable @ReadOnlyComposable get() = LocalSolo.current

/**
 * Edge to edge (enforced from Android 15): the status bar, navigation bar and any display
 * cutout (camera notch or hole) together. Every screen pads its content with these, so nothing
 * sits under the status bar, the gesture bar or a cutout, in portrait or landscape.
 */
object SoloInsets {
  val bars: WindowInsets @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)
  /** For top app bars: the status bar and cutout on top, plus side cutouts in landscape. */
  val top: WindowInsets @Composable get() = bars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
  /** For bottom bars (composer, voice bar): the navigation bar plus side cutouts in landscape. */
  val bottom: WindowInsets @Composable get() = bars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
  /** For the conversation drawer, which opens from the start edge. */
  val drawer: WindowInsets @Composable get() = bars.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)
}

val Inter = FontFamily(
  Font(R.font.inter_regular, FontWeight.Normal),
  Font(R.font.inter_medium, FontWeight.Medium),
  Font(R.font.inter_semibold, FontWeight.SemiBold),
  Font(R.font.inter_display_bold, FontWeight.Bold),
)

private val SoloTypography = Typography(
  displaySmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp),
  headlineSmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
  titleLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = 0.6.sp),
  titleMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 24.sp),
  titleSmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
  bodyLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 25.sp),
  bodyMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp),
  bodySmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
  labelLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.2.sp),
  labelMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp),
  labelSmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp, letterSpacing = 0.5.sp),
)

private fun colorScheme(p: SoloPalette) = if (p.isDark) darkColorScheme(
  primary = p.Gold,
  onPrimary = p.OnGold,
  primaryContainer = p.GoldDeep,
  onPrimaryContainer = p.Text,
  secondary = p.Blue,
  onSecondary = Color.White,
  tertiary = p.BlueGlow,
  background = p.Night,
  onBackground = p.Text,
  surface = p.Night,
  onSurface = p.Text,
  surfaceVariant = p.SurfaceHigh,
  onSurfaceVariant = p.TextMuted,
  surfaceContainer = p.Surface,
  surfaceContainerHigh = p.SurfaceHigh,
  surfaceContainerHighest = p.SurfaceHigh,
  surfaceContainerLow = p.Surface,
  outline = p.Outline,
  outlineVariant = p.Outline,
  error = p.Error,
) else lightColorScheme(
  primary = p.Gold,
  onPrimary = Color.White,
  primaryContainer = Color(0xFFF6E7B8),
  onPrimaryContainer = p.Text,
  secondary = p.Blue,
  onSecondary = Color.White,
  tertiary = p.BlueGlow,
  background = p.Night,
  onBackground = p.Text,
  surface = p.Night,
  onSurface = p.Text,
  surfaceVariant = p.SurfaceHigh,
  onSurfaceVariant = p.TextMuted,
  surfaceContainer = p.Surface,
  surfaceContainerHigh = p.Surface,
  surfaceContainerHighest = p.SurfaceHigh,
  surfaceContainerLow = p.Surface,
  outline = p.Outline,
  outlineVariant = p.Outline,
  error = p.Error,
  inverseSurface = Color(0xFF1F2329),
  inverseOnSurface = Color(0xFFF2F3F5),
  inversePrimary = BrandGold.Bright,
)

/** [dark] picks the palette; the app passes the user's Appearance choice, resolved against the system. */
@Composable
fun SoloTheme(dark: Boolean = true, content: @Composable () -> Unit) {
  val palette = if (dark) DarkSolo else LightSolo
  CompositionLocalProvider(LocalSolo provides palette) {
    MaterialTheme(colorScheme = colorScheme(palette), typography = SoloTypography, content = content)
  }
}
