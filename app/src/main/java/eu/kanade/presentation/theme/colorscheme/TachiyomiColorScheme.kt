package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Colors for Default theme (Mirza Yomi - Chroma Slate)
 *
 * Key colors:
 * Primary Dark #14B8A6 (Mineral Teal)
 * Primary Light #0F766E (Deep Mineral Teal)
 * Background Dark #121518 (Deep Graphite Slate)
 * Background Light #F4F7F8 (Cool Slate Mist)
 */
internal object TachiyomiColorScheme : BaseColorScheme() {

    override val darkScheme = darkColorScheme(
        primary = Color(0xFF14B8A6),
        onPrimary = Color(0xFF04221F),
        primaryContainer = Color(0xFF0F3D38),
        onPrimaryContainer = Color(0xFF99F6EA),
        inversePrimary = Color(0xFF0F766E),
        secondary = Color(0xFF14B8A6), // Unread badge
        onSecondary = Color(0xFF04221F), // Unread badge text
        secondaryContainer = Color(0xFF14B8A6), // Navigation bar selector pill & progress
        onSecondaryContainer = Color(0xFF04221F), // Navigation bar selector icon
        tertiary = Color(0xFF5EEAD4), // Downloaded badge
        onTertiary = Color(0xFF04221F), // Downloaded badge text
        tertiaryContainer = Color(0xFF134E4A),
        onTertiaryContainer = Color(0xFFCCFBF1),
        background = Color(0xFF121518),
        onBackground = Color(0xFFEEF2F5),
        surface = Color(0xFF121518),
        onSurface = Color(0xFFEEF2F5),
        surfaceVariant = Color(0xFF1B2025), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFFA0ADB8),
        surfaceTint = Color(0xFF14B8A6),
        inverseSurface = Color(0xFFEEF2F5),
        inverseOnSurface = Color(0xFF121518),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF5A6672),
        outlineVariant = Color(0xFF2A3138),
        surfaceContainerLowest = Color(0xFF0D1013),
        surfaceContainerLow = Color(0xFF161A1E),
        surfaceContainer = Color(0xFF1B2025), // Navigation bar background
        surfaceContainerHigh = Color(0xFF242A31),
        surfaceContainerHighest = Color(0xFF2D353E),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFF0F766E),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFCCFBF1),
        onPrimaryContainer = Color(0xFF042F2E),
        inversePrimary = Color(0xFF5EEAD4),
        secondary = Color(0xFF0F766E), // Unread badge
        onSecondary = Color(0xFFFFFFFF), // Unread badge text
        secondaryContainer = Color(0xFF0F766E), // Navigation bar selector pill & progress
        onSecondaryContainer = Color(0xFFFFFFFF), // Navigation bar selector icon
        tertiary = Color(0xFF115E59), // Downloaded badge
        onTertiary = Color(0xFFFFFFFF), // Downloaded badge text
        tertiaryContainer = Color(0xFF99F6E4),
        onTertiaryContainer = Color(0xFF042F2E),
        background = Color(0xFFF4F7F8),
        onBackground = Color(0xFF121518),
        surface = Color(0xFFF4F7F8),
        onSurface = Color(0xFF121518),
        surfaceVariant = Color(0xFFE8EEF0), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFF475560),
        surfaceTint = Color(0xFF0F766E),
        inverseSurface = Color(0xFF1B2025),
        inverseOnSurface = Color(0xFFEEF2F5),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF6B7985),
        outlineVariant = Color(0xFFD0DBE0),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFEDF2F4),
        surfaceContainer = Color(0xFFE8EEF0), // Navigation bar background
        surfaceContainerHigh = Color(0xFFDEE6E9),
        surfaceContainerHighest = Color(0xFFD4DFE3),
    )
}
