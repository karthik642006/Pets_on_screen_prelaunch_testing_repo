package com.petsonscreen.app.sprites

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.petsonscreen.app.model.BuiltInPets
import java.io.File

object PetSpriteCache {
    private const val MAX_CACHE_ENTRIES = 600

    private val bitmapCache = object : LruCache<String, Bitmap>(MAX_CACHE_ENTRIES) {}
    private val composeCache = object : LruCache<String, ImageBitmap>(MAX_CACHE_ENTRIES) {}
    private val cacheLock = Any()

    fun clearPet(petId: Int) {
        val prefix = "${petId}_"
        synchronized(cacheLock) {
            bitmapCache.snapshot().keys.filter { it.startsWith(prefix) }.forEach {
                bitmapCache.remove(it)
            }
            composeCache.snapshot().keys.filter { it.startsWith(prefix) }.forEach {
                composeCache.remove(it)
            }
        }
    }

    fun getComposeFrame(context: Context, petId: Int, frameIndex: Int): ImageBitmap {
        val idx = frameIndex.coerceIn(0, 45)
        val key = "${petId}_$idx"
        synchronized(cacheLock) {
            composeCache.get(key)?.let { return it }
        }
        val imageBitmap = getBitmapFrame(context, petId, idx).asImageBitmap()
        synchronized(cacheLock) {
            composeCache.put(key, imageBitmap)
        }
        return imageBitmap
    }

    fun getBitmapFrame(context: Context, petId: Int, frameIndex: Int): Bitmap {
        val idx = frameIndex.coerceIn(0, 45)
        val key = "${petId}_$idx"
        synchronized(cacheLock) {
            bitmapCache.get(key)?.let { return it }
        }
        val bmp = loadFromDiskOrFallback(context.applicationContext, petId, idx)
        synchronized(cacheLock) {
            bitmapCache.put(key, bmp)
        }
        return bmp
    }

