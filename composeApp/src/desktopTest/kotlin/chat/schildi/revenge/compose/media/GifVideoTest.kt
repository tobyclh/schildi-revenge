package chat.schildi.revenge.compose.media

import chat.schildi.revenge.model.conversation.isGifVideo
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GifVideoTest {
    @Test
    fun onlyMarkedAnimationsPlayAutomatically() {
        fun event(info: String) = """{"content":{"msgtype":"m.video","info":{$info}}}"""
        val gif = """"fi.mau.gif":true"""
        assertTrue(isGifVideo(event("""$gif,"fi.mau.loop":true,"fi.mau.autoplay":true,"fi.mau.no_audio":true""")))
        assertFalse(isGifVideo(event(""""mimetype":"video/mp4"""")))
        assertFalse(isGifVideo(event("""$gif,"fi.mau.autoplay":false""")))
        assertFalse(isGifVideo(event("""$gif,"fi.mau.loop":false""")))
        assertFalse(isGifVideo(event(""""fi.mau.gif":"true"""")))
        assertFalse(isGifVideo(null))
        assertFalse(isGifVideo("invalid"))
    }

    @Test
    fun mp4ProducesLoopingSkiaFramesWhenFfmpegIsInstalled() {
        val file = java.nio.file.Files.createTempFile("loop-test", ".mp4")
        val bytes = try {
            val fixture = try {
                ProcessBuilder(
                    "ffmpeg", "-y", "-v", "error", "-f", "lavfi", "-i", "testsrc2=size=480x352:rate=15",
                    "-t", "1", "-c:v", "mpeg4", "-movflags", "+faststart", file.toString(),
                ).start()
            } catch (_: IOException) {
                return
            }
            assertTrue(fixture.waitFor() == 0)
            java.nio.file.Files.readAllBytes(file)
        } finally {
            java.nio.file.Files.deleteIfExists(file)
        }
        runBlocking {
            var first: IntArray? = null
            var frames = 0
            var changed = false
            val done = IOException("Collected more than one loop")
            val result = assertFailsWith<IOException> {
                withTimeout(8000) {
                    streamGifVideo(bytes) { bitmap ->
                        val pixels = IntArray(bitmap.width * bitmap.height)
                        bitmap.readPixels(pixels)
                        if (first == null) first = pixels
                        if (!pixels.contentEquals(first)) changed = true
                        if (++frames == 20) throw done
                    }
                }
            }
            assertTrue(frames == 20 && changed, "frames=$frames changed=$changed result=$result")
            assertFailsWith<IOException> { streamGifVideo(byteArrayOf(0)) { error("Invalid video") } }
        }
    }
}
