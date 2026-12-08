package com.abelcrvg.noticiashoje.data

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Tradutor embutido inglês -> português brasileiro, no aparelho (ML Kit),
 * como no newsrss. O modelo de tradução é baixado sob demanda na primeira
 * utilização e depois funciona offline. A tradução é cacheada por artigo
 * em [TranslationCacheStore].
 */
class ArticleTranslator {

    /**
     * Traduz título, subtítulo e blocos de texto da matéria.
     * [onProgress] recebe mensagens de estado para a tela mostrar
     * ("Baixando modelo…", "Traduzindo…").
     */
    suspend fun translate(
        content: ArticleContent,
        onProgress: (String) -> Unit = {}
    ): ArticleContent = withContext(Dispatchers.Default) {
        val translator = Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.PORTUGUESE)
                .build()
        )
        try {
            onProgress("Baixando modelo de tradução…")
            translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).awaitTask()
            onProgress("Traduzindo a matéria…")

            val title = translator.translateText(content.title)
            val subtitle = content.subtitle?.let { translator.translateText(it) }
            val imageCaption = content.imageCaption?.let { translator.translateText(it) }
            // Os intervalos de formatação valem para o texto original;
            // no traduzido eles cairiam em trechos errados, então a
            // tradução é exibida sem formatação inline.
            val blocks = content.blocks.map { block ->
                when (block) {
                    is ArticleBlock.Paragraph -> block.copy(
                        text = translator.translateText(block.text),
                        spans = emptyList()
                    )
                    is ArticleBlock.Heading -> block.copy(
                        text = translator.translateText(block.text),
                        spans = emptyList()
                    )
                    is ArticleBlock.Quote -> block.copy(
                        text = translator.translateText(block.text),
                        spans = emptyList()
                    )
                    is ArticleBlock.ListBlock -> block.copy(
                        items = block.items.map { translator.translateText(it) },
                        itemSpans = block.items.map { emptyList() }
                    )
                    is ArticleBlock.Image -> block.copy(
                        caption = block.caption?.let { translator.translateText(it) }
                    )
                }
            }
            content.copy(
                title = title,
                subtitle = subtitle,
                imageCaption = imageCaption,
                blocks = blocks,
                note = listOfNotNull(
                    content.note,
                    "Traduzido automaticamente no aparelho (inglês → português)."
                ).joinToString(" ")
            )
        } finally {
            translator.close()
        }
    }

    /** Traduz textos longos em pedaços, respeitando o limite do ML Kit. */
    private suspend fun Translator.translateText(text: String): String {
        val clean = text.trim()
        if (clean.isEmpty()) return text
        if (clean.length <= MAX_CHUNK_CHARS) return translate(clean).awaitTask()
        val chunks = ArrayList<String>()
        var remaining = clean
        while (remaining.length > MAX_CHUNK_CHARS) {
            var cut = remaining.lastIndexOf(". ", MAX_CHUNK_CHARS)
            if (cut < MAX_CHUNK_CHARS / 2) cut = remaining.lastIndexOf(' ', MAX_CHUNK_CHARS)
            if (cut <= 0) cut = MAX_CHUNK_CHARS
            chunks += remaining.substring(0, cut + 1).trim()
            remaining = remaining.substring(cut + 1).trim()
        }
        if (remaining.isNotEmpty()) chunks += remaining
        return chunks.map { translate(it).awaitTask() }.joinToString(" ")
    }

    private companion object {
        const val MAX_CHUNK_CHARS = 4_000
    }
}

/** Converte uma Task do Play services/ML Kit em suspensão de coroutine. */
private suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitTask(): T =
    suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { result ->
            if (continuation.isActive) continuation.resume(result)
        }
        addOnFailureListener { error ->
            if (continuation.isActive) continuation.resumeWithException(error)
        }
        addOnCanceledListener {
            if (continuation.isActive) {
                continuation.resumeWithException(
                    IllegalStateException("Operação de tradução cancelada.")
                )
            }
        }
    }

/**
 * Heurística simples para saber se a matéria parece estar em inglês:
 * domínios conhecidos em inglês ou proporção de palavras comuns do inglês
 * bem maior que a do português no título + início do texto. Serve só para
 * destacar a ação "Traduzir"; a tradução manual continua disponível.
 */
fun looksEnglish(item: NewsItem, content: ArticleContent?): Boolean {
    val link = item.link.lowercase()
    val englishHosts = listOf(
        "bbc.com/news", "bbc.co.uk", "theverge.com", "cnn.com", "reuters.com",
        "apnews.com", "theguardian.com", "nytimes.com", "washingtonpost.com",
        "espn.com", "skysports.com", "ign.com", "gamespot.com", "pcgamer.com",
        "eurogamer.net", "techcrunch.com", "arstechnica.com", "wired.com"
    )
    if (englishHosts.any { it in link } && "br.ign.com" !in link) return true

    val sample = buildString {
        append(item.title).append(' ').append(item.summary).append(' ')
        content?.let {
            append(it.title).append(' ')
            append(it.subtitle.orEmpty()).append(' ')
            it.blocks.filterIsInstance<ArticleBlock.Paragraph>()
                .take(3)
                .forEach { block -> append(block.text).append(' ') }
        }
    }.lowercase()
    if (sample.length < 80) return false

    val words = sample.split(Regex("""[^a-zà-ÿ']+""")).filter { it.isNotBlank() }
    if (words.size < 15) return false
    val englishHits = words.count { it in ENGLISH_STOPWORDS }
    val portugueseHits = words.count { it in PORTUGUESE_STOPWORDS }
    return englishHits >= 6 && englishHits > portugueseHits * 2
}

private val ENGLISH_STOPWORDS = setOf(
    "the", "and", "of", "to", "in", "is", "was", "for", "with", "on", "at",
    "by", "an", "be", "this", "that", "from", "or", "it", "as", "are", "has",
    "have", "will", "after", "over", "new", "says", "said", "about", "into"
)

private val PORTUGUESE_STOPWORDS = setOf(
    "de", "a", "o", "que", "e", "do", "da", "em", "um", "para", "com", "não",
    "uma", "os", "no", "se", "na", "por", "mais", "as", "dos", "como", "mas",
    "ao", "ele", "das", "tem", "à", "seu", "sua", "ou", "ser", "quando"
)
