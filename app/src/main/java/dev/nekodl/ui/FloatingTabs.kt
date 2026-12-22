package dev.nekodl

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
internal fun FloatingTabs(current: Tab, count: Int, select: (Tab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    // One interruptible spring. Direct jumps never activate the tab in between.
    val motion = animateOffsetAsState(when (current) {
        Tab.HOME -> Offset(1f, 0f)
        Tab.DOWNLOADS -> Offset.Zero
        Tab.SETTINGS -> Offset(0f, 1f)
    }, spring(dampingRatio = .84f, stiffness = 490f, visibilityThreshold = Offset(.001f, .001f)), label = "tab expansion")

    val density = LocalDensity.current
    val fontScale = density.fontScale
    val width = (296 + (fontScale - 1f).coerceIn(0f, 1f) * 86).dp
    Box(Modifier.fillMaxWidth().navigationBarsPadding()
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        .padding(horizontal = 14.dp, vertical = 14.dp), contentAlignment = Alignment.Center) {
        Surface(Modifier.widthIn(max = width).fillMaxWidth(), shape = CircleShape,
            color = colors.surfaceContainerHigh, shadowElevation = 10.dp,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .4f))) {
            BoxWithConstraints(Modifier.padding(6.dp)) {
                val total = constraints.maxWidth
                val minimum = minOf(with(density) { 48.dp.roundToPx() }, total / 3)
                val limit = total - 2 * minimum
                val measurer = rememberTextMeasurer()
                val names = Tab.entries.map { stringResource(it.label) }
                val style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                val labels = names.map {
                    measurer.measure(it, style, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = (limit - with(density) { 54.dp.roundToPx() }).coerceAtLeast(0)))
                }
                val expanded = (labels.maxOf { it.size.width } + with(density) { 64.dp.roundToPx() })
                    .coerceAtLeast(total / 3).coerceAtMost(limit).toFloat()
                val height = with(density) { maxOf(50.dp, labels.maxOf { it.size.height }.toDp() + 14.dp) }
                val frame by remember(total, expanded, motion) {
                    derivedStateOf { TabMotion(total.toFloat(), expanded, motion.value.x, motion.value.y) }
                }
                val icons = listOf(painterResource(R.drawable.nav_home),
                    painterResource(R.drawable.nav_downloads), painterResource(R.drawable.nav_settings))
                val sources = remember { List(3) { MutableInteractionSource() } }
                val scales = sources.map { source ->
                    val pressed by source.collectIsPressedAsState()
                    animateFloatAsState(if (pressed) .87f else 1f, spring(.72f, 900f, .001f), label = "press")
                }
                val badge = if (count > 0) measurer.measure(count.toString(),
                    MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold,
                        fontSize = 10.sp, lineHeight = 12.sp)) else null
                val activity = if (count > 0) countLabel(R.plurals.nav_transfers, count) else null
                Layout(
                    modifier = Modifier.fillMaxWidth().height(height).selectableGroup().drawWithCache {
                        val pill = Path()
                        val normal = ColorFilter.tint(colors.onSurfaceVariant)
                        val selected = ColorFilter.tint(colors.onPrimary)
                        val rtl = layoutDirection == LayoutDirection.Rtl
                        fun physical(x: Float) = if (rtl) size.width - x else x
                        onDrawBehind {
                            val f = frame
                            val center = size.height / 2
                            val start = physical(if (rtl) f.right else f.left)
                            val end = physical(if (rtl) f.left else f.right)
                            pill.rewind()
                            pill.addRoundRect(RoundRect(start, 0f, end, size.height, CornerRadius(center)))
                            drawPath(pill, colors.primary)
                            for (i in icons.indices) {
                                val label = labels[i]
                                val anchor = f.iconCenter(i, label.size.width + 8.dp.toPx())
                                val labelStart = anchor + 20.dp.toPx()
                                val show = f.reveal(i, labelStart + label.size.width, 5.dp.toPx())
                                val x = physical(anchor)
                                val side = (23f + f.weight(i)).dp.toPx() * scales[i].value
                                val y = center - 2.dp.toPx() * (1 - f.weight(i)) * f.weight(i) * 4
                                // Wipe the foreground at the exact pill edge, even mid-icon.
                                translate(x - side / 2, y - side / 2) {
                                    with(icons[i]) { draw(Size(side, side), colorFilter = normal) }
                                }
                                clipPath(pill) {
                                    translate(x - side / 2, y - side / 2) {
                                        with(icons[i]) { draw(Size(side, side), colorFilter = selected) }
                                    }
                                    if (show > 0f) {
                                        val left = physical(labelStart)
                                        drawText(label, colors.onPrimary, Offset(
                                            if (rtl) left - label.size.width else left,
                                            center - label.size.height / 2f + (1f - show) * 3.dp.toPx()),
                                            alpha = show)
                                    }
                                }
                                if (i == Tab.DOWNLOADS.ordinal && badge != null) {
                                    val radius = maxOf(badge.size.height / 2f + 1.dp.toPx(),
                                        badge.size.width / 2f + 3.dp.toPx(), 8.dp.toPx())
                                    val at = Offset(x + (if (rtl) -10.dp.toPx() else 10.dp.toPx()),
                                        maxOf(radius, center - 12.dp.toPx()))
                                    drawCircle(colors.error, radius, at)
                                    drawText(badge, colors.onError,
                                        at - Offset(badge.size.width / 2f, badge.size.height / 2f))
                                }
                            }
                        }
                    },
                    content = {
                        Tab.entries.forEachIndexed { index, tab ->
                            Spacer(Modifier.clip(CircleShape).selectable(
                                selected = current == tab, role = Role.Tab,
                                interactionSource = sources[index], indication = LocalIndication.current,
                                onClick = { select(tab) }
                            ).semantics {
                                contentDescription = names[index]
                                if (tab == Tab.DOWNLOADS && activity != null) stateDescription = activity
                            })
                        }
                    }
                ) { items, bounds ->
                    // Only three empty touch targets resize. Text and vectors stay cached.
                    val f = frame
                    val targets = items.mapIndexed { i, item ->
                        item.measure(Constraints.fixed(f.edge(i + 1).roundToInt() - f.edge(i).roundToInt(),
                            bounds.maxHeight))
                    }
                    layout(bounds.maxWidth, bounds.maxHeight) {
                        targets.forEachIndexed { i, target -> target.placeRelative(f.edge(i).roundToInt(), 0) }
                    }
                }
            }
        }
    }
}
