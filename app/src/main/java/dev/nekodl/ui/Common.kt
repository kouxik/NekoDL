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

import android.graphics.BitmapFactory
import android.text.format.Formatter
import android.util.Size
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable fun Title(id: Int) {
    Text(str(id), Modifier.padding(top = 8.dp, bottom = 12.dp), style = MaterialTheme.typography.headlineLarge)
}

@Composable fun Hint(value: String, modifier: Modifier = Modifier) {
    Text(value, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable fun Group(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Text(str(title), Modifier.padding(top = 12.dp, bottom = 8.dp),
        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()) { Column(content = content) }
}

@Composable fun size(value: Long): String =
    if (value > 0) Formatter.formatShortFileSize(LocalContext.current, value) else str(R.string.unknown)

@Composable fun clock(s: Long) = if (s >= 3600) str(R.string.elapsed_hours, s / 3600, s / 60 % 60, s % 60)
    else str(R.string.duration_time, s / 60, s % 60)

// Cache only downsampled UI images. Reuse them on tab changes and reverse scrolling.
private object Thumbnails : android.util.LruCache<String, android.graphics.Bitmap>(4 * 1024 * 1024) {
    override fun sizeOf(key: String, value: android.graphics.Bitmap) = value.allocationByteCount
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private val imageWorkers = Dispatchers.IO.limitedParallelism(2)

@Composable fun Art(cover: String, modifier: Modifier, uri: String = "") {
    val context = LocalContext.current
    val key = cover.ifBlank { uri }
    val image = remember(cover, uri) { mutableStateOf(Thumbnails.get(key)) }
    LaunchedEffect(cover, uri) {
        if (key.isBlank() || image.value != null) return@LaunchedEffect
        image.value = withContext(imageWorkers) {
            Thumbnails.get(key) ?: runCatching {
                cover.takeIf { it.isNotBlank() }?.let {
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(it, options)
                    options.inSampleSize = if (maxOf(options.outWidth, options.outHeight) >= 640) 2 else 1
                    options.inJustDecodeBounds = false
                    BitmapFactory.decodeFile(it, options)
                } ?: if (uri.isNotBlank()) context.contentResolver.loadThumbnail(
                    uri.toUri(), Size(320, 320), null) else null
            }.getOrNull()?.also { Thumbnails.put(key, it) }
        }
    }
    Box(modifier.clip(RoundedCornerShape(15.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center) {
        val bitmap = image.value
        if (bitmap == null) Image(painterResource(R.drawable.neko), null, Modifier.size(36.dp))
        else Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

val Quality.label get() = when (this) {
    Quality.BEST -> R.string.best
    Quality.COMPATIBLE -> R.string.compatible
    Quality.QHD -> R.string.qhd
    Quality.UHD -> R.string.uhd
    Quality.FULL -> R.string.full
    Quality.HD -> R.string.hd
    Quality.SD -> R.string.sd
    Quality.MP3 -> R.string.mp3
    Quality.M4A -> R.string.m4a
}

val Problem.message get() = when (this) {
    Problem.INVALID -> R.string.invalid
    Problem.UNSUPPORTED -> R.string.unsupported
    Problem.PRIVATE -> R.string.restricted
    Problem.OFFLINE -> R.string.offline
    Problem.UNAVAILABLE -> R.string.unavailable
    Problem.NETWORK -> R.string.network
    Problem.STORAGE -> R.string.storage
    Problem.FULL -> R.string.full_storage
    Problem.AUDIO -> R.string.no_audio
    Problem.MUX -> R.string.mux_error
    Problem.QUALITY -> R.string.quality_error
    Problem.INTERRUPTED -> R.string.interrupted
    Problem.ENGINE -> R.string.engine
    Problem.TIKTOK_UNAVAILABLE -> R.string.tiktok_unavailable
    Problem.VIDEO_TRACK -> R.string.video_track_error
}

@Composable fun Chips(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable fun countLabel(@androidx.annotation.PluralsRes id: Int, count: Int) =
    androidx.compose.ui.res.pluralStringResource(id, count, count)

@Composable fun ActionMark(icon: Int, destructive: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp))
        .background(if (destructive) colors.errorContainer else colors.secondaryContainer),
        contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(21.dp),
            tint = if (destructive) colors.onErrorContainer else colors.onSecondaryContainer)
    }
}

/** Keep the sheet attached until its exit animation finishes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun OptionSheet(close: () -> Unit, content: @Composable (dismiss: () -> Unit) -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = close, sheetState = sheet,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        content {
            scope.launch {
                sheet.hide()
                if (!sheet.isVisible) close()
            }
        }
    }
}
