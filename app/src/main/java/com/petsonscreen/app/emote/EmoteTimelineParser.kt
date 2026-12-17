package com.petsonscreen.app.emote

import android.content.Context
import kotlin.math.floor

object EmoteTimelineParser {

    fun parseFromAssets(context: Context, timelineAssetPath: String): Result<EmoteDefinition> = runCatching {
        val jsonText = context.assets.open(timelineAssetPath).bufferedReader().use { it.readText() }
        val basePath = timelineAssetPath.substringBeforeLast('/', "")
        parseJson(jsonText, basePath).getOrThrow()
    }

    fun parseJson(jsonText: String, defaultBasePath: String = ""): Result<EmoteDefinition> = runCatching {
        val root = PureJsonParser(jsonText).parseObject()
        val id = root.reqString("id")
        val name = root.reqString("name")
        val subtitle = root.optString("subtitle", "")
        val badgeText = root.optString("badgeText", "")
        val durationMs = root.reqLong("durationMs").coerceAtLeast(500L)
        val targetFps = root.optInt("targetFps", 30).coerceIn(15, 60)
        val allowSlowMotion = root.optBool("allowSlowMotion", true)
        val basePath = root.optString("basePath", defaultBasePath)

        val allowedPetsArr = root.optArray("allowedPetIds")
        val allowedPetIds = if (allowedPetsArr.isNotEmpty()) {
            allowedPetsArr.mapNotNull { (it as? JsonVal.Num)?.asInt() }
        } else {
            listOf(SHERU_BHAI_PET_ID)
        }

        val layers = root.optArray("layers").mapNotNull { item ->
            (item as? JsonVal.Obj)?.let { parseLayer(it, basePath, durationMs) }
        }.sortedBy { it.zIndex }

        val emitters = root.optArray("particleEmitters").mapNotNull { item ->
            (item as? JsonVal.Obj)?.let { parseEmitter(it, durationMs) }
        }

        val audioCues = root.optArray("audioCues").mapNotNull { item ->
            (item as? JsonVal.Obj)?.let { parseAudioCue(it, basePath) }
        }.sortedBy { it.atMs }

        val timeSegments = root.optArray("timeSegments").mapNotNull { item ->
            (item as? JsonVal.Obj)?.let { obj ->
                TimeScaleSegment(
                    startMs = obj.reqLong("startMs").coerceIn(0L, durationMs),
                    endMs = obj.reqLong("endMs").coerceIn(0L, durationMs),
                    timeScale = obj.optFloat("timeScale", 1f).coerceIn(0.15f, 3.0f)
                )
            }
        }

        EmoteDefinition(
            id = id,
            name = name,
            subtitle = subtitle,
            badgeText = badgeText,
            allowedPetIds = allowedPetIds,
            durationMs = durationMs,
            targetFps = targetFps,
            allowSlowMotion = allowSlowMotion,
            basePath = basePath,
            layers = layers,
            particleEmitters = emitters,
            audioCues = audioCues,
            timeSegments = timeSegments
        )
    }

    private fun parseLayer(obj: JsonVal.Obj, basePath: String, durationMs: Long): EmoteLayerSpec {
        val sequence = obj.optArray("assetSequence").mapNotNull { item ->
            val rel = (item as? JsonVal.Str)?.value ?: return@mapNotNull null
            if (basePath.isBlank() || rel.startsWith(basePath)) rel else "$basePath/$rel"
        }
        val keyframes = obj.optArray("keyframes").mapNotNull { item ->
            (item as? JsonVal.Obj)?.let(::parseKeyframe)
        }.sortedBy { it.atMs }

        return EmoteLayerSpec(
            id = obj.reqString("id"),
            type = EmoteLayerType.fromString(obj.optString("type", "")),
            zIndex = obj.optInt("zIndex", 0),
            startMs = obj.optLong("startMs", 0L).coerceIn(0L, durationMs),
            endMs = obj.optLong("endMs", durationMs).coerceIn(0L, durationMs),
            widthDp = obj.optFloat("widthDp", 96f),
            heightDp = obj.optFloat("heightDp", 96f),
            assetSequence = sequence,
            frameFps = obj.optFloat("frameFps", 10f).coerceAtLeast(1f),
            frameMode = FramePlaybackMode.fromString(obj.optString("frameMode", "")),
            flipWithSideDir = obj.optBool("flipWithSideDir", true),
            baseFlipX = obj.optBool("baseFlipX", false),
            continuousSpinDegPerSec = obj.optFloat("continuousSpinDegPerSec", 0f),
            keyframes = keyframes
        )
    }

