package com.lookup.skyguide.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Night = Color(0xFF070B16)
val NightCard = Color(0xFF101828)
val NightCard2 = Color(0xFF172238)
val Accent = Color(0xFF7FB2FF)
val Gold = Color(0xFFFFC857)
val Danger = Color(0xFFFF6B6B)
val Good = Color(0xFF5BD68A)

private val scheme = darkColorScheme(
    primary = Accent, onPrimary = Color(0xFF00203F), secondary = Gold,
    background = Night, surface = NightCard, onSurface = Color(0xFFE6ECF7),
    surfaceVariant = NightCard2, onSurfaceVariant = Color(0xFFB7C2D9),
    error = Danger
)

@Composable
fun SkyTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme, content = content)
