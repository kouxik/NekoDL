package dev.nekodl

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaDataSource
import android.media.MediaFormat
import android.os.Build
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.net.URL
import java.util.UUID
import javax.net.ssl.HttpsURLConnection

enum class Network { OFFLINE, MOBILE, WIFI }

fun Application.network(): Network {
    val cm = getSystemService(ConnectivityManager::class.java)
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return Network.OFFLINE
    return when {
        !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) -> Network.OFFLINE
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Network.WIFI
        else -> Network.MOBILE
    }
}

/** Preview requests are bounded, public HTTPS only and never send the clipboard on focus. */
private fun connection(value: String, range: String? = null, head: Boolean = false): HttpsURLConnection {
    var url = URL(value)
    repeat(5) {
        if (url.protocol != "https" || url.userInfo != null ||
            InetAddress.getAllByName(url.host).any {
                it.isAnyLocalAddress || it.isLoopbackAddress || it.isLinkLocalAddress ||
                    it.isSiteLocalAddress || it.isMulticastAddress ||
                    (it.address.size == 16 && it.address[0].toInt() and 254 == 252)
            }) throw IOException()
        val c = url.openConnection() as HttpsURLConnection
        try {
            c.instanceFollowRedirects = false
            c.useCaches = false
            c.connectTimeout = 5000
            c.readTimeout = 5000
            c.setRequestProperty("Accept-Encoding", "identity")
            if (head) c.requestMethod = "HEAD"
            if (range != null) c.setRequestProperty("Range", range)
            if (c.responseCode !in listOf(301,302,303,307,308)) return c
            url = URL(url, c.getHeaderField("Location") ?: throw IOException())
        } catch (e: Exception) {
            c.disconnect()
            throw e
        }
        c.disconnect()
    }
    throw IOException()
}

private inline fun <T> HttpsURLConnection.readThenClose(block: HttpsURLConnection.() -> T): T =
    try { block() } finally { disconnect() }

// Android can read a movie's index from the end of a large direct file without fetching the entire body.
private class RangeSource(val url: String, val length: Long) : MediaDataSource() {
    private var remaining = 3 * 1024 * 1024
    private var requests = 10
    private var block = byteArrayOf()
    private var start = 0L
    private val deadline = SystemClock.elapsedRealtime() + 9000
    override fun getSize() = length
    override fun close() { block = byteArrayOf() }

    @Synchronized
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position !in 0 until length) return -1
        if (position < start || position >= start + block.size) {
            if (remaining <= 0 || requests-- <= 0 || SystemClock.elapsedRealtime() > deadline) return -1
            val count = minOf(remaining.toLong(), 384 * 1024L, length - position).toInt()
            block = connection(url, "bytes=$position-${position + count - 1}").readThenClose {
                if (responseCode != 206 && !(responseCode == 200 && position == 0L)) return -1
                val bytes = ByteArray(count)
                var got = 0
                inputStream.use { stream ->
                    while (got < count) {
                        val n = stream.read(bytes, got, count - got)
                        if (n < 1) break
                        got += n
                    }
                }
                bytes.copyOf(got)
            }
            start = position
            remaining -= block.size
        }
        val index = (position - start).toInt()
        val n = minOf(size, block.size - index)
        if (n <= 0) return -1
        block.copyInto(buffer, offset, index, index + n)
        return n
    }
}

data class Artwork(val data: ByteArray, val mime: String, val extension: String)

private fun MediaMetadataRetriever.videoInfo(): VideoInfo {
    fun number(key: Int) = extractMetadata(key)?.toIntOrNull() ?: 0
    val width = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
    val height = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
    val rotated = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0
    val frames = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)
    val duration = number(MediaMetadataRetriever.METADATA_KEY_DURATION)
    val fps = if (duration > 0) frames * 1000.0 / duration else 0.0
    val transfer = if (Build.VERSION.SDK_INT >= 30)
        number(MediaMetadataRetriever.METADATA_KEY_COLOR_TRANSFER) else 0
    val range = when (transfer) {
        MediaFormat.COLOR_TRANSFER_ST2084 -> "HDR (PQ)"
        MediaFormat.COLOR_TRANSFER_HLG -> "HLG"
        MediaFormat.COLOR_TRANSFER_SDR_VIDEO -> "SDR"
        else -> ""
    }
    return VideoInfo(if (rotated) height else width, if (rotated) width else height, fps, range)
}

