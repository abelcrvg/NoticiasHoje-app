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
 * Agrupa a mesma notícia publicada por fontes diferentes, mesmo quando os
 * títulos são reescritos, preservando a ordem do feed. O critério combina
 * palavras relevantes em comum, contenção de um título no outro, nomes
 * próprios e números compartilhados, resumo parecido e janela de tempo.
 * Notícias apenas do mesmo tema não devem cair no mesmo card: por isso os
 * limiares mais baixos exigem vários sinais ao mesmo tempo, e números
 * conflitantes (placares, valores, quantidades) bloqueiam o agrupamento.
 *
 * Duplicadas quase iguais da mesma fonte são escondidas antes, mantendo a
 * primeira ocorrência na ordem do feed. Se [readLinks] for informado, o
 * card principal do grupo prefere uma fonte ainda não lida.
 */
fun groupSimilarNews(
    items: List<NewsItem>,
    readLinks: Set<String> = emptySet()
): List<NewsGroup> {
    val deduped = dedupeNearDuplicatesSameSource(items)
    val groups = mutableListOf<MutableList<Prepared>>()
    val prepared = deduped.map { Prepared(it) }

    for (candidate in prepared) {
        val recentStart = (groups.size - MAX_COMPARE_GROUPS).coerceAtLeast(0)
        val match = groups.subList(recentStart, groups.size).firstOrNull { group ->
            // Evita "ponte" entre notícias diferentes: além de casar com
            // algum membro, o candidato precisa ter alguma relação com o
            // item principal do grupo.
            val primary = group.first()
            val relatesToPrimary = primary.item.link == candidate.item.link ||
                primary.titleTokens.intersect(candidate.titleTokens).size >= 2
            relatesToPrimary && group.any { existing ->
                isSameStory(existing, candidate)
            }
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
        val primary = uniqueBySource.firstOrNull { it.link !in readLinks }
            ?: uniqueBySource.first()
        NewsGroup(
            primary = primary,
            others = uniqueBySource.filterNot { it.link == primary.link }
        )
    }
}

/**
 * Esconde duplicadas quase iguais dentro da mesma fonte (mesma matéria
 * republicada com título levemente mexido, ou repetida entre homepage,
 * complemento e cache com URLs diferentes). Mantém a primeira ocorrência
 * e completa nela foto/resumo/data verificada das duplicadas.
 */
fun dedupeNearDuplicatesSameSource(items: List<NewsItem>): List<NewsItem> {
    val kept = mutableListOf<Prepared>()
    val keptItems = mutableListOf<NewsItem>()
    for (item in items) {
        val candidate = Prepared(item)
        val duplicateIndex = kept.indices.reversed().firstOrNull { index ->
            val existing = kept[index]
            existing.item.sourceName.equals(item.sourceName, ignoreCase = true) &&
                isNearDuplicate(existing, candidate)
        }
        if (duplicateIndex == null) {
            kept += candidate
            keptItems += item
        } else {
            keptItems[duplicateIndex] =
                mergeDuplicateMetadata(keptItems[duplicateIndex], item)
        }
    }
    return keptItems
}

private fun mergeDuplicateMetadata(preferred: NewsItem, other: NewsItem): NewsItem {
    val verifiedDate = when {
        preferred.publishedAtVerified -> preferred.publishedAtMillis
        other.publishedAtVerified -> other.publishedAtMillis
        else -> null
    }
    val firstSeen = listOf(preferred.firstSeenAtMillis, other.firstSeenAtMillis)
        .filter { it > 0 }
        .minOrNull()
        ?: 0L
    return preferred.copy(
        summary = when {
            preferred.summary.isBlank() -> other.summary
            other.summary.length > preferred.summary.length + 40 -> other.summary
            else -> preferred.summary
        },
        imageUrl = preferred.imageUrl ?: other.imageUrl,
        publishedAtMillis = verifiedDate,
        publishedAtVerified = verifiedDate != null,
        firstSeenAtMillis = firstSeen
    )
}

private class Prepared(val item: NewsItem) {
    val normalizedTitle: String = normalizeForMatch(item.title)
    val titleTokens: Set<String> = distinctiveTokens(item.title)
    val summaryTokens: Set<String> = distinctiveTokens(item.summary)
    /** Números do título (placares, valores, anos, quantidades). */
    val numbers: Set<String> = titleTokens.filter { token ->
        token.any { it.isDigit() }
    }.toSet()
    /** Palavras capitalizadas no meio do título: prováveis nomes próprios. */
    val properNames: Set<String> = properNameTokens(item.title)
}

private fun withinTimeWindow(a: Prepared, b: Prepared, maxMillis: Long): Boolean {
    val timeA = a.item.publishedAtMillis.takeIf { a.item.publishedAtVerified }
    val timeB = b.item.publishedAtMillis.takeIf { b.item.publishedAtVerified }
    return timeA == null || timeB == null || abs(timeA - timeB) <= maxMillis
}

private fun isNearDuplicate(a: Prepared, b: Prepared): Boolean {
    if (a.item.link == b.item.link) return true
    if (!withinTimeWindow(a, b, MAX_WINDOW_MILLIS)) return false
    if (a.normalizedTitle.isNotBlank() &&
        a.normalizedTitle == b.normalizedTitle
    ) {
        return true
    }
    val shared = a.titleTokens.intersect(b.titleTokens).size
    if (shared < 3) return false
    // Números diferentes nos dois títulos indicam matérias distintas
    // (outro placar, outro valor), mesmo com o resto parecido.
    if (a.numbers.isNotEmpty() && b.numbers.isNotEmpty() &&
        a.numbers.intersect(b.numbers).isEmpty()
    ) {
        return false
    }
    val titleScore = jaccard(a.titleTokens, b.titleTokens)
    val containment = shared.toDouble() /
        minOf(a.titleTokens.size, b.titleTokens.size).coerceAtLeast(1)
    return titleScore >= 0.8 ||
        (containment >= 0.9 && shared >= 4)
}

private fun isSameStory(a: Prepared, b: Prepared): Boolean {
    // Agrupamento é entre fontes diferentes; duplicata da mesma fonte já
    // foi escondida em dedupeNearDuplicatesSameSource.
    if (a.item.sourceName.equals(b.item.sourceName, ignoreCase = true)) return false
    if (a.item.link == b.item.link) return true
    if (!withinTimeWindow(a, b, MAX_WINDOW_MILLIS)) return false

    val shared = a.titleTokens.intersect(b.titleTokens).size
    if (shared < 3) return false
    val titleScore = jaccard(a.titleTokens, b.titleTokens)
    val containment = shared.toDouble() /
        minOf(a.titleTokens.size, b.titleTokens.size).coerceAtLeast(1)
    val summaryScore = jaccard(a.summaryTokens, b.summaryTokens)
    val sharedNumbers = a.numbers.intersect(b.numbers).size
    val sharedNames = a.properNames.intersect(b.properNames).size

    // Placar/valor/quantidade diferente nos dois títulos é sinal forte de
    // notícia diferente, salvo se os títulos forem quase idênticos.
    if (a.numbers.isNotEmpty() && b.numbers.isNotEmpty() &&
        sharedNumbers == 0 && titleScore < 0.75
    ) {
        return false
    }

    return titleScore >= 0.5 ||
        (containment >= 0.85 && shared >= 3) ||
        (containment >= 0.72 && shared >= 4 &&
            (summaryScore >= 0.08 || sharedNames >= 1 ||
                sharedNumbers >= 1 || titleScore >= 0.38)) ||
        (titleScore >= 0.42 && shared >= 4 && sharedNames >= 2) ||
        (titleScore >= 0.36 && shared >= 5 && summaryScore >= 0.18)
}

private fun jaccard(a: Set<String>, b: Set<String>): Double {
    if (a.isEmpty() || b.isEmpty()) return 0.0
    val intersection = a.intersect(b).size
    if (intersection == 0) return 0.0
    return intersection.toDouble() / a.union(b).size.toDouble()
}

private fun distinctiveTokens(text: String): Set<String> =
    normalizeForMatch(text).split(' ')
        .filter { token ->
            (token.length >= 3 || token.any { it.isDigit() }) &&
                token !in STOP_WORDS
        }
        .toSet()

private fun properNameTokens(title: String): Set<String> =
    title.split(Regex("[^\\p{L}\\p{N}]+"))
        .drop(1) // primeira palavra é capitalizada por ser início de frase
        .filter { word ->
            word.length >= 3 &&
                word.first().isUpperCase() &&
                word.drop(1).any { it.isLowerCase() }
        }
        .map { normalizeForMatch(it) }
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

private const val MAX_COMPARE_GROUPS = 120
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
