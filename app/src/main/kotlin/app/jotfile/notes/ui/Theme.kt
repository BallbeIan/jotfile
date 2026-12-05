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

// A warm "paper" palette: an off-white (or warm near-black) page with slightly lighter cards that sit on it.
private fun lightScheme(accent: Color) = lightColorScheme(
    primary = accent, onPrimary = Color.White,
    background = Color(0xFFF6F3EE), onBackground = Color(0xFF1C1917),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1C1917),
    surfaceVariant = Color(0xFFEAE5DD), onSurfaceVariant = Color(0xFF6F6a63),
    surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFEFEBE4),
    outlineVariant = Color(0xFFE3DED5),
)
private fun darkScheme(accent: Color) = darkColorScheme(
    primary = accent, onPrimary = Color(0xFF1C1917),
    background = Color(0xFF100F0E), onBackground = Color(0xFFF2EFEA),
    surface = Color(0xFF1B1917), onSurface = Color(0xFFF2EFEA),
    surfaceVariant = Color(0xFF2A2724), onSurfaceVariant = Color(0xFFA19B93),
    surfaceContainer = Color(0xFF1E1C1A), surfaceContainerHigh = Color(0xFF2A2724),
    outlineVariant = Color(0xFF34302C),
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