class Inspector(private val app: Application) {
    // Full artwork is fetched only on request. Preserve the original compressed image bytes.
    fun artwork(plan: Preview): Artwork? {
        if (plan.source.platform == null) {
            val length = plan.variants["0"]?.bytes ?: return null
            if (length <= 0) return null
            val frame = RangeSource(plan.source.url, length).use { source ->
                MediaMetadataRetriever().use { reader ->
                    reader.setDataSource(source)
                    reader.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 2560, 2560)
                }
            } ?: return null
            return try {
                val bytes = java.io.ByteArrayOutputStream()
                check(frame.compress(Bitmap.CompressFormat.JPEG, 96, bytes))
                Artwork(bytes.toByteArray(), "image/jpeg", "jpg")
            } finally { frame.recycle() }
        }
        for (url in plan.artwork) {
            val image = runCatching {
                connection(url).readThenClose {
                    if (responseCode != 200 || contentLengthLong > 8_000_000) throw IOException()
                    val data = inputStream.use { it.readLimited(8_000_000) }
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
                    require(bounds.outWidth in 1..8192 && bounds.outHeight in 1..8192)
                    val suffix = when (bounds.outMimeType) {
                        "image/jpeg" -> "jpg"
                        "image/webp" -> "webp"
                        "image/png" -> "png"
                        else -> throw IOException()
                    }
                    Artwork(data, bounds.outMimeType, suffix)
                }
            }.getOrNull()
            if (image != null) return image
        }
        return null
    }

    private fun save(bitmap: Bitmap?): String {
        if (bitmap == null) return ""
        val file = File(app.cacheDir, "${UUID.randomUUID()}.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 82, it) }
        return file.absolutePath
    }

    private fun thumbnail(url: String): String = runCatching {
        if (url.isBlank()) return ""
        connection(url).readThenClose {
            if (responseCode != 200 || contentLengthLong > 3_000_000) return ""
            val bytes = inputStream.use { it.readLimited(3_000_000) }
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            options.inSampleSize = previewSample(options.outWidth, options.outHeight)
            options.inJustDecodeBounds = false
            save(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options))
        }
    }.getOrDefault("")

    fun slideCover(preview: Preview): String {
        val urls = if (preview.photo) preview.artwork.asReversed() else preview.artwork
        return urls.take(2).asSequence().map(::thumbnail).firstOrNull(String::isNotEmpty).orEmpty()
    }

    fun inspectAll(source: Source): List<Preview> {
        val fallback = Preview(source, source.fallbackTitle())
        if (source.platform == null) return listOf(direct(fallback))
        return try {
            val info = JSONObject(SocialMedia.preview(app, source))
            val entries = info.optJSONArray("entries")
            if (entries == null) return listOf(describe(fallback, info))
            val slides = (1..minOf(entries.length(), 20)).filter { source.slide == null || it == source.slide }
            if (slides.isEmpty()) return listOf(fallback.copy(error = Problem.UNAVAILABLE))
            slides.map { index ->
                val indexed = fallback.copy(source = source.copy(slide = index))
                describe(indexed, entries.getJSONObject(index - 1))
            }
        } catch (_: Exception) { listOf(fallback.copy(error = Problem.UNAVAILABLE)) }
          catch (_: LinkageError) { listOf(fallback.copy(error = Problem.ENGINE)) }
    }

    private fun describe(fallback: Preview, info: JSONObject): Preview {
        val source = fallback.source
        return try {
            if (info.optString("error") == "restricted") return fallback.copy(error = Problem.PRIVATE)
            val choices = info.optJSONObject("choices") ?: return fallback.copy(
                error = if (source.platform == "TikTok") Problem.TIKTOK_UNAVAILABLE else Problem.UNAVAILABLE)
            val variants = choices.keys().asSequence().associateWith { key ->
                val format = choices.getJSONObject(key)
                val others = format.optJSONArray("alternatives")
                val candidates = buildList {
                    add(DeviceVideo.parse(format))
                    if (others != null) for (i in 0 until others.length())
                        add(DeviceVideo.parse(others.getJSONObject(i)))
                }
                pickVariant(candidates)
            }
            val pictures = info.optJSONArray("pictures")
            val reported = List(pictures?.length() ?: 0) { pictures!!.getString(it) }
            val youtube = source.youtubePictures()
            val artwork = (reported.take(2) + youtube + reported).distinct().take(5)
            // A small JPEG usually loads faster than the largest WebP. Try alternatives on 404 or decode failure.
            val first = if ("photo" in variants) reported.lastOrNull().orEmpty() else info.optString("thumb")
            val previews = (youtube.drop(1).take(1) + first + youtube.drop(2) + artwork)
                .filter(String::isNotBlank).distinct().take(4)
            // The album picker can appear as soon as the metadata is ready.
            val cover = if (source.slide != null) "" else
                previews.asSequence().map(::thumbnail).firstOrNull(String::isNotEmpty).orEmpty()
            val details = info.optJSONObject("info")?.let { fields ->
                val rates = fields.optJSONArray("rates")
                VideoInfo(fields.optInt("width"), fields.optInt("height"), fields.optDouble("fps", 0.0),
                    fields.optString("range"), List(rates?.length() ?: 0) { rates!!.getDouble(it) })
            }
            fallback.copy(info = details, artwork = artwork, title = info.optString("title").ifBlank { fallback.title },
                author = info.optString("author"), seconds = info.optLong("duration"),
                cover = cover, variants = variants,
                error = if (variants.isEmpty()) Problem.UNSUPPORTED else null)
        } catch (_: Exception) { fallback.copy(error = Problem.UNAVAILABLE) }
          catch (_: LinkageError) { fallback.copy(error = Problem.ENGINE) }
    }

    private fun direct(base: Preview): Preview {
        val url = base.source.url
        var result = base.copy(variants = mapOf("0" to Variant(listOf(url))))
        // Some servers reject HEAD or byte ranges but accept a normal GET. Keep the original path usable.
        runCatching {
            connection(url, head = true).readThenClose {
                if (responseCode !in 200..299) return@readThenClose
                val mime = contentType.orEmpty()
                if (mime.startsWith("text/html")) return base.copy(error = Problem.UNSUPPORTED)
                val length = contentLengthLong
                result = result.copy(variants = mapOf("0" to Variant(listOf(url), length)),
                    directAudio = mime.startsWith("audio/"))
                if (length > 0) {
                    MediaMetadataRetriever().use { reader ->
                        RangeSource(url, length).use { reader.setDataSource(it)
                            result = result.copy(
                                info = if (result.directAudio) null else reader.videoInfo(),
                                title = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                                    ?.takeIf(String::isNotBlank) ?: base.title,
                                author = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                                    ?: URI(url).host.orEmpty(),
                                seconds = (reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                                    ?.toLongOrNull() ?: 0) / 1000)
                            if (!result.directAudio) result = result.copy(cover = save(
                                reader.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 384, 384)))
                        }
                    }
                }
            }
        }
        return result
    }
}

internal fun java.io.InputStream.readLimited(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16384)
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        if (out.size() + n > limit) throw IOException()
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}
