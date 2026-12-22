package dev.nekodl

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.ParcelFileDescriptor
import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.util.concurrent.FutureTask
import kotlin.concurrent.thread

/** Extract AAC samples losslessly when possible. Transcoding stays bounded by codec buffers. */
object Audio {
    fun export(file: File, fd: ParcelFileDescriptor, mp3: Boolean, check: () -> Unit) {
        val reader = MediaExtractor()
        try {
            reader.setDataSource(file.absolutePath)
            val index = (0 until reader.trackCount).firstOrNull {
                reader.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: error("No audio track")
            reader.selectTrack(index)
            val format = reader.getTrackFormat(index)
            val mime = requireNotNull(format.getString(MediaFormat.KEY_MIME))
            if (!mp3 && mime == MediaFormat.MIMETYPE_AUDIO_AAC) {
                copyAac(reader, format, fd, check)
                return
            }
            val decoder = MediaCodec.createDecoderByType(mime)
            var target: PcmTarget? = null
            try {
                decoder.configure(format, null, null, 0)
                decoder.start()
                var end = false
                val info = MediaCodec.BufferInfo()
                while (true) {
                    check()
                    if (!end) {
                        val i = decoder.dequeueInputBuffer(10000)
                        if (i >= 0) {
                            val count = reader.readSampleData(requireNotNull(decoder.getInputBuffer(i)), 0)
                            end = count < 0
                            decoder.queueInputBuffer(i, 0, maxOf(0, count), maxOf(0L, reader.sampleTime),
                                if (end) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                            if (!end) reader.advance()
                        }
                    }
                    val i = decoder.dequeueOutputBuffer(info, 10000)
                    if (i < 0) continue
                    try {
                        if (info.size > 0) {
                            val output = decoder.outputFormat
                            if (target == null) {
                                require(output.getInteger(MediaFormat.KEY_PCM_ENCODING,
                                    AudioFormat.ENCODING_PCM_16BIT) == AudioFormat.ENCODING_PCM_16BIT)
                                val rate = output.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                                val channels = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                target = if (mp3) Mp3(fd, rate, channels) else Aac(fd, rate, channels, check)
                            }
                            target.write(requireNotNull(decoder.getOutputBuffer(i)))
                        }
                    } finally { decoder.releaseOutputBuffer(i, false) }
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
                checkNotNull(target).finish()
            } finally {
                try { target?.close() } finally { decoder.release() }
            }
        } finally { reader.release() }
    }

    private fun copyAac(reader: MediaExtractor, format: MediaFormat, fd: ParcelFileDescriptor, check: () -> Unit) {
        val mux = MediaMuxer(fd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val track = mux.addTrack(format)
            mux.start()
            val buf = ByteBuffer.allocateDirect(256 * 1024)
            val info = MediaCodec.BufferInfo()
            while (reader.sampleTime >= 0) {
                check()
                require(reader.sampleSize in 1..buf.capacity().toLong())
                require(reader.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0)
                buf.clear()
                val size = reader.readSampleData(buf, 0)
                info.set(0, size, reader.sampleTime, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                mux.writeSampleData(track, buf, info)
                reader.advance()
            }
            mux.stop()
        } finally { mux.release() }
    }

    private interface PcmTarget : AutoCloseable {
        fun write(data: ByteBuffer)
        fun finish()
    }

    private class Mp3(fd: ParcelFileDescriptor, rate: Int, channels: Int) : PcmTarget {
        private val pipe = ParcelFileDescriptor.createPipe()
        private val sink = Channels.newChannel(ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]))
        private val task = FutureTask {
            pipe[0].use { NativeEngine.mp3(it.fd, fd.fd, rate, channels) }
        }
        init { thread(name = "NekoDL MP3") { task.run() } }
        override fun write(data: ByteBuffer) {
            while (data.hasRemaining()) sink.write(data)
        }
        override fun finish() { sink.close(); require(task.get() == 0) }
        override fun close() {
            sink.close()
            task.get()
        }
    }

    private class Aac(fd: ParcelFileDescriptor, private val rate: Int, private val channels: Int,
                      val checkpoint: () -> Unit) : PcmTarget {
        private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        private val writer = MediaMuxer(fd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        private var track = -1
        private var samples = 0L
        private val info = MediaCodec.BufferInfo()

        init {
            try {
                val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, channels)
                format.setInteger(MediaFormat.KEY_BIT_RATE, 160000)
                format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec.start()
            } catch (e: Exception) { close(); throw e }
        }

        private fun drain(wait: Boolean): Boolean {
            checkpoint()
            val i = codec.dequeueOutputBuffer(info, if (wait) 10000 else 0)
            if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = writer.addTrack(codec.outputFormat)
                writer.start()
            } else if (i >= 0) {
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0)
                    writer.writeSampleData(track, requireNotNull(codec.getOutputBuffer(i)), info)
                codec.releaseOutputBuffer(i, false)
                return info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            }
            return false
        }

        private fun input(): Int {
            while (true) {
                drain(false)
                val i = codec.dequeueInputBuffer(10000)
                if (i >= 0) return i
            }
        }

        override fun write(data: ByteBuffer) {
            while (data.hasRemaining()) {
                val i = input()
                val buffer = requireNotNull(codec.getInputBuffer(i))
                val n = minOf(buffer.remaining(), data.remaining()) / (channels * 2) * channels * 2
                require(n > 0)
                val limit = data.limit()
                data.limit(data.position() + n)
                buffer.put(data)
                data.limit(limit)
                codec.queueInputBuffer(i, 0, n, samples * 1000000 / rate, 0)
                samples += n / (channels * 2)
            }
        }
        override fun finish() {
            codec.queueInputBuffer(input(), 0, 0, samples * 1000000 / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            while (!drain(true)) checkpoint()
            writer.stop()
        }
        override fun close() {
            try { codec.release() } finally { writer.release() }
        }
    }
}
