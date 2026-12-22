package dev.nekodl

import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import org.json.JSONObject
import java.io.FileDescriptor

/** Device-specific capability checks run only on an inspection worker. */
object DeviceVideo {
    private val decoders by lazy {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filterNot { it.isEncoder || it.isAlias }
    }

    fun parse(format: JSONObject): Variant {
        val urls = format.getJSONArray("urls")
        val codec = format.optString("codec")
        val rate = format.optDouble("fps", 0.0)
        val support = runCatching {
            classify(codec, format.optInt("widthPx"), format.optInt("heightPx"), rate)
        }.getOrDefault(Decoder.UNKNOWN)
        return Variant(List(urls.length()) { urls.getString(it) }, format.optLong("size", -1),
            format.optInt("height"), format.optBoolean("approx"), format.optBoolean("webm"),
            rate, format.optString("range"), codec, support)
    }

    private fun classify(codec: String, width: Int, height: Int, fps: Double): Decoder {
        val mime = when (codec) {
            "H.264" -> MediaFormat.MIMETYPE_VIDEO_AVC
            "HEVC" -> MediaFormat.MIMETYPE_VIDEO_HEVC
            "VP9" -> MediaFormat.MIMETYPE_VIDEO_VP9
            "AV1" -> MediaFormat.MIMETYPE_VIDEO_AV1
            else -> return Decoder.UNKNOWN
        }
        if (width <= 0 || height <= 0) return Decoder.UNKNOWN
        var result = Decoder.UNAVAILABLE
        for (decoder in decoders) {
            if (mime !in decoder.supportedTypes) continue
            val caps = runCatching { decoder.getCapabilitiesForType(mime).videoCapabilities }.getOrNull() ?: continue
            fun fits(w: Int, h: Int) = if (fps > 0) caps.areSizeAndRateSupported(w, h, fps)
                else caps.isSizeSupported(w, h)
            if (fits(width, height) || height > width && fits(height, width)) {
                if (decoder.isHardwareAccelerated) return Decoder.HARDWARE
                result = Decoder.SOFTWARE
            }
        }
        return result
    }

    // Inspect the pending file before publication. Never infer decode failure from a dark image.
    fun checkOutput(fd: FileDescriptor, height: Int): Boolean = runCatching {
        val reader = MediaExtractor()
        try {
            reader.setDataSource(fd)
            val tracks = (0 until reader.trackCount).map { reader.getTrackFormat(it) }
            check(tracks.any { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true })
            val index = tracks.indexOfFirst { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
            check(index >= 0)
            reader.selectTrack(index)
            check(reader.sampleSize > 0)
            if (height >= 1440) {
                MediaMetadataRetriever().use { video ->
                    video.setDataSource(fd)
                    val time = (video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: 0L) * 500L
                    val frame = video.getScaledFrameAtTime(time,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 128, 128)
                    checkNotNull(frame).recycle()
                }
            }
        } finally { reader.release() }
        true
    }.getOrDefault(false)
}
