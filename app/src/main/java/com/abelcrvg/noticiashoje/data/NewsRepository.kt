package com.abelcrvg.noticiashoje.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Busca as fontes em paralelo com limite de concorrência, mantendo os
 * complementos de cada fonte em sequência e espaçados dentro do portal.
 *
 * A homepage continua sendo a fonte dos destaques quentes/recentes. Um
 * único RSS costuma trazer só 10–20 itens, parte repetida da homepage, então
 * a quantidade de cada fonte é complementada em sequência (RSS geral,
 * últimas notícias/editorias e feeds de editoria ou páginas seguintes do
 * portal) até atingir a meta de itens únicos ou o teto de requisições por
 * fonte. Se a homepage falhar, o RSS geral vira fallback e os complementos
 * seguintes completam a fonte do mesmo jeito. Falha de complemento é
 * isolada e não gera aviso quando a homepage funcionou.
 *
 * O feed fica salvo no aparelho ([FeedCacheStore]): ao abrir, o app mostra
 * o cache imediatamente e NÃO recarrega notícias já carregadas só porque
 * abriu ou porque o tempo passou. Rede só por atualização manual, quando
 * ainda não há notícia salva ou quando as fontes mudaram. Atualizações
 * acrescentam itens novos aos salvos (deduplicados por URL canônica), em vez
 * de apagar o que saiu da homepage, respeitando idade máxima e retenção
 * mínima/máxima por fonte.
 */
class NewsRepository(context: Context) {

    private val cacheStore = FeedCacheStore(context)
    private val sourceHealthStore = SourceHealthStore(context)
    private var memoryCache: NewsResult? = null
    private var memorySignature: String = ""

    /**
     * Último feed salvo no aparelho, para exibição imediata ao abrir.
     * A primeira chamada lê/parseia o cache de forma síncrona para a
     * lista já existir na primeira tela, sem spinner nem rede por cima;
     * depois o resultado fica em memória.
     */
    @Synchronized
    fun cachedResult(): NewsResult? {
        memoryCache?.let { return it }
        val cached = cacheStore.load() ?: return null
        return NewsResult(
            // Limpa foto genérica/repetida que possa ter ficado no cache
            // de uma versão anterior.
            items = clearRepeatedCardImages(cached.items),
            outcomes = emptyList(),
            fetchedAtMillis = cached.fetchedAtMillis,
            fromCache = true
        ).also {
            memoryCache = it
            memorySignature = cached.sourcesSignature
        }
    }

    /**
     * Verdadeiro quando já há notícia salva para exatamente estas fontes.
     * Nesse caso abrir o app não pode disparar rede, tenha o cache a
     * idade que tiver; só a atualização manual recarrega.
     */
    @Synchronized
    fun cachedFeedMatchesSources(sources: List<SourceConfig>): Boolean {
        val cached = cachedResult() ?: return false
        return cached.items.isNotEmpty() &&
            sourcesSignature(sources) == memorySignature
    }

