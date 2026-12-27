package com.raybandiscord.stream.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object AppColors {
  val Background = Color(0xFF0E1015)
  val Surface = Color(0xFF181B22)
  val Card = Color(0xFF222631)
  val CardStroke = Color(0xFF313746)
  val Blurple = Color(0xFF5865F2)
  val BlurpleHover = Color(0xFF4752C4)
  val LiveGreen = Color(0xFF23A55A)
  val DangerRed = Color(0xFFDA373C)
  val WarningAmber = Color(0xFFF0B232)
  val TextPrimary = Color(0xFFF2F3F5)
  val TextSecondary = Color(0xFFB5BAC1)
  val TextMuted = Color(0xFF80848E)
  val Overlay = Color(0xB80E1015)
}

private val DarkColors =
    darkColorScheme(
        primary = AppColors.Blurple,
        onPrimary = Color.White,
        secondary = AppColors.LiveGreen,
        onSecondary = Color.White,
        error = AppColors.DangerRed,
        onError = Color.White,
        background = AppColors.Background,
        onBackground = AppColors.TextPrimary,
        surface = AppColors.Surface,
        onSurface = AppColors.TextPrimary,
        surfaceVariant = AppColors.Card,
        onSurfaceVariant = AppColors.TextSecondary,
        outline = AppColors.CardStroke,
    )

@Composable
fun RayBanDiscordTheme(content: @Composable () -> Unit) {
  MaterialTheme(colorScheme = DarkColors, content = content)
}
