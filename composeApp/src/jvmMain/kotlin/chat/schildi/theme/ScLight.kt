package chat.schildi.theme

import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val lightText = Color(0xFF172538)
private val lightMutedText = Color(0xFF465972)
private val lightOutline = Color(0xFF657791)
private val lightCanvas = Color(0xFFF7F9FC)
private val lightRail = Color(0xFFE8EEF7)
private val lightAccent = Color(0xFF315785)
private val lightSelection = Color(0xFFD8E6F8)
private val lightLink = Color(0xFF1D6384)
private val lightPositive = Color(0xFF246647)
private val lightAlert = Color(0xFF9F3349)
private val lightUnread = Color(0xFF586D88)

internal val sclMaterialColorScheme = lightColorScheme(
    primary = lightAccent,
    onPrimary = Color.White,
    primaryContainer = lightSelection,
    onPrimaryContainer = lightText,
    inversePrimary = Color(0xFFA4C8F4),

    secondary = lightMutedText,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0E8F3),
    onSecondaryContainer = lightText,

    tertiary = lightLink,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD7EBF5),
    onTertiaryContainer = lightText,

    background = lightCanvas,
    onBackground = lightText,
    surface = lightCanvas,
    onSurface = lightText,
    surfaceVariant = lightRail,
    onSurfaceVariant = lightMutedText,
    surfaceTint = lightAccent,
    inverseSurface = Color(0xFF253245),
    inverseOnSurface = Color(0xFFE9EFF7),
    surfaceDim = Color(0xFFDCE4F0),
    surfaceBright = lightCanvas,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F4FA),
    surfaceContainer = lightRail,
    surfaceContainerHigh = Color(0xFFE3EAF4),
    surfaceContainerHighest = Color(0xFFDCE5F1),

    error = Color(0xFFA2233C),
    onError = Color.White,
    errorContainer = Color(0xFFF9DDE2),
    onErrorContainer = Color(0xFF65172B),
    outline = lightOutline,
    outlineVariant = Color(0xFFCBD6E5),
    scrim = Color.Black,
)

internal val sclExposures = ScThemeExposures(
    isDarkTheme = false,
    horizontalDividerThickness = DividerDefaults.Thickness,
    accentColor = lightAccent,
    colorOnAccent = Color.White,
    linkColor = lightLink,
    threadHint = lightLink,
    bubbleBgIncoming = lightRail,
    bubbleBgOutgoing = lightSelection,
    mentionBadgeColor = lightAlert,
    notificationBadgeColor = lightAccent,
    unreadBadgeColor = lightUnread,
    unreadBadgeOnToolbarColor = lightUnread,
    appBarBg = Color(0xFFF0F4FA),
    bubbleRadius = 10.dp,
    commonLayoutRadius = 10.dp,
    timestampRadius = 6.dp,
    timestampOverlayBg = Color(0xD9172538),
    timestampOverlayFgOnBg = Color.White,
    unreadIndicatorLine = lightAccent,
    unreadIndicatorThickness = 2.dp,
    mentionFg = lightText,
    mentionBg = Color(0xFFC8DDF5),
    mentionFgHighlight = Color.White,
    mentionBgHighlight = lightAlert,
    greenFg = lightPositive,
    greenBg = lightPositive.copy(alpha = 0.12f),
    messageHighlightBg = lightAccent.copy(alpha = 0.16f),
    composerBlockBg = lightRail,
    composerBlockFg = lightText,
    spaceBarBg = lightRail,
    searchHint = lightLink,
    commandHint = Color(0xFF83521D),
    reactHint = lightAccent,
    customEventHint = lightLink,
)
