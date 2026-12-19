package com.example.heater

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF0B0B10)
val Panel = Color(0xFF15151C)
val PanelHigh = Color(0xFF22222D)
val Gold = Color(0xFFE6BC63)
val Ember = Color(0xFFFF6B3D)
val Cream = Color(0xFFF4EBDD)
val Mute = Color(0xFF8D8A96)
val DarkOnGold = Color(0xFF241A00)

val PremiumColors = darkColorScheme(
    primary = Gold,
    onPrimary = DarkOnGold,
    secondary = Ember,
    background = Ink,
    onBackground = Cream,
    surface = Panel,
    onSurface = Cream,
    surfaceVariant = PanelHigh,
    onSurfaceVariant = Mute,
    error = Color(0xFFFF5A5F)
)