    /**
     * Atualiza o feed buscando até [MAX_PARALLEL_SOURCES] fontes ao mesmo
     * tempo. [onProgress] é chamado conforme cada fonte responde e
     * [onPartialResult] recebe a lista já mesclada com o cache a cada
     * fonte concluída (menos na última, que é o retorno final), para a
     * tela atualizar progressivamente sem travar no cache antigo.
     * Cancelamento da corrotina chamadora cancela as buscas pendentes.
     */
    suspend fun load(
        sources: List<SourceConfig>,
        forceRefresh: Boolean = false,
        onProgress: (RefreshProgress) -> Unit = {},
        onPartialResult: (NewsResult) -> Unit = {}
    ): NewsResult {
        val signature = sourcesSignature(sources)
        val now = System.currentTimeMillis()
        val cached = withContext(Dispatchers.IO) { cachedResult() }
        // Sem pedido manual, feed salvo das mesmas fontes é definitivo
        // nesta abertura: idade/schema antigo não recarregam nada. Se a
        // assinatura mudou, é mudança de fontes e a varredura mescla por
        // cima da lista salva, sem esvaziá-la.
        if (!forceRefresh && cached != null && cached.items.isNotEmpty() &&
            signature == memorySignature
        ) {
            onProgress(RefreshProgress(sources.size, sources.size))
            return cached
        }

        onProgress(RefreshProgress(0, sources.size))
        var lastPartialAtMillis = 0L
        var lastPartialCompleted = 0
        val outcomes = fetchAllSources(sources) { completed, outcome, partialOutcomes ->
            onProgress(
                RefreshProgress(
                    completedSources = completed,
                    totalSources = sources.size,
                    lastSourceName = outcome.sourceName
                )
            )
            val nowPartial = System.currentTimeMillis()
            val shouldPublishPartial = completed < sources.size &&
                completed >= MIN_SOURCES_FOR_PARTIAL &&
                (lastPartialCompleted == 0 ||
                    nowPartial - lastPartialAtMillis >= PARTIAL_MIN_INTERVAL_MILLIS ||
                    completed - lastPartialCompleted >= PARTIAL_MIN_NEW_SOURCES)
            if (shouldPublishPartial) {
                lastPartialAtMillis = nowPartial
                lastPartialCompleted = completed
                // Lista progressiva limitada: publicar a cada fonte fazia
                // mesclar/ordenar/reagrupar ~960 itens e recompor a lista
                // inteira 12 vezes por atualização, travando a rolagem.
                // Agora entra em lotes espaçados; o resultado final é o
                // retorno de load(), sempre completo.
                onPartialResult(
                    withContext(Dispatchers.Default) {
                        buildResult(
                            outcomes = partialOutcomes,
                            cached = cached,
                            sources = sources,
                            signature = signature,
                            now = now,
                            enrichDates = false,
                            saveCache = true,
                            complete = false
                        )
                    }
                )
            }
        }

        // Saúde das fontes só com a varredura completa: resultado parcial
        // ou cache fresco não viram "última atualização" de ninguém.
        withContext(Dispatchers.IO) { sourceHealthStore.record(outcomes) }
        return withContext(Dispatchers.Default) {
            buildResult(
                outcomes = outcomes,
                cached = cached,
                sources = sources,
                signature = signature,
                now = now,
                enrichDates = true,
                saveCache = true,
                complete = true
            )
        }
    }

    /**
     * Busca todas as fontes com no máximo [MAX_PARALLEL_SOURCES] ao mesmo
     * tempo. Dentro de cada fonte, homepage e complementos continuam em
     * sequência e espaçados, então nenhum portal recebe rajada. Falha de
     * uma fonte não derruba as outras. [onSourceDone] recebe a contagem,
     * o resultado da fonte e os resultados acumulados até aqui, na ordem
     * original das fontes.
     */
    private suspend fun fetchAllSources(
        sources: List<SourceConfig>,
        onSourceDone: suspend (Int, SourceOutcome, List<SourceOutcome>) -> Unit
    ): List<SourceOutcome> = coroutineScope {
        val semaphore = Semaphore(MAX_PARALLEL_SOURCES)
        val completedChannel = Channel<Pair<Int, SourceOutcome>>(Channel.UNLIMITED)
        val jobs = sources.mapIndexed { index, config ->
            async(Dispatchers.IO) {
                val outcome = semaphore.withPermit {
                    // Pequeno escalonamento da primeira leva para não
                    // disparar todas as homepages no mesmo instante.
                    if (index < MAX_PARALLEL_SOURCES) {
                        delay(index * START_STAGGER_MILLIS)
                    }
                    try {
                        fetchSource(config)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Falha inesperada de uma fonte não derruba as outras.
                        SourceOutcome(
                            sourceName = config.name,
                            items = emptyList(),
                            failure = e.toSourceFailure(),
                            fetchedAtMillis = System.currentTimeMillis()
                        )
                    }
                }
                completedChannel.send(index to outcome)
                outcome
            }
        }
        val slots = arrayOfNulls<SourceOutcome>(sources.size)
        repeat(sources.size) { done ->
            val (index, outcome) = completedChannel.receive()
            slots[index] = outcome
            onSourceDone(done + 1, outcome, slots.filterNotNull())
        }
        jobs.forEach { it.await() }
        slots.filterNotNull()
    }

