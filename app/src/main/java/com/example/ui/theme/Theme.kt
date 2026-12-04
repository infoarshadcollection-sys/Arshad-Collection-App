package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
  primary = GoldPrimary,
  onPrimary = PureBlack,
  primaryContainer = GoldLight,
  onPrimaryContainer = PureBlack,
  secondary = GoldDark,
  onSecondary = PureWhite,
  secondaryContainer = LightSurfaceVariant,
  onSecondaryContainer = PureBlack,
  tertiary = GoldWarm,
  onTertiary = PureBlack,
  background = PureWhite,
  onBackground = PureBlack,
  surface = PureWhite,
  onSurface = PureBlack,
  surfaceVariant = LightSurfaceVariant,
  onSurfaceVariant = TextSecondaryLight,
  outline = LightCardBorder,
  outlineVariant = LightDivider,
  error = RedDiscount,
  onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
  primary = GoldPrimary,
  onPrimary = PureBlack,
  primaryContainer = GoldDark,
  onPrimaryContainer = GoldLight,
  secondary = GoldWarm,
  onSecondary = PureBlack,
  secondaryContainer = BlackSurfaceVariant,
  onSecondaryContainer = GoldLight,
  tertiary = GoldLight,
  onTertiary = PureBlack,
  background = BlackMain,
  onBackground = TextPrimaryDark,
  surface = BlackSurface,
  onSurface = TextPrimaryDark,
  surfaceVariant = BlackSurfaceVariant,
  onSurfaceVariant = TextSecondaryDark,
  outline = BlackCardBorder,
  outlineVariant = BlackDivider,
  error = RedDiscount,
  onError = Color.White
)

@Composable
fun ArshadCollectionTheme(
  darkTheme: Boolean = false,
  content: @Composable () -> Unit
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    content = content
  )
}
