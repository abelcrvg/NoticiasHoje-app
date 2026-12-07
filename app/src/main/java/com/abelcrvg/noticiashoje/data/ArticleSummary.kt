package com.abelcrvg.noticiashoje.data

import java.text.Normalizer
import java.util.Locale
import kotlin.math.ceil

/**
 * Resumo rápido extrativo, gerado localmente a partir dos blocos já
 * extraídos (sem IA externa e sem rede). Recalculado sobre os blocos
 * exibidos, então funciona igual no texto original e no traduzido.
 */
object ArticleSummaryGenerator {

    /** Tempo estimado de leitura em minutos (mínimo 1). */
    fun readingMinutes(content: ArticleContent): Int {
        val words = content.blocks.sumOf { block ->
            when (block) {
                is ArticleBlock.Paragraph -> countWords(block.text)
                is ArticleBlock.Heading -> countWords(block.text)
                is ArticleBlock.Quote -> countWords(block.text)
                is ArticleBlock.ListBlock -> block.items.sumOf { countWords(it) }
                is ArticleBlock.Image -> 0
            }
        }
        if (words == 0) return 1
        return ceil(words / WORDS_PER_MINUTE.toDouble()).toInt().coerceAtLeast(1)
    }

    /**
     * Até [maxBullets] frases/parágrafos representativos, na ordem em que
     * aparecem na matéria. Retorna vazio para textos curtos, onde o resumo
     * só repetiria o conteúdo.
     */
    fun generate(content: ArticleContent, maxBullets: Int = 3): List<String> {
        val paragraphs = content.blocks
            .filterIsInstance<ArticleBlock.Paragraph>()
            .map { it.text.replace(WHITESPACE, " ").trim() }
            .filter { it.length >= MIN_PARAGRAPH_CHARS }
            .distinctBy { normalize(it) }

        val totalChars = paragraphs.sumOf { it.length }
        if (paragraphs.size < MIN_PARAGRAPHS || totalChars < MIN_TOTAL_CHARS) {
            return emptyList()
        }

        // Não repete o subtítulo no resumo.
        val subtitle = content.subtitle?.let { normalize(it) }.orEmpty()
        val candidates = paragraphs.filter { paragraph ->
            subtitle.isBlank() ||
                (!normalize(paragraph).contains(subtitle) &&
                    !subtitle.contains(normalize(paragraph).take(80)))
        }
        if (candidates.size < MIN_PARAGRAPHS) return emptyList()

        return candidates
            .mapIndexed { index, text -> index to text }
            .sortedByDescending { (index, text) -> score(index, text) }
            .take(maxBullets)
            .sortedBy { it.first }
            .map { shorten(it.second) }
            .distinct()
    }

    private fun score(index: Int, text: String): Int {
        val lengthScore = when {
            text.length in 120..420 -> 30
            text.length in 80..550 -> 20
            else -> 10
        }
        // O começo da matéria costuma concentrar o essencial (lide).
        val positionScore = (24 - index.coerceAtMost(24)) * 2
        val normalized = normalize(text)
        val signalScore = SIGNALS.count { normalized.contains(it) } * 5
        val numberScore = if (text.any { it.isDigit() }) 4 else 0
        return lengthScore + positionScore + signalScore + numberScore
    }

    private fun shorten(text: String): String {
        if (text.length <= MAX_BULLET_CHARS) return text
        val boundary = text.substring(0, MAX_BULLET_CHARS)
            .lastIndexOfAny(charArrayOf('.', '!', '?', ';', ':'))
        return if (boundary >= 120) {
            text.substring(0, boundary + 1)
        } else {
            text.substring(0, MAX_BULLET_CHARS - 3).trimEnd() + "…"
        }
    }

    private fun countWords(text: String): Int =
        text.split(WHITESPACE).count { it.isNotBlank() }

    private fun normalize(text: String): String {
        val noDiacritics = Normalizer.normalize(
            text.lowercase(Locale.ROOT), Normalizer.Form.NFD
        ).replace(DIACRITICS, "")
        return noDiacritics.replace(NON_ALNUM, " ").trim()
    }

    private const val WORDS_PER_MINUTE = 200
    private const val MIN_PARAGRAPHS = 4
    private const val MIN_TOTAL_CHARS = 1_200
    private const val MIN_PARAGRAPH_CHARS = 70
    private const val MAX_BULLET_CHARS = 280

    private val WHITESPACE = Regex("\\s+")
    private val DIACRITICS = Regex("\\p{M}+")
    private val NON_ALNUM = Regex("[^a-z0-9]+")

    private val SIGNALS = listOf(
        "segundo", "de acordo", "anunciou", "informou", "disse", "afirmou",
        "governo", "empresa", "policia", "morreu", "venceu", "aprovou",
        "according", "said", "announced", "reported", "company", "government"
    )
}
