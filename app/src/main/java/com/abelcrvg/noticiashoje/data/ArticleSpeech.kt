package com.abelcrvg.noticiashoje.data

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Estado da leitura em voz alta de uma notícia. */
enum class SpeechState {
    IDLE,
    PREPARING,
    SPEAKING,
    PAUSED,
    ERROR
}

/**
 * Lê título + texto da notícia em voz alta com o TextToSpeech do
 * próprio Android, em português brasileiro, sem nuvem nem permissão.
 *
 * O texto é falado em blocos curtos (frases), para não estourar o
 * limite do TTS e para pausar/continuar fazer sentido: pausar para a
 * fala e guarda o bloco atual; continuar relê a partir dele. Trocar
 * de notícia ou sair do leitor chama [stop]/[shutdown].
 */
class ArticleSpeaker(
    context: Context,
    private val onStateChange: (SpeechState, String?) -> Unit
) {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var ready = false
    private var initializing = false
    private var chunks: List<String> = emptyList()
    private var currentChunk = 0
    private var pendingStart = false
    private var speechRate = 1.0f
    private var state = SpeechState.IDLE

    /** Começa (ou recomeça) a leitura do conteúdo exibido. */
    fun speak(content: ArticleContent, rate: Float) {
        chunks = speechChunks(content)
        currentChunk = 0
        speechRate = rate.coerceIn(MIN_RATE, MAX_RATE)
        if (chunks.isEmpty()) {
            update(SpeechState.ERROR, "Esta notícia não tem texto para ouvir.")
            return
        }
        pendingStart = true
        update(SpeechState.PREPARING, null)
        ensureTts()
        if (ready) startFromCurrentChunk()
    }

    /** Pausa guardando o bloco atual para continuar depois. */
    fun pause() {
        if (state != SpeechState.SPEAKING && state != SpeechState.PREPARING) return
        pendingStart = false
        tts?.stop()
        update(SpeechState.PAUSED, null)
    }

    /** Continua do bloco em que pausou, na velocidade atual. */
    fun resume(rate: Float) {
        if (state != SpeechState.PAUSED) return
        speechRate = rate.coerceIn(MIN_RATE, MAX_RATE)
        pendingStart = true
        update(SpeechState.PREPARING, null)
        ensureTts()
        if (ready) startFromCurrentChunk()
    }

    /** Para e volta ao início. */
    fun stop() {
        pendingStart = false
        currentChunk = 0
        tts?.stop()
        if (state != SpeechState.IDLE) update(SpeechState.IDLE, null)
    }

    /**
     * Ajusta a velocidade. Vale para os próximos blocos e para quando
     * continuar de uma pausa; o bloco já falando não é interrompido.
     */
    fun setRate(rate: Float) {
        speechRate = rate.coerceIn(MIN_RATE, MAX_RATE)
        if (ready) tts?.setSpeechRate(speechRate)
    }

    /** Libera o motor de voz. Chamado ao sair do leitor. */
    fun shutdown() {
        pendingStart = false
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
        initializing = false
        state = SpeechState.IDLE
    }

    private fun ensureTts() {
        if (tts != null || initializing) return
        initializing = true
        tts = TextToSpeech(appContext) { status ->
            initializing = false
            if (status != TextToSpeech.SUCCESS) {
                fail("A leitura em voz alta não está disponível neste aparelho.")
                return@TextToSpeech
            }
            val engine = tts
            if (engine == null) {
                fail("A leitura em voz alta não está disponível neste aparelho.")
                return@TextToSpeech
            }
            val languageResult = engine.setLanguage(PT_BR)
            if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                languageResult == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                fail(
                    "Não há voz em português brasileiro instalada neste " +
                        "aparelho. Instale uma voz pt-BR nas configurações " +
                        "de texto para voz do Android e tente de novo."
                )
                return@TextToSpeech
            }
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    chunkIndex(utteranceId)?.let { currentChunk = it }
                }

                override fun onDone(utteranceId: String?) {
                    val index = chunkIndex(utteranceId) ?: return
                    if (state == SpeechState.SPEAKING &&
                        index >= chunks.lastIndex
                    ) {
                        currentChunk = 0
                        update(SpeechState.IDLE, null)
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    onSpeechError()
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    onSpeechError()
                }
            })
            ready = true
            if (pendingStart) startFromCurrentChunk()
        }
    }

    private fun startFromCurrentChunk() {
        val engine = tts ?: return
        pendingStart = false
        engine.stop()
        engine.setSpeechRate(speechRate)
        var queued = false
        for (index in currentChunk until chunks.size) {
            val result = engine.speak(
                chunks[index],
                if (index == currentChunk) {
                    TextToSpeech.QUEUE_FLUSH
                } else {
                    TextToSpeech.QUEUE_ADD
                },
                Bundle(),
                utteranceId(index)
            )
            if (result == TextToSpeech.SUCCESS) queued = true
        }
        if (queued) {
            update(SpeechState.SPEAKING, null)
        } else {
            fail("Não foi possível iniciar a leitura em voz alta.")
        }
    }

    private fun onSpeechError() {
        // Erro depois de pausar/parar não vira aviso na tela.
        if (state == SpeechState.SPEAKING || state == SpeechState.PREPARING) {
            fail("A leitura em voz alta foi interrompida. Tente de novo.")
        }
    }

    private fun fail(message: String) {
        pendingStart = false
        ready = false
        tts?.stop()
        tts?.shutdown()
        tts = null
        update(SpeechState.ERROR, message)
    }

    private fun update(newState: SpeechState, message: String?) {
        state = newState
        onStateChange(newState, message)
    }

    private fun utteranceId(index: Int): String = "noticia-$index"

    private fun chunkIndex(utteranceId: String?): Int? =
        utteranceId?.removePrefix("noticia-")?.toIntOrNull()

    companion object {
        const val MIN_RATE = 0.75f
        const val MAX_RATE = 1.5f
        private val PT_BR: Locale = Locale("pt", "BR")
    }
}

