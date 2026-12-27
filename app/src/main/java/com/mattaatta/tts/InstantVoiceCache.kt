package com.mattaatta.tts

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.util.Locale

sealed class VoiceToken {
    abstract val cacheKey: String
    abstract val spokenText: String

    data class Number(val value: Int) : VoiceToken() {
        override val cacheKey: String get() = "n_$value"
        override val spokenText: String get() = value.toString()
    }

    data class Letter(val value: Char) : VoiceToken() {
        override val cacheKey: String get() = "l_$value"
        override val spokenText: String
            get() = when (value) {
                'A' -> "á"
                'B' -> "bê"
                'C' -> "cê"
                'D' -> "dê"
                'E' -> "é"
                else -> value.toString()
            }
    }

    data class LetterPhrase(val key: String, val phrase: String) : VoiceToken() {
        override val cacheKey: String get() = key
        override val spokenText: String get() = phrase
    }
}

object VoiceTokenParser {
    private val chunkSplitRegex = Regex("[\\s,;\\n\\r\\t/|]+")
    private val tokenRegex = Regex("([0-9]+|[A-Za-zÀ-ÿ]+)")

    /**
     * Analisa uma mensagem composta apenas por números (1..100) e letras (A..E).
     * Devolve grupos/pares preservando a estrutura original (ex.: "1B 2D" -> [[1, B], [2, D]]).
     * Se existir qualquer palavra/número fora do cache, devolve null para fallback ao TTS normal.
     */
    fun parsePairs(text: String): List<List<VoiceToken>>? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null

        val chunks = trimmed.split(chunkSplitRegex).filter { it.isNotBlank() }
        if (chunks.isEmpty()) return null

        val groups = mutableListOf<List<VoiceToken>>()
        for (rawChunk in chunks) {
            // Remove apenas traços/pontos que separam número e letra (ex.: "1-A" ou "1.A")
            val cleaned = rawChunk.replace("-", "").replace(".", "").replace(")", "").replace("(", "")
            if (cleaned.isEmpty()) continue

            val matches = tokenRegex.findAll(cleaned).map { it.value }.toList()
            if (matches.isEmpty()) return null

            val reconstructed = matches.joinToString("")
            if (reconstructed.length != cleaned.length) return null

            val groupTokens = mutableListOf<VoiceToken>()
            for (part in matches) {
                val asInt = part.toIntOrNull()
                if (asInt != null) {
                    if (asInt in 1..100) {
                        groupTokens.add(VoiceToken.Number(asInt))
                    } else {
                        return null
                    }
                } else {
                    // Cada letra deve pertencer a A..E
                    for (ch in part.uppercase(Locale.ROOT)) {
                        if (ch in 'A'..'E') {
                            groupTokens.add(VoiceToken.Letter(ch))
                        } else {
                            return null
                        }
                    }
                }
            }
            if (groupTokens.isNotEmpty()) {
                groups.add(groupTokens)
            }
        }
        if (groups.isEmpty()) return null

        // Junta automaticamente pares separados por espaço, ex.: "100 E" -> [[100, E]]
        val merged = mutableListOf<List<VoiceToken>>()
        var i = 0
        while (i < groups.size) {
            val cur = groups[i]
            val next = groups.getOrNull(i + 1)
            if (cur.size == 1 && cur[0] is VoiceToken.Number &&
                next != null && next.size == 1 && next[0] is VoiceToken.Letter
            ) {
                merged.add(listOf(cur[0], next[0]))
                i += 2
            } else {
                merged.add(cur)
                i += 1
            }
        }
        return merged
    }
}

object InstantVoiceCache {
    private const val TAG = "InstantVoiceCache"
    private const val CACHE_DIR_NAME = "voice_cache"

    val LETTER_B_BEBE = VoiceToken.LetterPhrase("l_B_bebe", "bê de bebé")
    val LETTER_D_DEDO = VoiceToken.LetterPhrase("l_D_dedo", "dê de dedo")

    val allTokens: List<VoiceToken> = buildList {
        for (n in 1..100) add(VoiceToken.Number(n))
        for (c in 'A'..'E') add(VoiceToken.Letter(c))
        add(LETTER_B_BEBE)
        add(LETTER_D_DEDO)
    }

    val totalCount: Int get() = allTokens.size // 107

    fun resolveFile(context: Context, token: VoiceToken, bAsBebe: Boolean, dAsDedo: Boolean): File {
        if (token is VoiceToken.Letter) {
            if (token.value == 'B' && bAsBebe) {
                val variant = fileFor(context, LETTER_B_BEBE)
                if (variant.exists() && variant.length() > 100L) return variant
            }
            if (token.value == 'D' && dAsDedo) {
                val variant = fileFor(context, LETTER_D_DEDO)
                if (variant.exists() && variant.length() > 100L) return variant
            }
        }
        return fileFor(context, token)
    }