    private fun loadFromDiskOrFallback(context: Context, petId: Int, frameIndex: Int): Bitmap {
        val frameNum = frameIndex + 1
        if (petId in 1..BuiltInPets.MAX_BUILT_IN_ID) {
            val path = "pets/$petId/shime$frameNum.png"
            try {
                context.assets.open(path).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { return it }
                }
            } catch (_: Exception) {
                // Characters 8..57 provide a high-res base sprite (shime1.png) and synthesize
                // all 46 Shimeji animation frames dynamically from it.
                try {
                    val base = synchronized(cacheLock) { bitmapCache.get("${petId}_0") }
                        ?: context.assets.open("pets/$petId/shime1.png").use { stream ->
                            BitmapFactory.decodeStream(stream)?.also { decoded ->
                                synchronized(cacheLock) {
                                    bitmapCache.put("${petId}_0", decoded)
                                }
                            }
                        }
                    if (base != null) {
                        return if (frameIndex == 0) base else synthesizePoseFrame(base, frameIndex)
                    }
                } catch (_: Exception) {
                }
            }
        } else {
            val dir = File(context.filesDir, "pets/data_$petId")
            val frameFile = File(dir, "shime$frameNum.png")
            if (frameFile.exists()) {
                BitmapFactory.decodeFile(frameFile.absolutePath)?.let { return it }
            }
            val fallbackFile = File(dir, "shime1.png")
            if (fallbackFile.exists()) {
                BitmapFactory.decodeFile(fallbackFile.absolutePath)?.let { base ->
                    return if (frameIndex == 0) base else synthesizePoseFrame(base, frameIndex)
                }
            }
        }
        return renderFallbackBitmap(petId, frameIndex)
    }

    /**
     * Synthesizes expressive, state-aware Shimeji pose frames (0..45) from a character's
     * base transparent PNG so all 19 physics states animate smoothly.
     */
    private fun synthesizePoseFrame(base: Bitmap, frameIndex: Int): Bitmap {
        val w = base.width.coerceAtLeast(1)
        val h = base.height.coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val matrix = Matrix()

        val cx = w * 0.5f
        val cy = h * 0.5f
        val bottomY = h * 0.96f

        when (frameIndex) {
            // Walk stride A: lean forward + gentle upward hop
            1 -> {
                matrix.postScale(1.02f, 0.99f, cx, bottomY)
                matrix.postRotate(-5.5f, cx, bottomY)
                matrix.postTranslate(0f, -h * 0.035f)
            }
            // Walk stride B: counter lean + step down
            2 -> {
                matrix.postScale(0.98f, 1.01f, cx, bottomY)
                matrix.postRotate(4.5f, cx, bottomY)
                matrix.postTranslate(0f, -h * 0.015f)
            }
            // Falling: wind-stretched vertical pose
            3 -> {
                matrix.postScale(0.93f, 1.06f, cx, cy)
                matrix.postRotate(7.5f, cx, cy)
                drawMotionStreaks(canvas, w, h, vertical = true)
            }
            // Dragging & Flinging: suspended pendulum swing
            4 -> {
                matrix.postScale(0.96f, 1.04f, cx, h * 0.14f)
                matrix.postRotate(-11f, cx, h * 0.14f)
            }
            5 -> {
                matrix.postScale(0.96f, 1.04f, cx, h * 0.14f)
                matrix.postRotate(10f, cx, h * 0.14f)
            }
            6 -> {
                matrix.postScale(0.95f, 1.05f, cx, h * 0.14f)
                matrix.postRotate(-16f, cx, h * 0.14f)
            }
            7 -> {
                matrix.postScale(0.95f, 1.05f, cx, h * 0.14f)
                matrix.postRotate(17f, cx, h * 0.14f)
            }
            // Sitting: compact grounded rest
            10 -> {
                drawGroundShadow(canvas, w, h, 0.34f)
                matrix.postScale(1.07f, 0.84f, cx, bottomY)
            }
            // Wall Climbing & Descending: cling sideways toward wall edge
            11 -> {
                matrix.postScale(0.94f, 0.94f, cx, cy)
                matrix.postRotate(74f, cx, cy)
                matrix.postTranslate(-w * 0.04f, -h * 0.03f)
            }
            12 -> {
                matrix.postScale(0.94f, 0.94f, cx, cy)
                matrix.postRotate(82f, cx, cy)
                matrix.postTranslate(-w * 0.05f, h * 0.02f)
            }
            13 -> {
                matrix.postScale(0.94f, 0.94f, cx, cy)
                matrix.postRotate(66f, cx, cy)
                matrix.postTranslate(-w * 0.03f, 0f)
            }
            // Wink / Happy idle
            14 -> {
                matrix.postScale(1.02f, 0.98f, cx, bottomY)
                matrix.postRotate(-3.5f, cx, bottomY)
            }
            16 -> {
                matrix.postScale(1.04f, 0.96f, cx, bottomY)
                matrix.postRotate(3.5f, cx, bottomY)
            }
            // Bounce (squash landing) & Tripping (forward stumble)
            17 -> {
                drawGroundShadow(canvas, w, h, 0.40f)
                matrix.postScale(1.13f, 0.85f, cx, bottomY)
            }
            18 -> {
                matrix.postScale(0.97f, 0.95f, cx, bottomY)
                matrix.postRotate(-14f, cx, bottomY)
            }
            // Creeping: low stealth crouch
            19 -> {
                drawGroundShadow(canvas, w, h, 0.36f)
                matrix.postScale(1.09f, 0.78f, cx, bottomY)
                matrix.postRotate(-8f, cx, bottomY)
            }
            20 -> {
                drawGroundShadow(canvas, w, h, 0.38f)
                matrix.postScale(1.12f, 0.75f, cx, bottomY)
                matrix.postRotate(-12f, cx, bottomY)
            }
            // Jumping: dynamic upward launch
            21 -> {
                matrix.postScale(0.93f, 1.07f, cx, cy)
                matrix.postRotate(-11f, cx, cy)
                matrix.postTranslate(0f, -h * 0.04f)
                drawMotionStreaks(canvas, w, h, vertical = false)
            }
            // Ceiling climb: inverted hang clinging to top edge
            22 -> {
                matrix.postScale(0.88f, -0.88f, cx, cy)
                matrix.postRotate(-6f, cx, cy)
                matrix.postTranslate(0f, h * 0.06f)
            }
            23 -> {
                matrix.postScale(0.88f, -0.88f, cx, cy)
                matrix.postRotate(6f, cx, cy)
                matrix.postTranslate(0f, h * 0.06f)
            }
            24 -> {
                matrix.postScale(0.88f, -0.88f, cx, cy)
                matrix.postTranslate(0f, h * 0.07f)
            }
            // Sit & Look Up
            25 -> {
                drawGroundShadow(canvas, w, h, 0.34f)
                matrix.postScale(1.05f, 0.86f, cx, bottomY)
                matrix.postRotate(9f, cx, bottomY)
            }
            // Sit & Dangle Legs
            30 -> {
                drawGroundShadow(canvas, w, h, 0.35f)
                matrix.postScale(1.06f, 0.85f, cx, bottomY)
                matrix.postRotate(-3f, cx, bottomY)
            }
            31 -> {
                drawGroundShadow(canvas, w, h, 0.35f)
                matrix.postScale(1.04f, 0.88f, cx, bottomY)
                matrix.postRotate(3.5f, cx, bottomY)
            }
            // SPECIAL: Energetic swagger hop
            37 -> {
                matrix.postScale(1.03f, 0.96f, cx, bottomY)
                matrix.postRotate(-6f, cx, bottomY)
                matrix.postTranslate(0f, -h * 0.04f)
            }
            38 -> {
                matrix.postScale(0.96f, 1.05f, cx, cy)
                matrix.postRotate(6f, cx, cy)
                matrix.postTranslate(0f, -h * 0.08f)
            }
            39 -> {
                matrix.postScale(0.98f, 1.03f, cx, cy)
                matrix.postRotate(-4f, cx, cy)
                matrix.postTranslate(0f, -h * 0.05f)
            }
            40 -> {
                drawGroundShadow(canvas, w, h, 0.36f)
                matrix.postScale(1.08f, 0.92f, cx, bottomY)
            }
            // SPECIAL2: 360 turnaround swagger
            41 -> {
                matrix.postScale(0.75f, 1.01f, cx, bottomY)
                matrix.postTranslate(0f, -h * 0.02f)
            }
            42 -> {
                matrix.postScale(0.38f, 1.03f, cx, bottomY)
                matrix.postTranslate(0f, -h * 0.04f)
            }
            43 -> {
                matrix.postScale(-0.75f, 1.01f, cx, bottomY)
                matrix.postTranslate(0f, -h * 0.03f)
            }
            44 -> {
                matrix.postScale(-0.42f, 1.03f, cx, bottomY)
                matrix.postTranslate(0f, -h * 0.02f)
            }
            45 -> {
                matrix.postScale(0.88f, 0.98f, cx, bottomY)
            }
            else -> {
                val wobble = if (frameIndex % 2 == 0) -3f else 3f
                matrix.postRotate(wobble, cx, bottomY)
            }
        }

        canvas.drawBitmap(base, matrix, paint)

        if (frameIndex == 16 || frameIndex == 38 || frameIndex == 39) {
            drawSparkleAccent(canvas, w * 0.78f, h * 0.20f, w * 0.075f)
        }
        return out
    }

    private fun drawGroundShadow(canvas: Canvas, w: Int, h: Int, widthRatio: Float) {
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(48, 17, 19, 24)
            style = Paint.Style.FILL
        }
        val rx = w * widthRatio
        val ry = h * 0.035f
        val cy = h * 0.955f
        canvas.drawOval(RectF(w * 0.5f - rx, cy - ry, w * 0.5f + rx, cy + ry), shadowPaint)
    }

    private fun drawMotionStreaks(canvas: Canvas, w: Int, h: Int, vertical: Boolean) {
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(95, 182, 141, 64)
            strokeWidth = (w * 0.018f).coerceAtLeast(2f)
            strokeCap = Paint.Cap.ROUND
        }
        if (vertical) {
            canvas.drawLine(w * 0.14f, h * 0.16f, w * 0.14f, h * 0.42f, linePaint)
            canvas.drawLine(w * 0.86f, h * 0.22f, w * 0.86f, h * 0.50f, linePaint)
        } else {
            canvas.drawLine(w * 0.74f, h * 0.72f, w * 0.90f, h * 0.86f, linePaint)
            canvas.drawLine(w * 0.66f, h * 0.80f, w * 0.80f, h * 0.92f, linePaint)
        }
    }

    private fun drawSparkleAccent(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val sparklePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(212, 168, 79)
            style = Paint.Style.FILL
        }
        val path = Path().apply {
            moveTo(cx, cy - radius)
            lineTo(cx + radius * 0.28f, cy - radius * 0.28f)
            lineTo(cx + radius, cy)
            lineTo(cx + radius * 0.28f, cy + radius * 0.28f)
            lineTo(cx, cy + radius)
            lineTo(cx - radius * 0.28f, cy + radius * 0.28f)
            lineTo(cx - radius, cy)
            lineTo(cx - radius * 0.28f, cy - radius * 0.28f)
            close()
        }
        canvas.drawPath(path, sparklePaint)
    }

    private fun renderFallbackBitmap(petId: Int, frameIndex: Int): Bitmap {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bodyColor = when (petId) {
            1 -> Color.rgb(250, 247, 242)
            2 -> Color.rgb(58, 64, 78)
            3 -> Color.rgb(248, 244, 238)
            4 -> Color.rgb(218, 154, 92)
            5 -> Color.rgb(248, 246, 242)
            6 -> Color.rgb(107, 168, 120)
            7 -> Color.rgb(218, 108, 56)
            else -> Color.rgb(242, 235, 224)
        }
        val outlineColor = Color.rgb(32, 30, 36)
        val goldColor = Color.rgb(182, 141, 64)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bodyColor
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = outlineColor
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = goldColor
            style = Paint.Style.FILL
        }
        val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (petId == 2) goldColor else outlineColor
            style = Paint.Style.FILL
        }

        val bobY = when (frameIndex) {
            1, 2 -> -3f
            3, 21 -> -8f
            10, 25, 30, 31 -> 8f
            else -> 0f
        }

        // Ears
        val earL = Path().apply {
            moveTo(38f, 44f + bobY)
            lineTo(35f, 18f + bobY)
            lineTo(54f, 34f + bobY)
            close()
        }
        val earR = Path().apply {
            moveTo(70f, 34f + bobY)
            lineTo(86f, 18f + bobY)
            lineTo(86f, 44f + bobY)
            close()
        }
        canvas.drawPath(earL, fillPaint)
        canvas.drawPath(earL, strokePaint)
        canvas.drawPath(earR, fillPaint)
        canvas.drawPath(earR, strokePaint)

        // Body
        val bodyRect = RectF(44f, 68f + bobY, 86f, 106f + bobY)
        canvas.drawOval(bodyRect, fillPaint)
        canvas.drawOval(bodyRect, strokePaint)

        // Collar
        canvas.drawRoundRect(RectF(50f, 67f + bobY, 74f, 73f + bobY), 4f, 4f, accentPaint)

        // Head
        val headRect = RectF(34f, 28f + bobY, 88f, 74f + bobY)
        canvas.drawOval(headRect, fillPaint)
        canvas.drawOval(headRect, strokePaint)

        // Eyes facing left
        canvas.drawCircle(48f, 52f + bobY, 4f, eyePaint)
        canvas.drawCircle(68f, 52f + bobY, 4f, eyePaint)

        return bmp
    }
}
