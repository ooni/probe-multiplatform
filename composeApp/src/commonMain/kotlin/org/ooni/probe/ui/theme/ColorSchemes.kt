package org.ooni.probe.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import org.ooni.probe.ui.backgroundDark
import org.ooni.probe.ui.backgroundLight
import org.ooni.probe.ui.errorContainerDark
import org.ooni.probe.ui.errorContainerLight
import org.ooni.probe.ui.errorDark
import org.ooni.probe.ui.errorLight
import org.ooni.probe.ui.inverseOnSurfaceDark
import org.ooni.probe.ui.inverseOnSurfaceLight
import org.ooni.probe.ui.inversePrimaryDark
import org.ooni.probe.ui.inversePrimaryLight
import org.ooni.probe.ui.inverseSurfaceDark
import org.ooni.probe.ui.inverseSurfaceLight
import org.ooni.probe.ui.onBackgroundDark
import org.ooni.probe.ui.onBackgroundLight
import org.ooni.probe.ui.onErrorContainerDark
import org.ooni.probe.ui.onErrorContainerLight
import org.ooni.probe.ui.onErrorDark
import org.ooni.probe.ui.onErrorLight
import org.ooni.probe.ui.onPrimaryContainerDark
import org.ooni.probe.ui.onPrimaryContainerLight
import org.ooni.probe.ui.onPrimaryDark
import org.ooni.probe.ui.onPrimaryFixedDark
import org.ooni.probe.ui.onPrimaryFixedLight
import org.ooni.probe.ui.onPrimaryFixedVariantDark
import org.ooni.probe.ui.onPrimaryFixedVariantLight
import org.ooni.probe.ui.onPrimaryLight
import org.ooni.probe.ui.onSecondaryContainerDark
import org.ooni.probe.ui.onSecondaryContainerLight
import org.ooni.probe.ui.onSecondaryDark
import org.ooni.probe.ui.onSecondaryFixedDark
import org.ooni.probe.ui.onSecondaryFixedLight
import org.ooni.probe.ui.onSecondaryFixedVariantDark
import org.ooni.probe.ui.onSecondaryFixedVariantLight
import org.ooni.probe.ui.onSecondaryLight
import org.ooni.probe.ui.onSurfaceDark
import org.ooni.probe.ui.onSurfaceLight
import org.ooni.probe.ui.onSurfaceVariantDark
import org.ooni.probe.ui.onSurfaceVariantLight
import org.ooni.probe.ui.onTertiaryContainerDark
import org.ooni.probe.ui.onTertiaryContainerLight
import org.ooni.probe.ui.onTertiaryDark
import org.ooni.probe.ui.onTertiaryFixedDark
import org.ooni.probe.ui.onTertiaryFixedLight
import org.ooni.probe.ui.onTertiaryFixedVariantDark
import org.ooni.probe.ui.onTertiaryFixedVariantLight
import org.ooni.probe.ui.onTertiaryLight
import org.ooni.probe.ui.outlineDark
import org.ooni.probe.ui.outlineLight
import org.ooni.probe.ui.outlineVariantDark
import org.ooni.probe.ui.outlineVariantLight
import org.ooni.probe.ui.primaryContainerDark
import org.ooni.probe.ui.primaryContainerLight
import org.ooni.probe.ui.primaryDark
import org.ooni.probe.ui.primaryFixedDark
import org.ooni.probe.ui.primaryFixedDimDark
import org.ooni.probe.ui.primaryFixedDimLight
import org.ooni.probe.ui.primaryFixedLight
import org.ooni.probe.ui.primaryLight
import org.ooni.probe.ui.scrimDark
import org.ooni.probe.ui.scrimLight
import org.ooni.probe.ui.secondaryContainerDark
import org.ooni.probe.ui.secondaryContainerLight
import org.ooni.probe.ui.secondaryDark
import org.ooni.probe.ui.secondaryFixedDark
import org.ooni.probe.ui.secondaryFixedDimDark
import org.ooni.probe.ui.secondaryFixedDimLight
import org.ooni.probe.ui.secondaryFixedLight
import org.ooni.probe.ui.secondaryLight
import org.ooni.probe.ui.surfaceBrightDark
import org.ooni.probe.ui.surfaceBrightLight
import org.ooni.probe.ui.surfaceContainerDark
import org.ooni.probe.ui.surfaceContainerHighDark
import org.ooni.probe.ui.surfaceContainerHighLight
import org.ooni.probe.ui.surfaceContainerHighestDark
import org.ooni.probe.ui.surfaceContainerHighestLight
import org.ooni.probe.ui.surfaceContainerLight
import org.ooni.probe.ui.surfaceContainerLowDark
import org.ooni.probe.ui.surfaceContainerLowLight
import org.ooni.probe.ui.surfaceContainerLowestDark
import org.ooni.probe.ui.surfaceContainerLowestLight
import org.ooni.probe.ui.surfaceDark
import org.ooni.probe.ui.surfaceDimDark
import org.ooni.probe.ui.surfaceDimLight
import org.ooni.probe.ui.surfaceLight
import org.ooni.probe.ui.surfaceTintDark
import org.ooni.probe.ui.surfaceTintLight
import org.ooni.probe.ui.surfaceVariantDark
import org.ooni.probe.ui.surfaceVariantLight
import org.ooni.probe.ui.tertiaryContainerDark
import org.ooni.probe.ui.tertiaryContainerLight
import org.ooni.probe.ui.tertiaryDark
import org.ooni.probe.ui.tertiaryFixedDark
import org.ooni.probe.ui.tertiaryFixedDimDark
import org.ooni.probe.ui.tertiaryFixedDimLight
import org.ooni.probe.ui.tertiaryFixedLight
import org.ooni.probe.ui.tertiaryLight

