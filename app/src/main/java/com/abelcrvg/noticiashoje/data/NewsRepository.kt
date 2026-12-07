package com.abelcrvg.noticiashoje.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Busca as fontes em sequência, com espaçamento entre requisições e cache
 * em memória. Falha de uma fonte não derruba as outras: tenta o fallback
 * daquela fonte e, se ele também falhar, registra o erro para a tela mostrar.
 */
class NewsRepository(
    private val sources: List<SourceConfig> = NewsSources.all
) {
    private var cache: NewsResult? = null

    suspend fun load(forceRefresh: Boolean = false): NewsResult {
        val now = System.currentTimeMillis()
        cache?.let { cached ->
            if (!forceRefresh && now - cached.fetchedAtMillis < CACHE_TTL_MILLIS) return cached
        }

        val outcomes = withContext(Dispatchers.IO) {
            sources.mapIndexed { index, config ->
                if (index > 0) delay(REQUEST_SPACING_MILLIS)
                fetchSource(config)
            }
        }

        val merged = arrangeFeed(
            outcomes.flatMap { it.items }.distinctBy { it.link }
        )

        return NewsResult(merged, outcomes, System.currentTimeMillis()).also { cache = it }
    }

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
        private const val CACHE_TTL_MILLIS = 10 * 60 * 1000L
        private const val REQUEST_SPACING_MILLIS = 450L
        private const val MAX_CONSECUTIVE_SAME_SOURCE = 2
        private const val INTERLEAVE_WINDOW_MILLIS = 30 * 60 * 1000L
    }
}

/** Favoritos salvos localmente no aparelho (SharedPreferences + JSON). */
class FavoritesStore(context: Context) {
    private val prefs = context.getSharedPreferences("favoritos", Context.MODE_PRIVATE)

    fun load(): List<NewsItem> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { i ->
                val obj = array.getJSONObject(i)
                NewsItem(
                    title = obj.optString("title"),
                    link = obj.optString("link"),
                    sourceName = obj.optString("source"),
                    category = runCatching {
                        Category.valueOf(obj.optString("category"))
                    }.getOrDefault(Category.GERAL),
                    summary = obj.optString("summary"),
                    imageUrl = obj.optString("image").takeIf { it.isNotBlank() },
                    publishedAtMillis = obj.optLong("publishedAt", 0L).takeIf { it > 0 }
                )
            }.filter { it.link.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    fun save(items: List<NewsItem>) {
        val array = JSONArray()
        for (item in items) {
            array.put(
                JSONObject()
                    .put("title", item.title)
                    .put("link", item.link)
                    .put("source", item.sourceName)
                    .put("category", item.category.name)
                    .put("summary", item.summary)
                    .put("image", item.imageUrl ?: "")
                    .put("publishedAt", item.publishedAtMillis ?: 0L)
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val KEY = "itens"
    }
}
