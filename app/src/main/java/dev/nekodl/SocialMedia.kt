package dev.nekodl

import android.app.Application
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import java.io.File
import java.io.FileDescriptor
import java.nio.ByteBuffer

object SocialMedia {
    // The interpreter is loaded only for an explicit social download.
    @Synchronized
    fun resolve(app: Application, source: Source): List<String> {
        if (!Python.isStarted()) Python.start(AndroidPlatform(app))
        return Python.getInstance().getModule("social").callAttr("resolve", source.url)
            .asList().map { it.toString() }
    }

    @Synchronized
    fun preview(app: Application, source: Source): String {
        if (!Python.isStarted()) Python.start(AndroidPlatform(app))
        return Python.getInstance().getModule("social").callAttr("preview", source.url, android.os.Build.VERSION.SDK_INT).toString()
    }

    /** Copy encoded samples, interleaved by timestamp, without decoding or transcoding. */
    fun combine(video: File, audio: File, output: FileDescriptor, webm: Boolean, cancelled: () -> Boolean) {
        val videoReader = MediaExtractor()
        val audioReader = MediaExtractor()
        try {
            videoReader.setDataSource(video.absolutePath)
            audioReader.setDataSource(audio.absolutePath)
            val writer = MediaMuxer(output, if (webm) MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
                else MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                val videoTrack = select(videoReader, "video/", writer)
                val audioTrack = select(audioReader, "audio/", writer)
                check(videoReader.sampleTime >= 0 && audioReader.sampleTime >= 0)
                writer.start()
                var buffer = ByteBuffer.allocateDirect(512 * 1024)
                val sample = MediaCodec.BufferInfo()
                var videoEnd = -1L
                var audioEnd = -1L
                var hasKeyframe = false
                while (!cancelled()) {
                    val v = videoReader.sampleTime
                    val a = audioReader.sampleTime
                    // A negative presentation timestamp is not proof of end-of-stream.
                    check(v >= 0 || videoReader.sampleTrackIndex == -1)
                    check(a >= 0 || audioReader.sampleTrackIndex == -1)
                    if (v < 0 && a < 0) break
                    val useVideo = v >= 0 && (a < 0 || v <= a)
                    val reader = if (useVideo) videoReader else audioReader
                    val length = reader.sampleSize
                    require(length in 1L..(16L * 1024 * 1024))
                    require(reader.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0)
                    if (length > buffer.capacity()) buffer = ByteBuffer.allocateDirect(length.toInt())
                    buffer.clear()
                    val read = reader.readSampleData(buffer, 0)
                    check(read == length.toInt())
                    val flags = if (reader.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0)
                        MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                    if (useVideo) {
                        videoEnd = maxOf(videoEnd, v)
                        hasKeyframe = hasKeyframe || flags != 0
                    } else audioEnd = maxOf(audioEnd, a)
                    sample.set(0, read, reader.sampleTime, flags)
                    writer.writeSampleData(if (useVideo) videoTrack else audioTrack, buffer, sample)
                    reader.advance()
                }
                if (!cancelled()) {
                    // Reject a video track that stopped long before its companion audio.
                    check(hasKeyframe && videoEnd >= 0 && audioEnd >= 0 && audioEnd - videoEnd < 2_000_000L)
                    writer.stop()
                }
            } finally {
                writer.release()
            }
        } finally {
            videoReader.release()
            audioReader.release()
        }
    }

    private fun select(reader: MediaExtractor, prefix: String, writer: MediaMuxer): Int {
        val index = (0 until reader.trackCount).first {
            reader.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith(prefix) == true
        }
        reader.selectTrack(index)
        return writer.addTrack(reader.getTrackFormat(index))
    }
}