    /**
     * Mescla os resultados das fontes com o cache acumulado e ordena o
     * feed. Resultado parcial útil também é gravado: se o app fechar no
     * meio de uma atualização manual, o que já chegou continua salvo.
     * Parcial preserva assinatura/horário anteriores até a varredura
     * completa confirmar a atualização inteira.
     */
    private suspend fun buildResult(
        outcomes: List<SourceOutcome>,
        cached: NewsResult?,
        sources: List<SourceConfig>,
        signature: String,
        now: Long,
        enrichDates: Boolean,
        saveCache: Boolean,
        complete: Boolean = true
    ): NewsResult {
        val fresh = outcomes.flatMap { it.items }
        val failedSourceNames = outcomes
            .filter { it.failure != null }
            .map { it.sourceName }
            .toSet()
        if (fresh.isEmpty() && cached != null && cached.items.isNotEmpty()) {
            // Sem internet ou todas as fontes falharam: mantém o último
            // feed salvo (com o aviso agregado para a tela) e não renova o
            // horário/assinatura do cache. Não há nova tentativa
            // automática ao reabrir; só manual ou mudança de fontes.
            return NewsResult(
                items = cached.items,
                outcomes = outcomes,
                fetchedAtMillis = cached.fetchedAtMillis,
                hasCachedItemsFromFailedSources = cached.items.any { item ->
                    item.sourceName in failedSourceNames
                },
                fromCache = true
            ).also { if (saveCache) memoryCache = it }
        }

        val activeSourceNames = sources.map { it.name }.toSet()
        val cachedByLink = cached?.items.orEmpty().associateBy { it.link }

        // Carimba a primeira vez que cada URL foi vista, herdando o
        // carimbo do cache quando a matéria já era conhecida. Isso permite
        // acumular ao longo do dia e expirar sem inventar horário.
        fun stampFirstSeen(item: NewsItem): NewsItem {
            val inherited = cachedByLink[item.link]?.firstSeenAtMillis
                ?.takeIf { it > 0 }
            val firstSeen = inherited
                ?: item.firstSeenAtMillis.takeIf { it > 0 }
                ?: now
            return item.copy(firstSeenAtMillis = firstSeen)
        }

        val homepageItems = fresh
            .filter { it.origin == NewsOrigin.HOMEPAGE }
            .map(::stampFirstSeen)
        val freshHomepage = if (enrichDates) {
            enrichTopHighlightDates(items = homepageItems, sources = sources)
        } else {
            homepageItems
        }
        val freshSupplement = fresh
            .filter { it.origin == NewsOrigin.SUPPLEMENT }
            .map(::stampFirstSeen)
            .filterNot { isExpired(it, now) }
        val freshFallback = fresh
            .filter { it.origin == NewsOrigin.FALLBACK }
            .map(::stampFirstSeen)
            .filterNot { isExpired(it, now) }

        // Cache de todas as fontes ativas continua valendo: sair da
        // homepage não apaga a notícia. Ela só sai por idade máxima, teto
        // por fonte ou teto global com retenção garantida por fonte.
        val cachedItems = cached?.items.orEmpty()
            .filter { it.sourceName in activeSourceNames }
            .map { item ->
                if (item.firstSeenAtMillis > 0) {
                    item
                } else {
                    item.copy(
                        firstSeenAtMillis = cached?.fetchedAtMillis
                            ?.takeIf { it > 0 }
                            ?: now
                    )
                }
            }
            .filterNot { isExpired(it, now) }

        val merged = mergeByPriority(
            freshHomepage to false,
            freshSupplement to false,
            freshFallback to false,
            cachedItems to true
        )
        val mergedByLink = merged.associateBy { it.item.link }
        val cleaned = clearRepeatedCardImages(merged.map { it.item })
            .mapNotNull { item ->
                mergedByLink[item.link]?.copy(item = item)
            }
        // Duplicadas quase iguais da mesma fonte (URLs diferentes, título
        // levemente mexido) não ocupam dois cards nem contam duas vezes.
        val dedupedByLink = dedupeNearDuplicatesSameSource(cleaned.map { it.item })
            .associateBy { it.link }
        val retained = retainFeed(
            arrangeFeed(
                cleaned.mapNotNull { entry ->
                    dedupedByLink[entry.item.link]?.let { entry.copy(item = it) }
                }
            ),
            sources
        )

        val fetchedAt = if (complete) {
            System.currentTimeMillis()
        } else {
            cached?.fetchedAtMillis?.takeIf { it > 0 } ?: now
        }
        val signatureToSave = if (complete) {
            signature
        } else {
            memorySignature.ifBlank { signature }
        }
        if (saveCache) cacheStore.save(retained, fetchedAt, signatureToSave)
        return NewsResult(
            items = retained,
            outcomes = outcomes,
            fetchedAtMillis = fetchedAt,
            hasCachedItemsFromFailedSources = merged.any { entry ->
                entry.cacheOnly && entry.item.sourceName in failedSourceNames
            }
        ).also {
            if (saveCache) {
                memoryCache = it
                memorySignature = signatureToSave
            }
        }
    }