/**
 * Texto falado: título, subtítulo e blocos de texto exibidos (inclusive
 * traduzidos, quando é o texto traduzido que está na tela), quebrados
 * em frases/blocos curtos.
 */
fun speechChunks(content: ArticleContent): List<String> {
    val parts = mutableListOf<String>()
    parts += content.title
    content.subtitle?.takeIf { it.isNotBlank() }?.let { parts += it }
    for (block in content.blocks) {
        when (block) {
            is ArticleBlock.Paragraph -> parts += block.text
            is ArticleBlock.Heading -> parts += block.text
            is ArticleBlock.Quote -> parts += block.text
            is ArticleBlock.ListBlock -> parts += block.items
            is ArticleBlock.Image -> Unit // legenda de foto não é lida
        }
    }
    return parts
        .map { it.replace(Regex("\\s+"), " ").trim() }
        .filter { it.isNotBlank() }
        .flatMap { splitSpeechText(it) }
}

private fun splitSpeechText(text: String): List<String> {
    if (text.length <= MAX_CHUNK_CHARS) return listOf(text)
    val sentences = text.split(Regex("(?<=[.!?…])\\s+"))
    val chunks = mutableListOf<String>()
    var current = StringBuilder()
    fun flush() {
        if (current.isNotBlank()) chunks += current.toString().trim()
        current = StringBuilder()
    }
    for (sentence in sentences) {
        if (sentence.length > MAX_CHUNK_CHARS) {
            flush()
            chunks += splitLongSentence(sentence)
        } else if (current.length + sentence.length + 1 > MAX_CHUNK_CHARS) {
            flush()
            current.append(sentence)
        } else {
            if (current.isNotEmpty()) current.append(' ')
            current.append(sentence)
        }
    }
    flush()
    return chunks.filter { it.isNotBlank() }
}

private fun splitLongSentence(sentence: String): List<String> {
    val pieces = mutableListOf<String>()
    var rest = sentence.trim()
    while (rest.length > MAX_CHUNK_CHARS) {
        var cut = rest.lastIndexOf(", ", MAX_CHUNK_CHARS)
        if (cut < MAX_CHUNK_CHARS / 2) cut = rest.lastIndexOf(' ', MAX_CHUNK_CHARS)
        if (cut <= 0) cut = MAX_CHUNK_CHARS
        pieces += rest.substring(0, cut).trim()
        rest = rest.substring(cut).trim()
    }
    if (rest.isNotBlank()) pieces += rest
    return pieces
}

private const val MAX_CHUNK_CHARS = 350
