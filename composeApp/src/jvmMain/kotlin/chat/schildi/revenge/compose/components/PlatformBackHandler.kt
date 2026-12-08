package chat.schildi.revenge.compose.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf

val LocalSystemBack = compositionLocalOf<(() -> Unit)?> { null }

@Composable
expect fun PlatformBackHandler(enabled: Boolean = true, onBack: () -> Unit)
