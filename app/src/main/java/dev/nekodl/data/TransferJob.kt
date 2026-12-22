package dev.nekodl

import androidx.core.net.toUri

import android.content.ContentValues
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import android.system.ErrnoException
import android.system.OsConstants
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Semaphore
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate

private class Failed(val reason: Problem) : Exception()

/** Runs entirely on an IO worker. Each queue entry owns its own checkpoint and descriptors. */
class TransferJob(private val store: Store, private val item: Item) {
    private val app = store.app
    private val resolver = app.contentResolver
    private val dir = File(app.filesDir, item.id)
    private val pending = File(dir, "pending")
    private var source = item
    private var expectsPhoto = false
    private var destination: Uri? = null
    private var media: Media? = null
    private var label = ""
    private var folder = ""

    private fun stage(stage: Stage, progress: Transfer = Transfer()) {
        store.live.update { it + (item.id to Live(stage, progress)) }
    }

    private fun checkActive() {
        if (store.commands.containsKey(item.id) || !store.canRun()) throw Failed(Problem.INTERRUPTED)
    }

    suspend fun execute(): Item {
        return try {
            checkActive()
            stage(Stage.LOOKUP)
            val link = Links.parse(item.url) ?: throw Failed(Problem.INVALID)
            val previews = store.planned.remove(item.id)?.let { listOf(it) } ?: store.inspector.inspectAll(link)
            checkActive()
            val preview = previews.first()
            source = item.copy(url = preview.source.queueUrl(item.url), title = preview.title, author = preview.author,
                seconds = preview.seconds, cover = preview.cover.ifBlank { item.cover })
            if (previews.size > 1) {
                val extra = previews.drop(1).map { slide ->
                    item.copy(id = java.util.UUID.randomUUID().toString(), url = slide.source.queueUrl(item.url),
                        title = slide.title, cover = slide.cover, author = slide.author, seconds = slide.seconds,
                        quality = if (slide.photo) Quality.BEST else item.quality, state = State.QUEUED,
                        bytes = 0L, problem = null)
                }
                extra.zip(previews.drop(1)).forEach { (row, slide) -> store.planned[row.id] = slide }
                try {
                    store.db.expand(source.copy(state = State.ACTIVE), extra)
                } catch (e: Exception) {
                    extra.forEach { store.planned.remove(it.id) }
                    throw e
                }
            }
            preview.error?.let { throw Failed(it) }
            expectsPhoto = preview.photo
            val variant = preview.variant(item.quality) ?: throw Failed(Problem.QUALITY)
            dir.mkdirs()
            val urls = variant.urls
            if (expectsPhoto) {
                fetch(urls.single(), Stage.TRANSFER, null)
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(checkNotNull(destination))?.use {
                    android.graphics.BitmapFactory.decodeStream(it, null, bounds)
                }
                if (bounds.outWidth !in 1..8192 || bounds.outHeight !in 1..8192 || bounds.outMimeType != media?.mime)
                    throw Failed(Problem.UNSUPPORTED)
            } else if (item.quality.audio) {
                val file = File(dir, "input")
                fetch(urls.first(), Stage.AUDIO, file)
                checkActive()
                stage(Stage.ENCODE)
                val mp3 = item.quality == Quality.MP3
                val type = if (mp3) Media.MP3 else Media.M4A
                output(type, false).use { fd ->
                    try {
                        if (mp3 && mediaInput == Media.MP3) {
                            file.inputStream().use { input ->
                                ParcelFileDescriptor.AutoCloseOutputStream(fd.dup()).use { out ->
                                    val buffer = ByteArray(128 * 1024)
                                    while (true) {
                                        checkActive()
                                        val n = input.read(buffer)
                                        if (n < 0) break
                                        out.write(buffer, 0, n)
                                    }
                                }
                            }
                        } else Audio.export(file, fd, mp3, ::checkActive)
                        fd.fileDescriptor.sync()
                    } catch (_: IllegalStateException) { throw Failed(Problem.AUDIO) }
                      catch (_: IllegalArgumentException) { throw Failed(Problem.AUDIO) }
                }
            } else if (urls.size == 2) {
                val video = File(dir, "video")
                val audio = File(dir, "audio")
                // One additional socket across the entire queue, only on Wi-Fi.
                if (store.online.value == Network.WIFI && extraTrack.tryAcquire()) {
                    try {
                        val pair = TrackProgress()
                        coroutineScope {
                            val sound = async { fetch(urls.last(), Stage.AUDIO, audio, pair) }
                            fetch(urls.first(), Stage.VIDEO, video, pair)
                            sound.await()
                        }
                    } finally { extraTrack.release() }
                } else {
                    fetch(urls.first(), Stage.VIDEO, video)
                    fetch(urls.last(), Stage.AUDIO, audio)
                }
                checkActive()
                stage(Stage.COMBINE)
                output(if (variant.webm) Media.WEBM else Media.MP4, false).use { fd ->
                    try {
                        SocialMedia.combine(video, audio, fd.fileDescriptor, variant.webm) { checkActive(); false }
                        fd.fileDescriptor.sync()
                        checkActive()
                        if (!DeviceVideo.checkOutput(fd.fileDescriptor, variant.height)) {
                            throw Failed(Problem.VIDEO_TRACK)
                        }
                    } catch (_: IllegalStateException) { throw Failed(Problem.MUX) }
                      catch (_: IllegalArgumentException) { throw Failed(Problem.MUX) }
                }
            } else {
                // Single files stream straight into the pending public row without a second disk copy.
                fetch(urls.single(), Stage.TRANSFER, null)
            }
            checkActive()
            stage(Stage.SAVE)
            val uri = checkNotNull(destination)
            val size = resolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L
            if (size <= 0) throw Failed(Problem.STORAGE)
            val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            if (resolver.update(uri, values, null, null) != 1) throw Failed(Problem.STORAGE)
            dir.deleteRecursively()
            source.copy(state = State.DONE, uri = uri.toString(), mime = checkNotNull(media).mime,
                folder = folder, bytes = size, completed = System.currentTimeMillis(), problem = null)
        } catch (e: Exception) {
            val issue = when {
                e is Failed -> e.reason
                generateSequence<Throwable>(e) { it.cause }.any {
                    it is ErrnoException && it.errno == OsConstants.ENOSPC ||
                        it.message?.contains("ENOSPC") == true
                } -> Problem.FULL
                else -> Problem.STORAGE
            }
            if (issue !in setOf(Problem.INTERRUPTED, Problem.NETWORK)) clean(app, item.id)
            source.copy(state = State.FAILED, problem = issue)
        } catch (_: LinkageError) {
            clean(app, item.id)
            source.copy(state = State.FAILED, problem = Problem.ENGINE)
        }
    }

