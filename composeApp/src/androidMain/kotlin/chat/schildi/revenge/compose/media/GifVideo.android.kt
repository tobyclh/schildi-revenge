package chat.schildi.revenge.compose.media

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

@Composable
internal actual fun GifVideo(bytes: ByteArray, modifier: Modifier, fallback: @Composable () -> Unit) {
    var failed by remember(bytes) { mutableStateOf(false) }
    if (failed) return fallback()
    AndroidView(
        factory = { GifView(it, bytes) { failed = true } },
        modifier = modifier,
        onRelease = { it.release() },
    )
}

private class GifView(context: Context, val bytes: ByteArray, val onFailure: () -> Unit) :
    TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null

    init {
        surfaceTextureListener = this
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        val surface = Surface(texture)
        try {
            val media = MediaPlayer()
            player = media
            media.setSurface(surface)
            media.setDataSource(object : MediaDataSource() {
                override fun getSize() = bytes.size.toLong()
                override fun close() = Unit
                override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                    if (position !in 0L until getSize()) return -1
                    val start = position.toInt()
                    val count = minOf(size, bytes.size - start)
                    bytes.copyInto(buffer, offset, start, start + count)
                    return count
                }
            })
            media.setVolume(0f, 0f)
            media.isLooping = true
            media.setOnPreparedListener { if (it === player) it.start() }
            media.setOnErrorListener { _, _, _ -> onFailure(); true }
            media.prepareAsync()
        } catch (_: Exception) {
            release()
            onFailure()
        } finally {
            surface.release()
        }
    }

    fun release() {
        player?.release()
        player = null
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        release()
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
}
