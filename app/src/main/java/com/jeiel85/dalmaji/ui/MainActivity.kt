package com.jeiel85.dalmaji.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.dalmaji.core.Event
import com.jeiel85.dalmaji.core.Night
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        val sp = getSharedPreferences("play", Context.MODE_PRIVATE)
        SystemBarStyle.dark(0).let { enableEdgeToEdge(it, it) }
        setContent {
            var number by remember { mutableIntStateOf(sp.getInt("night", 1)) }
            var on by remember { mutableStateOf(sp.getBoolean("sound", true)) }
            // Full moons seen over all nights.
            var seen by remember { mutableIntStateOf(sp.getInt("seen", 0)) }
            val night = remember(number) { Night(number, sp.getString("save", "").orEmpty()) }
            sound.on = on
            MaterialTheme(darkColorScheme(primary = INK, surface = SKY, onSurface = INK)) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(SKY, DUSK)))) {
                    key(number) {
                        Play(night, seen, sound, on, { on = !on; sp.edit { putBoolean("sound", on) } }, { if (night.number == number) sp.edit { putString("save", it) } }, { seen++; sp.edit { putInt("seen", seen) } }) {
                            sp.edit { putInt("night", number + 1); putString("save", "") }; number++
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

/** A ring where two moons met, a glow where a full moon rose. */
private class Spark(val x: Float, val y: Float, val tier: Int, val full: Boolean, var age: Float = 0f)
/** A moon the cloud is taking along. */
private class Ghost(var x: Float, val y: Float, val tier: Int, var age: Float = 0f)
private class Star(var at: Offset, var speed: Offset, var life: Float, val size: Float)

@Composable
private fun Play(night: Night, seen: Int, sound: Sound, soundOn: Boolean, setSound: () -> Unit, save: (String) -> Unit, saw: () -> Unit, next: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    var version by remember { mutableIntStateOf(0) }
    var time by remember { mutableFloatStateOf(0f) }
    // Where the next moon hangs, from wall to wall, and whether a finger is moving it.
    var aim by remember { mutableFloatStateOf(.5f) }
    var held by remember { mutableStateOf(false) }
    // A moon asked for while the one before had not yet got away: it is let go as soon as it may.
    var queued by remember { mutableStateOf(false) }
    var wanted by remember { mutableFloatStateOf(.5f) }
    // A whole night is too much to lose to a slip of the finger: the first tap on the button asks, the second starts anew.
    var asking by remember { mutableStateOf(false) }
    LaunchedEffect(asking) { if (asking) { delay(3000); asking = false } }
    // What has just happened, said below the jar for a while.
    var word by remember { mutableStateOf("") }
    LaunchedEffect(word) { if (word.isNotEmpty()) { delay(4000); word = "" } }
    var cloud by remember { mutableFloatStateOf(1f) }
    val sparks = remember { ArrayList<Spark>() }
    val ghosts = remember { ArrayList<Ghost>() }
    val stars = remember { ArrayList<Star>() }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val px = LocalDensity.current.density
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val bar = 60 * px
        val jar = remember(w, h) { Jar(Rect(18 * px, bar + 10 * px, w - 18 * px, h - bar - 10 * px)) }

        /** Lets the next moon go at [x], or as soon as the one before is out of its way. */
        fun let(x: Float) {
            if (!held) aim = x
            if (night.drop(x)) { queued = false; version++; save(night.save); sound.tok(.1f) } else { queued = true; wanted = x }
        }

        LaunchedEffect(w, h) {
            var last = 0L; var owed = 0f; var moving = false; var unsaved = 0f
            while (true) withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.05f); last = t; time += dt
                owed += dt; var changed = false
                while (owed >= Night.STEP) {
                    owed -= Night.STEP
                    val best = night.best
                    for (e in night.step()) {
                        changed = true
                        when (e.kind) {
                            Event.MET -> { sparks += Spark(e.x, e.y, e.tier, false); sound.place(e.tier); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); if (e.tier > best) word = "${NAMES[e.tier]}이 됐어요" }
                            Event.FULL -> { sparks += Spark(e.x, e.y, e.tier, true); sound.bowl(); haptic.performHapticFeedback(HapticFeedbackType.LongPress); word = "보름달이 떴어요"; saw() }
                            Event.BURST -> {
                                sound.bowl(); word = "보름달 둘이 별이 됐어요"
                                repeat(22) { k -> val a = k * 6.283f / 22 + Random.nextFloat() * .3f; val v = (.25f + Random.nextFloat() * .5f) * jar.wide
                                    stars += Star(jar.at(e.x, e.y), Offset(kotlin.math.cos(a) * v, kotlin.math.sin(a) * v - .3f * jar.wide), 1f, (2f + Random.nextFloat() * 2.5f) * px) }
                            }
                            else -> { if (cloud >= 1f) { cloud = 0f; sound.tok(.2f); word = "구름이 윗달을 데려갔어요" }; ghosts += Ghost(e.x, e.y, e.tier) }
                        }
                    }
                }
                if (queued && night.ready) let(wanted)
                // The night is kept whenever something has happened, when all has come to rest, and now and then while moons still roll.
                val still = night.still; unsaved += dt
                if (changed || moving && still || !still && unsaved > 2f) { version++; save(night.save); unsaved = 0f }
                moving = !still
                if (cloud < 1f) cloud = (cloud + dt / 2.2f).coerceAtMost(1f)
                sparks.removeAll { it.age += dt / (if (it.full) 1.4f else .45f); it.age >= 1f }
                ghosts.removeAll { it.age += dt / 1.6f; it.x += dt * .5f; it.age >= 1f }
                stars.removeAll { s -> s.at += s.speed * dt; s.speed = Offset(s.speed.x * .98f, s.speed.y + .2f * jar.wide * dt); s.life -= dt * .7f; s.life <= 0f }
            }
        }

        val told = if (version >= 0) "보름달 ${night.full}개, 병에 달 ${night.moons.size}개" else ""
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = told }.pointerInput(w, h) {
            awaitEachGesture {
                val down = awaitFirstDown()
                // The jar is aimed at from anywhere between the two bars.
                if (down.position.y < bar || down.position.y > h - bar) return@awaitEachGesture
                down.consume(); asking = false; held = true; aim = jar.across(down.position)
                var lifted = false
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    // A touch that the system takes away comes as a lift already used up: no moon falls for that.
                    val taken = !change.pressed && change.isConsumed
                    change.consume()
                    if (!taken) aim = jar.across(change.position)
                    if (!change.pressed) { lifted = !taken; break }
                }
                held = false
                if (lifted) let(aim)
            }
        }) {
            time; version
            stars(time)
            glass(jar)
            val s = jar.wide
            for (m in night.moons) moon(m.tier, jar.at(m.x, m.y), m.r * s, -25f + Math.toDegrees(m.turn.toDouble()).toFloat())
            // The moon that falls next hangs over the jar where the finger wants it; a thin line shows where it will fall.
            val r = Night.RADIUS[night.next]; val x = aim.coerceIn(r, 1f - r); val hang = jar.at(x, r)
            if (held) drawLine(Color.White.copy(alpha = .18f), hang, Offset(hang.x, jar.inside.bottom), s * .006f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(s * .02f, s * .025f)))
            moon(night.next, hang + Offset(0f, sin(time * 2.2f) * s * .006f), r * s, -25f, if (night.ready && !queued) 1f else .25f)
            for (p in sparks) {
                val at = jar.at(p.x, p.y); val rr = Night.RADIUS[p.tier] * s
                if (p.full) drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE9A8).copy(alpha = .5f * (1 - p.age)), Color.Transparent), at, rr * (1.2f + 2.4f * p.age)), rr * (1.2f + 2.4f * p.age), at)
                else drawCircle(Color.White.copy(alpha = .6f * (1 - p.age)), rr * (1f + .5f * p.age), at, style = Stroke(s * .008f))
            }
            for (g in ghosts) moon(g.tier, jar.at(g.x, g.y), Night.RADIUS[g.tier] * s, -25f, (1 - g.age) * .7f)
            cloud(jar, cloud)
            for (st in stars) { drawCircle(Color(0xFFFFE9A8).copy(alpha = .3f * st.life.coerceIn(0f, 1f)), st.size * 2.6f, st.at); drawCircle(Color(0xFFFFF6DC).copy(alpha = st.life.coerceIn(0f, 1f)), st.size, st.at) }
        }
        // The jar as a screen reader meets it: what lies in it and what comes next, and three places to let a moon go.
        val telling = if (version >= 0) "달을 떨어뜨리는 병, 다음 달은 ${NAMES[night.next]}" else ""
        Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(jar.inside.left.roundToInt(), jar.inside.top.roundToInt()) }
            .size((jar.inside.width / px).dp, (jar.inside.height / px).dp).semantics {
                contentDescription = telling
                onClick("가운데에 떨어뜨리기") { let(.5f); true }
                customActions = listOf(CustomAccessibilityAction("왼쪽에 떨어뜨리기") { let(.2f); true }, CustomAccessibilityAction("오른쪽에 떨어뜨리기") { let(.8f); true })
            })
        Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("달맞이", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = INK)
            Text(if (version >= 0) "보름달 ${night.full}개 · ${night.number}번째 밤" else "", Modifier.weight(1f).padding(start = 10.dp), color = INK, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Tool(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", INK, setSound)
            Tool(Icons.Outlined.Refresh, "새 밤 시작하기", INK) { if (asking) { asking = false; next() } else asking = true }
        }
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(60.dp).padding(start = 20.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (asking) "한 번 더 누르면 병을 비우고 새 밤을 시작해요"
                else if (word.isNotEmpty()) word
                else if (version >= 0 && night.dropped < 4) "병을 누르면 달이 떨어져요. 같은 달끼리 만나면 더 차올라요"
                else if (seen > 0) "지금까지 본 보름달 ${seen}개" else "",
                Modifier.weight(1f), color = INK, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            // The moon that comes after the one that hangs over the jar.
            Text("다음", Modifier.padding(start = 8.dp, end = 6.dp), color = INK.copy(alpha = .7f), fontSize = 12.sp)
            Canvas(Modifier.size(40.dp)) { version; moon(night.after, center, size.minDimension * (.2f + .07f * night.after), -25f) }
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, name: String, ink: Color, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, name, tint = ink) }
