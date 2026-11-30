package org.ooni.probe.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.materialkolor.PaletteStyle
import com.materialkolor.material3.DynamicMaterialExpressiveTheme
import com.materialkolor.material3.rememberDynamicMaterialThemeState
import io.github.kdroidfilter.platformtools.darkmodedetector.isSystemInDarkMode
import org.ooni.probe.ui.onPrimaryColor
import org.ooni.probe.ui.primaryColor
import org.ooni.probe.ui.shared.LightStatusBars
import org.ooni.probe.ui.tertiaryColor

@Composable
fun AppTheme(
    useDarkTheme: Boolean? = null,
    content: @Composable () -> Unit,
) {
    LightStatusBars(false)

    val darkTheme = useDarkTheme ?: isSystemInDarkMode()

    val state = rememberDynamicMaterialThemeState(
        seedColor = primaryColor,
        isDark = darkTheme,
        style = PaletteStyle.Cmf(tertiarySeedColor = tertiaryColor),
        modifyColorScheme = { scheme ->
            scheme.copy(
                primary = if (darkTheme) scheme.primary else primaryColor,
                onPrimary = if (darkTheme) scheme.onPrimary else onPrimaryColor,
                primaryContainer = if (darkTheme) scheme.primaryContainer else primaryColor,
                onPrimaryContainer = if (darkTheme) scheme.onPrimaryContainer else onPrimaryColor,
            )
        },
    )

    CompositionLocalProvider(
        LocalCustomColors provides if (darkTheme) customColorsDark else customColorsLight,
    ) {
        DynamicMaterialExpressiveTheme(
            state = state,
            typography = AppTypography(),
            content = content,
        )
    }
}
