package com.abelcrvg.noticiashoje.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Busca as fontes em sequência, com espaçamento entre requisições.
 * Falha de uma fonte não derruba as outras: falhas transitórias de
 * conexão/DNS/timeout ganham uma nova tentativa curta; depois tenta o
 * fallback daquela fonte e, se ele também falhar, registra a falha já
 * classificada em pt-BR para a tela mostrar um aviso agregado.
 *
 * O feed fica salvo no aparelho ([FeedCacheStore]): ao abrir, o app mostra
 * o cache imediatamente e só varre as homepages de novo se o cache estiver
 * velho, se o usuário atualizar manualmente ou se as fontes mudarem.
 * Itens novos são mesclados com os salvos (deduplicados por URL canônica),
 * então o app também funciona offline com o último feed carregado.
 */
class NewsRepository(context: Context) {

    private val cacheStore = FeedCacheStore(context)
    private var memoryCache: NewsResult? = null
    private var memorySignature: String = ""

    /** Último feed salvo no aparelho, para exibição imediata ao abrir. */
    fun cachedResult(): NewsResult? {
        memoryCache?.let { return it }
        val cached = cacheStore.load() ?: return null
        return NewsResult(
            // Limpa foto genérica/repetida que possa ter ficado no cache
            // de uma versão anterior.
            items = clearRepeatedCardImages(cached.items),
            outcomes = emptyList(),
            fetchedAtMillis = cached.fetchedAtMillis
        ).also {
            memoryCache = it
            memorySignature = cached.sourcesSignature
        }
    }

    suspend fun load(
        sources: List<SourceConfig>,
        forceRefresh: Boolean = false
    ): NewsResult {
        val signature = sourcesSignature(sources)
        val now = System.currentTimeMillis()
        val cached = cachedResult()
        if (!forceRefresh && cached != null &&
            signature == memorySignature &&
            now - cached.fetchedAtMillis < CACHE_TTL_MILLIS
        ) {
            return cached
        }

        val outcomes = withContext(Dispatchers.IO) {
            sources.mapIndexed { index, config ->
                if (index > 0) delay(REQUEST_SPACING_MILLIS)
                fetchSource(config)
            }
        }

        val fresh = outcomes.flatMap { it.items }
        val failedSourceNames = outcomes
            .filter { it.failure != null }
            .map { it.sourceName }
            .toSet()
        if (fresh.isEmpty() && cached != null && cached.items.isNotEmpty()) {
            // Sem internet ou todas as fontes falharam: mantém o último
            // feed salvo (com o aviso agregado para a tela) e não renova o
            // horário do cache, para tentar de novo na próxima abertura.
            return NewsResult(
                items = cached.items,
                outcomes = outcomes,
                fetchedAtMillis = cached.fetchedAtMillis,
                hasCachedItemsFromFailedSources = cached.items.any { item ->
                    item.sourceName in failedSourceNames
                }
            ).also { memoryCache = it }
        }

        // Homepage é a fonte das manchetes quentes/recentes. Cache só
        // complementa fonte que falhou por completo: se a homepage (ou a
        // alternativa) respondeu, itens salvos que saíram da página não
        // voltam para disputar o topo como se ainda fossem destaque.
        val freshHomepage = outcomes
            .filter { !it.usedFallback }
            .flatMap { it.items }
        val freshFallback = outcomes
            .filter { it.usedFallback }
            .flatMap { it.items }
        val cachedByLink = cached?.items.orEmpty().associateBy { it.link }
        val keptFromCache = cached?.items.orEmpty().filter { item ->
            item.sourceName in failedSourceNames && !isTooOld(item, now)
        }
        val merged = clearRepeatedCardImages(
            arrangeFeed(
                homepageItems = freshHomepage.map {
                    mergeVerifiedCachedDate(it, cachedByLink[it.link])
                },
                fallbackItems = freshFallback.map {
                    mergeVerifiedCachedDate(it, cachedByLink[it.link])
                },
                cachedItems = keptFromCache
            )
        ).take(FeedCacheStore.MAX_ITEMS)
        val enriched = enrichTopHighlightDates(merged, sources)

        val fetchedAt = System.currentTimeMillis()
        cacheStore.save(enriched, fetchedAt, signature)
        return NewsResult(
            items = enriched,
            outcomes = outcomes,
            fetchedAtMillis = fetchedAt,
            // Itens salvos das fontes que falharam seguem mesclados ao feed.
            hasCachedItemsFromFailedSources = keptFromCache.any { item ->
                item.sourceName in failedSourceNames
            }
        ).also {
            memoryCache = it
            memorySignature = signature
        }
    }

