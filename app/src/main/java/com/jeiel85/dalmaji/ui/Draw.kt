package com.jeiel85.dalmaji.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.jeiel85.dalmaji.core.Night
import kotlin.math.sin

val SKY = Color(0xFF0E1828)
val DUSK = Color(0xFF1C2B4A)
val INK = Color(0xFFE6EDF7)
/** What a moon of each tier is called, from the thinnest to the full moon. */
val NAMES = listOf("실달", "초승달", "눈썹달", "조각달", "반달", "볼록달", "배부른 달", "열나흘달", "보름달")

/** Where the jar stands in [area]: the same for the screen and the touches. One width of the jar is [wide] pixels. */
class Jar(area: Rect) {
    /** A split screen can leave no room at all; the jar is then small, never of no size. */
    val wide = minOf(area.width, area.height / Night.TALL).coerceAtLeast(8f)
    val left = area.center.x - wide / 2
    val top = area.center.y - wide * Night.TALL / 2
    val inside = Rect(left, top, left + wide, top + wide * Night.TALL)
    fun at(x: Float, y: Float) = Offset(left + x * wide, top + y * wide)
    /** How far across the jar a touch is, from 0 at the left wall to 1 at the right. */
    fun across(p: Offset) = ((p.x - left) / wide).coerceIn(0f, 1f)
}

// The lit part of a moon of every tier, one high and with its light on the right: drawn by moving, turning and sizing these.
private val LIT = List(Night.TOP + 1) { tier ->
    val part = (tier + 1f) / (Night.TOP + 1); val bulge = kotlin.math.abs(1 - 2 * part)
    Path().apply {
        if (tier == Night.TOP) addOval(Rect(-1f, -1f, 1f, 1f))
        else { arcTo(Rect(-1f, -1f, 1f, 1f), -90f, 180f, true); arcTo(Rect(-bulge, -1f, bulge, 1f), 90f, if (part < .5f) -180f else 180f, false); close() }
    }
}
private val DARK = Color(0xFF2B3A5C)
private fun light(tier: Int) = lerp(Color(0xFFF2EEDC), Color(0xFFFFDB8E), tier / Night.TOP.toFloat())

/** A moon of [tier] around [at], [r] in radius and turned by [turn] degrees; the fuller it is, the more it glows. */
fun DrawScope.moon(tier: Int, at: Offset, r: Float, turn: Float, alpha: Float = 1f) {
    if (r <= 0f || alpha <= 0f) return
    val shine = light(tier)
    if (tier >= 4) drawCircle(Brush.radialGradient(listOf(shine.copy(alpha = .05f * (tier - 2) * alpha), Color.Transparent), at, r * 1.7f), r * 1.7f, at)
    drawCircle(DARK.copy(alpha = alpha), r, at)
    withTransform({ translate(at.x, at.y); rotate(turn, Offset.Zero); scale(r, r, Offset.Zero) }) {
        drawPath(LIT[tier], shine.copy(alpha = alpha))
        // The seas of the moon, where its light reaches them.
        if (tier >= 5) { drawCircle(Color(0xFFC9B27A).copy(alpha = .35f * alpha), .2f, Offset(.34f, -.3f)); drawCircle(Color(0xFFC9B27A).copy(alpha = .3f * alpha), .13f, Offset(.5f, .25f)) }
        if (tier == Night.TOP) drawCircle(Color(0xFFC9B27A).copy(alpha = .3f * alpha), .24f, Offset(-.38f, .1f))
    }
    drawCircle(Color.White.copy(alpha = .1f * alpha), r, at, style = Stroke(r * .05f))
}

/** The night sky behind everything: a few stars that twinkle, each in its own time. */
fun DrawScope.stars(time: Float) {
    for (k in 0 until 46) {
        val x = (k * 0.6180339f) % 1f; val y = (k * 0.7548777f + .13f) % 1f
        val twinkle = .45f + .55f * sin(time * (.6f + k % 5 * .23f) + k)
        drawCircle(Color.White.copy(alpha = (.12f + .5f * twinkle) * (if (k % 7 == 0) 1f else .6f)), size.minDimension * (if (k % 7 == 0) .0035f else .002f), Offset(x * size.width, y * size.height))
    }
}

/** The glass of the jar, open at the top, and the brim above which moons may not stay. */
fun DrawScope.glass(jar: Jar) {
    val b = jar.inside; val thick = jar.wide * .022f; val round = jar.wide * .05f
    drawRoundRect(Color.White.copy(alpha = .045f), b.topLeft, b.size, CornerRadius(round * .4f))
    val wall = Path().apply {
        moveTo(b.left - thick / 2, b.top - thick); lineTo(b.left - thick / 2, b.bottom - round + thick / 2)
        quadraticTo(b.left - thick / 2, b.bottom + thick / 2, b.left + round - thick / 2, b.bottom + thick / 2)
        lineTo(b.right - round + thick / 2, b.bottom + thick / 2)
        quadraticTo(b.right + thick / 2, b.bottom + thick / 2, b.right + thick / 2, b.bottom - round + thick / 2); lineTo(b.right + thick / 2, b.top - thick)
    }
    drawPath(wall, Color.White.copy(alpha = .3f), style = Stroke(thick, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawLine(Color.White.copy(alpha = .22f), Offset(b.left + thick, b.top + jar.wide * .1f), Offset(b.left + thick, b.bottom - jar.wide * .2f), thick * .5f, StrokeCap.Round)
    val brim = b.top + Night.BRIM * jar.wide
    drawLine(Color.White.copy(alpha = .16f), Offset(b.left, brim), Offset(b.right, brim), jar.wide * .006f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(jar.wide * .03f, jar.wide * .03f)))
}

/** A cloud [across] its way over the jar (0 coming in from the left, 1 gone to the right), at the height where it takes moons along. */
fun DrawScope.cloud(jar: Jar, across: Float) {
    if (across <= 0f || across >= 1f) return
    val mid = jar.at(-.5f + across * 2f, Night.BRIM + Night.REACH * .45f); val s = jar.wide
    val fade = (sin(across * Math.PI).toFloat() * 1.6f).coerceAtMost(1f) * .5f
    for ((dx, dy, r) in listOf(Triple(-.3f, .03f, .14f), Triple(-.12f, -.05f, .19f), Triple(.1f, -.02f, .22f), Triple(.3f, .04f, .15f), Triple(0f, .08f, .2f)))
        drawCircle(Color.White.copy(alpha = fade), s * r, mid + Offset(dx * s, dy * s))
}
