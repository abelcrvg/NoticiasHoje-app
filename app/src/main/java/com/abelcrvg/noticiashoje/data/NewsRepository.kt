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

        val merged = outcomes
            .flatMap { it.items }
            .distinctBy { it.link }
            .sortedWith(
                compareByDescending<NewsItem> { it.publishedAtMillis ?: 0L }
                    .thenBy { it.position }
            )

        return NewsResult(merged, outcomes, System.currentTimeMillis()).also { cache = it }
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
