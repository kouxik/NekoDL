package dev.nekodl

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

import kotlinx.coroutines.launch
import android.app.UiModeManager
import android.content.Intent
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.graphics.drawable.toDrawable
import androidx.activity.viewModels
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    private val model: DownloadModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val launching = savedInstanceState == null && intent.action != Intent.ACTION_SEND
        // The launch theme draws the same logo until Compose submits its first frame.
        if (Build.VERSION.SDK_INT >= 31) splashScreen.setOnExitAnimationListener { it.remove() }
        enableEdgeToEdge()
        if (savedInstanceState == null) receive(intent)
        setContent {
            val options by model.store.options.collectAsStateWithLifecycle()
            val dark = when (options.theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                else -> true
            }
            // Android draws the starting window before our activity exists. Persist both
            // the splash style and the package night override for the next launch.
            LaunchedEffect(options.theme) {
                if (Build.VERSION.SDK_INT >= 31) {
                    splashScreen.setSplashScreenTheme(when (options.theme) {
                        ThemeMode.SYSTEM -> R.style.AppTheme
                        ThemeMode.LIGHT -> R.style.LaunchLight
                        ThemeMode.DARK -> R.style.LaunchDark
                        ThemeMode.AMOLED -> R.style.LaunchBlack
                    })
                    getSystemService(UiModeManager::class.java).setApplicationNightMode(when (options.theme) {
                        ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                        ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
                        ThemeMode.DARK, ThemeMode.AMOLED -> UiModeManager.MODE_NIGHT_YES
                    })
                }
            }
            LaunchedEffect(dark) {
                val style = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT) { dark }
                enableEdgeToEdge(style, style)
            }
            val palette = remember(dark, options.dynamic, LocalConfiguration.current) {
                when {
                    Build.VERSION.SDK_INT >= 31 && options.dynamic ->
                        if (dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
                    dark -> darkColorScheme(
                        primary = Color(0xff91e6cf), onPrimary = Color(0xff00382e),
                        secondaryContainer = Color(0xff23483f), onSecondaryContainer = Color(0xffbaf3de),
                        surface = Color(0xff101717), background = Color(0xff101717),
                        surfaceContainer = Color(0xff1b2625), surfaceContainerLow = Color(0xff172120),
                        surfaceContainerHigh = Color(0xff24312f), surfaceVariant = Color(0xff293b38),
                        onSurfaceVariant = Color(0xffbdceca), outline = Color(0xff819490))
                    else -> lightColorScheme(
                        primary = Color(0xff006956), onPrimary = Color.White,
                        secondaryContainer = Color(0xffbaf1dd), onSecondaryContainer = Color(0xff053c33),
                        surface = Color(0xfff6faf8), background = Color(0xfff6faf8),
                        surfaceContainer = Color(0xffe9f2ed), surfaceContainerLow = Color.White,
                        surfaceContainerHigh = Color(0xffe1eee8), surfaceVariant = Color(0xffe2eee8),
                        onSurface = Color(0xff152528), onBackground = Color(0xff152528),
                        onSurfaceVariant = Color(0xff475b57), outline = Color(0xff6f817b))
                }
            }
            val scheme = if (options.theme == ThemeMode.AMOLED) palette.copy(
                surface = Color.Black, background = Color.Black, surfaceContainerLow = Color(0xff101010),
                surfaceContainer = Color(0xff161616), surfaceContainerHigh = Color(0xff1c1c1c)) else palette
            LaunchedEffect(scheme.background) {
                window.setBackgroundDrawable(scheme.background.toArgb().toDrawable())
            }
            val type = remember { Typography() }
            MaterialTheme(colorScheme = scheme, typography = type.copy(
                headlineLarge = type.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-1).sp),
                titleLarge = type.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                titleMedium = type.titleMedium.copy(fontWeight = FontWeight.SemiBold))) {
                // Cover implicit Compose gestures as well as the app's explicit feedback calls.
                val deviceFeedback = remember { TouchFeedback(window.decorView) }
                CompositionLocalProvider(LocalHapticFeedback provides
                    if (options.haptics) deviceFeedback else SilentFeedback) {
                    Box(Modifier.fillMaxSize()) {
                        Shell(model, options)
                        if (launching) LogoIntro()
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent) {
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.let(model::receive)
        }
    }
}

private object SilentFeedback : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

