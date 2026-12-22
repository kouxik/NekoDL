package dev.nekodl

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.DecimalFormat

private fun rate(value: Double) = DecimalFormat("0.##").format(value)

@Composable fun transferSize(format: Variant): String {
    val amount = size(format.bytes)
    return if (format.estimated && format.bytes > 0) str(R.string.estimate, amount) else amount
}

@Composable fun SourceStats(plan: Preview) {
    val info = plan.info ?: VideoInfo()
    val unknown = str(R.string.not_reported)
    val px = minOf(info.width, info.height)
    val dimensions = if (px > 0) str(R.string.dimensions, info.width, info.height) else ""
    val resolution = when {
        px >= 4320 -> str(R.string.resolution_k, 8)
        px >= 2160 -> str(R.string.resolution_k, 4)
        px == 1440 -> str(R.string.resolution_k, 2)
        px > 0 -> str(R.string.quality_px, px)
        info.height > 0 -> str(R.string.quality_px, info.height)
        else -> unknown
    }
    val rates = info.rates.ifEmpty { listOfNotNull(info.fps.takeIf { it > 0 }) }.joinToString(", ") { rate(it) }
    val fps = if (rates.isBlank()) unknown else str(R.string.fps, rates)
    val fpsLabel = if (plan.source.platform == null) R.string.fps_by_file else R.string.source_fps
    val range = info.range.ifEmpty { unknown }
    val both = if (info.bothRates) str(R.string.both_rates) else ""
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 260.dp || LocalDensity.current.fontScale > 1.23f) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat(R.string.source_resolution, resolution, detail = dimensions)
                Stat(fpsLabel, fps)
                Stat(R.string.source_range, range)
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat(R.string.source_resolution, resolution, Modifier.weight(1.15f), dimensions)
                Stat(fpsLabel, fps, modifier = Modifier.weight(1.15f).semantics {
                    if (both.isNotBlank()) stateDescription = both
                })
                Stat(R.string.source_range, range, modifier = Modifier.weight(.8f))
            }
        }
    }
}

@Composable private fun Stat(label: Int, value: String, modifier: Modifier = Modifier, detail: String = "") {
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(str(label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium)
        if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable private fun description(q: Quality, variant: Variant?, direct: Boolean): String {
    if (q.audio) return str(R.string.audio_hint)
    if (variant == null) return if (q == Quality.COMPATIBLE) str(R.string.compatible_hint) else ""
    if (direct) return transferSize(variant)
    return listOfNotNull(
        if (variant.height > 0) str(R.string.quality_px, variant.height) else null,
        if (variant.fps > 0) str(R.string.fps, rate(variant.fps)) else null,
        variant.range.ifBlank { null }, variant.codec.ifBlank { null },
        str(if (variant.webm) R.string.webm else R.string.mp4)
    ).joinToString(" · ")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun FormatPicker(plans: List<Preview>, quality: Quality, unavailable: Boolean, choose: (Quality) -> Unit) {
    val direct = plans.isNotEmpty() && plans.all { it.source.platform == null }
    val colors = MaterialTheme.colorScheme
    val audio = quality.audio
    val original = direct && !audio
    val source = plans.singleOrNull()
    val variant = source?.variant(quality)
    var open by remember { mutableStateOf(false) }
    var lastVideo by remember { mutableStateOf(Quality.BEST) }
    var lastAudio by remember { mutableStateOf(Quality.M4A) }
    LaunchedEffect(quality) { if (audio) lastAudio = quality else lastVideo = quality }
    val heading = if (audio) R.string.format_audio else R.string.format_video
    Group(R.string.quality) {
        Column(Modifier.fillMaxWidth().animateContentSize().padding(12.dp)) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.surfaceContainerHigh)
                .selectableGroup().padding(4.dp)) {
                for (sound in listOf(false, true)) {
                    val selected = audio == sound
                    val bg by animateColorAsState(if (selected) colors.primary else colors.surfaceContainerHigh,
                        label = "mode")
                    val fg = if (selected) colors.onPrimary else colors.onSurfaceVariant
                    Row(Modifier.weight(1f).clip(RoundedCornerShape(13.dp)).background(bg)
                        .selectable(selected, role = Role.Tab) { choose(if (sound) lastAudio else lastVideo) }
                        .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center) {
                        Icon(painterResource(if (sound) R.drawable.music else R.drawable.video), null,
                            Modifier.size(20.dp), tint = fg)
                        Spacer(Modifier.width(8.dp))
                        Text(str(if (sound) R.string.audio else R.string.video), style = MaterialTheme.typography.labelLarge,
                            color = fg)
                    }
                }
            }
            val details = description(quality, variant, direct)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(14.dp))
                .clickable(enabled = !original, onClickLabel = str(R.string.choose_quality)) { open = true }
                .heightIn(min = 64.dp).padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(str(if (original) R.string.original else quality.label), style = MaterialTheme.typography.titleMedium)
                    if (details.isNotBlank()) Hint(details)
                }
                if (!original) Icon(Icons.Outlined.ArrowDropDown, str(R.string.choose_quality), tint = colors.primary)
            }
            if (unavailable) Text(str(R.string.quality_error), color = colors.error)
            if (!audio && variant != null && (variant.decoder == Decoder.UNAVAILABLE ||
                variant.decoder == Decoder.SOFTWARE && variant.height >= 1440)) {
                Text(str(R.string.codec_risk), color = colors.error, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
            }
        }
    }
    if (open && !original) OptionSheet({ open = false }) { dismiss ->
        val choices = if (audio) listOf(Quality.M4A, Quality.MP3) else listOf(Quality.BEST,
            Quality.COMPATIBLE, Quality.UHD, Quality.QHD, Quality.FULL, Quality.HD, Quality.SD)
        Column(Modifier.fillMaxWidth().selectableGroup().verticalScroll(rememberScrollState())
            .navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(str(heading), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 24.dp, bottom = 14.dp))
            choices.forEach { q ->
                val enabled = plans.none { it.variants.isNotEmpty() && it.variant(q) == null }
                val chosen = quality == q
                val profile = source?.variant(q)
                val line = when {
                    !enabled -> str(R.string.unavailable_format)
                    q == Quality.COMPATIBLE -> str(R.string.compatible_hint)
                    q.audio -> ""
                    else -> description(q, profile, direct)
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(16.dp))
                    .background(if (chosen) colors.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                    .selectable(chosen, enabled = enabled, role = Role.RadioButton) { choose(q); dismiss() }
                    .heightIn(min = 60.dp).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(str(q.label), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                            color = if (enabled) colors.onSurface else colors.onSurfaceVariant.copy(alpha = .72f))
                        if (line.isNotBlank()) Text(line, style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                    }
                    if (enabled && profile != null && profile.bytes > 0)
                        Text(transferSize(profile), style = MaterialTheme.typography.labelLarge)
                    if (chosen) Icon(Icons.Outlined.Check, null, Modifier.padding(start = 8.dp), tint = colors.primary)
                }
            }
        }
    }
}
