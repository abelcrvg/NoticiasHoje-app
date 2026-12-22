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
    // Índice invertido token -> grupos. Comparar cada candidato com os
    // últimos 120 grupos (960 itens) era O(n x grupos) com interseções de
    // conjuntos na thread principal e travava a lista. Só grupo que
    // compartilha pelo menos 2 tokens com o candidato pode casar (a
    // relação com o item principal exige isso), então o índice corta a
    // quase totalidade das comparações sem mudar o critério.
    val groupsByToken = mutableMapOf<String, MutableSet<Int>>()
    val groupsByLink = mutableMapOf<String, MutableSet<Int>>()

    fun indexGroup(groupIndex: Int, prepared: Prepared) {
        for (token in prepared.titleTokens) {
            groupsByToken.getOrPut(token) { mutableSetOf() } += groupIndex
        }
        groupsByLink.getOrPut(prepared.item.link) { mutableSetOf() } += groupIndex
    }

    for (item in deduped) {
        val candidate = Prepared(item)
        val recentStart = (groups.size - MAX_COMPARE_GROUPS).coerceAtLeast(0)
        val sharedCounts = mutableMapOf<Int, Int>()
        for (token in candidate.titleTokens) {
            for (groupIndex in groupsByToken[token].orEmpty()) {
                if (groupIndex >= recentStart) {
                    sharedCounts[groupIndex] = (sharedCounts[groupIndex] ?: 0) + 1
                }
            }
        }
        val candidateGroupIndices = sharedCounts.entries
            .filter { it.value >= 2 }
            .map { it.key }
            .toMutableSet()
        candidateGroupIndices += groupsByLink[candidate.item.link]
            .orEmpty().filter { it >= recentStart }
        val matchIndex = candidateGroupIndices
            .sorted()
            .firstOrNull { groupIndex ->
                val group = groups[groupIndex]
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
        if (matchIndex != null) {
            groups[matchIndex] += candidate
            indexGroup(matchIndex, candidate)
        } else {
            groups += mutableListOf(candidate)
            indexGroup(groups.lastIndex, candidate)
        }
    }

    // Um grupo pode juntar, por "ponte" com outra fonte, duas matérias
    // DIFERENTES da mesma fonte (ex.: pré-jogo e gols no ge, ambas
    // parecidas com a mesma manchete do UOL). Antes só a primeira de cada
    // fonte sobrevivia e as demais sumiam do feed sem aviso. Agora o
    // grupo mostra uma matéria por fonte e as repetidas da mesma fonte
    // viram cards próprios, na posição que já ocupavam no feed.
    val orderByLink = HashMap<String, Int>(deduped.size * 2)
    deduped.forEachIndexed { index, item ->
        orderByLink.putIfAbsent(item.link, index)
    }
    val ordered = ArrayList<Pair<Int, NewsGroup>>(groups.size)
    for (group in groups) {
        val bySource = group.map { it.item }
            .groupBy { it.sourceName.lowercase(Locale.ROOT) }
        val firstPerSource = bySource.values.map { it.first() }
        val sameSourceExtras = bySource.values.flatMap { it.drop(1) }
        val primary = firstPerSource.firstOrNull { it.link !in readLinks }
            ?: firstPerSource.first()
        val groupOrder = group.minOf { orderByLink[it.item.link] ?: Int.MAX_VALUE }
        ordered += groupOrder to NewsGroup(
            primary = primary,
            others = firstPerSource.filterNot { it.link == primary.link }
        )
        for (extra in sameSourceExtras) {
            ordered += (orderByLink[extra.link] ?: groupOrder) to
                NewsGroup(primary = extra)
        }
    }
    return ordered.sortedBy { it.first }.map { it.second }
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
    // Índice por fonte+token: duplicada quase igual compartilha título
    // exato ou pelo menos 3 tokens, então não precisa comparar o item com
    // todos os anteriores da mesma fonte (O(n²) no feed de ~960).
    val keptBySourceToken = mutableMapOf<String, MutableSet<Int>>()
    val keptBySourceTitle = mutableMapOf<String, Int>()
    val keptByLink = mutableMapOf<String, Int>()

    fun sourceKey(item: NewsItem): String = item.sourceName.lowercase(Locale.ROOT)

    for (item in items) {
        val candidate = Prepared(item)
        val source = sourceKey(item)
        val candidateIndices = mutableSetOf<Int>()
        keptByLink[item.link]?.let { candidateIndices += it }
        if (candidate.normalizedTitle.isNotBlank()) {
            keptBySourceTitle["$source|${candidate.normalizedTitle}"]
                ?.let { candidateIndices += it }
        }
        val sharedCounts = mutableMapOf<Int, Int>()
        for (token in candidate.titleTokens) {
            for (index in keptBySourceToken["$source|$token"].orEmpty()) {
                sharedCounts[index] = (sharedCounts[index] ?: 0) + 1
            }
        }
        candidateIndices += sharedCounts.filterValues { it >= 3 }.keys
        // Mantém a semântica anterior: a duplicada mais recente vence.
        val duplicateIndex = candidateIndices.sortedDescending().firstOrNull { index ->
            isNearDuplicate(kept[index], candidate)
        }
        if (duplicateIndex == null) {
            val index = kept.size
            kept += candidate
            keptItems += item
            keptByLink[item.link] = index
            if (candidate.normalizedTitle.isNotBlank()) {
                keptBySourceTitle.putIfAbsent(
                    "$source|${candidate.normalizedTitle}", index
                )
            }
            for (token in candidate.titleTokens) {
                keptBySourceToken.getOrPut("$source|$token") { mutableSetOf() } += index
            }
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
        imageUrl = normalizeImageUrl(preferred.imageUrl, preferred.link)
            ?: normalizeImageUrl(other.imageUrl, other.link),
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
    title.split(NON_WORD_REGEX)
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
    ).replace(COMBINING_MARKS_REGEX, "")
    return noDiacritics.replace(NON_ALNUM_REGEX, " ").trim()
}

/**
 * Palavras seguidas pré-normalizadas. Normalizar palavra e título/resumo
 * de novo para cada item (960 x palavras) a cada recomposição era uma das
 * causas do travamento; o matcher normaliza as palavras uma vez e cada
 * item uma vez por cálculo em background.
 */
class KeywordMatcher(keywords: List<String>) {
    private val needles: List<Pair<String, String>> = keywords
        .map { keyword -> keyword to normalizeForMatch(keyword) }
        .filter { it.second.isNotBlank() }

    val isEmpty: Boolean get() = needles.isEmpty()

    /** Palavra seguida que casa com título/resumo, como o usuário digitou. */
    fun match(item: NewsItem): String? {
        if (needles.isEmpty()) return null
        val haystack = " ${normalizeForMatch(item.title)} " +
            "${normalizeForMatch(item.summary)} "
        return needles.firstOrNull { (_, needle) ->
            haystack.contains(" $needle ")
        }?.first
    }
}

/**
 * Palavra/frase seguida que casa com o título ou resumo da notícia,
 * ignorando acentos e maiúsculas. Retorna a palavra como o usuário digitou.
 */
fun matchedKeyword(item: NewsItem, keywords: List<String>): String? =
    KeywordMatcher(keywords).match(item)

private val COMBINING_MARKS_REGEX = Regex("\\p{M}+")
private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
private val NON_WORD_REGEX = Regex("[^\\p{L}\\p{N}]+")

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
