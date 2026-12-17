package com.petsonscreen.app.emote

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pooled, allocation-free particle engine supporting Dust, Wind, Smoke, Money Rain,
 * Gold Coins, Sparks, and Golden Aura emitters with slow-motion time scaling.
 */
class EmoteParticleSystem(
    capacity: Int = DEFAULT_POOL_CAPACITY,
    private val random: Random = Random.Default
) {
    private class Particle {
        var active: Boolean = false
        var type: EmoteParticleType = EmoteParticleType.SPARK
        var zIndex: Int = 0
        var x: Float = 0f
        var y: Float = 0f
        var vx: Float = 0f
        var vy: Float = 0f
        var gravityPx: Float = 0f
        var drag: Float = 1f
        var sizePx: Float = 12f
        var rotationDeg: Float = 0f
        var spinDegPerSec: Float = 0f
        var ageMs: Float = 0f
        var lifeMs: Float = 1000f
        var alphaStart: Float = 1f
        var alphaEnd: Float = 0f
        var swayPhase: Float = 0f
        var respectSlowMotion: Boolean = true
    }

    private val pool = Array(capacity.coerceAtLeast(32)) { Particle() }
    private val spawnAccumulators = HashMap<String, Float>(8)
    private val burstFired = HashSet<String>(8)

    // Lazily created once, then reused across all draw() calls — zero per-frame allocations
    private val fillPaint by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    private val strokePaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
    }
    private val textPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
    }
    private val scratchRect by lazy { RectF() }
    private var auraShaderRadius = -1f
    private var auraShader: RadialGradient? = null

    var activeCount: Int = 0
        private set

    fun reset() {
        for (p in pool) {
            p.active = false
        }
        spawnAccumulators.clear()
        burstFired.clear()
        activeCount = 0
    }

    fun step(
        emitters: List<ParticleEmitterSpec>,
        elapsedMs: Long,
        deltaMs: Float,
        timeScale: Float,
        anchor: EmoteSceneAnchor
    ) {
        val dtWallSec = (deltaMs / 1000f).coerceIn(0f, 0.1f)
        val dtScaledSec = dtWallSec * timeScale

        // 1. Spawn from active emitters
        for (i in emitters.indices) {
            val emitter = emitters[i]
            if (elapsedMs < emitter.startMs || elapsedMs > emitter.endMs) continue

            val dtEmitter = if (emitter.respectSlowMotion) dtScaledSec else dtWallSec
            if (emitter.burstCount > 0 && burstFired.add(emitter.id)) {
                repeat(emitter.burstCount) {
                    spawnFromEmitter(emitter, anchor)
                }
            }
            if (emitter.ratePerSec > 0f) {
                val acc = (spawnAccumulators[emitter.id] ?: 0f) + emitter.ratePerSec * dtEmitter
                val toSpawn = acc.toInt()
                spawnAccumulators[emitter.id] = acc - toSpawn
                for (n in 0 until toSpawn) {
                    spawnFromEmitter(emitter, anchor)
                }
            }
        }

        // 2. Integrate active particles in-place
        var count = 0
        for (i in pool.indices) {
            val p = pool[i]
            if (!p.active) continue

            val stepMs = if (p.respectSlowMotion) deltaMs * timeScale else deltaMs
            p.ageMs += stepMs
            if (p.ageMs >= p.lifeMs) {
                p.active = false
                continue
            }

            val dtSec = (stepMs / 1000f).coerceAtLeast(0f)
            p.vy += p.gravityPx * dtSec
            if (p.drag < 0.999f) {
                val damp = p.drag
                p.vx *= damp
                p.vy *= damp
            }
            if (p.type == EmoteParticleType.MONEY_RAIN) {
                val sway = sin((p.ageMs / 1000f * 4.5f) + p.swayPhase) * 45f * anchor.density
                p.x += (p.vx + sway) * dtSec
            } else {
                p.x += p.vx * dtSec
            }
            p.y += p.vy * dtSec
            p.rotationDeg += p.spinDegPerSec * dtSec

            // Soft ground bounce for gold coins near pet ground level
            if (p.type == EmoteParticleType.GOLD_COIN && p.y > anchor.petGroundY && p.vy > 0f) {
                p.y = anchor.petGroundY
                p.vy = -p.vy * 0.36f
                p.vx *= 0.8f
            }

            count++
        }
        activeCount = count
    }

    fun drawParticlesForZRange(canvas: Canvas, minZInclusive: Int, maxZExclusive: Int) {
        for (i in pool.indices) {
            val p = pool[i]
            if (!p.active) continue
            if (p.zIndex < minZInclusive || p.zIndex >= maxZExclusive) continue

            val progress = (p.ageMs / p.lifeMs).coerceIn(0f, 1f)
            val alphaFloat = p.alphaStart + (p.alphaEnd - p.alphaStart) * progress
            val alpha = (alphaFloat * 255f).roundToInt().coerceIn(0, 255)
            if (alpha <= 1) continue

            when (p.type) {
                EmoteParticleType.DUST -> drawDust(canvas, p, progress, alpha)
                EmoteParticleType.WIND -> drawWind(canvas, p, alpha)
                EmoteParticleType.SMOKE -> drawSmoke(canvas, p, progress, alpha)
                EmoteParticleType.MONEY_RAIN -> drawMoneyBill(canvas, p, alpha)
                EmoteParticleType.GOLD_COIN -> drawGoldCoin(canvas, p, alpha)
                EmoteParticleType.SPARK -> drawSpark(canvas, p, alpha)
                EmoteParticleType.GOLDEN_AURA -> drawGoldenAura(canvas, p, progress, alpha)
            }
        }
    }

    private fun drawDust(canvas: Canvas, p: Particle, progress: Float, alpha: Int) {
        val radius = p.sizePx * (0.65f + progress * 0.85f)
        fillPaint.shader = null
        fillPaint.color = Color.argb(alpha, 214, 198, 168)
        canvas.drawCircle(p.x, p.y, radius, fillPaint)
        fillPaint.color = Color.argb((alpha * 0.45f).roundToInt(), 182, 141, 64)
        canvas.drawCircle(p.x, p.y, radius * 0.55f, fillPaint)
    }

    private fun drawWind(canvas: Canvas, p: Particle, alpha: Int) {
        val halfLen = p.sizePx * 1.15f
        strokePaint.color = Color.argb(alpha, 240, 232, 210)
        strokePaint.strokeWidth = max(2f, p.sizePx * 0.14f)
        val rad = Math.toRadians(p.rotationDeg.toDouble())
        val dx = (cos(rad) * halfLen).toFloat()
        val dy = (sin(rad) * halfLen * 0.25).toFloat()
        canvas.drawLine(p.x - dx, p.y - dy, p.x + dx, p.y + dy, strokePaint)
    }

    private fun drawSmoke(canvas: Canvas, p: Particle, progress: Float, alpha: Int) {
        val radius = p.sizePx * (0.7f + progress * 1.1f)
        fillPaint.shader = null
        fillPaint.color = Color.argb(alpha, 56, 58, 66)
        canvas.drawCircle(p.x, p.y, radius, fillPaint)
    }

    private fun drawMoneyBill(canvas: Canvas, p: Particle, alpha: Int) {
        val w = p.sizePx * 1.35f
        val h = p.sizePx * 0.68f
        val tiltScale = cos((p.ageMs / 1000f * 5f + p.swayPhase).toDouble()).toFloat()
            .let { if (kotlin.math.abs(it) < 0.28f) 0.28f else it }

        canvas.save()
        canvas.translate(p.x, p.y)
        canvas.rotate(p.rotationDeg)
        canvas.scale(1f, tiltScale)

        scratchRect.set(-w * 0.5f, -h * 0.5f, w * 0.5f, h * 0.5f)
        fillPaint.shader = null
        fillPaint.color = Color.argb(alpha, 46, 139, 87)
        canvas.drawRoundRect(scratchRect, h * 0.18f, h * 0.18f, fillPaint)

        strokePaint.color = Color.argb(alpha, 212, 175, 55)
        strokePaint.strokeWidth = max(1.5f, h * 0.12f)
        canvas.drawRoundRect(scratchRect, h * 0.18f, h * 0.18f, strokePaint)

        textPaint.color = Color.argb(alpha, 250, 232, 165)
        textPaint.textSize = h * 0.72f
        canvas.drawText("$", 0f, h * 0.25f, textPaint)
        canvas.restore()
    }

    private fun drawGoldCoin(canvas: Canvas, p: Particle, alpha: Int) {
        val r = p.sizePx * 0.52f
        val spinScaleX = cos((p.ageMs / 1000f * 7.5f + p.swayPhase).toDouble()).toFloat()
            .let { if (kotlin.math.abs(it) < 0.22f) 0.22f else it }

        canvas.save()
        canvas.translate(p.x, p.y)
        canvas.rotate(p.rotationDeg * 0.25f)
        canvas.scale(spinScaleX, 1f)

        fillPaint.shader = null
        fillPaint.color = Color.argb(alpha, 238, 185, 58)
        canvas.drawCircle(0f, 0f, r, fillPaint)

        strokePaint.color = Color.argb(alpha, 255, 240, 170)
        strokePaint.strokeWidth = max(1.5f, r * 0.2f)
        canvas.drawCircle(0f, 0f, r * 0.76f, strokePaint)
        canvas.restore()
    }

    private fun drawSpark(canvas: Canvas, p: Particle, alpha: Int) {
        val r = p.sizePx * 0.5f
        canvas.save()
        canvas.translate(p.x, p.y)
        canvas.rotate(p.rotationDeg)
        strokePaint.color = Color.argb(alpha, 255, 215, 96)
        strokePaint.strokeWidth = max(1.8f, r * 0.25f)
        canvas.drawLine(-r, 0f, r, 0f, strokePaint)
        canvas.drawLine(0f, -r, 0f, r, strokePaint)
        fillPaint.shader = null
        fillPaint.color = Color.argb(alpha, 255, 250, 220)
        canvas.drawCircle(0f, 0f, r * 0.28f, fillPaint)
        canvas.restore()
    }

    private fun drawGoldenAura(canvas: Canvas, p: Particle, progress: Float, alpha: Int) {
        val radius = p.sizePx * (0.75f + progress * 0.65f)
        if (auraShader == null || kotlin.math.abs(auraShaderRadius - radius) > 8f) {
            auraShaderRadius = radius.coerceAtLeast(8f)
            auraShader = RadialGradient(
                0f, 0f, auraShaderRadius,
                intArrayOf(
                    Color.argb(145, 255, 216, 102),
                    Color.argb(68, 212, 165, 52),
                    Color.argb(0, 212, 165, 52)
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.save()
        canvas.translate(p.x, p.y)
        fillPaint.shader = auraShader
        fillPaint.alpha = alpha
        canvas.drawCircle(0f, 0f, radius, fillPaint)
        fillPaint.shader = null
        fillPaint.alpha = 255

        strokePaint.color = Color.argb((alpha * 0.55f).roundToInt(), 255, 226, 130)
        strokePaint.strokeWidth = max(2f, radius * 0.04f)
        canvas.drawCircle(0f, 0f, radius * 0.78f, strokePaint)
        canvas.restore()
    }

    private fun spawnFromEmitter(emitter: ParticleEmitterSpec, anchor: EmoteSceneAnchor) {
        val slot = pool.firstOrNull { !it.active } ?: return
        val baseX = anchor.resolveX(emitter.screenXWeight, emitter.petXWeight, emitter.dxDp)
        val baseY = anchor.resolveY(emitter.screenYWeight, emitter.petYWeight, emitter.dyDp)
        val density = anchor.density

        slot.active = true
        slot.type = emitter.type
        slot.zIndex = emitter.zIndex
        slot.x = baseX + randRange(-emitter.spreadXDp, emitter.spreadXDp) * density
        slot.y = baseY + randRange(-emitter.spreadYDp, emitter.spreadYDp) * density
        slot.vx = anchor.sideDir * randRange(emitter.minVelXDp, emitter.maxVelXDp) * density
        slot.vy = randRange(emitter.minVelYDp, emitter.maxVelYDp) * density
        slot.gravityPx = emitter.gravityDp * density
        slot.drag = emitter.drag
        slot.sizePx = randRange(emitter.minSizeDp, emitter.maxSizeDp) * density
        slot.rotationDeg = randRange(-25f, 25f)
        slot.spinDegPerSec = randRange(-emitter.spinDegPerSec, emitter.spinDegPerSec)
        slot.ageMs = 0f
        slot.lifeMs = randRange(emitter.minLifeMs.toFloat(), emitter.maxLifeMs.toFloat()).coerceAtLeast(100f)
        slot.alphaStart = emitter.alphaStart
        slot.alphaEnd = emitter.alphaEnd
        slot.swayPhase = randRange(0f, (2.0 * PI).toFloat())
        slot.respectSlowMotion = emitter.respectSlowMotion
    }

    private fun randRange(minVal: Float, maxVal: Float): Float {
        if (maxVal <= minVal) return minVal
        return minVal + random.nextFloat() * (maxVal - minVal)
    }

    companion object {
        const val DEFAULT_POOL_CAPACITY = 220
    }
}
