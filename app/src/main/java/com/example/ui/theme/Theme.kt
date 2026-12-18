package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme =
  lightColorScheme(
    primary = WhatsUpGreen,
    onPrimary = PureWhite,
    primaryContainer = GreenMintContainer,
    onPrimaryContainer = GreenOnContainer,
    secondary = WhatsUpDeepGreen,
    onSecondary = PureWhite,
    secondaryContainer = GreenMintContainer,
    onSecondaryContainer = GreenOnContainer,
    tertiary = AmberWarning,
    onTertiary = PureWhite,
    tertiaryContainer = AmberLightContainer,
    onTertiaryContainer = AmberOnLightContainer,
    error = SirenCrimson,
    onError = PureWhite,
    errorContainer = SirenLightContainer,
    onErrorContainer = SirenOnLightContainer,
    background = PureWhite,
    onBackground = PureBlack,
    surface = PureWhite,
    onSurface = PureBlack,
    surfaceVariant = SoftMintSurface,
    onSurfaceVariant = CharcoalBlack,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = SoftMintSurface,
    surfaceContainer = SoftMintHigh,
    surfaceContainerHigh = Color(0xFFD7F2DF),
    outline = CrispGreenBorder,
    outlineVariant = SubtleMintDivider,
  )

private val DarkColorScheme =
  darkColorScheme(
    primary = EmeraldSignal,
    onPrimary = Color(0xFF032318),
    primaryContainer = EmeraldDarkContainer,
    onPrimaryContainer = EmeraldOnDarkContainer,
    secondary = WhatsUpBrightGreen,
    onSecondary = Color(0xFF032318),
    secondaryContainer = EmeraldDarkContainer,
    onSecondaryContainer = EmeraldOnDarkContainer,
    tertiary = AmberWarning,
    onTertiary = Color(0xFF2B1A02),
    tertiaryContainer = Color(0xFF3D2807),
    onTertiaryContainer = Color(0xFFFDE68A),
    error = SirenCrimson,
    onError = Color.White,
    errorContainer = Color(0xFF450E16),
    onErrorContainer = Color(0xFFFECDD3),
    background = ObsidianBg,
    onBackground = Color(0xFFEAF2FA),
    surface = ObsidianSurface,
    onSurface = Color(0xFFEAF2FA),
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = Color(0xFF9CB0C9),
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF1D2C3F),
  )

val PingGuardShapes =
  Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
  )

@Composable
fun PingGuardTheme(
  darkTheme: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    shapes = PingGuardShapes,
    content = content,
  )
}
