package dev.nekodl

import java.net.URI
import java.text.Normalizer

enum class Quality(val key: String) {
    BEST("0"), FULL("1080"), HD("720"), SD("480"), M4A("audio"), MP3("audio"),
    // Append new modes to preserve saved preferences from older builds.
    QHD("1440"), UHD("2160"), COMPATIBLE("avc");
    val audio get() = key == "audio"
}

data class VideoInfo(
    val width: Int = 0, val height: Int = 0, val fps: Double = 0.0,
    val range: String = "", val rates: List<Double> = emptyList()
) {
    val bothRates get() = rates.any { it in 29.9..30.1 } && rates.any { it in 59.8..60.1 }
}

data class Variant(val urls: List<String>, val bytes: Long = -1, val height: Int = 0, val estimated: Boolean = false,
    val webm: Boolean = false, val fps: Double = 0.0, val range: String = "",
    val codec: String = "", val decoder: Decoder = Decoder.UNKNOWN)

enum class Decoder { UNAVAILABLE, SOFTWARE, UNKNOWN, HARDWARE }

/** Prefer a playable track at the requested tier. Best may step down to hardware decoding. */
fun pickVariant(candidates: List<Variant>): Variant = candidates.maxWith(
    compareBy<Variant> { it.decoder != Decoder.UNAVAILABLE }
        .thenBy { it.decoder == Decoder.HARDWARE || it.height <= 1080 || it.decoder == Decoder.UNKNOWN }
        .thenBy { it.height }
        .thenBy { it.decoder.ordinal }
        .thenBy { it.fps }
        .thenBy { when (it.codec) { "H.264" -> 4; "HEVC" -> 3; "VP9" -> 2; else -> 1 } }
        .thenBy { -it.urls.size }
)

data class Preview(
    val source: Source, val title: String, val author: String = "", val seconds: Long = 0,
    val cover: String = "", val variants: Map<String, Variant> = emptyMap(),
    val error: Problem? = null, val directAudio: Boolean = false,
    val info: VideoInfo? = null, val artwork: List<String> = emptyList()
) {
    val photo get() = "photo" in variants
    fun variant(q: Quality) = variants[when {
        photo -> "photo"
        source.platform == null -> "0"
        else -> q.key
    }]
}

enum class Problem {
    INVALID, UNSUPPORTED, PRIVATE, OFFLINE, UNAVAILABLE, NETWORK, STORAGE, FULL, AUDIO, MUX, QUALITY, INTERRUPTED, ENGINE, VIDEO_TRACK, TIKTOK_UNAVAILABLE
}

fun parseBatch(input: String): List<String> =
    input.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList()

fun Source.fallbackTitle(): String {
    val uri = URI(url)
    return uri.path.trimEnd('/').substringAfterLast('/').substringBeforeLast('.')
        .ifBlank { uri.host ?: "NekoDL" }.take(200)
}

enum class Template { TITLE, AUTHOR, DATE }
enum class ThemeMode { SYSTEM, LIGHT, DARK, AMOLED }
data class Options(
    val quality: Quality = Quality.BEST,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val dynamic: Boolean = true,
    val wifi: Boolean = false,
    val clipboard: Boolean = false,
    val haptics: Boolean = false,
    val template: Template = Template.TITLE,
    val folder: String = "NekoDL",
    val downloads: Boolean = false,
    val parallel: Int = 2
)

/** User titles never become paths. Keep the final component short even with multi-byte characters. */
fun safeName(input: String, fallback: String = "NekoDL", maxBytes: Int = 160): String {
    val normalized = Normalizer.normalize(input, Normalizer.Form.NFC)
        .replace(Regex("""[\p{Cc}\p{Cf}\\/:*?"<>|]+"""), " ")
        .replace(Regex("""\s+"""), " ").trim(' ', '.')
    var length = 0
    var bytes = 0
    while (length < normalized.length) {
        val point = normalized.codePointAt(length)
        bytes += when { point < 128 -> 1; point < 2048 -> 2; point < 65536 -> 3; else -> 4 }
        if (bytes > maxBytes) break
        length += Character.charCount(point)
    }
    return normalized.take(length).trimEnd(' ', '.').ifBlank { fallback }
}

fun Template.baseName(title: String, author: String, day: String) = safeName(when (this) {
    Template.TITLE -> title
    Template.AUTHOR -> listOf(author, title).filter { it.isNotBlank() }.joinToString(" - ")
    Template.DATE -> "$day - $title"
})

/** BitmapFactory can return a zero sample size for a bounds-only request. */
fun previewSample(width: Int, height: Int): Int {
    require(width in 1..8192 && height in 1..8192)
    var sample = 1
    while (maxOf(width, height) / sample > 720) sample *= 2
    return sample
}

fun Source.youtubePictures(): List<String> {
    if (platform != "YouTube") return emptyList()
    val id = url.substringAfter("watch?v=", "")
    if (!Regex("[a-zA-Z0-9_-]{11}").matches(id)) return emptyList()
    return listOf("maxresdefault", "hqdefault", "mqdefault").map { "https://i.ytimg.com/vi/$id/$it.jpg" }
}
