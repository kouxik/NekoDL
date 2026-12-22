package dev.nekodl

/** Must be called on an IO worker. All callbacks run on that same worker. */
object NativeEngine {
    init { System.loadLibrary("nekodl") }

    external fun run(url: String, sink: TransferSink): Int
    external fun mp3(input: Int, output: Int, rate: Int, channels: Int): Int
}

interface TransferSink {
    fun checkpoint(): String = ""
    fun prepare(tag: String, resume: Boolean) {}
    /** Keep this descriptor alive until NativeEngine.run returns. */
    fun open(kind: Int): Int
    fun progress(bytes: Long, total: Long): Boolean
}

enum class Media(val code: Int, val suffix: String, val mime: String) {
    MP4(1, "mp4", "video/mp4"),
    WEBM(2, "webm", "video/webm"),
    M4A(3, "m4a", "audio/mp4"),
    MP3(4, "mp3", "audio/mpeg"),
    OPUS(5, "webm", "audio/webm"),
    JPEG(6, "jpg", "image/jpeg"),
    PNG(7, "png", "image/png"),
    WEBP(8, "webp", "image/webp");

    val photo get() = mime.startsWith("image/")

    fun filename(stamp: Long) = "NekoDL-$stamp.$suffix"
}

data class Transfer(
    val bytes: Long = 0,
    val total: Long = -1,
    val rate: Long = 0
) {
    val fraction: Float?
        get() = if (total > 0) (bytes.toDouble() / total).toFloat().coerceIn(0f, 1f) else null
    val secondsLeft: Long?
        get() = if (rate > 0 && total > bytes) 1 + (total - bytes - 1) / rate else null
}

/** Both callbacks publish under the same lock so delayed reports cannot overwrite a newer sum. */
class TrackProgress {
    private var picture = Transfer()
    private var sound = Transfer()

    fun update(video: Boolean, value: Transfer): Transfer {
        if (video) picture = value else sound = value
        val total = if (picture.total > 0 && sound.total > 0 &&
            picture.total <= Long.MAX_VALUE - sound.total) picture.total + sound.total else -1
        return Transfer(picture.bytes + sound.bytes, total, picture.rate + sound.rate)
    }
}
