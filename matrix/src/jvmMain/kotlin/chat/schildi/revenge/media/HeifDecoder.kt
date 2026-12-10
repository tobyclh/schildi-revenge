package chat.schildi.revenge.media

import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.DecodeUtils
import coil3.decode.Decoder
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.request.maxBitmapSize
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.isOriginal
import coil3.size.pxOrElse
import kotlin.math.roundToInt

internal object HeifDecoder : Decoder.Factory {
    override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? {
        if (!LinuxHeif.supports(result.source)) return null
        return Decoder {
            LinuxHeif.read(result.source) {
                val undefined = if (options.scale == Scale.FIT) Int.MAX_VALUE else 0
                val w = options.size.width.pxOrElse { if (options.size.isOriginal) width else undefined }
                val h = options.size.height.pxOrElse { if (options.size.isOriginal) height else undefined }
                val requested = DecodeUtils.computeSizeMultiplier(width, height, w, h, options.scale, options.maxBitmapSize)
                val scale = if (options.precision == Precision.EXACT) requested else requested.coerceAtMost(1.0)
                val bitmap = decode((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
                DecodeResult(bitmap.asImage(), isSampled = bitmap.width < width || bitmap.height < height)
            }
        }
    }
}
