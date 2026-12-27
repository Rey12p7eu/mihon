package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Colors for Default theme (Mirza Yomi - Matcha Studio)
 *
 * Key colors:
 * Primary #4F7A5B (Matcha Sage)
 * Background Light #F6F7F3 (Warm Cream)
 * Background Dark #111714 (Deep Forest)
 */
internal object TachiyomiColorScheme : BaseColorScheme() {

    override val darkScheme = darkColorScheme(
        primary = Color(0xFF95C5A3),
        onPrimary = Color(0xFF0E2918),
        primaryContainer = Color(0xFF284834),
        onPrimaryContainer = Color(0xFFD5EEDB),
        inversePrimary = Color(0xFF4F7A5B),
        secondary = Color(0xFF95C5A3), // Unread badge
        onSecondary = Color(0xFF0E2918), // Unread badge text
        secondaryContainer = Color(0xFF4F7A5B), // Navigation bar selector pill & progress
        onSecondaryContainer = Color(0xFFFFFFFF), // Navigation bar selector icon
        tertiary = Color(0xFFB5CFA0), // Downloaded badge
        onTertiary = Color(0xFF1E2D13), // Downloaded badge text
        tertiaryContainer = Color(0xFF344827),
        onTertiaryContainer = Color(0xFFD9EDC8),
        background = Color(0xFF111714),
        onBackground = Color(0xFFE5ECE7),
        surface = Color(0xFF111714),
        onSurface = Color(0xFFE5ECE7),
        surfaceVariant = Color(0xFF1B241F), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFFB8C6BC),
        surfaceTint = Color(0xFF95C5A3),
        inverseSurface = Color(0xFFE5ECE7),
        inverseOnSurface = Color(0xFF111714),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF839287),
        outlineVariant = Color(0xFF3A473E),
        surfaceContainerLowest = Color(0xFF0D120F),
        surfaceContainerLow = Color(0xFF151C18),
        surfaceContainer = Color(0xFF1B241F), // Navigation bar background
        surfaceContainerHigh = Color(0xFF222D27),
        surfaceContainerHighest = Color(0xFF2A3730),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFF4F7A5B),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD5E8DA),
        onPrimaryContainer = Color(0xFF112919),
        inversePrimary = Color(0xFF95C5A3),
        secondary = Color(0xFF4F7A5B), // Unread badge
        onSecondary = Color(0xFFFFFFFF), // Unread badge text
        secondaryContainer = Color(0xFF4F7A5B), // Navigation bar selector pill & progress
        onSecondaryContainer = Color(0xFFFFFFFF), // Navigation bar selector icon
        tertiary = Color(0xFF647D4E), // Downloaded badge
        onTertiary = Color(0xFFFFFFFF), // Downloaded badge text
        tertiaryContainer = Color(0xFFE0EED3),
        onTertiaryContainer = Color(0xFF1D2C11),
        background = Color(0xFFF6F7F3),
        onBackground = Color(0xFF18261E),
        surface = Color(0xFFF6F7F3),
        onSurface = Color(0xFF18261E),
        surfaceVariant = Color(0xFFE8ECE3), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFF46544B),
        surfaceTint = Color(0xFF4F7A5B),
        inverseSurface = Color(0xFF29352E),
        inverseOnSurface = Color(0xFFEDF2EC),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF75837A),
        outlineVariant = Color(0xFFC8D2C9),
        surfaceContainerLowest = Color(0xFFFCFDF9),
        surfaceContainerLow = Color(0xFFF1F4EC),
        surfaceContainer = Color(0xFFEAEFE5), // Navigation bar background
        surfaceContainerHigh = Color(0xFFE3EAE0),
        surfaceContainerHighest = Color(0xFFDCE4D8),
    )
}