    /**
     * Se a homepage não datou os destaques, busca metadados de publicação
     * da própria matéria só para os primeiros cards do banner/lista.
     * Limites: poucos itens, só homepage fresca, timeouts curtos,
     * orçamento total de tempo e sem nova tentativa. Falha apenas mantém
     * o card sem horário.
     */
    private suspend fun enrichTopHighlightDates(
        items: List<NewsItem>,
        sources: List<SourceConfig>
    ): List<NewsItem> {
        val sourceByName = sources.associateBy { it.name }
        val targets = items
            .filter {
                it.origin == NewsOrigin.HOMEPAGE &&
                    it.position <= MAX_ENRICH_POSITION &&
                    !(it.publishedAtVerified && it.publishedAtMillis != null)
            }
            .take(MAX_ENRICH_ITEMS)
        if (targets.isEmpty()) return items

        val enrichedDates = mutableMapOf<String, Long>()
        val startedAt = System.currentTimeMillis()
        val semaphore = Semaphore(MAX_PARALLEL_ENRICH)
        val results = coroutineScope {
            targets.mapIndexed { index, item ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        if (System.currentTimeMillis() - startedAt >
                            MAX_ENRICH_BUDGET_MILLIS
                        ) {
                            return@withPermit null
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
                        publishedAt?.let { item.link to it }
                    }
                }
            }.map { it.await() }
        }
        results.filterNotNull().forEach { (link, publishedAt) ->
            enrichedDates[link] = publishedAt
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

    /**
     * Expira complemento/fallback/cache por publicação verificada antiga ou
     * por tempo desde a primeira vez que o app viu a URL. Destaque fresco da
     * homepage não é descartado aqui: se está na página inicial agora, é
     * destaque atual mesmo que a matéria seja mais antiga.
     */
    private fun isExpired(item: NewsItem, now: Long): Boolean {
        val published = item.publishedAtMillis
            .takeIf { item.publishedAtVerified }
        if (published != null && now - published > MAX_ITEM_AGE_MILLIS) {
            return true
        }
        return item.firstSeenAtMillis > 0 &&
            now - item.firstSeenAtMillis > MAX_ITEM_AGE_MILLIS
    }

    private data class MergedItem(
        val item: NewsItem,
        val cacheOnly: Boolean
    )

    /**
     * Mescla por prioridade homepage > complemento > fallback > cache,
     * deduplicando por URL canônica e por título exato dentro da mesma
     * fonte. A ocorrência prioritária mantém posição/origem e recebe
     * metadados que faltarem (resumo, foto, data verificada, firstSeen).
     */
    private fun mergeByPriority(
        vararg groups: Pair<List<NewsItem>, Boolean>
    ): List<MergedItem> {
        val byLink = LinkedHashMap<String, MergedItem>()
        val linkBySourceTitle = mutableMapOf<String, String>()

        for ((items, cacheOnly) in groups) {
            for (item in items) {
                val titleKey = item.sourceName.lowercase(Locale.ROOT) + "|" +
                    normalizeForMatch(item.title)
                val existingLink = when {
                    byLink.containsKey(item.link) -> item.link
                    titleKey.length > item.sourceName.length + 12 ->
                        linkBySourceTitle[titleKey]
                    else -> null
                }
                if (existingLink == null) {
                    byLink[item.link] = MergedItem(item, cacheOnly)
                    if (titleKey.length > item.sourceName.length + 12) {
                        linkBySourceTitle[titleKey] = item.link
                    }
                } else {
                    val existing = byLink.getValue(existingLink)
                    byLink[existingLink] = existing.copy(
                        item = mergeMetadata(existing.item, item)
                    )
                }
            }
        }
        return byLink.values.toList()
    }

    private fun mergeMetadata(preferred: NewsItem, other: NewsItem): NewsItem {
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

    private fun sourcesSignature(sources: List<SourceConfig>): String =
        sources.joinToString("|") { "${it.name}@${it.homepageUrl}" }.hashCode().toString()

    /**
     * Ordena pelo destaque atual da homepage, não por um relógio inventado.
     *
     * - Homepage fresca manda no topo, intercalada pela posição do card em
     *   cada portal.
     * - Complemento RSS entra depois dos principais destaques, na ordem do
     *   feed, para dar quantidade ao rolar e ao filtrar por fonte.
     * - Fallback de fonte cuja homepage falhou entra perto do topo para a
     *   fonte não sumir.
     * - Cache acumulado fica atrás do conteúdo fresco, ordenado por data
     *   verificada/primeira vez vista, sem disputar o banner.
     * - Evita mais de 2 seguidas da mesma fonte quando há alternativa
     *   próxima na ordem já calculada.
     */
    private fun arrangeFeed(merged: List<MergedItem>): List<NewsItem> {
        val now = System.currentTimeMillis()
        val ranked = merged
            .map { RankedItem(it.item, it.cacheOnly) }
            .sortedWith(
                compareBy<RankedItem> { it.effectiveRank(now) }
                    .thenBy { it.tier }
                    .thenByDescending { it.verifiedPublishedAt() ?: Long.MIN_VALUE }
                    .thenByDescending { it.item.firstSeenAtMillis }
                    .thenBy { it.item.position }
                    .thenBy { it.item.sourceName }
            )
            .toMutableList()

        // Sem removeAt em lista grande (deslocava ~960 itens por escolha):
        // marca usados e avança o cursor da cabeça.
        val arranged = ArrayList<NewsItem>(ranked.size)
        val used = BooleanArray(ranked.size)
        var head = 0
        var lastSource: String? = null
        var streak = 0
        while (arranged.size < ranked.size) {
            while (head < ranked.size && used[head]) head++
            if (head >= ranked.size) break
            var pick = head
            if (streak >= MAX_CONSECUTIVE_SAME_SOURCE) {
                var scanned = 0
                var index = head
                while (index < ranked.size && scanned < MAX_STREAK_LOOKAHEAD) {
                    if (!used[index]) {
                        scanned++
                        if (ranked[index].item.sourceName != lastSource) {
                            pick = index
                            break
                        }
                    }
                    index++
                }
            }
            used[pick] = true
            val chosen = ranked[pick].item
            streak = if (chosen.sourceName == lastSource) streak + 1 else 1
            lastSource = chosen.sourceName
            arranged += chosen
        }
        return arranged
    }

    private data class RankedItem(
        val item: NewsItem,
        val cacheOnly: Boolean
    ) {
        val tier: Int
            get() = when {
                cacheOnly -> 3
                item.origin == NewsOrigin.HOMEPAGE -> 0
                item.origin == NewsOrigin.FALLBACK -> 1
                else -> 2
            }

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
            return when {
                cacheOnly -> CACHE_RANK_BASE + position.coerceAtMost(20)
                item.origin == NewsOrigin.HOMEPAGE ->
                    maxOf(0, position - recencyBonus)
                item.origin == NewsOrigin.FALLBACK ->
                    FALLBACK_RANK_BASE + position
                else -> SUPPLEMENT_RANK_BASE + position
            }
        }
    }

    /**
     * Aplica teto por fonte e teto global sem deixar uma fonte sumir:
     * primeiro garante um mínimo de cada fonte presente, depois preenche o
     * restante na ordem do feed. A ordem final continua sendo a do feed.
     */
    private fun retainFeed(
        arranged: List<NewsItem>,
        sources: List<SourceConfig>
    ): List<NewsItem> {
        val counts = mutableMapOf<String, Int>()
        val capped = arranged.filter { item ->
            val count = counts[item.sourceName] ?: 0
            if (count >= FeedCacheStore.MAX_ITEMS_PER_SOURCE) {
                false
            } else {
                counts[item.sourceName] = count + 1
                true
            }
        }
        if (capped.size <= FeedCacheStore.MAX_ITEMS) return capped

        val sourceCount = sources.size.coerceAtLeast(1)
        val guaranteedPerSource = minOf(
            FeedCacheStore.MIN_ITEMS_PER_SOURCE,
            FeedCacheStore.MAX_ITEMS / sourceCount
        ).coerceAtLeast(1)
        val selectedLinks = mutableSetOf<String>()
        for (source in sources) {
            capped.asSequence()
                .filter { it.sourceName == source.name }
                .take(guaranteedPerSource)
                .forEach { selectedLinks += it.link }
        }
        for (item in capped) {
            if (selectedLinks.size >= FeedCacheStore.MAX_ITEMS) break
            selectedLinks += item.link
        }
        return capped.filter { it.link in selectedLinks }
    }

    private suspend fun fetchSource(config: SourceConfig): SourceOutcome {
        val homepageFailure = try {
            val homepageItems = fetchWithRetry { HomepageAdapter(config).fetch() }
            val supplementItems = fetchSupplements(
                config = config,
                alreadyCollected = homepageItems,
                includeFallbackRss = true
            )
            return SourceOutcome(
                config.name,
                homepageItems + supplementItems,
                fetchedAtMillis = System.currentTimeMillis()
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.toSourceFailure()
        }

        if (config.fallbackRssUrl == null && config.supplements.isEmpty()) {
            return SourceOutcome(
                config.name,
                emptyList(),
                failure = homepageFailure,
                fetchedAtMillis = System.currentTimeMillis()
            )
        }

        // Homepage falhou: o RSS geral vira fallback (selo "via fonte
        // alternativa") e os complementos seguintes completam a quantidade
        // da fonte até a mesma meta, sem aviso de erro se algo carregar.
        var fallbackFailure: SourceFailure? = null
        val fallbackItems = if (config.fallbackRssUrl == null) {
            emptyList()
        } else {
            delay(REQUEST_SPACING_MILLIS)
            try {
                fetchWithRetry {
                    RssFallbackAdapter(config, NewsOrigin.FALLBACK).fetch()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fallbackFailure = e.toSourceFailure()
                emptyList()
            }
        }
        val supplementItems = fetchSupplements(
            config = config,
            alreadyCollected = fallbackItems,
            includeFallbackRss = false
        )
        val items = fallbackItems + supplementItems
        if (items.isEmpty()) {
            return SourceOutcome(
                sourceName = config.name,
                items = emptyList(),
                failure = fallbackFailure
                    ?.let { preferredFailure(homepageFailure, it) }
                    ?: homepageFailure,
                fetchedAtMillis = System.currentTimeMillis()
            )
        }
        return SourceOutcome(
            sourceName = config.name,
            items = items,
            usedFallback = true,
            fetchedAtMillis = System.currentTimeMillis()
        )
    }

    /**
     * Complementa a quantidade da fonte em sequência, depois dos destaques
     * da homepage: primeiro o RSS geral (quando [includeFallbackRss]),
     * depois os complementos configurados (últimas notícias, editorias,
     * feeds de editoria/páginas seguintes). Para ao atingir
     * [TARGET_ITEMS_PER_SOURCE] itens únicos ou [MAX_SUPPLEMENTS_PER_SOURCE]
     * requisições complementares. Cada falha é isolada; as posições dos
     * complementos continuam em sequência para a ordem ao filtrar por fonte
     * ser homepage, depois complementos na ordem buscada.
     */
    private suspend fun fetchSupplements(
        config: SourceConfig,
        alreadyCollected: List<NewsItem>,
        includeFallbackRss: Boolean
    ): List<NewsItem> {
        val queue = mutableListOf<SupplementSource>()
        if (includeFallbackRss && config.fallbackRssUrl != null) {
            queue += SupplementSource(
                url = config.fallbackRssUrl,
                kind = SupplementKind.RSS,
                label = config.fallbackLabel ?: "RSS da fonte"
            )
        }
        queue += config.supplements.filter { it.url != config.fallbackRssUrl }
        if (queue.isEmpty()) return emptyList()

        val seenLinks = alreadyCollected.map { it.link }.toMutableSet()
        val seenTitles = alreadyCollected
            .map { normalizeForMatch(it.title) }
            .filter { it.length > 12 }
            .toMutableSet()
        fun uniqueCount(): Int = seenLinks.size

        val collected = mutableListOf<NewsItem>()
        var nextPosition = 0
        var requests = 0
        for (supplement in queue) {
            // A homepage é uma seleção editorial: mesmo com muitos links,
            // ela não traz o fluxo cronológico. Por isso os primeiros
            // complementos (RSS geral e "últimas notícias") sempre rodam;
            // só os extras respeitam a meta de itens únicos.
            if (requests >= ALWAYS_FETCH_SUPPLEMENTS &&
                uniqueCount() >= TARGET_ITEMS_PER_SOURCE
            ) break
            if (requests >= MAX_SUPPLEMENTS_PER_SOURCE) break
            requests++
            delay(SUPPLEMENT_SPACING_MILLIS)
            val items = try {
                fetchWithRetry {
                    when (supplement.kind) {
                        SupplementKind.RSS -> RssFallbackAdapter(
                            config = config,
                            origin = NewsOrigin.SUPPLEMENT,
                            feedUrl = supplement.url
                        ).fetch()
                        SupplementKind.LISTING -> HomepageAdapter(
                            config = config,
                            pageUrl = supplement.url,
                            origin = NewsOrigin.SUPPLEMENT
                        ).fetch()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Complemento fora do ar, 404 ou sem manchetes: segue para
                // o próximo sem derrubar a fonte nem mostrar aviso.
                emptyList()
            }
            for (item in items) {
                val titleKey = normalizeForMatch(item.title)
                val isDuplicate = item.link in seenLinks ||
                    (titleKey.length > 12 && titleKey in seenTitles)
                // Duplicata ainda entra na coleta para a mesclagem
                // completar foto/resumo/data do item já conhecido; ela só
                // não conta para a meta de itens únicos.
                collected += item.copy(position = nextPosition++)
                if (!isDuplicate) {
                    seenLinks += item.link
                    if (titleKey.length > 12) seenTitles += titleKey
                }
            }
        }
        return collected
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
        private const val REQUEST_SPACING_MILLIS = 450L
        /** Fontes buscadas ao mesmo tempo (complementos seguem em sequência). */
        private const val MAX_PARALLEL_SOURCES = 4
        private const val START_STAGGER_MILLIS = 200L
        private const val MIN_SOURCES_FOR_PARTIAL = 2
        private const val PARTIAL_MIN_INTERVAL_MILLIS = 1_200L
        private const val PARTIAL_MIN_NEW_SOURCES = 4
        private const val MAX_PARALLEL_ENRICH = 2
        private const val SUPPLEMENT_SPACING_MILLIS = 250L
        private const val RETRY_DELAY_MILLIS = 1_100L
        /** Meta de itens únicos por fonte ao complementar a quantidade. */
        private const val TARGET_ITEMS_PER_SOURCE = 80
        /** Complementos buscados sempre, mesmo com a meta já atingida. */
        private const val ALWAYS_FETCH_SUPPLEMENTS = 2
        /** Teto de requisições complementares por fonte em cada atualização. */
        private const val MAX_SUPPLEMENTS_PER_SOURCE = 6
        private const val MAX_ENRICH_ITEMS = 10
        private const val MAX_ENRICH_POSITION = 3
        private const val MAX_ENRICH_BUDGET_MILLIS = 9_000L
        private const val ENRICH_SPACING_MILLIS = 250L
        private const val MAX_CONSECUTIVE_SAME_SOURCE = 2
        private const val MAX_STREAK_LOOKAHEAD = 24
        private const val MAX_RANK_POSITION = 80
        private const val FALLBACK_RANK_BASE = 8
        private const val SUPPLEMENT_RANK_BASE = 18
        private const val CACHE_RANK_BASE = 110
        private const val ONE_HOUR_MILLIS = 60L * 60 * 1000
        private const val SIX_HOURS_MILLIS = 6L * 60 * 60 * 1000
        private const val ONE_DAY_MILLIS = 24L * 60 * 60 * 1000
        private const val MAX_ITEM_AGE_MILLIS = 3L * 24 * 60 * 60 * 1000
    }
}