val lightScheme = lightColorScheme(
    primary = primaryLight,
    onPrimary = onPrimaryLight,
    primaryContainer = primaryContainerLight,
    onPrimaryContainer = onPrimaryContainerLight,
    inversePrimary = inversePrimaryLight,
    secondary = secondaryLight,
    onSecondary = onSecondaryLight,
    secondaryContainer = secondaryContainerLight,
    onSecondaryContainer = onSecondaryContainerLight,
    tertiary = tertiaryLight,
    onTertiary = onTertiaryLight,
    tertiaryContainer = tertiaryContainerLight,
    onTertiaryContainer = onTertiaryContainerLight,
    background = backgroundLight,
    onBackground = onBackgroundLight,
    surface = surfaceLight,
    onSurface = onSurfaceLight,
    surfaceVariant = surfaceVariantLight,
    onSurfaceVariant = onSurfaceVariantLight,
    surfaceTint = surfaceTintLight,
    inverseSurface = inverseSurfaceLight,
    inverseOnSurface = inverseOnSurfaceLight,
    error = errorLight,
    onError = onErrorLight,
    errorContainer = errorContainerLight,
    onErrorContainer = onErrorContainerLight,
    outline = outlineLight,
    outlineVariant = outlineVariantLight,
    scrim = scrimLight,
    surfaceBright = surfaceBrightLight,
    surfaceContainer = surfaceContainerLight,
    surfaceContainerHigh = surfaceContainerHighLight,
    surfaceContainerHighest = surfaceContainerHighestLight,
    surfaceContainerLow = surfaceContainerLowLight,
    surfaceContainerLowest = surfaceContainerLowestLight,
    surfaceDim = surfaceDimLight,
    primaryFixed = primaryFixedLight,
    primaryFixedDim = primaryFixedDimLight,
    onPrimaryFixed = onPrimaryFixedLight,
    onPrimaryFixedVariant = onPrimaryFixedVariantLight,
    secondaryFixed = secondaryFixedLight,
    secondaryFixedDim = secondaryFixedDimLight,
    onSecondaryFixed = onSecondaryFixedLight,
    onSecondaryFixedVariant = onSecondaryFixedVariantLight,
    tertiaryFixed = tertiaryFixedLight,
    tertiaryFixedDim = tertiaryFixedDimLight,
    onTertiaryFixed = onTertiaryFixedLight,
    onTertiaryFixedVariant = onTertiaryFixedVariantLight,
)
val darkScheme = darkColorScheme(
    primary = primaryDark,
    onPrimary = onPrimaryDark,
    primaryContainer = primaryContainerDark,
    onPrimaryContainer = onPrimaryContainerDark,
    inversePrimary = inversePrimaryDark,
    secondary = secondaryDark,
    onSecondary = onSecondaryDark,
    secondaryContainer = secondaryContainerDark,
    onSecondaryContainer = onSecondaryContainerDark,
    tertiary = tertiaryDark,
    onTertiary = onTertiaryDark,
    tertiaryContainer = tertiaryContainerDark,
    onTertiaryContainer = onTertiaryContainerDark,
    background = backgroundDark,
    onBackground = onBackgroundDark,
    surface = surfaceDark,
    onSurface = onSurfaceDark,
    surfaceVariant = surfaceVariantDark,
    onSurfaceVariant = onSurfaceVariantDark,
    surfaceTint = surfaceTintDark,
    inverseSurface = inverseSurfaceDark,
    inverseOnSurface = inverseOnSurfaceDark,
    error = errorDark,
    onError = onErrorDark,
    errorContainer = errorContainerDark,
    onErrorContainer = onErrorContainerDark,
    outline = outlineDark,
    outlineVariant = outlineVariantDark,
    scrim = scrimDark,
    surfaceBright = surfaceBrightDark,
    surfaceContainer = surfaceContainerDark,
    surfaceContainerHigh = surfaceContainerHighDark,
    surfaceContainerHighest = surfaceContainerHighestDark,
    surfaceContainerLow = surfaceContainerLowDark,
    surfaceContainerLowest = surfaceContainerLowestDark,
    surfaceDim = surfaceDimDark,
    primaryFixed = primaryFixedDark,
    primaryFixedDim = primaryFixedDimDark,
    onPrimaryFixed = onPrimaryFixedDark,
    onPrimaryFixedVariant = onPrimaryFixedVariantDark,
    secondaryFixed = secondaryFixedDark,
    secondaryFixedDim = secondaryFixedDimDark,
    onSecondaryFixed = onSecondaryFixedDark,
    onSecondaryFixedVariant = onSecondaryFixedVariantDark,
    tertiaryFixed = tertiaryFixedDark,
    tertiaryFixedDim = tertiaryFixedDimDark,
    onTertiaryFixed = onTertiaryFixedDark,
    onTertiaryFixedVariant = onTertiaryFixedVariantDark,
)
