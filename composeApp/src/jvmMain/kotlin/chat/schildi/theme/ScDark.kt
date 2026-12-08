package chat.schildi.theme

import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val darkText = Color(0xFFE9EFF7)
private val darkMutedText = Color(0xFFB6C4D7)
private val darkOutline = Color(0xFF8191A8)
private val darkCanvas = Color(0xFF151B25)
private val darkRail = Color(0xFF1B2534)
private val darkRaised = Color(0xFF253245)
private val darkAccent = Color(0xFFA4C8F4)
private val darkSelection = Color(0xFF293F5A)
private val darkLink = Color(0xFF9ACFE9)
private val darkPositive = Color(0xFF8BD5AE)
private val darkAlert = Color(0xFF994153)
private val darkUnread = Color(0xFF40516B)

internal val scdMaterialColorScheme = darkColorScheme(
    primary = darkAccent,
    onPrimary = Color(0xFF142B46),
    primaryContainer = darkSelection,
    onPrimaryContainer = darkText,
    inversePrimary = Color(0xFF345D91),

    secondary = darkMutedText,
    onSecondary = Color(0xFF223145),
    secondaryContainer = darkRaised,
    onSecondaryContainer = darkText,

    tertiary = darkLink,
    onTertiary = Color(0xFF153648),
    tertiaryContainer = Color(0xFF254053),
    onTertiaryContainer = darkText,

    background = darkCanvas,
    onBackground = darkText,
    surface = darkCanvas,
    onSurface = darkText,
    surfaceVariant = darkRaised,
    onSurfaceVariant = darkMutedText,
    surfaceTint = darkAccent,
    inverseSurface = Color(0xFFE8EEF7),
    inverseOnSurface = Color(0xFF172538),
    surfaceDim = Color(0xFF111721),
    surfaceBright = Color(0xFF303E54),
    surfaceContainerLowest = Color(0xFF101620),
    surfaceContainerLow = darkRail,
    surfaceContainer = Color(0xFF202B3B),
    surfaceContainerHigh = darkRaised,
    surfaceContainerHighest = Color(0xFF2D3C51),

    error = Color(0xFFFFB4BC),
    onError = Color(0xFF621926),
    errorContainer = Color(0xFF572735),
    onErrorContainer = Color(0xFFFFDADE),
    outline = darkOutline,
    outlineVariant = Color(0xFF354357),
    scrim = Color.Black,
)

internal val scdExposures = ScThemeExposures(
    isDarkTheme = true,
    horizontalDividerThickness = DividerDefaults.Thickness,
    accentColor = darkAccent,
    colorOnAccent = darkText,
    linkColor = darkLink,
    threadHint = darkLink,
    bubbleBgIncoming = darkRaised,
    bubbleBgOutgoing = darkSelection,
    mentionBadgeColor = darkAlert,
    notificationBadgeColor = Color(0xFF355D88),
    unreadBadgeColor = darkUnread,
    unreadBadgeOnToolbarColor = darkUnread,
    appBarBg = Color(0xFF192330),
    bubbleRadius = 10.dp,
    commonLayoutRadius = 10.dp,
    timestampRadius = 6.dp,
    timestampOverlayBg = Color(0xD9111721),
    timestampOverlayFgOnBg = darkText,
    unreadIndicatorLine = darkAccent,
    unreadIndicatorThickness = 2.dp,
    mentionFg = darkText,
    mentionBg = Color(0xFF324B6A),
    mentionFgHighlight = darkText,
    mentionBgHighlight = darkAlert,
    greenFg = darkPositive,
    greenBg = darkPositive.copy(alpha = 0.18f),
    messageHighlightBg = darkAccent.copy(alpha = 0.22f),
    composerBlockBg = darkRaised,
    composerBlockFg = darkText,
    spaceBarBg = darkRail,
    searchHint = darkLink,
    commandHint = Color(0xFFE4BF8B),
    reactHint = darkAccent,
    customEventHint = darkLink,
)