    private fun parseKeyframe(obj: JsonVal.Obj): EmoteKeyframe {
        return EmoteKeyframe(
            atMs = obj.reqLong("atMs").coerceAtLeast(0L),
            screenXWeight = obj.optFloat("screenXWeight", 0f),
            petXWeight = obj.optFloat("petXWeight", 1f),
            dxDp = obj.optFloat("dxDp", 0f),
            screenYWeight = obj.optFloat("screenYWeight", 0f),
            petYWeight = obj.optFloat("petYWeight", 1f),
            dyDp = obj.optFloat("dyDp", 0f),
            scaleX = obj.optFloat("scaleX", 1f),
            scaleY = obj.optFloat("scaleY", 1f),
            rotationDeg = obj.optFloat("rotationDeg", 0f),
            opacity = obj.optFloat("opacity", 1f).coerceIn(0f, 1f),
            easing = EasingType.fromString(obj.optString("easing", ""))
        )
    }

    private fun parseEmitter(obj: JsonVal.Obj, durationMs: Long): ParticleEmitterSpec {
        return ParticleEmitterSpec(
            id = obj.reqString("id"),
            type = EmoteParticleType.fromString(obj.optString("type", "")),
            zIndex = obj.optInt("zIndex", 5),
            startMs = obj.optLong("startMs", 0L).coerceIn(0L, durationMs),
            endMs = obj.optLong("endMs", durationMs).coerceIn(0L, durationMs),
            ratePerSec = obj.optFloat("ratePerSec", 12f).coerceAtLeast(0f),
            burstCount = obj.optInt("burstCount", 0).coerceAtLeast(0),
            screenXWeight = obj.optFloat("screenXWeight", 0f),
            petXWeight = obj.optFloat("petXWeight", 1f),
            dxDp = obj.optFloat("dxDp", 0f),
            screenYWeight = obj.optFloat("screenYWeight", 0f),
            petYWeight = obj.optFloat("petYWeight", 1f),
            dyDp = obj.optFloat("dyDp", 0f),
            spreadXDp = obj.optFloat("spreadXDp", 40f),
            spreadYDp = obj.optFloat("spreadYDp", 16f),
            minVelXDp = obj.optFloat("minVelXDp", -30f),
            maxVelXDp = obj.optFloat("maxVelXDp", 30f),
            minVelYDp = obj.optFloat("minVelYDp", -60f),
            maxVelYDp = obj.optFloat("maxVelYDp", -10f),
            gravityDp = obj.optFloat("gravityDp", 180f),
            drag = obj.optFloat("drag", 0.98f),
            minSizeDp = obj.optFloat("minSizeDp", 10f),
            maxSizeDp = obj.optFloat("maxSizeDp", 24f),
            minLifeMs = obj.optLong("minLifeMs", 800L).coerceAtLeast(100L),
            maxLifeMs = obj.optLong("maxLifeMs", 1800L).coerceAtLeast(100L),
            alphaStart = obj.optFloat("alphaStart", 0.95f).coerceIn(0f, 1f),
            alphaEnd = obj.optFloat("alphaEnd", 0f).coerceIn(0f, 1f),
            spinDegPerSec = obj.optFloat("spinDegPerSec", 90f),
            respectSlowMotion = obj.optBool("respectSlowMotion", true)
        )
    }

    private fun parseAudioCue(obj: JsonVal.Obj, basePath: String): AudioCueSpec? {
        val type = EmoteSoundType.fromString(obj.optString("soundType", "")) ?: return null
        val relAsset = obj.optString("assetPath", "").takeIf { it.isNotBlank() }
        val resolvedAsset = relAsset?.let {
            if (basePath.isBlank() || it.startsWith(basePath)) it else "$basePath/$it"
        }
        return AudioCueSpec(
            id = obj.reqString("id"),
            atMs = obj.reqLong("atMs").coerceAtLeast(0L),
            endMs = obj.optLongOrNull("endMs"),
            soundType = type,
            assetPath = resolvedAsset,
            volume = obj.optFloat("volume", 0.85f).coerceIn(0f, 1f),
            loop = obj.optBool("loop", false)
        )
    }