    private var mediaInput: Media? = null

    private fun output(type: Media, resume: Boolean): ParcelFileDescriptor {
        media = type
        val audio = type.mime.startsWith("audio/")
        val (root, collection) = when {
            item.publicDownloads -> Environment.DIRECTORY_DOWNLOADS to MediaStore.Downloads.EXTERNAL_CONTENT_URI
            type.photo -> Environment.DIRECTORY_PICTURES to MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            audio -> Environment.DIRECTORY_MUSIC to MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            else -> Environment.DIRECTORY_MOVIES to MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        folder = "$root/${safeName(item.folder, maxBytes = 60)}"
        label = item.template.baseName(source.title, source.author, LocalDate.now().toString()) + "." + type.suffix
        if (!resume) deletePending(app, pending)
        val uri = if (resume) pending.readText().toUri() else {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, label)
                put(MediaStore.MediaColumns.MIME_TYPE, type.mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val newUri = resolver.insert(collection, values) ?: throw Failed(Problem.STORAGE)
            try { pending.writeText(newUri.toString()) }
            catch (e: Exception) { resolver.delete(newUri, null, null); throw e }
            newUri
        }
        destination = uri
        return resolver.openFileDescriptor(uri, if (resume) "rw" else "rwt") ?: throw Failed(Problem.STORAGE)
    }

    private suspend fun fetch(url: String, stage: Stage, file: File?, pair: TrackProgress? = null) {
        val worker = currentCoroutineContext().job
        fun report(progress: Transfer) {
            if (pair == null) stage(stage, progress)
            else synchronized(pair) {
                stage(Stage.TRANSFER, pair.update(stage == Stage.VIDEO, progress))
            }
        }
        worker.ensureActive()
        checkActive()
        report(Transfer())
        val meta = File(dir, "${stage.name}.state")
        val identity = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
        val finished = File(dir, "${stage.name}.complete")
        if (file != null && file.length() > 0 && finished.exists() && finished.readText() == identity) {
            report(Transfer(file.length(), file.length()))
            if (item.quality.audio) mediaInput = Media.entries.find { it.code == meta.readLines()[1].toInt() }
            return
        }
        finished.delete()
        var offset = 0L
        var append = false
        var etag = ""
        var fd: ParcelFileDescriptor? = null
        var last = SystemClock.elapsedRealtime()
        var baseline = -1L
        var speed = 0L

        val sink = object : TransferSink {
            override fun checkpoint(): String = runCatching {
                val parts = meta.readLines()
                if (parts[0] != identity || parts.getOrNull(2).isNullOrBlank()) return ""
                offset = file?.length() ?: pendingUri(app, pending)?.let { uri ->
                    resolver.openFileDescriptor(uri, "r")?.use { it.statSize }
                } ?: 0L
                "$offset|${parts[1]}|${parts[2]}"
            }.getOrDefault("")

            override fun prepare(tag: String, resume: Boolean) {
                etag = tag
                append = resume
            }

            override fun open(kind: Int): Int {
                val type = Media.entries.first { it.code == kind }
                if (type.photo != expectsPhoto) throw Failed(Problem.UNSUPPORTED)
                if (item.quality.audio) mediaInput = type
                if (!append) meta.delete()
                val handle = if (file == null) output(type, append) else {
                    val flags = ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE
                    ParcelFileDescriptor.open(file, if (append) flags else flags or ParcelFileDescriptor.MODE_TRUNCATE)
                }
                fd = handle
                if (append) require(handle.statSize == offset && android.system.Os.lseek(handle.fileDescriptor, offset, OsConstants.SEEK_SET) == offset)
                else meta.writeText("$identity\n$kind\n$etag")
                return handle.fd
            }

            override fun progress(bytes: Long, total: Long): Boolean {
                if (!worker.isActive || !store.canRun() || store.commands.containsKey(item.id)) return false
                val now = SystemClock.elapsedRealtime()
                if (baseline < 0 || bytes < baseline || (bytes == offset && append)) {
                    baseline = bytes
                    last = now
                }
                if (now - last >= 800) {
                    speed = ((bytes - baseline) * 1000.0 / (now - last)).toLong()
                    last = now
                    baseline = bytes
                }
                report(Transfer(bytes, total, if (bytes == total) 0L else speed))
                return true
            }
        }
        val result = try {
            NativeEngine.run(url, sink).also { if (it == 0) fd?.fileDescriptor?.sync() }
        } finally { fd?.close() }
        worker.ensureActive()
        if (result != 0) throw Failed(when (result) {
            1 -> Problem.INVALID
            2 -> Problem.NETWORK
            3 -> Problem.UNAVAILABLE
            4 -> Problem.UNSUPPORTED
            5 -> Problem.STORAGE
            8 -> Problem.FULL
            6 -> Problem.INTERRUPTED
            else -> Problem.ENGINE
        })
        if (file != null) {
            finished.writeText(identity)
            if (pair != null) report(Transfer(file.length(), file.length()))
        }
    }

    companion object {
        private val extraTrack = Semaphore(1)
        private fun pendingUri(app: android.app.Application, record: File): Uri? = runCatching {
            val uri = record.readText().toUri()
            app.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.IS_PENDING), null, null, null)
                ?.use { if (it.moveToFirst() && it.getInt(0) == 1) uri else null }
        }.getOrNull()

        private fun deletePending(app: android.app.Application, record: File) {
            pendingUri(app, record)?.let { app.contentResolver.delete(it, null, null) }
            record.delete()
        }

        fun clean(app: android.app.Application, id: String) {
            val dir = File(app.filesDir, id)
            runCatching { deletePending(app, File(dir, "pending")) }
            dir.deleteRecursively()
        }
    }
}
