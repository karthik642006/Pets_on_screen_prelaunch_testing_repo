package com.petsonscreen.app.emote

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.roundToInt

/**
 * Reusable, zero-allocation Canvas renderer for cinematic emote scenes.
 * Interleaves evaluated animated layers (PNG/WebP) and particle emitter layers by zIndex.
 */
class EmoteCanvasRenderer(
    private val assetCache: EmoteAssetCache,
    private val particleSystem: EmoteParticleSystem
) {
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val drawMatrix = Matrix()
    private val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val fallbackRect = RectF()
    private val evaluatedLayersScratch = ArrayList<EvaluatedLayerState>(12)
    private val zBreakpoints = ArrayList<Int>(24)

    fun render(
        context: Context,
        canvas: Canvas,
        definition: EmoteDefinition,
        elapsedMs: Long,
        anchor: EmoteSceneAnchor
    ) {
        evaluatedLayersScratch.clear()
        val layers = definition.layers
        for (i in layers.indices) {
            val evaluated = EmoteTimelineParser.evaluateLayer(layers[i], elapsedMs, anchor)
            if (evaluated != null) {
                evaluatedLayersScratch.add(evaluated)
            }
        }
        evaluatedLayersScratch.sortBy { it.spec.zIndex }

        // Interleave particles strictly by zIndex buckets relative to sorted layers
        if (evaluatedLayersScratch.isEmpty()) {
            particleSystem.drawParticlesForZRange(canvas, Int.MIN_VALUE, Int.MAX_VALUE)
            return
        }

        var prevZ = Int.MIN_VALUE
        for (i in evaluatedLayersScratch.indices) {
            val layer = evaluatedLayersScratch[i]
            val z = layer.spec.zIndex
            if (z > prevZ) {
                particleSystem.drawParticlesForZRange(canvas, prevZ, z)
                prevZ = z
            }
            drawLayer(context, canvas, layer)
        }
        particleSystem.drawParticlesForZRange(canvas, prevZ, Int.MAX_VALUE)
    }

    private fun drawLayer(context: Context, canvas: Canvas, layer: EvaluatedLayerState) {
        val bmp = assetCache.getIfCached(layer.assetPath)
        if (bmp == null) {
            assetCache.requestAsync(context, layer.assetPath)
            // Fallback subtle shadow silhouette while async decode completes (< 1 frame)
            val alpha = (layer.opacity * 70f).roundToInt().coerceIn(0, 255)
            if (alpha > 0) {
                fallbackPaint.color = Color.argb(alpha, 212, 175, 55)
                val hw = layer.widthPx * 0.35f * layer.scaleX
                val hh = layer.heightPx * 0.35f * layer.scaleY
                fallbackRect.set(layer.centerX - hw, layer.centerY - hh, layer.centerX + hw, layer.centerY + hh)
                canvas.drawOval(fallbackRect, fallbackPaint)
            }
            return
        }

        val bw = bmp.width.coerceAtLeast(1).toFloat()
        val bh = bmp.height.coerceAtLeast(1).toFloat()
        val baseSx = (layer.widthPx / bw) * layer.scaleX * (if (layer.flipX) -1f else 1f)
        val baseSy = (layer.heightPx / bh) * layer.scaleY

        drawMatrix.reset()
        drawMatrix.postTranslate(-bw * 0.5f, -bh * 0.5f)
        drawMatrix.postScale(baseSx, baseSy)
        if (layer.rotationDeg != 0f) {
            drawMatrix.postRotate(layer.rotationDeg)
        }
        drawMatrix.postTranslate(layer.centerX, layer.centerY)

        bitmapPaint.alpha = (layer.opacity * 255f).roundToInt().coerceIn(0, 255)
        canvas.drawBitmap(bmp, drawMatrix, bitmapPaint)
    }
}
