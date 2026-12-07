package com.abelcrvg.noticiashoje.data

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/** Mesma notícia publicada por fontes diferentes, agrupada num card só. */
data class NewsGroup(
    val primary: NewsItem,
    val others: List<NewsItem> = emptyList()
) {
    val sourceCount: Int get() = 1 + others.size
    val all: List<NewsItem> get() = listOf(primary) + others
}

/**
 * Agrupa manchetes muito parecidas de fontes diferentes, preservando a
 * ordem do feed (o primeiro item do grupo é o card principal). Critério
 * conservador: só agrupa títulos realmente semelhantes dentro de uma
 * janela de tempo, para não juntar notícias apenas do mesmo tema.
 */
fun groupSimilarNews(items: List<NewsItem>): List<NewsGroup> {
    val groups = mutableListOf<MutableList<Prepared>>()
    val prepared = items.map { Prepared(it) }

    for (candidate in prepared) {
        val recentStart = (groups.size - MAX_COMPARE_GROUPS).coerceAtLeast(0)
        val match = groups.subList(recentStart, groups.size).firstOrNull { group ->
            group.any { existing -> isSameStory(existing, candidate) }
        }
        if (match != null) {
            match += candidate
        } else {
            groups += mutableListOf(candidate)
        }
    }

    return groups.map { group ->
        // Um item por fonte dentro do grupo (o primeiro na ordem do feed).
        val uniqueBySource = group.map { it.item }
            .distinctBy { it.sourceName.lowercase(Locale.ROOT) }
        NewsGroup(primary = uniqueBySource.first(), others = uniqueBySource.drop(1))
    }
}

private class Prepared(val item: NewsItem) {
    val titleTokens: Set<String> = distinctiveTokens(item.title)
    val summaryTokens: Set<String> = distinctiveTokens(item.summary)
}

private fun isSameStory(a: Prepared, b: Prepared): Boolean {
    // Agrupamento é entre fontes diferentes; duplicata da mesma fonte já
    // foi removida na deduplicação por URL.
    if (a.item.sourceName.equals(b.item.sourceName, ignoreCase = true)) return false
    if (a.item.link == b.item.link) return true

    val timeA = a.item.publishedAtMillis.takeIf { a.item.publishedAtVerified }
    val timeB = b.item.publishedAtMillis.takeIf { b.item.publishedAtVerified }
    if (timeA != null && timeB != null &&
        abs(timeA - timeB) > MAX_WINDOW_MILLIS
    ) {
        return false
    }

    val shared = a.titleTokens.intersect(b.titleTokens).size
    if (shared < 3) return false
    val titleScore = jaccard(a.titleTokens, b.titleTokens)
    val containment = shared.toDouble() /
        minOf(a.titleTokens.size, b.titleTokens.size).coerceAtLeast(1)
    val summaryScore = jaccard(a.summaryTokens, b.summaryTokens)

    return titleScore >= 0.55 ||
        (containment >= 0.8 && shared >= 4) ||
        (titleScore >= 0.45 && shared >= 4 && summaryScore >= 0.15)
}

private fun jaccard(a: Set<String>, b: Set<String>): Double {
    if (a.isEmpty() || b.isEmpty()) return 0.0
    val intersection = a.intersect(b).size
    if (intersection == 0) return 0.0
    return intersection.toDouble() / a.union(b).size.toDouble()
}

private fun distinctiveTokens(text: String): Set<String> =
    normalizeForMatch(text).split(' ')
        .filter { it.length >= 3 && it !in STOP_WORDS }
        .toSet()

/** Minúsculas, sem acentos e só com letras/números/espaço. */
fun normalizeForMatch(text: String): String {
    val noDiacritics = Normalizer.normalize(
        text.lowercase(Locale.ROOT), Normalizer.Form.NFD
    ).replace(Regex("\\p{M}+"), "")
    return noDiacritics.replace(Regex("[^a-z0-9]+"), " ").trim()
}

/**
 * Palavra/frase seguida que casa com o título ou resumo da notícia,
 * ignorando acentos e maiúsculas. Retorna a palavra como o usuário digitou.
 */
fun matchedKeyword(item: NewsItem, keywords: List<String>): String? {
    if (keywords.isEmpty()) return null
    val haystack = " ${normalizeForMatch(item.title)} " +
        "${normalizeForMatch(item.summary)} "
    return keywords.firstOrNull { keyword ->
        val needle = normalizeForMatch(keyword)
        needle.isNotBlank() && haystack.contains(" $needle ")
    }
}

private const val MAX_COMPARE_GROUPS = 80
private const val MAX_WINDOW_MILLIS = 36L * 60 * 60 * 1000

private val STOP_WORDS = setOf(
    "a", "ao", "aos", "as", "o", "os", "um", "uma", "uns", "umas",
    "de", "do", "da", "dos", "das", "em", "no", "na", "nos", "nas",
    "por", "para", "com", "sem", "sob", "sobre", "entre", "ate", "apos",
    "que", "quem", "como", "quando", "onde", "qual", "quais", "se",
    "e", "ou", "mas", "tambem", "mais", "menos", "ja", "ainda",
    "muito", "muita", "muitos", "muitas", "pode", "podem", "deve",
    "devem", "vai", "vao", "foi", "foram", "era", "eram", "tem", "ter",
    "sao", "ser", "esta", "estao", "disse", "diz", "segundo", "nesta",
    "neste", "nessa", "nesse", "isso", "hoje", "ontem", "agora",
    "the", "and", "for", "from", "with", "after", "before", "says",
    "said", "has", "have", "will", "this", "that"
)
