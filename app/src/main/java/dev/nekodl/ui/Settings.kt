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

import android.os.Build
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role

@Composable fun Settings(vm: DownloadModel, options: Options, clearance: androidx.compose.ui.unit.Dp) {
    val update = vm.store::change
    var clear by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    val rows by vm.store.rows.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = clearance + 18.dp)) {
        Title(R.string.settings)
        Group(R.string.appearance) {
            ThemeStrip(options.theme) { update(options.copy(theme = it)) }
            if (Build.VERSION.SDK_INT >= 31) {
                InsetLine()
                Toggle(R.string.dynamic, R.string.dynamic_detail, options.dynamic) { update(options.copy(dynamic = it)) }
            }
        }
        Group(R.string.downloads) {
            Choice(R.string.default_quality, Quality.entries.map { str(it.label) }, options.quality.ordinal) {
                vm.choose(Quality.entries[it])
            }
            InsetLine()
            Choice(R.string.parallel, listOf("1", "2", "3"), options.parallel - 1) {
                update(options.copy(parallel = it + 1))
            }
            InsetLine()
            Toggle(R.string.wifi, R.string.wifi_detail, options.wifi) { update(options.copy(wifi = it)) }
        }
        Group(R.string.location) {
            Choice(R.string.location, listOf(str(R.string.library), str(R.string.downloads_folder)),
                if (options.downloads) 1 else 0) { update(options.copy(downloads = it == 1)) }
            InsetLine()
            Setting(R.string.subfolder, options.folder) { edit = true }
            InsetLine()
            Choice(R.string.template, listOf(str(R.string.title_only), str(R.string.with_author),
                str(R.string.with_date)), options.template.ordinal) { update(options.copy(template = Template.entries[it])) }
            if (!options.downloads) Hint(str(R.string.storage_hint), Modifier.padding(horizontal = 18.dp, vertical = 12.dp))
        }
        Group(R.string.interaction) {
            val view = androidx.compose.ui.platform.LocalView.current
            val sample = remember(view) { TouchFeedback(view) }
            Toggle(R.string.haptics, R.string.haptics_detail, options.haptics) { enabled ->
                update(options.copy(haptics = enabled))
                if (enabled) sample.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
            }
            if (options.haptics) {
                val test = feedback()
                TextButton(onClick = test, modifier = Modifier.padding(start = 54.dp)) {
                    Text(str(R.string.test_haptics))
                }
            }
        }
        Group(R.string.privacy) {
            Toggle(R.string.clipboard, R.string.clipboard_detail, options.clipboard) { update(options.copy(clipboard = it)) }
            InsetLine()
            TextButton(onClick = { clear = true }, enabled = rows.any { it.state == State.DONE },
                colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = 56.dp)) {
                Icon(painterResource(R.drawable.ic_trash), null)
                Spacer(Modifier.width(14.dp))
                Text(str(R.string.clear_history), Modifier.weight(1f))
            }
        }
        UpdateSettings(vm)
        val open = linkOpener(vm)
        Group(R.string.developer) {
            Setting(R.string.profile, str(R.string.author_handle), external = true) { open(AppLink.PROFILE) }
            InsetLine()
            Setting(R.string.repository, str(R.string.repo_name), external = true) { open(AppLink.REPOSITORY) }
        }
        Row(Modifier.padding(vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_shield), null, Modifier.size(18.dp), tint = colors.primary)
            Spacer(Modifier.width(8.dp))
            Hint(str(R.string.private_note))
        }
    }
    if (clear) Confirm(R.string.clear_history, R.string.confirm_history, { clear = false }) {
        vm.clearHistory()
        clear = false
    }
    if (edit) {
        var text by rememberSaveable { mutableStateOf(options.folder) }
        val folder = safeName(text, maxBytes = 60)
        AlertDialog(onDismissRequest = { edit = false }, shape = RoundedCornerShape(28.dp),
            containerColor = colors.surfaceContainerHigh,
            icon = { ActionMark(R.drawable.ic_folder) },
            title = { Text(str(R.string.subfolder), style = MaterialTheme.typography.titleLarge) },
            text = { OutlinedTextField(text, { text = it.take(120) }, singleLine = true,
                shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
                supportingText = { Text(str(R.string.folder_preview, folder)) }) },
            confirmButton = { Button(enabled = text.isNotBlank(), onClick = {
                update(options.copy(folder = folder)); edit = false
            }) { Text(str(R.string.save)) } },
            dismissButton = { TextButton(onClick = { edit = false }) { Text(str(R.string.cancel)) } })
    }
}

