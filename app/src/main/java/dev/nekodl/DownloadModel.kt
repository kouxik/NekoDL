package dev.nekodl

import androidx.core.net.toUri

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File

enum class Tab(val label: Int) { HOME(R.string.home), DOWNLOADS(R.string.downloads), SETTINGS(R.string.settings) }

class DownloadModel(app: Application) : AndroidViewModel(app) {
    val store = (app as NekoApp).store
    var tab by mutableStateOf(Tab.HOME)
    var input by mutableStateOf("")
        private set
    var batch by mutableStateOf(PreviewBatch.Empty)
        private set
    var quality by mutableStateOf(store.options.value.quality)
    var loading by mutableStateOf(false)
    var issue by mutableIntStateOf(0)
    var invalidLine by mutableIntStateOf(0)
    var query by mutableStateOf("")
    var category by mutableIntStateOf(0)
    var platform by mutableStateOf("")
    val events = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    private var inspection: Job? = null
    private val slots = Semaphore(2)
    private var generation = 0
    var adding by mutableStateOf(false)

    init {
        viewModelScope.launch {
            store.ready.await()
            if (store.db.next().isNotEmpty()) store.start()
            combine(store.online, store.options) { _, _ -> store.canRun() }
                .distinctUntilChanged().drop(1).collect { online ->
                    // Losing Wi-Fi must not turn a partial selection back into an entire post.
                    if (online && input.isNotBlank() && batch.items.none { it.preview.variants.isNotEmpty() })
                        edit(input)
                }
        }
    }

    fun receive(text: String) {
        tab = Tab.HOME
        edit(Links.fromShare(text).orEmpty())
        if (input.isBlank()) issue = R.string.invalid
    }

    fun edit(value: String) {
        input = value
        val version = ++generation
        inspection?.cancel()
        issue = 0
        invalidLine = 0
        batch = PreviewBatch.Empty
        loading = false
        val lines = parseBatch(value)
        if (lines.isEmpty()) return
        if (lines.size > 50) { issue = R.string.batch_limit; return }
        val links = lines.mapIndexed { index, line ->
            Links.parse(line) ?: run {
                invalidLine = index + 1
                issue = if (lines.size == 1) R.string.invalid else R.string.bad_line
                return
            }
        }
        if (!store.canRun()) {
            batch = PreviewBatch.from(lines, links.map { listOf(Preview(it, it.fallbackTitle())) })
            return
        }
        loading = true
        inspection = viewModelScope.launch {
            delay(500)
            val total = java.util.concurrent.atomic.AtomicInteger()
            val groups = links.map { source ->
                async(Dispatchers.IO) { slots.withPermit {
                    ensureActive()
                    if (total.get() > 50) emptyList()
                    // Home offers every slide. Background retries still resolve just the indexed slide.
                    else store.inspector.inspectAll(source.copy(slide = null)).also { total.addAndGet(it.size) }
                } }
            }.awaitAll()
            if (generation != version) return@launch
            loading = false
            if (total.get() > 50) {
                issue = R.string.item_limit
                return@launch
            }
            batch = PreviewBatch.from(lines, groups)
            val media = batch.media
            if (media.any { it.variant(quality) == null }) {
                if (media.all { it.variant(Quality.BEST) != null }) quality = Quality.BEST
                else if (media.all { it.variant(Quality.M4A) != null }) quality = Quality.M4A
            }
            batch.items.forEachIndexed { index, item ->
                if (item.preview.source.slide != null && item.preview.artwork.isNotEmpty()) launch {
                    val cover = withContext(Dispatchers.IO) {
                        slots.withPermit {
                            ensureActive()
                            if (store.canRun()) store.inspector.slideCover(item.preview) else ""
                        }
                    }
                    // Apply to the latest selection, never the snapshot from before the I/O.
                    if (generation == version && cover.isNotBlank()) batch = batch.withCover(index, cover)
                }
            }
        }
    }

    fun select(index: Int, checked: Boolean) {
        if (!adding) batch = batch.set(index, checked)
    }

    fun selectAll(checked: Boolean) {
        if (!adding) batch = batch.selectAll(checked)
    }

    fun choose(value: Quality) {
        quality = value
        store.change(store.options.value.copy(quality = value))
    }

    fun queue() {
        val selection = batch
        val format = quality
        if (adding || loading || issue != 0 || !selection.canQueue(format)) return
        val config = store.options.value
        val version = generation
        val items = selection.chosen.map { choice ->
            val plan = choice.preview
            Item(url = choice.queueUrl, title = plan.title, author = plan.author, cover = plan.cover,
                platform = plan.source.platform.orEmpty(), seconds = plan.seconds,
                quality = if (plan.photo) Quality.BEST else format, template = config.template,
                folder = config.folder, publicDownloads = config.downloads)
        }
        adding = true
        viewModelScope.launch {
            try {
                // The service can claim a row as soon as Room commits the insert.
                items.zip(selection.chosen).forEach { (item, choice) ->
                    val plan = choice.preview
                    if (plan.error == null && plan.variants.isNotEmpty()) store.planned[item.id] = plan
                }
                store.db.add(items)
                store.start()
                if (version == generation) {
                    edit("")
                    query = ""
                    category = 0
                    platform = ""
                    tab = Tab.DOWNLOADS
                }
                events.tryEmit(R.string.submitted)
            } catch (_: Exception) {
                items.forEach { store.planned.remove(it.id) }
                events.tryEmit(R.string.storage)
            } finally { adding = false }
        }
    }

    fun delete(item: Item) = viewModelScope.launch {
        val removed = withContext(Dispatchers.IO) {
            runCatching { store.app.contentResolver.delete(item.uri.toUri(), null, null) }.getOrNull()
        }
        if (removed == null) events.tryEmit(R.string.delete_error)
        else {
            store.db.remove(item)
            events.tryEmit(if (removed == 0) R.string.file_error else R.string.deleted)
        }
    }

    fun clearHistory() = viewModelScope.launch {
        val covers = store.rows.value.filter { it.state == State.DONE }.map { it.cover }
        store.db.clear()
        withContext(Dispatchers.IO) {
            covers.filter { it.isNotEmpty() }.forEach { File(it).delete() }
        }
        events.tryEmit(R.string.cleared)
    }

    var savingCover by mutableStateOf(false)
        private set

    fun saveThumbnail(plan: Preview) = viewModelScope.launch {
        if (savingCover) return@launch
        if (!store.canRun()) {
            events.tryEmit(if (store.online.value == Network.OFFLINE) R.string.offline else R.string.wait_wifi)
            return@launch
        }
        savingCover = true
        try { publishCover(plan) } finally { savingCover = false }
    }

    private suspend fun publishCover(plan: Preview) {
        val art = withContext(Dispatchers.IO) { runCatching { store.inspector.artwork(plan) }.getOrNull() }
        if (art == null) {
            events.tryEmit(R.string.no_cover)
            return
        }
        val ok = withContext(Dispatchers.IO) {
            val resolver = store.app.contentResolver
            runCatching {
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, safeName(plan.title) + "." + art.extension)
                    put(android.provider.MediaStore.MediaColumns.MIME_TYPE, art.mime)
                    put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                        android.os.Environment.DIRECTORY_PICTURES + "/" + store.options.value.folder)
                    put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = checkNotNull(resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
                try {
                    checkNotNull(resolver.openOutputStream(uri)).use { output ->
                        output.write(art.data)
                    }
                    values.clear()
                    values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
                    check(resolver.update(uri, values, null, null) == 1)
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
            }.isSuccess
        }
        events.tryEmit(if (ok) R.string.thumb_saved else R.string.storage)
    }
}
