package com.example.sampleapp

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.os.Bundle
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.tan
import kotlin.random.Random

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
    }
}

class GameView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    // ---- camera ----
    private val cameraHeight = 1000f
    private val cameraDepth = 1f / tan((100f / 2f) * PI.toFloat() / 180f)
    private val drawDistance = 200
    private val playerZ = cameraHeight * cameraDepth

    // ---- road ----
    private val segmentLength = 200f
    private val roadWidth = 2200f
    private val lanes = 3

    // ---- world ----
    private class P3 { var x = 0f; var y = 0f; var z = 0f }
    private class Pt(val world: P3, val camera: P3, val screen: P3) { var scale = 0f }
    private class Segment(val p1: Pt, val p2: Pt, val curve: Float, val index: Int)

    private val segments = mutableListOf<Segment>()
    private var trackLength = 0f
    private var position = 0f
    private var playerX = 0f
    private var speed = 0f
    private val maxSpeed = 12000f
    private val accel = 2500f
    private val offRoadDecel = -6000f

    private val segOffset = FloatArray(800)

    private class Car(var x: Float, var z: Float, var speed: Float)
    private val cars = mutableListOf<Car>()

    private var score = 0
    private var bestScore = 0
    private var gameOver = false

    // ---- paints ----
    private val grass = Paint().apply { color = Color.rgb(20, 120, 60) }
    private val road = Paint().apply { color = Color.rgb(70, 70, 70) }
    private val rumble = Paint().apply { color = Color.rgb(200, 40, 40) }
    private val lanePaint = Paint().apply { color = Color.WHITE; strokeWidth = 5f }
    private val playerPaint = Paint().apply { color = Color.RED; isAntiAlias = true }
    private val enemyPaint = Paint().apply { color = Color.BLUE; isAntiAlias = true }
    private val hud = Paint().apply { color = Color.WHITE; textSize = 55f; isAntiAlias = true }
    private val big = Paint().apply {
        color = Color.YELLOW; textSize = 100f; isAntiAlias = true; textAlign = Paint.Align.CENTER
    }
    private val sky = Paint().apply {
        shader = LinearGradient(
            0f, 0f, 0f, 800f,
            Color.rgb(20, 80, 180), Color.rgb(180, 220, 255),
            Shader.TileMode.CLAMP
        )
    }

    init {
        buildTrack()
        reset()
    }

    private fun buildTrack() {
        segments.clear()
        val total = 800
        for (i in 0 until total) {
            val section = i / 50
            val curve = when (section % 4) {
                0 -> 0f
                1 -> 3f
                2 -> 0f
                else -> -3f
            }
            val p1 = Pt(P3().apply { z = i * segmentLength }, P3(), P3())
            val p2 = Pt(P3().apply { z = (i + 1) * segmentLength }, P3(), P3())
            segments.add(Segment(p1, p2, curve, i))
        }
        trackLength = total * segmentLength

        cars.clear()
        for (k in 0 until 15) {
            val lane = Random.nextInt(lanes)
            val x = -1f + 2f * (lane + 0.5f) / lanes
            val z = Random.nextFloat() * trackLength
            val sp = maxSpeed * (0.25f + Random.nextFloat() * 0.35f)
            cars.add(Car(x, z, sp))
        }
    }

    private fun reset() {
        position = 0f
        playerX = 0f
        speed = 0f
        score = 0
        gameOver = false
    }

    override fun onDraw(canvas: Canvas) {
        val W = width.toFloat()
        val H = height.toFloat()

        canvas.drawRect(0f, 0f, W, H * 0.55f, sky)
        canvas.drawRect(0f, H * 0.55f, W, H, grass)

        val camY = cameraHeight
        val camZ = position

        val baseIdx = (position / segmentLength).toInt() % segments.size
        var xAcc = 0f
        var dxAcc = -(segments[baseIdx].curve * (position % segmentLength) / segmentLength)

        val renderList = mutableListOf<Int>()

        for (n in 0 until drawDistance) {
            val idx = (baseIdx + n) % segments.size
            val seg = segments[idx]
            val looped = idx < baseIdx
            val segZ = if (looped) idx * segmentLength + trackLength else idx * segmentLength
            val camZEff = if (looped) position - trackLength else position

            val cz1 = segZ - camZEff
            val cz2 = segZ + segmentLength - camZEff
            if (cz2 <= 1f) {
                xAcc += dxAcc; dxAcc += seg.curve; continue
            }

            val p1 = seg.p1
            val p2 = seg.p2

            p1.camera.x = -xAcc
            p1.camera.y = -camY
            p1.camera.z = cz1
            p1.scale = cameraDepth / p1.camera.z
            p1.screen.x = W / 2f + p1.scale * p1.camera.x * W / 2f
            p1.screen.y = H / 2f - p1.scale * p1.camera.y * H / 2f

            p2.camera.x = -(xAcc + dxAcc)
            p2.camera.y = -camY
            p2.camera.z = cz2
            p2.scale = cameraDepth / p2.camera.z
            p2.screen.x = W / 2f + p2.scale * p2.camera.x * W / 2f
            p2.screen.y = H / 2f - p2.scale * p2.camera.y * H / 2f

            segOffset[idx] = xAcc
            renderList.add(idx)

            xAcc += dxAcc
            dxAcc += seg.curve
        }

        // draw road far -> near
        for (i in renderList.indices.reversed()) {
            drawSegment(canvas, segments[renderList[i]], W, H)
        }

        // draw opponents
        val visible = cars.map { c ->
            var relZ = c.z - position
            if (relZ < -trackLength / 2) relZ += trackLength
            if (relZ > trackLength / 2) relZ -= trackLength
            c to relZ
        }.filter { it.second > 200f && it.second < segmentLength * drawDistance }
            .sortedByDescending { it.second }

        for ((c, relZ) in visible) drawOpponent(canvas, c, relZ, W, H)

        // player
        drawPlayer(canvas, W, H)

        // HUD
        canvas.drawText("Score: $score", 40f, 80f, hud)
        canvas.drawText("Best: $bestScore", 40f, 150f, hud)
        canvas.drawText("km/h: ${(speed / 100).toInt()}", 40f, 220f, hud)

        if (gameOver) {
            canvas.drawText("CRASHED", W / 2f, H / 2f - 40f, big)
            hud.textAlign = Paint.Align.CENTER
            canvas.drawText("Tap to Restart", W / 2f, H / 2f + 80f, hud)
            hud.textAlign = Paint.Align.LEFT
        }

        update()
        invalidate()
    }

    private fun drawSegment(canvas: Canvas, seg: Segment, W: Float, H: Float) {
        val p1 = seg.p1
        val p2 = seg.p2
        if (p1.screen.y <= 0f || p2.screen.y >= p1.screen.y) return

        val rw1 = p1.scale * roadWidth * W / 2f
        val rw2 = p2.scale * roadWidth * W / 2f

        // grass area (hide gap between segments)
        val gp = Path()
        gp.moveTo(p1.screen.x - rw1 - 500f, p1.screen.y)
        gp.lineTo(p1.screen.x + rw1 + 500f, p1.screen.y)
        gp.lineTo(p2.screen.x + rw2 + 500f, p2.screen.y)
        gp.lineTo(p2.screen.x - rw2 - 500f, p2.screen.y)
        gp.close()
        canvas.drawPath(gp, grass)

        // road
        val rp = Path()
        rp.moveTo(p1.screen.x - rw1, p1.screen.y)
        rp.lineTo(p1.screen.x + rw1, p1.screen.y)
        rp.lineTo(p2.screen.x + rw2, p2.screen.y)
        rp.lineTo(p2.screen.x - rw2, p2.screen.y)
        rp.close()
        canvas.drawPath(rp, road)

        // rumble strips
        val rb1 = rw1 * 0.12f
        val rb2 = rw2 * 0.12f
        val rm1 = Path()
        rm1.moveTo(p1.screen.x - rw1 - rb1, p1.screen.y)
        rm1.lineTo(p1.screen.x - rw1, p1.screen.y)
        rm1.lineTo(p2.screen.x - rw2, p2.screen.y)
        rm1.lineTo(p2.screen.x - rw2 - rb2, p2.screen.y)
        rm1.close()
        canvas.drawPath(rm1, rumble)

        val rm2 = Path()
        rm2.moveTo(p1.screen.x + rw1, p1.screen.y)
        rm2.lineTo(p1.screen.x + rw1 + rb1, p1.screen.y)
        rm2.lineTo(p2.screen.x + rw2 + rb2, p2.screen.y)
        rm2.lineTo(p2.screen.x + rw2, p2.screen.y)
        rm2.close()
        canvas.drawPath(rm2, rumble)

        // lane markers
        if (p1.scale * W > 250f) {
            for (l in 1 until lanes) {
                val lx1 = p1.screen.x - rw1 + (2f * rw1 * l / lanes)
                val lx2 = p2.screen.x - rw2 + (2f * rw2 * l / lanes)
                canvas.drawLine(lx1, p1.screen.y, lx2, p2.screen.y, lanePaint)
            }
        }
    }

    private fun drawOpponent(canvas: Canvas, car: Car, relZ: Float, W: Float, H: Float) {
        val segIdx = ((position + relZ) / segmentLength).toInt() % segments.size
        val xOff = segOffset[segIdx]

        val scale = cameraDepth / relZ
        val worldX = car.x * roadWidth - xOff
        val sx = W / 2f + scale * worldX * W / 2f
        val sy = H / 2f + scale * cameraHeight * H / 2f

        val spriteH = scale * 350f * H / 2f
        val spriteW = spriteH * 0.65f
        if (spriteW < 6f) return

        canvas.drawRoundRect(
            sx - spriteW / 2f, sy - spriteH,
            sx + spriteW / 2f, sy,
            18f, 18f, enemyPaint
        )
    }

    private fun drawPlayer(canvas: Canvas, W: Float, H: Float) {
        val cw = W * 0.28f
        val ch = cw * 0.9f
        val cx = W / 2f + playerX * W * 0.35f - cw / 2f
        val cy = H - ch - 80f
        canvas.drawRoundRect(cx, cy, cx + cw, cy + ch, 30f, 30f, playerPaint)
    }

    private fun update() {
        if (gameOver) return

        speed += accel / 60f
        speed = speed.coerceIn(0f, maxSpeed)

        val baseIdx = (position / segmentLength).toInt() % segments.size
        val curve = segments[baseIdx].curve

        // curve pushes car
        playerX -= curve * (speed / maxSpeed) * 0.004f
        if (abs(playerX) > 1f) speed += offRoadDecel / 60f
        speed = speed.coerceIn(0f, maxSpeed)

        position += speed / 60f
        while (position >= trackLength) position -= trackLength

        for (c in cars) {
            c.z += c.speed / 60f
            if (c.z >= trackLength) c.z -= trackLength
            var relZ = c.z - position
            if (relZ < -trackLength / 2) relZ += trackLength
            if (relZ > trackLength / 2) relZ -= trackLength
            if (relZ in 0f..(playerZ * 1.2f) && abs(c.x - playerX) < 0.35f) {
                gameOver = true
                if (score > bestScore) bestScore = score
            }
        }

        score = (position / 10f).toInt()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            if (gameOver) { reset(); return true }
            if (event.x < width / 2f) playerX -= 0.3f else playerX += 0.3f
        }
        return true
    }
}