    fun evaluateLayer(
        layer: EmoteLayerSpec,
        elapsedMs: Long,
        anchor: EmoteSceneAnchor
    ): EvaluatedLayerState? {
        if (elapsedMs < layer.startMs || elapsedMs > layer.endMs) return null
        if (layer.assetSequence.isEmpty() || layer.keyframes.isEmpty()) return null

        val kfs = layer.keyframes
        val (k0, k1, rawProgress) = findKeyframeSpan(kfs, elapsedMs)
        val eased = k1.easing.transform(rawProgress)

        val sxW = lerp(k0.screenXWeight, k1.screenXWeight, eased)
        val pxW = lerp(k0.petXWeight, k1.petXWeight, eased)
        val dxDp = lerp(k0.dxDp, k1.dxDp, eased)

        val syW = lerp(k0.screenYWeight, k1.screenYWeight, eased)
        val pyW = lerp(k0.petYWeight, k1.petYWeight, eased)
        val dyDp = lerp(k0.dyDp, k1.dyDp, eased)

        val cx = anchor.resolveX(sxW, pxW, dxDp)
        val cy = anchor.resolveY(syW, pyW, dyDp)

        val scaleX = lerp(k0.scaleX, k1.scaleX, eased)
        val scaleY = lerp(k0.scaleY, k1.scaleY, eased)
        val baseRot = lerp(k0.rotationDeg, k1.rotationDeg, eased)
        val layerElapsedSec = (elapsedMs - layer.startMs).coerceAtLeast(0L) / 1000f
        val spinRot = layer.continuousSpinDegPerSec * layerElapsedSec
        val totalRot = (baseRot + spinRot) * if (layer.flipWithSideDir && anchor.sideDir < 0f) -1f else 1f
        val opacity = lerp(k0.opacity, k1.opacity, eased).coerceIn(0f, 1f)
        if (opacity <= 0.01f) return null

        val frameIdx = selectFrameIndex(
            count = layer.assetSequence.size,
            layerElapsedSec = layerElapsedSec,
            fps = layer.frameFps,
            mode = layer.frameMode
        )

        val flipX = if (layer.flipWithSideDir && anchor.sideDir < 0f) !layer.baseFlipX else layer.baseFlipX

        return EvaluatedLayerState(
            spec = layer,
            assetPath = layer.assetSequence[frameIdx],
            centerX = cx,
            centerY = cy,
            widthPx = layer.widthDp * anchor.density,
            heightPx = layer.heightDp * anchor.density,
            scaleX = scaleX,
            scaleY = scaleY,
            rotationDeg = totalRot,
            opacity = opacity,
            flipX = flipX
        )
    }

    fun selectFrameIndex(
        count: Int,
        layerElapsedSec: Float,
        fps: Float,
        mode: FramePlaybackMode
    ): Int {
        if (count <= 1) return 0
        val raw = floor((layerElapsedSec * fps).toDouble()).toInt().coerceAtLeast(0)
        return when (mode) {
            FramePlaybackMode.LOOP_FPS -> raw % count
            FramePlaybackMode.ONCE_HOLD_LAST -> raw.coerceAtMost(count - 1)
            FramePlaybackMode.PING_PONG -> {
                val period = (count - 1) * 2
                if (period <= 0) 0 else {
                    val m = raw % period
                    if (m < count) m else period - m
                }
            }
        }
    }

