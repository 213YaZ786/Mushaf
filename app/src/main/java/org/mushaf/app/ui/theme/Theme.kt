package org.mushaf.app.ui.theme

import org.mushaf.app.R
import androidx.compose.ui.res.stringResource
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

/** Material 3 with the wallpaper's colours, the same way as the other apps. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MushafTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    pureBlack: Boolean = false,
    textScale: Float = 1f,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colors = when {
        // minSdk is 31, so dynamic colour is always available. The flag exists
        // for the fallback palette, should it ever be offered as a choice.
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> MushafDarkColors
        else -> MushafLightColors
    }.let { scheme ->
        if (darkTheme && pureBlack) {
            scheme.copy(
                background = Color.Black,
                surface = Color.Black,
                surfaceContainerLowest = Color.Black
            )
        } else {
            scheme
        }
    }

    val typography = remember(textScale) { MushafTypography.scaled(textScale) }

    // Material 3 Expressive's springs, as the sister apps.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
    MaterialExpressiveTheme(colorScheme = colors, motionScheme = MotionScheme.expressive(), typography = typography, content = content)
}

/** Text size steps offered in Settings. Applied on top of Android's own font size. */
val TEXT_SCALES = listOf(0.9f, 1f, 1.15f, 1.3f)

@androidx.compose.runtime.Composable
fun textScaleLabel(scale: Float): String = when (scale) {
    0.9f -> stringResource(R.string.size_small)
    1f -> stringResource(R.string.size_default)
    1.15f -> stringResource(R.string.size_large)
    1.3f -> stringResource(R.string.size_largest)
    else -> "${(scale * 100).toInt()}%"
}

/**
 * Every style scaled by [factor], line height included so lines keep their
 * rhythm. Scaling the typography rather than the density leaves icons,
 * padding and touch targets alone, only words grow.
 */
fun Typography.scaled(factor: Float): Typography {
    if (factor == 1f) return this
    // Small never goes under 14 sp, the least a text is read at.
    fun TextStyle.s() = copy(
        fontSize = if (fontSize.isSpecified) (fontSize.value * factor).coerceAtLeast(14f).sp else fontSize,
        lineHeight = if (lineHeight.isSpecified) lineHeight * factor else lineHeight
    )
    return copy(
        displayLarge = displayLarge.s(),
        displayMedium = displayMedium.s(),
        displaySmall = displaySmall.s(),
        headlineLarge = headlineLarge.s(),
        headlineMedium = headlineMedium.s(),
        headlineSmall = headlineSmall.s(),
        titleLarge = titleLarge.s(),
        titleMedium = titleMedium.s(),
        titleSmall = titleSmall.s(),
        bodyLarge = bodyLarge.s(),
        bodyMedium = bodyMedium.s(),
        bodySmall = bodySmall.s(),
        labelLarge = labelLarge.s(),
        labelMedium = labelMedium.s(),
        labelSmall = labelSmall.s()
    )
}
