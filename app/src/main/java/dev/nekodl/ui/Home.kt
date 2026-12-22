package dev.nekodl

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

import android.Manifest
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.input.KeyboardType

private fun clipboard(manager: ClipboardManager): String? = runCatching {
    val clip = manager.primaryClip ?: return null
    val text = clip.getItemAt(0).text?.toString() ?: return null
    if (parseBatch(text).all { Links.parse(it) != null }) text else Links.fromShare(text)
}.getOrNull()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Home(vm: DownloadModel, settings: Options, clearance: androidx.compose.ui.unit.Dp) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val manager = remember(context) { context.getSystemService(ClipboardManager::class.java) }
    val focused = LocalWindowInfo.current.isWindowFocused && vm.tab == Tab.HOME
    var clip by remember { mutableStateOf<String?>(null) }
    DisposableEffect(focused, settings.clipboard) {
        val listener = ClipboardManager.OnPrimaryClipChangedListener {
            clip = clipboard(manager)?.takeIf { Links.parse(it) != null }
        }
        if (focused && settings.clipboard) {
            listener.onPrimaryClipChanged()
            manager.addPrimaryClipChangedListener(listener)
        } else clip = null
        onDispose { manager.removePrimaryClipChangedListener(listener) }
    }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) vm.events.tryEmit(R.string.notification_hint)
    }
    val buzz = feedback()
    fun submit() {
        focus.clearFocus()
        buzz()
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            notify.launch(Manifest.permission.POST_NOTIFICATIONS)
        vm.queue()
    }
    var quick by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(vm.loading, quick, vm.input) {
        if (quick != null && quick != vm.input) quick = null
        if (quick != null && !vm.loading) {
            quick = null
            // Never auto-submit an album before the user can review it.
            val only = vm.batch.chosen.singleOrNull()?.preview
            if (vm.batch.items.size == 1 && only != null && vm.batch.canQueue(vm.quality) &&
                (only.source.platform != "Instagram" || only.variants.isNotEmpty())) submit()
        }
    }
    val scroll = rememberLazyListState()
    val batch = vm.batch
    val entries = batch.items
    val problem = entries.singleOrNull()?.preview?.error?.message ?: vm.issue
    val unavailable = batch.chosen.isNotEmpty() && !batch.canQueue(vm.quality)
    val online by vm.store.online.collectAsStateWithLifecycle()
    val offline = online == Network.OFFLINE || settings.wifi && online != Network.WIFI
    LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(bottom = clearance + 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Title(R.string.intro)
            Hint(str(R.string.description))
        }
        item {
            OutlinedTextField(value = vm.input, onValueChange = vm::edit,
                modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 5,
                label = { Text(str(R.string.link_label)) }, placeholder = { Text(str(R.string.placeholder)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                shape = RoundedCornerShape(20.dp),
                isError = vm.issue != 0, trailingIcon = {
                    if (vm.input.isBlank()) IconButton(onClick = {
                        clipboard(manager)?.let(vm::edit) ?: vm.events.tryEmit(R.string.clipboard_empty)
                        focus.clearFocus()
                    }) { Icon(painterResource(R.drawable.paste), str(R.string.paste)) }
                    else IconButton(onClick = { vm.edit("") }) { Icon(Icons.Outlined.Close, str(R.string.clear)) }
                })
            AnimatedVisibility(clip != null && vm.input.isBlank()) {
                AssistChip(onClick = { clip?.let { vm.edit(it); quick = it } },
                    label = { Text(str(R.string.clip_action)) },
                    leadingIcon = { Icon(painterResource(R.drawable.paste), null) })
            }
        }
        if (vm.loading) item { Loading() }
        if (problem != 0) item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (problem == R.string.bad_line) str(problem, vm.invalidLine) else str(problem),
                    Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { vm.edit(vm.input) }) { Text(str(R.string.retry)) }
            }
        }
        if (entries.size > 1) item(key = "selection") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(str(R.string.chosen_count, batch.chosen.size, entries.size),
                        style = MaterialTheme.typography.titleMedium)
                    if (batch.isPhotoAlbum) Hint(entries.first().preview.author.ifBlank { str(R.string.instagram) })
                }
                TextButton(onClick = { vm.selectAll(!batch.allSelected) },
                    enabled = !vm.adding && batch.availableCount > 0) {
                    Text(str(if (batch.allSelected) R.string.clear_selection else R.string.select_all))
                }
            }
        }
        if (batch.isPhotoAlbum) {
            items((entries.size + 1) / 2, key = { "pair-$it" }, contentType = { "pair" }) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(2) { column ->
                        val index = row * 2 + column
                        val item = entries.getOrNull(index)
                        if (item == null) Spacer(Modifier.weight(1f))
                        else AlbumPhoto(item, !vm.adding, Modifier.weight(1f)) { vm.select(index, it) }
                    }
                }
            }
        } else {
            itemsIndexed(entries, key = { index, _ -> "preview-$index" }, contentType = { _, _ -> "preview" }) { index, item ->
                PreviewRow(item, entries.size > 1, !vm.adding, vm.quality, vm.savingCover,
                    { vm.select(index, it) }, { vm.saveThumbnail(item.preview) })
            }
        }
        if (entries.isEmpty() || batch.media.isNotEmpty()) item(key = "format") {
            FormatPicker(batch.media, vm.quality, unavailable, vm::choose)
        }
        if (offline && batch.chosen.any { it.preview.source.platform == "Instagram" &&
                it.preview.variants.isEmpty() && it.preview.source.slide == null }) item {
            Hint(str(R.string.offline_post))
        }
        item(key = "download") {
            Button(onClick = { submit() }, enabled = !vm.adding && !vm.loading && problem == 0 &&
                batch.canQueue(vm.quality), modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Icon(painterResource(R.drawable.notification), null)
                Spacer(Modifier.width(10.dp))
                Text(when {
                    entries.size > 1 && batch.chosen.isEmpty() -> str(R.string.choose_items)
                    offline -> str(R.string.offline_queue)
                    entries.size > 1 -> countLabel(R.plurals.batch, batch.chosen.size)
                    else -> str(R.string.download)
                }, style = MaterialTheme.typography.titleMedium)
            }
        }
        item { Hint(str(R.string.source_help)) }
    }
}

