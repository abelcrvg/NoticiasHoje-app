package com.abelcrvg.noticiashoje.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Busca as fontes em sequência, com espaçamento entre requisições.
 * Falha de uma fonte não derruba as outras: tenta o fallback daquela
 * fonte e, se ele também falhar, registra o erro para a tela mostrar.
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
            items = cached.items,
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
        if (fresh.isEmpty() && cached != null && cached.items.isNotEmpty()) {
            // Sem internet ou todas as fontes falharam: mantém o último
            // feed salvo (com os erros para a tela avisar) e não renova o
            // horário do cache, para tentar de novo na próxima abertura.
            return NewsResult(cached.items, outcomes, cached.fetchedAtMillis)
                .also { memoryCache = it }
        }

        val activeSourceNames = sources.map { it.name }.toSet()
        val keptFromCache = cached?.items.orEmpty().filter { item ->
            item.sourceName in activeSourceNames && !isTooOld(item, now)
        }
        val merged = arrangeFeed(
            (fresh + keptFromCache).distinctBy { it.link }
        ).take(FeedCacheStore.MAX_ITEMS)

        val fetchedAt = System.currentTimeMillis()
        cacheStore.save(merged, fetchedAt, signature)
        return NewsResult(merged, outcomes, fetchedAt).also {
            memoryCache = it
            memorySignature = signature
        }
    }

    private fun isTooOld(item: NewsItem, now: Long): Boolean {
        val published = item.publishedAtMillis ?: return false
        return now - published > MAX_ITEM_AGE_MILLIS
    }

    private fun sourcesSignature(sources: List<SourceConfig>): String =
        sources.joinToString("|") { "${it.name}@${it.homepageUrl}" }.hashCode().toString()

    /**
     * Lista cronológica misturada (referência: newsrss): mais recentes
     * primeiro, no máximo 2 seguidas da mesma fonte quando há outra fonte
     * dentro de uma janela de 30 minutos. Itens sem horário são ancorados
     * logo abaixo do item datado mais novo do lote, preservando a ordem de
     * destaque da homepage — a data inferida serve só para ordenar e não é
     * exibida como se fosse o horário real da matéria.
     */
    private fun arrangeFeed(items: List<NewsItem>): List<NewsItem> {
        if (items.size < 2) return items
        val anchor = items.mapNotNull { it.publishedAtMillis }.maxOrNull()
            ?: System.currentTimeMillis()
        var undatedOffset = 0L
        val effectiveTime = items.associate { item ->
            val time = item.publishedAtMillis ?: run {
                undatedOffset += 1
                anchor - undatedOffset * 60_000L
            }
            item.link to time
        }
        val remaining = items.sortedWith(
            compareByDescending<NewsItem> { effectiveTime[it.link] ?: 0L }
                .thenBy { it.position }
        ).toMutableList()
        val arranged = ArrayList<NewsItem>(remaining.size)
        var lastSource: String? = null
        var streak = 0
        while (remaining.isNotEmpty()) {
            val newest = effectiveTime[remaining.first().link] ?: 0L
            var pick = 0
            if (streak >= MAX_CONSECUTIVE_SAME_SOURCE) {
                val alternative = remaining.indexOfFirst { candidate ->
                    candidate.sourceName != lastSource &&
                        newest - (effectiveTime[candidate.link] ?: 0L) <= INTERLEAVE_WINDOW_MILLIS
                }
                if (alternative > 0) pick = alternative
            }
            val chosen = remaining.removeAt(pick)
            streak = if (chosen.sourceName == lastSource) streak + 1 else 1
            lastSource = chosen.sourceName
            arranged += chosen
        }
        return arranged
    }

    private suspend fun fetchSource(config: SourceConfig): SourceOutcome {
        val homepageError = try {
            val items = HomepageAdapter(config).fetch()
            return SourceOutcome(config.name, items)
        } catch (e: Exception) {
            e.message ?: "Falha ao varrer a página inicial"
        }

        if (config.fallbackRssUrl == null) {
            return SourceOutcome(config.name, emptyList(), error = homepageError)
        }

        return try {
            delay(REQUEST_SPACING_MILLIS)
            val items = RssFallbackAdapter(config).fetch()
            SourceOutcome(
                sourceName = config.name,
                items = items,
                error = "Página inicial indisponível ($homepageError). Mostrando fallback: ${config.fallbackLabel}.",
                usedFallback = true
            )
        } catch (e: Exception) {
            SourceOutcome(
                sourceName = config.name,
                items = emptyList(),
                error = "Página inicial: $homepageError. Fallback também falhou: ${e.message}"
            )
        }
    }

    companion object {
        /** Idade máxima do cache antes de varrer as homepages de novo. */
        const val CACHE_TTL_MILLIS = 20 * 60 * 1000L
        private const val REQUEST_SPACING_MILLIS = 450L
        private const val MAX_CONSECUTIVE_SAME_SOURCE = 2
        private const val INTERLEAVE_WINDOW_MILLIS = 30 * 60 * 1000L
        private const val MAX_ITEM_AGE_MILLIS = 7L * 24 * 60 * 60 * 1000
    }
}