    var isPreparing by mutableStateOf(false)
        private set

    var readyCount by mutableStateOf(0)
        private set

    var statusMessage by mutableStateOf<String?>(null)
        private set

    private val mainHandler = Handler(Looper.getMainLooper())
    private var synthTts: TextToSpeech? = null

    fun cacheDir(context: Context): File =
        File(context.applicationContext.filesDir, CACHE_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }

    fun fileFor(context: Context, token: VoiceToken): File =
        File(cacheDir(context), "${token.cacheKey}.wav")

    fun refreshStatus(context: Context): Int {
        val count = allTokens.count { fileFor(context, it).let { f -> f.exists() && f.length() > 100L } }
        readyCount = count
        return count
    }

    fun isReady(context: Context): Boolean {
        if (readyCount == totalCount) return true
        return refreshStatus(context) == totalCount
    }

    /**
     * Verifica se todos os ficheiros necessários para os [pairs] desta mensagem existem no cache,
     * sem exigir que todos os 107 ficheiros estejam presentes.
     */
    fun canPlayPairs(
        context: Context,
        pairs: List<List<VoiceToken>>,
        bAsBebe: Boolean,
        dAsDedo: Boolean
    ): Boolean {
        if (pairs.isEmpty()) return false
        return pairs.all { group ->
            group.all { token ->
                val f = resolveFile(context, token, bAsBebe, dAsDedo)
                f.exists() && f.length() > 100L
            }
        }
    }

    fun prepareCache(context: Context, forceRegenerate: Boolean = false) {
        if (isPreparing) return
        val ctx = context.applicationContext
        val queue = ArrayDeque<VoiceToken>(
            if (forceRegenerate) allTokens else allTokens.filter {
                val f = fileFor(ctx, it)
                !f.exists() || f.length() <= 100L
            }
        )

        if (queue.isEmpty()) {
            refreshStatus(ctx)
            statusMessage = "Voz instantânea pronta ($totalCount/$totalCount)."
            return
        }

        isPreparing = true
        statusMessage = "A inicializar motor de voz..."

        synthTts?.stop()
        synthTts?.shutdown()
        synthTts = TextToSpeech(ctx) { status ->
            mainHandler.post {
                if (status != TextToSpeech.SUCCESS) {
                    isPreparing = false
                    statusMessage = "Falha ao inicializar TTS (código $status)."
                    synthTts = null
                    return@post
                }
                val engine = synthTts ?: run {
                    isPreparing = false
                    statusMessage = "Motor TTS indisponível."
                    return@post
                }
                val chosen = listOf("pt-PT", "pt-BR", "pt")
                    .map { Locale.forLanguageTag(it) }
                    .firstOrNull { engine.isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE }
                if (chosen != null) {
                    engine.language = chosen
                }
                engine.setSpeechRate(1.0f)

                var doneCount = totalCount - queue.size
                readyCount = doneCount
                statusMessage = "A gerar áudios locais ($doneCount/$totalCount)..."

                fun synthesizeNext() {
                    val token = queue.removeFirstOrNull()
                    if (token == null) {
                        engine.stop()
                        engine.shutdown()
                        synthTts = null
                        isPreparing = false
                        val finalCount = refreshStatus(ctx)
                        statusMessage = if (finalCount == totalCount) {
                            "Voz instantânea pronta ($finalCount/$totalCount)!"
                        } else {
                            "Concluído parcialmente ($finalCount/$totalCount). Tente novamente."
                        }
                        return
                    }
                    val outFile = fileFor(ctx, token)
                    val uttId = "cache_${token.cacheKey}"
                    val res = engine.synthesizeToFile(token.spokenText, null, outFile, uttId)
                    if (res == TextToSpeech.ERROR) {
                        Log.w(TAG, "synthesizeToFile ERROR for ${token.cacheKey}")
                        mainHandler.postDelayed({ synthesizeNext() }, 30L)
                    }
                }

                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post {
                            doneCount++
                            readyCount = doneCount.coerceAtMost(totalCount)
                            statusMessage = "A gerar áudios locais ($readyCount/$totalCount)..."
                            synthesizeNext()
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post {
                            Log.w(TAG, "onError synthesizing $utteranceId")
                            synthesizeNext()
                        }
                    }
                })

                synthesizeNext()
            }
        }
    }
}
