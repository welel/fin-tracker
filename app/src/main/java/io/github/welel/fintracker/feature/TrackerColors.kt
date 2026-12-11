package io.github.welel.fintracker.feature

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

internal val LightTrackerColors =
    lightColorScheme(
        primary = Color(0xFF23634E),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD8EDE1),
        onPrimaryContainer = Color(0xFF102D22),
        secondaryContainer = Color(0xFFDCEEE4),
        onSecondaryContainer = Color(0xFF163C2E),
        tertiary = Color(0xFF805600),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFFFC43D),
        onTertiaryContainer = Color(0xFF2C1D00),
        background = Color(0xFFF5F8F5),
        onBackground = Color(0xFF202923),
        surface = Color(0xFFF5F8F5),
        onSurface = Color(0xFF202923),
        surfaceVariant = Color(0xFFE0E9E2),
        onSurfaceVariant = Color(0xFF46564C),
        outline = Color(0xFF6D7B72),
        outlineVariant = Color(0xFFC0CCC2),
        surfaceContainerLow = Color.White,
        surfaceContainer = Color(0xFFEAF2EC),
        surfaceContainerHigh = Color(0xFFE5EEE7),
        surfaceContainerHighest = Color(0xFFDEE9E0),
    )

internal val DarkTrackerColors =
    darkColorScheme(
        primary = Color(0xFFA0D6BB),
        onPrimary = Color(0xFF103729),
        primaryContainer = Color(0xFF254A3C),
        onPrimaryContainer = Color(0xFFE0F5E9),
        secondary = Color(0xFFACCCB9),
        onSecondary = Color(0xFF1D362A),
        secondaryContainer = Color(0xFF365845),
        onSecondaryContainer = Color(0xFFE0F5E9),
        tertiary = Color(0xFFFFCE6B),
        onTertiary = Color(0xFF422D00),
        tertiaryContainer = Color(0xFFFFCE6B),
        onTertiaryContainer = Color(0xFF2C1D00),
        background = Color(0xFF181F1B),
        onBackground = Color(0xFFE3EBE4),
        surface = Color(0xFF181F1B),
        onSurface = Color(0xFFE3EBE4),
        surfaceVariant = Color(0xFF39473E),
        onSurfaceVariant = Color(0xFFC2CEC4),
        outline = Color(0xFF89988D),
        outlineVariant = Color(0xFF46544A),
        surfaceContainerLowest = Color(0xFF0F1511),
        surfaceContainerLow = Color(0xFF202A24),
        surfaceContainer = Color(0xFF26332B),
        surfaceContainerHigh = Color(0xFF303A30),
        surfaceContainerHighest = Color(0xFF364137),
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun trackerTopAppBarColors() =
    TopAppBarDefaults.topAppBarColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        scrolledContainerColor = MaterialTheme.colorScheme.primaryContainer,
        titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        navigationIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        actionIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    )

@Composable
internal fun trackerActionButtonColors() =
    ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    )

internal fun Color.contrastingContentColor(): Color =
    if (luminance() >= 0.179f) Color.Black else Color.White
