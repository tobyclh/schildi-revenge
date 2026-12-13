package chat.schildi.revenge.compose.media

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal expect fun GifVideo(bytes: ByteArray, modifier: Modifier, fallback: @Composable () -> Unit)
