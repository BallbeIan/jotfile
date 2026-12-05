package app.jotfile.notes.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalContext
import app.jotfile.notes.R
import app.jotfile.notes.ThemeMode

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_italic, FontWeight.Normal, FontStyle.Italic),
    Font(R.font.inter_bold_italic, FontWeight.Bold, FontStyle.Italic),
)

// iOS-style grouped colours: a grey page with white (or dark grey) surfaces.
private fun lightScheme(accent: Color) = lightColorScheme(
    primary = accent, onPrimary = Color.White,
    background = Color(0xFFF2F2F7), onBackground = Color(0xFF111111),
    surface = Color.White, onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFE9E9EE), onSurfaceVariant = Color(0xFF6B6B70),
)
private fun darkScheme(accent: Color) = darkColorScheme(
    primary = accent, onPrimary = Color.Black,
    background = Color.Black, onBackground = Color(0xFFF2F2F2),
    surface = Color(0xFF1C1C1E), onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF2C2C2E), onSurfaceVariant = Color(0xFF9A9AA0),
)

private fun interTypography(): Typography {
    val d = Typography()
    return d.copy(
        displayLarge = d.displayLarge.copy(fontFamily = Inter), displayMedium = d.displayMedium.copy(fontFamily = Inter),
        displaySmall = d.displaySmall.copy(fontFamily = Inter), headlineLarge = d.headlineLarge.copy(fontFamily = Inter),
        headlineMedium = d.headlineMedium.copy(fontFamily = Inter), headlineSmall = d.headlineSmall.copy(fontFamily = Inter),
        titleLarge = d.titleLarge.copy(fontFamily = Inter), titleMedium = d.titleMedium.copy(fontFamily = Inter),
        titleSmall = d.titleSmall.copy(fontFamily = Inter), bodyLarge = d.bodyLarge.copy(fontFamily = Inter),
        bodyMedium = d.bodyMedium.copy(fontFamily = Inter), bodySmall = d.bodySmall.copy(fontFamily = Inter),
        labelLarge = d.labelLarge.copy(fontFamily = Inter), labelMedium = d.labelMedium.copy(fontFamily = Inter),
        labelSmall = d.labelSmall.copy(fontFamily = Inter),
    )
}

@Composable
fun JotfileTheme(mode: ThemeMode = ThemeMode.System, content: @Composable () -> Unit) {
    val system = isSystemInDarkTheme()
    val dark = when (mode) { ThemeMode.System -> system; ThemeMode.Light -> false; ThemeMode.Dark -> true }
    // The accent has a light and a dark value; pick by the chosen theme, not by the phone's.
    val context = LocalContext.current
    val accent = if (dark == system) colorResource(R.color.accent) else {
        val cfg = Configuration(context.resources.configuration)
        cfg.uiMode = (cfg.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or (if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
        Color(context.createConfigurationContext(cfg).getColor(R.color.accent))
    }
    MaterialTheme(colorScheme = if (dark) darkScheme(accent) else lightScheme(accent), typography = interTypography(), content = content)
}
