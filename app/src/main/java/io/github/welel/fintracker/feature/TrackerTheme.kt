package io.github.welel.fintracker.feature

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val BaseTypography = Typography()

private val TrackerTypography =
    BaseTypography.copy(
        headlineLarge = BaseTypography.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
        headlineMedium = BaseTypography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = BaseTypography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = BaseTypography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    )

private val TrackerShapes =
    Shapes(
        small = RoundedCornerShape(8.dp),
        medium = RoundedCornerShape(12.dp),
        large = RoundedCornerShape(20.dp),
    )

@Composable
internal fun TrackerTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkTrackerColors else LightTrackerColors,
        typography = TrackerTypography,
        shapes = TrackerShapes,
        content = content,
    )
}
