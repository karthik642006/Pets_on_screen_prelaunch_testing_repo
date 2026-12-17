package com.petsonscreen.app.emote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Collections

/**
 * Bounded, on-demand bitmap cache for emote frame sequences (PNG & WebP).
 * Decodes strictly off the main thread, keeps only a sliding lookahead window
 * in memory rather than preloading every frame at once, and releases all temporary
 * bitmaps when playback finishes or is cancelled.
 */
class EmoteAssetCache(
    maxCacheSizeKb: Int = DEFAULT_CACHE_KB,
    private val decodeDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val cacheLock = Any()
    private val inFlight = Collections.synchronizedSet(mutableSetOf<String>())
    private var scope = CoroutineScope(SupervisorJob() + decodeDispatcher)

    private val lruCache = object : LruCache<String, Bitmap>(maxCacheSizeKb.coerceAtLeast(512)) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    fun getIfCached(assetPath: String): Bitmap? {
        synchronized(cacheLock) {
            return lruCache.get(assetPath)
        }
    }

    /**
     * Requests decoding [assetPath] asynchronously off the main thread if not already cached.
     * Never blocks the UI / Choreographer thread.
     */
    fun requestAsync(context: Context, assetPath: String, onReady: (() -> Unit)? = null) {
        if (assetPath.isBlank()) return
        synchronized(cacheLock) {
            if (lruCache.get(assetPath) != null) return
        }
        if (!inFlight.add(assetPath)) return

        val appCtx = context.applicationContext
        scope.launch {
            try {
                val decoded = decodeAssetBitmap(appCtx, assetPath)
                if (decoded != null) {
                    synchronized(cacheLock) {
                        lruCache.put(assetPath, decoded)
                    }
                    onReady?.invoke()
                }
            } finally {
                inFlight.remove(assetPath)
            }
        }
    }

    /**
     * Prefetches only a small bounded lookahead window of upcoming frames for active layers
     * so we avoid loading all animation frames into memory simultaneously.
     */
    fun prefetchLookaheadWindow(
        context: Context,
        definition: EmoteDefinition,
        elapsedMs: Long,
        windowMs: Long = 1200L
    ) {
        val windowEnd = elapsedMs + windowMs
        definition.layers.forEach { layer ->
            if (layer.endMs < elapsedMs || layer.startMs > windowEnd) return@forEach
            if (layer.assetSequence.isEmpty()) return@forEach

            val startSec = (elapsedMs - layer.startMs).coerceAtLeast(0L) / 1000f
            val endSec = ((windowEnd - layer.startMs).coerceAtLeast(0L) / 1000f)
            val startIdx = EmoteTimelineParser.selectFrameIndex(
                layer.assetSequence.size, startSec, layer.frameFps, layer.frameMode
            )
            val endIdx = EmoteTimelineParser.selectFrameIndex(
                layer.assetSequence.size, endSec, layer.frameFps, layer.frameMode
            )
            val maxLookahead = minOf(layer.assetSequence.size, 4)
            var idx = startIdx
            var count = 0
            while (count < maxLookahead) {
                requestAsync(context, layer.assetSequence[idx])
                if (idx == endIdx) break
                idx = (idx + 1) % layer.assetSequence.size
                count++
            }
        }
    }

    /**
     * Preloads only the first frame of layers that appear immediately (within [initialWindowMs])
     * on a background thread before playback begins so the opening frame appears crisply.
     */
    suspend fun warmInitialFrames(
        context: Context,
        definition: EmoteDefinition,
        initialWindowMs: Long = 800L
    ) {
        val appCtx = context.applicationContext
        val initialPaths = definition.layers
            .filter { it.startMs <= initialWindowMs && it.assetSequence.isNotEmpty() }
            .map { it.assetSequence.first() }
            .distinct()

        kotlinx.coroutines.withContext(decodeDispatcher) {
            initialPaths.forEach { path ->
                val already = synchronized(cacheLock) { lruCache.get(path) != null }
                if (!already) {
                    decodeAssetBitmap(appCtx, path)?.let { bmp ->
                        synchronized(cacheLock) { lruCache.put(path, bmp) }
                    }
                }
            }
        }
    }

    private fun decodeAssetBitmap(context: Context, assetPath: String): Bitmap? {
        return runCatching {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = false
                inScaled = false
            }
            context.assets.open(assetPath).use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
        }.getOrNull()
    }

    fun currentSizeKb(): Int = synchronized(cacheLock) { lruCache.size() }

    fun releaseTemporaryAssets() {
        inFlight.clear()
        synchronized(cacheLock) {
            lruCache.evictAll()
        }
    }

    companion object {
        // Bounded 6 MB cache is plenty for active emote lookahead windows on mobile
        const val DEFAULT_CACHE_KB = 6 * 1024
    }
}