    /**
     * Se a homepage não datou os destaques, busca metadados de publicação
     * da própria matéria só para os primeiros cards do banner/lista.
     * Limites: poucos itens, só homepage (não fallback/cache), timeouts
     * curtos, orçamento total de tempo e sem nova tentativa. Falha apenas
     * mantém o card sem horário.
     */
    private suspend fun enrichTopHighlightDates(
        items: List<NewsItem>,
        sources: List<SourceConfig>
    ): List<NewsItem> {
        val sourceByName = sources.associateBy { it.name }
        val targets = items
            .filter {
                !it.fromFallback &&
                    it.position <= MAX_ENRICH_POSITION &&
                    !(it.publishedAtVerified && it.publishedAtMillis != null)
            }
            .take(MAX_ENRICH_ITEMS)
        if (targets.isEmpty()) return items

        val enrichedDates = mutableMapOf<String, Long>()
        val startedAt = System.currentTimeMillis()
        withContext(Dispatchers.IO) {
            for ((index, item) in targets.withIndex()) {
                if (System.currentTimeMillis() - startedAt > MAX_ENRICH_BUDGET_MILLIS) {
                    break
                }
                if (index > 0) delay(ENRICH_SPACING_MILLIS)
                val assumeSaoPaulo = sourceByName[item.sourceName]
                    ?.assumeSaoPauloTimeZone
                    ?: assumeSaoPauloTimeZoneFor(item)
                val publishedAt = try {
                    fetchArticlePublishedAtMillis(item, assumeSaoPaulo)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (publishedAt != null) enrichedDates[item.link] = publishedAt
            }
        }
        if (enrichedDates.isEmpty()) return items
        return items.map { item ->
            val publishedAt = enrichedDates[item.link] ?: return@map item
            item.copy(
                publishedAtMillis = publishedAt,
                publishedAtVerified = true
            )
        }
    }

    private fun isTooOld(item: NewsItem, now: Long): Boolean {
        if (!item.publishedAtVerified) return false
        val published = item.publishedAtMillis ?: return false
        return now - published > MAX_ITEM_AGE_MILLIS
    }

    /**
     * Se a homepage não trouxe data confiável nesta coleta, reaproveita
     * apenas uma data verificada já salva para a mesma URL. Nunca usa
     * horário de coleta/cache como se fosse publicação.
     */
    private fun mergeVerifiedCachedDate(item: NewsItem, cached: NewsItem?): NewsItem {
        if (item.publishedAtVerified && item.publishedAtMillis != null) return item
        val cachedDate = cached?.publishedAtMillis
            ?.takeIf { cached.publishedAtVerified }
            ?: return item.copy(publishedAtMillis = null, publishedAtVerified = false)
        return item.copy(
            publishedAtMillis = cachedDate,
            publishedAtVerified = true
        )
    }

    private fun sourcesSignature(sources: List<SourceConfig>): String =
        sources.joinToString("|") { "${it.name}@${it.homepageUrl}" }.hashCode().toString()

    /**
     * Ordena pelo destaque atual da homepage, não por um relógio inventado.
     *
     * - Itens frescos da homepage mandam no topo, intercalados pela
     *   posição do card em cada portal (posição 0 de cada fonte, depois
     *   posição 1 etc.). Item sem data confiável mantém esse destaque,
     *   sem ganhar horário nem recência artificial.
     * - Data verificada recente dá só um pequeno empurrão dentro da
     *   vizinhança de destaque; ela não transforma cache/fallback em
     *   manchete principal.
     * - Fallback e cache de fonte que falhou entram com penalidade de
     *   posição, para não dominarem o topo.
     * - Evita mais de 2 seguidas da mesma fonte quando há alternativa
     *   próxima na ordem já calculada.
     */
    private fun arrangeFeed(
        homepageItems: List<NewsItem>,
        fallbackItems: List<NewsItem>,
        cachedItems: List<NewsItem>
    ): List<NewsItem> {
        val now = System.currentTimeMillis()
        val ranked = (
            homepageItems.map { RankedItem(it, originPenalty = 0, minRank = 0) } +
                fallbackItems.map {
                    RankedItem(it, originPenalty = FALLBACK_RANK_PENALTY, minRank = 2)
                } +
                cachedItems.map {
                    RankedItem(it, originPenalty = CACHE_RANK_PENALTY, minRank = 5)
                }
            )
            .distinctBy { it.item.link }
            .sortedWith(
                compareBy<RankedItem> { it.effectiveRank(now) }
                    .thenBy { it.originPenalty }
                    .thenBy { it.item.position }
                    .thenByDescending { it.verifiedPublishedAt() ?: Long.MIN_VALUE }
                    .thenBy { it.item.sourceName }
            )
            .toMutableList()

        val arranged = ArrayList<NewsItem>(ranked.size)
        var lastSource: String? = null
        var streak = 0
        while (ranked.isNotEmpty()) {
            var pick = 0
            if (streak >= MAX_CONSECUTIVE_SAME_SOURCE) {
                val alternative = ranked
                    .take(MAX_STREAK_LOOKAHEAD)
                    .indexOfFirst { it.item.sourceName != lastSource }
                if (alternative > 0) pick = alternative
            }
            val chosen = ranked.removeAt(pick).item
            streak = if (chosen.sourceName == lastSource) streak + 1 else 1
            lastSource = chosen.sourceName
            arranged += chosen
        }
        return arranged
    }

    private data class RankedItem(
        val item: NewsItem,
        val originPenalty: Int,
        val minRank: Int
    ) {
        fun verifiedPublishedAt(): Long? =
            item.publishedAtMillis.takeIf { item.publishedAtVerified }

        fun effectiveRank(now: Long): Int {
            val position = item.position.coerceIn(0, MAX_RANK_POSITION)
            val publishedAt = verifiedPublishedAt()
            val recencyBonus = if (publishedAt == null) {
                0
            } else {
                when (val age = now - publishedAt) {
                    in 0..ONE_HOUR_MILLIS -> 4
                    in 0..SIX_HOURS_MILLIS -> 2
                    in 0..ONE_DAY_MILLIS -> 1
                    else -> 0
                }
            }
            return maxOf(minRank, position + originPenalty - recencyBonus)
        }
    }

    private suspend fun fetchSource(config: SourceConfig): SourceOutcome {
        val homepageFailure = try {
            val items = fetchWithRetry { HomepageAdapter(config).fetch() }
            return SourceOutcome(config.name, items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.toSourceFailure()
        }

        if (config.fallbackRssUrl == null) {
            return SourceOutcome(config.name, emptyList(), failure = homepageFailure)
        }

        return try {
            delay(REQUEST_SPACING_MILLIS)
            val items = fetchWithRetry { RssFallbackAdapter(config).fetch() }
            // Alternativa funcionou: sem aviso de erro na tela. O card só
            // mostra o selo discreto "via fonte alternativa".
            SourceOutcome(
                sourceName = config.name,
                items = items,
                usedFallback = true
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SourceOutcome(
                sourceName = config.name,
                items = emptyList(),
                failure = preferredFailure(homepageFailure, e.toSourceFailure())
            )
        }
    }

    /**
     * Uma nova tentativa, após espera curta, só para falhas transitórias
     * (conexão/DNS/timeout e HTTP temporário). Erros permanentes como
     * HTTP 403/404 e página sem manchetes não são repetidos.
     */
    private suspend fun <T> fetchWithRetry(block: suspend () -> T): T {
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!e.toSourceFailure().retryable) throw e
            delay(RETRY_DELAY_MILLIS)
            block()
        }
    }

    /** Escolhe a causa mais útil para o aviso quando homepage e alternativa falham. */
    private fun preferredFailure(
        homepageFailure: SourceFailure,
        fallbackFailure: SourceFailure
    ): SourceFailure = when {
        fallbackFailure.kind == SourceFailureKind.CONNECTION ||
            fallbackFailure.kind == SourceFailureKind.TIMEOUT -> fallbackFailure

        homepageFailure.kind == SourceFailureKind.CONNECTION ||
            homepageFailure.kind == SourceFailureKind.TIMEOUT -> homepageFailure

        homepageFailure.kind == SourceFailureKind.BLOCKED ||
            homepageFailure.kind == SourceFailureKind.HTTP -> homepageFailure

        else -> fallbackFailure
    }

    companion object {
        /** Idade máxima do cache antes de varrer as homepages de novo. */
        const val CACHE_TTL_MILLIS = 20 * 60 * 1000L
        private const val REQUEST_SPACING_MILLIS = 450L
        private const val RETRY_DELAY_MILLIS = 1_100L
        private const val MAX_ENRICH_ITEMS = 10
        private const val MAX_ENRICH_POSITION = 3
        private const val MAX_ENRICH_BUDGET_MILLIS = 9_000L
        private const val ENRICH_SPACING_MILLIS = 250L
        private const val MAX_CONSECUTIVE_SAME_SOURCE = 2
        private const val MAX_STREAK_LOOKAHEAD = 16
        private const val MAX_RANK_POSITION = 120
        private const val FALLBACK_RANK_PENALTY = 3
        private const val CACHE_RANK_PENALTY = 6
        private const val ONE_HOUR_MILLIS = 60L * 60 * 1000
        private const val SIX_HOURS_MILLIS = 6L * 60 * 60 * 1000
        private const val ONE_DAY_MILLIS = 24L * 60 * 60 * 1000
        private const val MAX_ITEM_AGE_MILLIS = 7L * 24 * 60 * 60 * 1000
    }
}