@Composable private fun AlbumPhoto(
    item: PreviewItem, enabled: Boolean, modifier: Modifier, change: (Boolean) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    val tint = animateFloatAsState(if (item.selected) 1f else .66f, tween(150), label = "photo")
    Box(modifier.aspectRatio(1f).clip(shape)
        .border(if (item.selected) 3.dp else 1.dp,
            if (item.selected) colors.primary else colors.outlineVariant, shape)
        .toggleable(item.selected, enabled, role = Role.Checkbox, onValueChange = change)) {
        Art(item.preview.cover, Modifier.fillMaxSize().padding(4.dp).graphicsLayer { alpha = tint.value })
        Surface(Modifier.align(Alignment.TopEnd).padding(10.dp), shape = RoundedCornerShape(9.dp),
            color = colors.surface) {
            Checkbox(item.selected, onCheckedChange = null, modifier = Modifier.size(28.dp))
        }
        Surface(Modifier.align(Alignment.BottomStart).padding(10.dp), shape = RoundedCornerShape(10.dp),
            color = Color.Black.copy(alpha = .76f)) {
            Text(str(R.string.photo_number, checkNotNull(item.preview.source.slide)),
                Modifier.padding(horizontal = 9.dp, vertical = 4.dp), color = Color.White,
                style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable private fun PreviewRow(
    item: PreviewItem, multiple: Boolean, enabled: Boolean, quality: Quality, saving: Boolean,
    change: (Boolean) -> Unit, save: () -> Unit
) {
    val plan = item.preview
    val format = plan.variant(quality)
    val selected = multiple && item.selected
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            val toggle = if (multiple) Modifier.toggleable(item.selected, enabled && item.available,
                role = Role.Checkbox, onValueChange = change) else Modifier
            Row(Modifier.fillMaxWidth().then(toggle), verticalAlignment = Alignment.CenterVertically) {
                Art(plan.cover, if (multiple) Modifier.size(72.dp) else Modifier.size(106.dp, 90.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(plan.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    Text(plan.author.ifBlank { plan.source.platform ?: str(R.string.direct) },
                        maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary)
                    val specs = mutableListOf<String>()
                    if (plan.photo) specs.add(str(R.string.original_photo))
                    if (plan.seconds > 0) specs.add(clock(plan.seconds))
                    if (format != null && format.bytes > 0) specs.add(transferSize(format))
                    if (specs.isNotEmpty()) Hint(specs.joinToString(" · "))
                    if (plan.error != null) Text(str(plan.error.message), color = MaterialTheme.colorScheme.error)
                }
                if (multiple) Checkbox(item.selected, onCheckedChange = null, enabled = enabled && item.available)
            }
            if (!plan.photo && !plan.directAudio && plan.error == null && plan.variants.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                SourceStats(plan)
            }
            if (!plan.photo && (plan.artwork.isNotEmpty() || plan.cover.isNotBlank())) {
                TextButton(enabled = !saving, onClick = save, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Icon(painterResource(R.drawable.notification), null)
                    Spacer(Modifier.width(8.dp))
                    Text(str(if (saving) R.string.saving else R.string.save_thumb))
                }
            }
        }
    }
}

@Composable private fun Loading() {
    val transition = rememberInfiniteTransition(label = "lookup")
    val opacity = transition.animateFloat(.45f, 1f, infiniteRepeatable(
        tween(650), RepeatMode.Reverse), label = "pulse")
    val color = MaterialTheme.colorScheme.surfaceContainerHigh
    val pulse = Modifier.graphicsLayer { alpha = opacity.value }.clip(RoundedCornerShape(16.dp)).background(color)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(96.dp, 76.dp).then(pulse))
        Spacer(Modifier.width(16.dp))
        Column {
            Text(str(R.string.preview), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth(.8f).height(12.dp).then(pulse))
        }
    }
}
