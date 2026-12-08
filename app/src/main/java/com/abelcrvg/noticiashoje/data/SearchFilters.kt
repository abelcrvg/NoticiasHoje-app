package com.abelcrvg.noticiashoje.data

import java.util.Calendar
import java.util.TimeZone

/** Período da busca avançada. */
enum class SearchPeriod(val label: String) {
    TUDO("Tudo"),
    ULTIMAS_6H("Últimas 6h"),
    HOJE("Hoje"),
    ONTEM("Ontem")
}

/**
 * A notícia entra no período só com horário de publicação verificado.
 * Item sem horário confiável não entra em filtro de período (exceto
 * "Tudo"): nada de inventar data a partir de coleta ou cache.
 */
fun matchesSearchPeriod(
    item: NewsItem,
    period: SearchPeriod,
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault()
): Boolean {
    if (period == SearchPeriod.TUDO) return true
    val publishedAt = item.publishedAtMillis
        .takeIf { item.publishedAtVerified && it != null && it > 0 }
        ?: return false
    // Pequena tolerância para relógio do portal adiantado, igual à tela.
    if (publishedAt > nowMillis + FUTURE_TOLERANCE_MILLIS) return false
    return when (period) {
        SearchPeriod.TUDO -> true
        SearchPeriod.ULTIMAS_6H -> publishedAt >= nowMillis - 6 * HOUR_MILLIS
        SearchPeriod.HOJE -> publishedAt >= startOfDay(nowMillis, timeZone)
        SearchPeriod.ONTEM -> {
            val todayStart = startOfDay(nowMillis, timeZone)
            val yesterdayStart = startOfDay(todayStart - 1, timeZone)
            publishedAt in yesterdayStart until todayStart
        }
    }
}

private fun startOfDay(millis: Long, timeZone: TimeZone): Long =
    Calendar.getInstance(timeZone).apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

/**
 * Busca por texto ignorando acentos e maiúsculas, cobrindo título,
 * resumo e fonte. Várias palavras exigem todas presentes (em qualquer
 * campo), para "flamengo gol" não trazer tudo que tem uma delas.
 */
fun matchesSearchQuery(item: NewsItem, query: String): Boolean {
    val terms = normalizeForMatch(query).split(' ').filter { it.isNotBlank() }
    if (terms.isEmpty()) return true
    val haystack = normalizeForMatch(
        "${item.title} ${item.summary} ${item.sourceName}"
    )
    return terms.all { term -> haystack.contains(term) }
}

private const val HOUR_MILLIS = 60L * 60 * 1000
private const val FUTURE_TOLERANCE_MILLIS = 15L * 60 * 1000


/** Limites do período calculados uma vez para filtrar o feed inteiro. */
class SearchPeriodFilter(
    private val period: SearchPeriod,
    private val nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault()
) {
    private val todayStart: Long = startOfDay(nowMillis, timeZone)
    private val yesterdayStart: Long = startOfDay(todayStart - 1, timeZone)

    fun matches(item: NewsItem): Boolean {
        if (period == SearchPeriod.TUDO) return true
        val publishedAt = item.publishedAtMillis
            .takeIf { item.publishedAtVerified && it != null && it > 0 }
            ?: return false
        if (publishedAt > nowMillis + FUTURE_TOLERANCE_MILLIS) return false
        return when (period) {
            SearchPeriod.TUDO -> true
            SearchPeriod.ULTIMAS_6H -> publishedAt >= nowMillis - 6 * HOUR_MILLIS
            SearchPeriod.HOJE -> publishedAt >= todayStart
            SearchPeriod.ONTEM -> publishedAt in yesterdayStart until todayStart
        }
    }
}

/** Termos da busca normalizados uma vez para filtrar o feed inteiro. */
fun searchTerms(query: String): List<String> =
    normalizeForMatch(query).split(' ').filter { it.isNotBlank() }

fun matchesSearchTerms(item: NewsItem, terms: List<String>): Boolean {
    if (terms.isEmpty()) return true
    val haystack = normalizeForMatch(
        "${item.title} ${item.summary} ${item.sourceName}"
    )
    return terms.all { term -> haystack.contains(term) }
}
