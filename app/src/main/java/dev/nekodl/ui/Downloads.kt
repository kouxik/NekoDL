package dev.nekodl

import androidx.core.net.toUri

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.foundation.shape.CircleShape
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.provider.DocumentsContract
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Downloads(vm: DownloadModel, rows: List<Item>, clearance: androidx.compose.ui.unit.Dp) {
    val pending = remember(rows) { rows.filter { it.state != State.DONE } }
    val history = remember(rows) { rows.filter { it.state == State.DONE }.sortedByDescending { it.completed } }
    val savedBytes = remember(history) { history.sumOf { it.bytes } }
    val shown = remember(history, vm.category, vm.platform, vm.query) {
        history.filter {
            (vm.category == 0 || it.mime.startsWith(when (vm.category) { 1 -> "video/"; 2 -> "audio/"; else -> "image/" })) &&
                (vm.platform.isEmpty() || it.platform.ifEmpty { "direct" } == vm.platform) &&
                (it.title.contains(vm.query.trim(), true) || it.author.contains(vm.query.trim(), true))
        }
    }
    var menu by remember { mutableStateOf<Item?>(null) }
    var delete by remember { mutableStateOf<Item?>(null) }
    var player by remember { mutableStateOf<Item?>(null) }
    val buzz = feedback()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = clearance + 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "heading") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Title(R.string.downloads)
                    if (history.isNotEmpty()) Hint(str(R.string.media_summary,
                        countLabel(R.plurals.saved_files, history.size), size(savedBytes)))
                }
                if (rows.isNotEmpty()) FilledTonalIconButton(onClick = { vm.tab = Tab.HOME },
                    modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.Add, str(R.string.start_download))
                }
            }
        }
        if (pending.isNotEmpty()) item(key = "queue") {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(str(R.string.queue_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                val count = pending.count { it.state == State.ACTIVE }
                if (count > 0) Text(countLabel(R.plurals.active_count, count),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
        items(pending, key = { it.id }) { item ->
            Box(Modifier.animateItem()) { ActiveRow(vm, item) }
        }
        if (history.isNotEmpty()) {
            item {
                Text(str(R.string.history), Modifier.padding(vertical = 10.dp),
                    style = MaterialTheme.typography.titleLarge)
                TextField(vm.query, { vm.query = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer),
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    placeholder = { Text(str(R.string.search)) },
                    trailingIcon = {
                        if (vm.query.isNotEmpty()) IconButton(onClick = { vm.query = "" }) {
                            Icon(Icons.Outlined.Close, str(R.string.clear_confirm))
                        }
                    })
                Filters(vm)
                Hint(str(R.string.history_hint))
            }
            items(shown, key = { it.id }) { item ->
                Box(Modifier.animateItem()) { SavedRow(item, { player = item }, { buzz(); menu = item }) }
            }
            if (shown.isEmpty()) item {
                Text(str(R.string.no_results), style = MaterialTheme.typography.titleMedium)
                Hint(str(R.string.try_filter))
            }
        } else if (pending.isEmpty()) item {
            EmptyLibrary { vm.tab = Tab.HOME }
        }
    }

    val context = LocalContext.current
    menu?.let { entry ->
        OptionSheet({ menu = null }) { dismiss ->
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 16.dp)) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Art(entry.cover, Modifier.size(72.dp, 60.dp), entry.uri)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(entry.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium)
                        Hint(entry.folder)
                    }
                    IconButton(onClick = dismiss) { Icon(Icons.Outlined.Close, str(R.string.close)) }
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                val uri = entry.uri.toUri()
                listOf(R.string.share, R.string.folder_action, R.string.copy, R.string.delete).forEach { action ->
                    TextButton(onClick = {
                        dismiss()
                        runCatching {
                            when (action) {
                                R.string.share -> {
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = entry.mime
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        clipData = ClipData.newUri(context.contentResolver, entry.title, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(send, null))
                                }
                                R.string.folder_action -> {
                                    val folder = DocumentsContract.buildDocumentUri(
                                        "com.android.externalstorage.documents", "primary:${entry.folder}")
                                    context.startActivity(Intent(Intent.ACTION_VIEW)
                                        .setDataAndType(folder, DocumentsContract.Document.MIME_TYPE_DIR))
                                }
                                R.string.copy -> {
                                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(
                                        ClipData.newPlainText(context.getString(R.string.source_link), entry.url))
                                    vm.events.tryEmit(R.string.copied)
                                }
                                else -> delete = entry
                            }
                        }.onFailure { vm.events.tryEmit(R.string.action_error) }
                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        val icon = when (action) {
                            R.string.share -> R.drawable.ic_send
                            R.string.folder_action -> R.drawable.ic_folder
                            R.string.copy -> R.drawable.ic_clone
                            else -> R.drawable.ic_trash
                        }
                        ActionMark(icon, action == R.string.delete)
                        Spacer(Modifier.width(14.dp))
                        Text(str(action), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                            color = if (action == R.string.delete) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
    delete?.let { item ->
        Confirm(R.string.delete, R.string.confirm_delete, { delete = null }) {
            buzz()
            vm.delete(item)
            delete = null
        }
    }
    player?.let { entry ->
        Player(entry, { player = null }) {
            player = null
            vm.events.tryEmit(R.string.play_error)
        }
    }
}

@Composable private fun EmptyLibrary(add: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 18.dp)
        .clip(RoundedCornerShape(30.dp)).background(colors.surfaceContainerLow)
        .padding(horizontal = 22.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.size(144.dp).background(colors.secondaryContainer.copy(alpha = .55f), CircleShape))
            Image(painterResource(R.drawable.mascot), null, Modifier.size(174.dp, 128.dp))
        }
        Text(str(R.string.empty), style = MaterialTheme.typography.titleLarge)
        Text(str(R.string.queue_empty_detail), style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Button(onClick = add, modifier = Modifier.padding(top = 6.dp).heightIn(min = 50.dp)) {
            Icon(Icons.Outlined.Add, null)
            Spacer(Modifier.width(6.dp))
            Text(str(R.string.go_home))
        }
    }
}

@Composable private fun Filters(vm: DownloadModel) {
    var open by remember { mutableStateOf(false) }
    val platforms = mapOf("" to R.string.any_source, "direct" to R.string.direct,
        "YouTube" to R.string.youtube, "Instagram" to R.string.instagram, "TikTok" to R.string.tiktok)
    Chips {
        listOf(R.string.all, R.string.video, R.string.audio, R.string.photos).forEachIndexed { i, id ->
            FilterChip(vm.category == i, { vm.category = i }, label = { Text(str(id)) })
        }
        Box {
            FilterChip(vm.platform.isNotEmpty(), { open = true },
                label = { Text(str(platforms.getValue(vm.platform))) },
                trailingIcon = { Icon(Icons.Outlined.ArrowDropDown, str(R.string.filter)) })
            DropdownMenu(open, { open = false }) {
                platforms.forEach { (key, id) ->
                    DropdownMenuItem(text = { Text(str(id)) }, onClick = { vm.platform = key; open = false })
                }
            }
        }
    }
}

@Composable private fun ActiveRow(vm: DownloadModel, entry: Item) {
    val updates = remember(vm, entry.id) {
        vm.store.live.map { it[entry.id] }.distinctUntilChanged()
    }
    val status by updates.collectAsStateWithLifecycle(initialValue = null)
    val transfer = status?.transfer ?: Transfer()
    val fraction = transfer.fraction
    val animated by animateFloatAsState(fraction ?: 0f, tween(200), label = "bytes")
    val buzz = feedback()
    val running = entry.state == State.ACTIVE
    val waiting = entry.state == State.QUEUED
    val label = when {
        waiting -> R.string.queued
        entry.state == State.PAUSED -> R.string.paused
        !running -> entry.problem?.message ?: R.string.download_error
        else -> when (status?.stage) {
            Stage.TRANSFER -> R.string.fetching
            Stage.VIDEO -> R.string.fetch_video
            Stage.AUDIO -> R.string.fetch_audio
            Stage.ENCODE -> R.string.encoding
            Stage.COMBINE -> R.string.combining
            Stage.SAVE -> R.string.saving
            else -> R.string.lookup
        }
    }
    val tone by animateColorAsState(when {
        running -> MaterialTheme.colorScheme.surfaceContainerHigh
        entry.state == State.FAILED -> MaterialTheme.colorScheme.errorContainer.copy(alpha = .25f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }, tween(180), label = "queue state")
    Surface(shape = RoundedCornerShape(22.dp), color = tone) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Art(entry.cover, Modifier.size(62.dp, 58.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(entry.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium)
                    if (entry.state == State.PAUSED && entry.bytes > 0)
                        Hint(str(R.string.paused_size, size(entry.bytes)))
                    else if (entry.state != State.FAILED) Hint(str(label))
                }
                if (running || waiting) FilledTonalIconButton(onClick = { buzz(); vm.store.interrupt(entry, false) }) {
                    Icon(painterResource(R.drawable.pause), str(R.string.pause))
                } else TextButton(onClick = { buzz(); vm.store.resume(entry) }) {
                    Text(str(if (entry.state == State.PAUSED) R.string.resume else R.string.retry))
                }
                IconButton(onClick = { buzz(); vm.store.interrupt(entry, true) }) {
                    Icon(Icons.Outlined.Close, str(R.string.cancel))
                }
            }
            if (entry.state == State.FAILED) Text(str(label), color = MaterialTheme.colorScheme.error)
            if (running) {
                val track = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape)
                if (fraction == null) LinearProgressIndicator(track)
                else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        LinearProgressIndicator(progress = { animated }, modifier = Modifier.weight(1f).height(7.dp).clip(CircleShape))
                        Spacer(Modifier.width(10.dp))
                        Text(str(R.string.percent, (fraction * 100).toInt()),
                            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (transfer.bytes > 0) {
                    val parts = mutableListOf<String>()
                    parts.add(if (transfer.total > 0) str(R.string.of_size, size(transfer.bytes), size(transfer.total))
                        else size(transfer.bytes))
                    if (transfer.rate > 0) parts.add(str(R.string.speed, size(transfer.rate)))
                    transfer.secondsLeft?.let { parts.add(str(R.string.time_left, clock(it))) }
                    Hint(parts.joinToString(" · "))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable private fun SavedRow(entry: Item, play: () -> Unit, more: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerLow)
        .combinedClickable(onClickLabel = str(if (entry.mime.startsWith("image/")) R.string.view_photo else R.string.play), onLongClickLabel = str(R.string.more),
            onClick = play, onLongClick = more).padding(start = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box {
            Art(entry.cover, Modifier.size(96.dp, 78.dp), entry.uri)
            Box(Modifier.align(Alignment.BottomStart).padding(5.dp).size(26.dp)
                .background(Color.Black.copy(alpha = .72f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(when {
                    entry.mime.startsWith("image/") -> R.drawable.photo
                    entry.mime.startsWith("audio/") -> R.drawable.music
                    else -> R.drawable.video
                }),
                    null, Modifier.size(16.dp), tint = Color.White)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(entry.platform.ifEmpty { str(R.string.direct) }, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary)
            Hint(listOfNotNull(if (entry.seconds > 0) clock(entry.seconds) else null,
                size(entry.bytes)).joinToString(" · "))
        }
        IconButton(onClick = more) { Icon(Icons.Outlined.MoreVert, str(R.string.more)) }
    }
}

@Composable private fun Player(entry: Item, close: () -> Unit, error: () -> Unit) {
    var video by remember { mutableStateOf<VideoView?>(null) }
    DisposableEffect(entry) { onDispose { video?.stopPlayback() } }
    LifecycleResumeEffect(entry) { onPauseOrDispose { video?.pause() } }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = close) { Icon(Icons.Outlined.Close, str(R.string.close), tint = Color.White) }
                Text(entry.title, Modifier.weight(1f).padding(end = 16.dp), color = Color.White,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (entry.mime.startsWith("image/")) {
                    val resolver = LocalContext.current.contentResolver
                    val image by produceState<android.graphics.Bitmap?>(null, entry.uri) {
                        value = withContext(Dispatchers.IO) {
                            runCatching {
                                resolver.loadThumbnail(entry.uri.toUri(), android.util.Size(1920, 1920), null)
                            }.getOrNull()
                        }
                        if (value == null) error()
                    }
                    val bitmap = image
                    if (bitmap == null) CircularProgressIndicator()
                    else Image(bitmap.asImageBitmap(), entry.title, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                } else AndroidView(factory = { context ->
                    VideoView(context).apply {
                        video = this
                        val controller = MediaController(context)
                        setMediaController(controller)
                        setOnErrorListener { _, _, _ -> error(); true }
                        setOnPreparedListener { start(); controller.show(4000) }
                        setOnCompletionListener { controller.show(0) }
                        setVideoURI(entry.uri.toUri())
                    }
                }, modifier = Modifier.fillMaxWidth().wrapContentHeight())
                if (entry.mime.startsWith("audio/")) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Art(entry.cover, Modifier.size(206.dp), entry.uri)
                        var playing by remember { mutableStateOf(false) }
                        LaunchedEffect(video) {
                            while (true) { playing = video?.isPlaying == true; kotlinx.coroutines.delay(350) }
                        }
                        FilledTonalButton(onClick = { if (playing) video?.pause() else video?.start() }) {
                            Text(str(if (playing) R.string.pause else R.string.play))
                        }
                    }
                }
            }
        }
    }
}