@Composable
fun feedback(): () -> Unit {
    val haptic = LocalHapticFeedback.current
    return { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
}

@Composable
private fun Shell(vm: DownloadModel, settings: Options) {
    val rows by vm.store.rows.collectAsStateWithLifecycle()
    val network by vm.store.online.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val context = LocalContext.current
    val vibrate = feedback()
    LaunchedEffect(vm) {
        vm.events.collect { snack.showSnackbar(context.getString(it), duration = SnackbarDuration.Short) }
    }
    val focus = LocalFocusManager.current
    val screens = rememberSaveableStateHolder()
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val threshold = with(density) { 60.dp.toPx() }
    val fling = with(density) { 650.dp.toPx() }
    val drag = remember { mutableFloatStateOf(0f) }
    val release = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var startedAt by remember { mutableStateOf(vm.tab) }

    // Commit navigation on input only. Animation completions never change the selected tab.
    fun navigate(to: Tab) {
        drag.floatValue = 0f
        if (vm.tab == to) return
        focus.clearFocus()
        vibrate()
        vm.tab = to
    }
    val gesture = rememberDraggableState { delta -> drag.floatValue += delta }
    BackHandler(vm.tab != Tab.HOME) { navigate(Tab.HOME) }
    Scaffold(
        modifier = Modifier.imePadding(),
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            FloatingTabs(vm.tab, rows.count { it.state == State.ACTIVE || it.state == State.QUEUED },
                ::navigate)
        }
    ) { padding ->
        val clearance = padding.calculateBottomPadding()
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = 20.dp).widthIn(max = 720.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 66.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.neko), null, Modifier.size(38.dp))
                Spacer(Modifier.width(10.dp))
                Text(str(R.string.app_name), style = MaterialTheme.typography.titleLarge,
                    fontFamily = FontFamily.SansSerif)
                Spacer(Modifier.weight(1f))
                if (vm.tab == Tab.HOME) {
                    val compact = LocalWindowInfo.current.containerSize.width < with(density) { 350.dp.roundToPx() } || density.fontScale > 1.2f
                    val active = rows.count { it.state == State.ACTIVE }
                    if (active > 0 && !compact) {
                        TextButton(onClick = { navigate(Tab.DOWNLOADS) }) {
                            Text(countLabel(R.plurals.running_count, active))
                        }
                    }
                    SupportButton(vm, compact || active > 0)
                }
            }
            if (network == Network.OFFLINE || settings.wifi && network != Network.WIFI) {
                Text(str(if (network == Network.OFFLINE) R.string.offline else R.string.wait_wifi),
                    Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.primary)
            }
            Box(Modifier.weight(1f).fillMaxWidth()
                .draggable(gesture, Orientation.Horizontal, reverseDirection = rtl,
                    onDragStarted = {
                        startedAt = vm.tab
                        release.snapTo(0f)
                        drag.floatValue = 0f
                    },
                    onDragStopped = { velocity ->
                        val direction = swipeStep(drag.floatValue, velocity, threshold, fling)
                        release.snapTo(drag.floatValue)
                        drag.floatValue = 0f
                        scope.launch { release.animateTo(0f, tween(120)) }
                        if (startedAt == vm.tab && direction != 0) {
                            Tab.entries.getOrNull(vm.tab.ordinal + direction)?.let { navigate(it) }
                        }
                    })) {
                // A short fade-through keeps text and fields intact, even on two-tab jumps.
                AnimatedContent(targetState = vm.tab, modifier = Modifier.fillMaxSize().graphicsLayer {
                    // Drag updates touch only this layer. Animate once, when the finger lifts.
                    val pull = ((drag.floatValue + release.value) / threshold).coerceIn(-1f, 1f)
                    translationX = pull * (if (rtl) -8.dp.toPx() else 8.dp.toPx())
                },
                    transitionSpec = {
                        (fadeIn(tween(155, delayMillis = 55)) +
                            scaleIn(tween(185, easing = FastOutSlowInEasing), initialScale = .986f))
                            .togetherWith(fadeOut(tween(100)))
                            .using(null)
                    }, label = "screen") { tab ->
                    screens.SaveableStateProvider(tab.name) {
                        when (tab) {
                            Tab.HOME -> Home(vm, settings, clearance)
                            Tab.DOWNLOADS -> Downloads(vm, rows, clearance)
                            Tab.SETTINGS -> Settings(vm, settings, clearance)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LogoIntro() {
    var visible by remember { mutableStateOf(true) }
    if (!visible) return
    val motion = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        // Keep the intro on the Compose frame clock, including the user's animation scale.
        withFrameNanos { }
        motion.animateTo(1f, tween(780, easing = LinearEasing))
        visible = false
    }
    fun phase(start: Float, end: Float) =
        FastOutSlowInEasing.transform(((motion.value - start) / (end - start)).coerceIn(0f, 1f))
    Box(Modifier.fillMaxSize().graphicsLayer {
        alpha = 1f - phase(.68f, 1f)
    }.background(MaterialTheme.colorScheme.background)
        .pointerInput(Unit) { detectTapGestures { visible = false } },
        contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.neko), null, Modifier.size(104.dp).graphicsLayer {
            scaleX = 1f + .055f * phase(0f, .32f) - .055f * phase(.32f, .58f)
            scaleY = scaleX
            translationY = -24.dp.toPx() * phase(.06f, .52f)
        })
        Text(str(R.string.app_name), Modifier.graphicsLayer {
            alpha = phase(.13f, .49f)
            translationY = (62.dp.toPx() - 8.dp.toPx() * alpha)
        }, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.headlineLarge)
    }
}
