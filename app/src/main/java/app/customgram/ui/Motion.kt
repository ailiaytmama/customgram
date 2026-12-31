package app.customgram.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.abs

private val pace get() = Style.cfg.value.tempo.let { it * it }
fun <T> soft() = spring<T>(dampingRatio = .86f, stiffness = 420f * pace)
fun <T> bouncy() = spring<T>(dampingRatio = (.93f - .76f * Style.cfg.value.bounce).coerceIn(.2f, 1f), stiffness = 520f * pace)
fun <T> slide() = spring<T>(dampingRatio = 1f, stiffness = 480f * pace)

/** Press sinks under the finger and springs back. */
fun Modifier.tap(label: String? = null, long: (() -> Unit)? = null, depth: Float = .94f, enabled: Boolean = true, onClick: () -> Unit) = composed {
    val src = remember { MutableInteractionSource() }; val down by src.collectIsPressedAsState(); val k by animateFloatAsState(if (down) depth else 1f, if (down) spring(stiffness = 1400f) else bouncy(), label = "press"); val h = LocalHapticFeedback.current
    graphicsLayer { scaleX = k; scaleY = k }.combinedClickable(src, null, enabled, label, Role.Button, onLongClick = long?.let { { h.performHapticFeedback(HapticFeedbackType.LongPress); it() } }, onClick = onClick)
}

/** Horizontal drag in one direction only ([dir] 1 right, -1 left), so that several can live on top of each other and of a vertical list. */
fun Modifier.hDrag(dir: Int, key: Any? = Unit, enabled: () -> Boolean = { true }, onStart: () -> Unit = {}, onEnd: (Float) -> Unit, onDrag: (Float) -> Unit) = composed {
    val slop = LocalViewConfiguration.current.touchSlop; val start by rememberUpdatedState(onStart); val end by rememberUpdatedState(onEnd); val move by rememberUpdatedState(onDrag); val can by rememberUpdatedState(enabled)
    pointerInput(key, dir) { awaitEachGesture {
        val d = awaitFirstDown(requireUnconsumed = false); if (!can() || NoteCam.busy) return@awaitEachGesture
        var x = 0f; var y = 0f; var on = false; val v = VelocityTracker(); v.addPointerInputChange(d)
        while (true) {
            val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == d.id } ?: break
            if (!on && (c.isConsumed || e.changes.size > 1)) return@awaitEachGesture
            v.addPointerInputChange(c); val q = c.positionChangeIgnoreConsumed(); x += q.x; y += q.y
            if (c.changedToUpIgnoreConsumed()) { if (on) { c.consume(); end(v.calculateVelocity().x) }; return@awaitEachGesture }
            if (!on) { if (abs(y) > slop && abs(y) > abs(x)) return@awaitEachGesture; if (x * dir > slop * 1.2f && abs(x) > abs(y) * 1.4f) { on = true; start(); c.consume() } else if (x * dir < -slop) return@awaitEachGesture }
            else { c.consume(); move(q.x) }
        }
        if (on) end(0f)
    } }
}

/** A screen that slides over the previous one and follows the finger back. */
@Composable fun SlidePage(entry: Nav.Entry, top: Boolean, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope(); val p = entry.p; val kind = Style.cfg.collectAsState().value.enter; var hand by remember { mutableStateOf(false) }
    LaunchedEffect(entry) { withFrameNanos {}; withFrameNanos {}; p.animateTo(1f, slide()) }
    PredictiveBackHandler(top && !entry.closing) { flow -> try { flow.collect { p.snapTo(1f - it.progress * .28f) }; Nav.close(entry) } catch (e: CancellationException) { scope.launch { p.animateTo(1f, soft()) }; throw e } }
    var w by remember { mutableIntStateOf(1) }
    Box(Modifier.fillMaxSize().onSizeChanged { w = maxOf(1, it.width) }.graphicsLayer { val x = p.value; if (hand) { translationX = size.width * (1f - x); shadowElevation = if (x < 1f) 24f else 0f } else when (kind) { Enter.Slide -> { translationX = size.width * (1f - x); shadowElevation = if (x < 1f) 24f else 0f }; Enter.Zoom -> { alpha = x.coerceIn(0f, 1f); scaleX = .86f + .14f * x; scaleY = scaleX }; Enter.Rise -> { translationY = size.height * (1f - x) }; Enter.Fade -> alpha = x.coerceIn(0f, 1f); Enter.Turn -> { transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, .5f); rotationY = -78f * (1f - x); alpha = (x * 2f).coerceIn(0f, 1f); cameraDistance = 18f * density } } }
        .hDrag(1, entry, { top && !entry.closing }, onStart = { hand = true }, onEnd = { v -> if (v > 900f || p.value < .62f && v > -300f) Nav.close(entry, v) else scope.launch { p.animateTo(1f, soft()); hand = false } }) { d -> scope.launch { p.snapTo((p.value - d / w).coerceIn(0f, 1f)) } }) { content() }
}
/** The screen underneath drifts and darkens while another one covers it. */
fun Modifier.under(cover: () -> Float) = graphicsLayer { translationX = -size.width * .24f * cover() }.drawWithContent { val c = cover(); if (c < 1f) { drawContent(); if (c > 0f) drawRect(Color.Black.copy(alpha = .45f * c)) } }