@Composable private fun ThemeStrip(selected: ThemeMode, choose: (ThemeMode) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val buzz = feedback()
    val compact = LocalDensity.current.fontScale > 1.15f
    Column(Modifier.padding(14.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(str(R.string.theme), style = MaterialTheme.typography.titleMedium)
        ThemeMode.entries.chunked(if (compact) 2 else 4).forEach { group ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                group.forEach { mode ->
                    val label = when (mode) {
                        ThemeMode.SYSTEM -> R.string.system_short
                        ThemeMode.LIGHT -> R.string.light
                        ThemeMode.DARK -> R.string.dark
                        ThemeMode.AMOLED -> R.string.amoled
                    }
                    val active = selected == mode
                    val stroke by animateColorAsState(if (active) colors.primary else colors.outlineVariant,
                        tween(180), label = "preview border")
                    val paper = if (mode == ThemeMode.LIGHT) Color(0xFFF8FAFE)
                        else if (mode == ThemeMode.AMOLED) Color.Black else Color(0xFF242732)
                    val shape = RoundedCornerShape(15.dp)
                    Column(Modifier.weight(1f).clip(shape).selectable(active, role = Role.RadioButton) {
                        if (!active) { buzz(); choose(mode) }
                    }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().height(76.dp).clip(shape).background(paper)
                            .border(if (active) 2.dp else 1.dp, stroke, shape)) {
                            if (mode == ThemeMode.SYSTEM)
                                Box(Modifier.fillMaxHeight().fillMaxWidth(.5f).background(Color(0xFFF8FAFE)))
                            val ink = if (mode == ThemeMode.LIGHT || mode == ThemeMode.SYSTEM)
                                Color(0xFF565D71) else Color(0xFFCED7E7)
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(Modifier.size(10.dp).background(ink, CircleShape))
                                Box(Modifier.fillMaxWidth(.68f).height(4.dp).background(ink.copy(alpha = .64f), CircleShape))
                                Box(Modifier.fillMaxWidth().height(4.dp).background(ink.copy(alpha = .32f), CircleShape))
                            }
                            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 9.dp)
                                .fillMaxWidth(.65f).height(9.dp).background(colors.primary, CircleShape))
                            androidx.compose.animation.AnimatedVisibility(visible = active,
                                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp),
                                enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                                Icon(Icons.Outlined.Check, null, Modifier.size(20.dp)
                                    .background(colors.primary, CircleShape).padding(3.dp), tint = colors.onPrimary)
                            }
                        }
                        Text(str(label), style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(top = 8.dp), color = if (active) colors.primary else colors.onSurface)
                    }
                }
            }
        }
        if (selected == ThemeMode.SYSTEM) Hint(str(R.string.system))
    }
}

@Composable private fun InsetLine() {
    HorizontalDivider(Modifier.padding(start = 60.dp, end = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
}

@Composable private fun Choice(label: Int, values: List<String>, current: Int, choose: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val buzz = feedback()
    Setting(label, values[current]) { expanded = true }
    if (expanded) OptionSheet({ expanded = false }) { dismiss ->
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Row(Modifier.padding(start = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                ActionMark(iconFor(label))
                Spacer(Modifier.width(12.dp))
                Text(str(label), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = dismiss) { Icon(Icons.Outlined.Close, str(R.string.close)) }
            }
            Column(Modifier.selectableGroup()) {
                values.forEachIndexed { index, value ->
                    val active = current == index
                    val colors = MaterialTheme.colorScheme
                    val tone by animateColorAsState(if (active) colors.secondaryContainer else Color.Transparent,
                        tween(160), label = "option")
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(tone)
                        .selectable(active, role = Role.RadioButton) { buzz(); choose(index); dismiss() }
                        .heightIn(min = 54.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(value, Modifier.weight(1f), color = if (active) colors.onSecondaryContainer else colors.onSurface,
                            style = MaterialTheme.typography.bodyLarge)
                        if (active) Icon(Icons.Outlined.Check, null, tint = colors.onSecondaryContainer)
                    }
                }
            }
        }
    }
}

private fun iconFor(id: Int) = when (id) {
    R.string.profile -> R.drawable.ic_developer
    R.string.repository -> R.drawable.ic_repo
    R.string.check_updates -> R.drawable.ic_update
    R.string.default_quality -> R.drawable.video
    R.string.parallel -> R.drawable.ic_queue
    R.string.template -> R.drawable.ic_rename
    R.string.dynamic -> R.drawable.ic_theme
    R.string.wifi -> R.drawable.ic_wifi
    R.string.clipboard -> R.drawable.paste
    R.string.haptics -> R.drawable.ic_vibrate
    else -> R.drawable.ic_folder
}

@Composable internal fun Setting(
    label: Int, detail: String, external: Boolean = false, enabled: Boolean = true, click: () -> Unit
) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = click).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ActionMark(iconFor(label))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(str(label), style = MaterialTheme.typography.titleMedium)
            Hint(detail)
        }
        Icon(painterResource(if (external) R.drawable.ic_external else R.drawable.ic_arrow), null,
            Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable private fun Toggle(title: Int, detail: Int, on: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = change)
        .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        ActionMark(iconFor(title))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(str(title), style = MaterialTheme.typography.titleMedium)
            Hint(str(detail))
        }
        Switch(on, onCheckedChange = null)
    }
}

@Composable fun Confirm(title: Int, message: Int, close: () -> Unit, accept: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(onDismissRequest = close, shape = RoundedCornerShape(28.dp),
        containerColor = colors.surfaceContainerHigh, icon = { ActionMark(R.drawable.ic_trash, true) },
        title = { Text(str(title), style = MaterialTheme.typography.titleLarge) },
        text = { Text(str(message), style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            Button(onClick = accept, colors = ButtonDefaults.buttonColors(
                containerColor = colors.error, contentColor = colors.onError)) { Text(str(title)) }
        }, dismissButton = { TextButton(onClick = close) { Text(str(R.string.cancel)) } })
}
