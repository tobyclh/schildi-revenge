package chat.schildi.revenge.compose.composer

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal actual fun Modifier.interceptHardwareComposerEnter(): Modifier = this
