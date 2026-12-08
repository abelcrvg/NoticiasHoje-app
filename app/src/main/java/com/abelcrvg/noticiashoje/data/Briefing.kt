package com.abelcrvg.noticiashoje.data

/**
 * Uma notícia do briefing do dia: o grupo (mesma história nas fontes que
 * a publicaram), a editoria em que ela aparece no briefing e a palavra
 * seguida que casou, se houver.
 */
data class BriefingEntry(
    val group: NewsGroup,
    val section: Category,
    val followedKeyword: String? = null
) {
    val item: NewsItem get() = group.primary
}

/** Editorias do briefing, na ordem em que aparecem. */
val BRIEFING_SECTIONS: List<Category> = listOf(
    Category.BRASIL,
    Category.GERAL,
    Category.MUNDO,
    Category.ESPORTES,
    Category.TECNOLOGIA,
    Category.JOGOS
)

/**
 * Monta o briefing do dia a partir do feed atual (inclusive cache
 * offline): cerca de [maxEntries] notícias, agrupadas por editoria.
 *
 * Critério local e transparente, sem inventar importância nem horário:
 * - destaque na página inicial (origem homepage e posição do card);
 * - mesma história em várias fontes (tamanho do grupo);
 * - recência só quando o horário de publicação é verificado;
 * - palavra seguida casando com a notícia;
 * - diversidade: a escolha penaliza repetir a mesma fonte/editoria,
 *   para o briefing não virar dez manchetes do mesmo portal.
 *
 * Se [hideRead] estiver ligado, notícias já lidas ficam fora, como no
 * resto da tela inicial; senão entram e aparecem marcadas como lidas.
 */
fun buildDailyBriefing(
    items: List<NewsItem>,
    keywords: List<String>,
    readLinks: Set<String> = emptySet(),
    hideRead: Boolean = false,
    maxEntries: Int = 10,
    nowMillis: Long = System.currentTimeMillis(),
    // Grupos já calculados pela tela (mesmo feed): reagrupar aqui dobrava
    // o custo do agrupamento a cada atualização.
    precomputedGroups: List<NewsGroup>? = null
): List<BriefingEntry> {
    if (items.isEmpty() || maxEntries <= 0) return emptyList()
    val keywordMatcher = KeywordMatcher(keywords)
    val candidates = (precomputedGroups ?: groupSimilarNews(items, readLinks))
        .filter { group -> !hideRead || group.primary.link !in readLinks }
        .map { group ->
            val keyword = group.all.firstNotNullOfOrNull {
                keywordMatcher.match(it)
            }
            ScoredGroup(
                group = group,
                keyword = keyword,
                score = briefingScore(group, keyword != null, nowMillis)
            )
        }
    if (candidates.isEmpty()) return emptyList()

    val selected = mutableListOf<ScoredGroup>()
    val remaining = candidates.toMutableList()
    while (selected.size < maxEntries && remaining.isNotEmpty()) {
        val next = remaining.maxByOrNull { candidate ->
            val sameSource = selected.count {
                it.group.primary.sourceName.equals(
                    candidate.group.primary.sourceName,
                    ignoreCase = true
                )
            }
            val sameSection = selected.count {
                it.group.primary.category == candidate.group.primary.category
            }
            candidate.score - sameSource * 14.0 - sameSection * 5.0
        } ?: break
        selected += next
        remaining -= next
    }

    // Apresenta agrupado por editoria; dentro da editoria, pela pontuação.
    return selected
        .sortedWith(
            compareBy<ScoredGroup> {
                BRIEFING_SECTIONS.indexOf(it.group.primary.category)
                    .takeIf { index -> index >= 0 } ?: BRIEFING_SECTIONS.size
            }.thenByDescending { it.score }
        )
        .map { scored ->
            BriefingEntry(
                group = scored.group,
                section = scored.group.primary.category,
                followedKeyword = scored.keyword
            )
        }
}

private data class ScoredGroup(
    val group: NewsGroup,
    val keyword: String?,
    val score: Double
)

private fun briefingScore(
    group: NewsGroup,
    matchesKeyword: Boolean,
    nowMillis: Long
): Double {
    var score = 0.0

    // Destaque editorial: card no topo da homepage vale mais que
    // complemento de quantidade ou fallback.
    val bestHomepagePosition = group.all
        .filter { it.origin == NewsOrigin.HOMEPAGE }
        .minOfOrNull { it.position }
    score += when {
        bestHomepagePosition != null ->
            34.0 - bestHomepagePosition.coerceIn(0, 30).toDouble()
        group.all.any { it.origin == NewsOrigin.FALLBACK } -> 8.0
        else -> 14.0
    }

    // Mesma história em várias fontes é sinal de importância.
    score += (group.sourceCount - 1).coerceAtMost(6) * 9.0

    // Recência só com horário verificado; sem evidência, nenhum bônus
    // (e nenhuma penalidade inventada).
    val publishedAt = group.all
        .mapNotNull { it.publishedAtMillis.takeIf { _ -> it.publishedAtVerified } }
        .maxOrNull()
    if (publishedAt != null) {
        val ageMillis = nowMillis - publishedAt
        score += when {
            ageMillis < 0 -> 0.0
            ageMillis <= HOUR_MILLIS -> 18.0
            ageMillis <= 3 * HOUR_MILLIS -> 14.0
            ageMillis <= 6 * HOUR_MILLIS -> 10.0
            ageMillis <= 12 * HOUR_MILLIS -> 6.0
            ageMillis <= 24 * HOUR_MILLIS -> 3.0
            else -> 0.0
        }
    }

    if (matchesKeyword) score += 16.0

    // Foto de capa confiável deixa o briefing mais legível, sem decidir
    // sozinha o que entra.
    if (!group.primary.imageUrl.isNullOrBlank()) score += 2.0

    return score
}

private const val HOUR_MILLIS = 60L * 60 * 1000
