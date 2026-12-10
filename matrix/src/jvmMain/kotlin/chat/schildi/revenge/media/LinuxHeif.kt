package chat.schildi.revenge.media

import chat.schildi.lib.util.SystemInfo
import coil3.decode.ImageSource
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import okio.ByteString.Companion.encodeUtf8
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import java.io.IOException

/** A primary still image. The handle is valid only inside [read]. */
class LinuxHeif private constructor(private val handle: Pointer) {
    val width = lib.heif_image_handle_get_width(handle)
    val height = lib.heif_image_handle_get_height(handle)

    fun decode(targetWidth: Int = width, targetHeight: Int = height): Bitmap {
        val decoded = PointerByReference()
        lib.heif_decode_image(handle, decoded, COLORSPACE_RGB, CHROMA_RGBA, null).check()
        try {
            if (targetWidth == width && targetHeight == height) return bitmap(decoded.value)
            val scaled = PointerByReference()
            lib.heif_image_scale_image(decoded.value, scaled, targetWidth, targetHeight, null).check()
            try {
                return bitmap(scaled.value)
            } finally {
                lib.heif_image_release(scaled.value)
            }
        } finally {
            lib.heif_image_release(decoded.value)
        }
    }

    private fun bitmap(image: Pointer): Bitmap {
        val w = lib.heif_image_get_width(image, CHANNEL_INTERLEAVED)
        val h = lib.heif_image_get_height(image, CHANNEL_INTERLEAVED)
        val stride = IntByReference()
        val plane = lib.heif_image_get_plane_readonly(image, CHANNEL_INTERLEAVED, stride)
            ?: throw IOException("Missing HEIF pixel data")
        val alpha = if (lib.heif_image_is_premultiplied_alpha(image) != 0) ColorAlphaType.PREMUL else ColorAlphaType.UNPREMUL
        val info = ImageInfo(w, h, ColorType.RGBA_8888, alpha)
        val size = Math.toIntExact((h - 1L) * stride.value + info.minRowBytes)
        val pixels = plane.getByteArray(0, size)
        return Bitmap().apply {
            check(installPixels(info, pixels, stride.value)) { "Could not allocate HEIF bitmap" }
            setImmutable()
        }
    }

    companion object {
        private const val COLORSPACE_RGB = 1
        private const val CHROMA_RGBA = 11
        private const val CHANNEL_INTERLEAVED = 10
        private val ftyp = "ftyp".encodeUtf8()
        private val library by lazy {
            try {
                Native.load("heif", LibHeif::class.java).also { it.heif_init(null).check() }
            } catch (_: UnsatisfiedLinkError) {
                null
            }
        }
        private val lib get() = checkNotNull(library)

        fun supports(source: ImageSource): Boolean {
            if (!SystemInfo.isLinux()) return false
            val stream = source.source()
            if (!stream.rangeEquals(4, ftyp)) return false
            val header = stream.peek().use { it.inputStream().readNBytes(64) }
            return when (library?.heif_get_file_mime_type(header, header.size)) {
                "image/heic", "image/heif", "image/heic-sequence", "image/heif-sequence" -> true
                else -> false
            }
        }

        fun <T> read(source: ImageSource, block: LinuxHeif.() -> T): T {
            val context = lib.heif_context_alloc() ?: throw IOException("Could not allocate HEIF context")
            try {
                lib.heif_context_read_from_file(context, source.file().toFile().absolutePath, null).check()
                val primary = PointerByReference()
                lib.heif_context_get_primary_image_handle(context, primary).check()
                try {
                    return LinuxHeif(primary.value).block()
                } finally {
                    lib.heif_image_handle_release(primary.value)
                }
            } finally {
                lib.heif_context_free(context)
            }
        }
    }
}

@Structure.FieldOrder("code", "subcode", "message")
internal class HeifError : Structure(), Structure.ByValue {
    @JvmField var code = 0
    @JvmField var subcode = 0
    @JvmField var message: Pointer? = null
    fun check() {
        if (code != 0) throw IOException(message?.getString(0) ?: "HEIF error $code/$subcode")
    }
}

private interface LibHeif : Library {
    fun heif_init(options: Pointer?): HeifError
    fun heif_get_file_mime_type(data: ByteArray, size: Int): String?
    fun heif_context_alloc(): Pointer?
    fun heif_context_free(context: Pointer)
    fun heif_context_read_from_file(context: Pointer, path: String, options: Pointer?): HeifError
    fun heif_context_get_primary_image_handle(context: Pointer, handle: PointerByReference): HeifError
    fun heif_image_handle_release(handle: Pointer)
    fun heif_image_handle_get_width(handle: Pointer): Int
    fun heif_image_handle_get_height(handle: Pointer): Int
    fun heif_decode_image(handle: Pointer, image: PointerByReference, colorspace: Int, chroma: Int, options: Pointer?): HeifError
    fun heif_image_scale_image(image: Pointer, output: PointerByReference, width: Int, height: Int, options: Pointer?): HeifError
    fun heif_image_get_width(image: Pointer, channel: Int): Int
    fun heif_image_get_height(image: Pointer, channel: Int): Int
    fun heif_image_get_plane_readonly(image: Pointer, channel: Int, stride: IntByReference): Pointer?
    fun heif_image_is_premultiplied_alpha(image: Pointer): Int
    fun heif_image_release(image: Pointer)
}