    private fun findKeyframeSpan(
        keyframes: List<EmoteKeyframe>,
        elapsedMs: Long
    ): Triple<EmoteKeyframe, EmoteKeyframe, Float> {
        if (keyframes.size == 1 || elapsedMs <= keyframes.first().atMs) {
            val first = keyframes.first()
            return Triple(first, first, 0f)
        }
        if (elapsedMs >= keyframes.last().atMs) {
            val last = keyframes.last()
            return Triple(last, last, 1f)
        }
        for (i in 0 until keyframes.size - 1) {
            val a = keyframes[i]
            val b = keyframes[i + 1]
            if (elapsedMs in a.atMs..b.atMs) {
                val span = (b.atMs - a.atMs).coerceAtLeast(1L).toFloat()
                val t = ((elapsedMs - a.atMs) / span).coerceIn(0f, 1f)
                return Triple(a, b, t)
            }
        }
        val last = keyframes.last()
        return Triple(last, last, 1f)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private sealed interface JsonVal {
        data class Obj(val fields: Map<String, JsonVal>) : JsonVal {
            fun reqString(key: String): String =
                (fields[key] as? Str)?.value ?: throw IllegalArgumentException("Missing string '$key'")
            fun optString(key: String, default: String): String = (fields[key] as? Str)?.value ?: default
            fun reqLong(key: String): Long =
                (fields[key] as? Num)?.asLong() ?: throw IllegalArgumentException("Missing number '$key'")
            fun optLong(key: String, default: Long): Long = (fields[key] as? Num)?.asLong() ?: default
            fun optLongOrNull(key: String): Long? = (fields[key] as? Num)?.asLong()
            fun optInt(key: String, default: Int): Int = (fields[key] as? Num)?.asInt() ?: default
            fun optFloat(key: String, default: Float): Float = (fields[key] as? Num)?.asFloat() ?: default
            fun optBool(key: String, default: Boolean): Boolean = (fields[key] as? Bool)?.value ?: default
            fun optArray(key: String): List<JsonVal> = (fields[key] as? Arr)?.items ?: emptyList()
        }
        data class Arr(val items: List<JsonVal>) : JsonVal
        data class Str(val value: String) : JsonVal
        data class Num(val raw: Double) : JsonVal {
            fun asLong(): Long = raw.toLong()
            fun asInt(): Int = raw.toInt()
            fun asFloat(): Float = raw.toFloat()
        }
        data class Bool(val value: Boolean) : JsonVal
        data object Null : JsonVal
    }

    private class PureJsonParser(private val src: String) {
        private var pos = 0

        fun parseObject(): JsonVal.Obj {
            skipWs()
            expect('{')
            val map = LinkedHashMap<String, JsonVal>()
            skipWs()
            if (peek() == '}') {
                pos++
                return JsonVal.Obj(map)
            }
            while (true) {
                skipWs()
                val key = parseString()
                skipWs()
                expect(':')
                skipWs()
                map[key] = parseValue()
                skipWs()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return JsonVal.Obj(map)
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at pos $pos")
                }
            }
        }

        private fun parseArray(): JsonVal.Arr {
            expect('[')
            val list = ArrayList<JsonVal>()
            skipWs()
            if (peek() == ']') {
                pos++
                return JsonVal.Arr(list)
            }
            while (true) {
                skipWs()
                list.add(parseValue())
                skipWs()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return JsonVal.Arr(list)
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at pos $pos")
                }
            }
        }

        private fun parseValue(): JsonVal {
            skipWs()
            return when (val c = peek()) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> JsonVal.Str(parseString())
                't' -> { expectLiteral("true"); JsonVal.Bool(true) }
                'f' -> { expectLiteral("false"); JsonVal.Bool(false) }
                'n' -> { expectLiteral("null"); JsonVal.Null }
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected char '$c' at pos $pos")
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = src[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val hex = src.substring(pos, pos + 4)
                                pos += 4
                                sb.append(hex.toInt(16).toChar())
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseNumber(): JsonVal.Num {
            val start = pos
            if (src[pos] == '-') pos++
            while (pos < src.length && (src[pos] in '0'..'9' || src[pos] == '.' || src[pos] == 'e' || src[pos] == 'E' || src[pos] == '+' || src[pos] == '-')) {
                if ((src[pos] == '+' || src[pos] == '-') && src[pos - 1] != 'e' && src[pos - 1] != 'E') break
                pos++
            }
            return JsonVal.Num(src.substring(start, pos).toDouble())
        }

        private fun expect(ch: Char) {
            if (pos >= src.length || src[pos] != ch) {
                throw IllegalArgumentException("Expected '$ch' at pos $pos")
            }
            pos++
        }

        private fun expectLiteral(lit: String) {
            if (!src.startsWith(lit, pos)) throw IllegalArgumentException("Expected '$lit' at pos $pos")
            pos += lit.length
        }

        private fun peek(): Char = if (pos < src.length) src[pos] else '\u0000'

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
    }
}

object EmoteCatalog {
    val entries: List<EmoteCatalogEntry> = listOf(
        EmoteCatalogEntry(
            id = "billionaires_command",
            name = "Billionaire's Command",
            subtitle = "Chopper drop, panther escort & golden rain",
            badgeText = "20s · Epic",
            allowedPetIds = listOf(SHERU_BHAI_PET_ID),
            timelineAssetPath = "emotes/billionaires_command/timeline.json"
        )
    )

    fun emotesForPet(petId: Int): List<EmoteCatalogEntry> {
        return entries.filter { petId in it.allowedPetIds }
    }

    fun hasEmotes(petId: Int): Boolean = petId == SHERU_BHAI_PET_ID && emotesForPet(petId).isNotEmpty()
}
