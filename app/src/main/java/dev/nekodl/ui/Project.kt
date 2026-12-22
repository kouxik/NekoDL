package dev.nekodl

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import kotlinx.coroutines.launch

@Composable
internal fun linkOpener(vm: DownloadModel): (AppLink) -> Unit {
    val context = LocalContext.current
    return { link ->
        val intent = Intent(Intent.ACTION_VIEW, link.address.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            vm.events.tryEmit(R.string.link_unavailable)
        } catch (_: SecurityException) {
            vm.events.tryEmit(R.string.link_unavailable)
        }
    }
}

@Composable
internal fun SupportButton(vm: DownloadModel, compact: Boolean) {
    val open = linkOpener(vm)
    val description = str(R.string.support_description)
    Surface(onClick = { open(AppLink.SUPPORT) }, shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)) {
        Row(Modifier.padding(horizontal = if (compact) 10.dp else 12.dp)
            .clearAndSetSemantics { contentDescription = description },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Surface(color = Color(0xFFFFDD00), shape = CircleShape, modifier = Modifier.size(28.dp)) {
                Image(painterResource(R.drawable.ic_coffee), null, Modifier.padding(4.dp))
            }
            if (!compact) {
                Spacer(Modifier.width(8.dp))
                Text(str(R.string.support), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
internal fun UpdateSettings(vm: DownloadModel) {
    val open = linkOpener(vm)
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<UpdateResult?>(null) }
    fun check() {
        if (busy) return
        if (!vm.store.canRun()) {
            vm.events.tryEmit(if (vm.store.online.value == Network.OFFLINE) R.string.offline else R.string.wait_wifi)
            return
        }
        busy = true
        scope.launch {
            try {
                result = checkLatestRelease()
            } finally {
                busy = false
            }
        }
    }
    Group(R.string.updates) {
        Setting(R.string.check_updates, if (busy) str(R.string.checking_updates)
            else str(R.string.version_detail, BuildConfig.VERSION_NAME), enabled = !busy) { check() }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    val response = result ?: return
    val message = when (response) {
        is UpdateResult.New -> str(R.string.update_notes)
        UpdateResult.Current -> str(R.string.no_newer, BuildConfig.VERSION_NAME)
        UpdateResult.Unlisted -> str(R.string.no_public_release)
        UpdateResult.Limited -> str(R.string.check_limited)
        UpdateResult.Failed -> str(R.string.check_failed)
    }
    val button = when (response) {
        is UpdateResult.New -> R.string.open_release
        UpdateResult.Failed -> R.string.retry
        else -> R.string.close
    }
    AlertDialog(onDismissRequest = { result = null },
        icon = { ActionMark(R.drawable.ic_update) },
        title = { Text(if (response is UpdateResult.New) str(R.string.update_available, response.version)
            else str(R.string.updates)) },
        text = { Text(message) },
        confirmButton = {
            Button(onClick = {
                result = null
                when (response) {
                    is UpdateResult.New -> open(AppLink.RELEASE)
                    UpdateResult.Failed -> check()
                    else -> Unit
                }
            }) { Text(str(button)) }
        },
        dismissButton = {
            if (button != R.string.close) TextButton(onClick = { result = null }) { Text(str(R.string.cancel)) }
        })
}
