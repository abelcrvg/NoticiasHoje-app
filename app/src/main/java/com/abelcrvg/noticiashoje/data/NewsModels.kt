package com.abelcrvg.noticiashoje.data

enum class Category(val label: String) {
    GERAL("Geral"),
    ESPORTES("Esportes"),
    BRASIL("Brasil"),
    MUNDO("Mundo"),
    TECNOLOGIA("Tecnologia"),
    JOGOS("Jogos")
}

data class NewsItem(
    val title: String,
    val link: String,
    val sourceName: String,
    val category: Category,
    val summary: String = "",
    val imageUrl: String? = null,
    val publishedAtMillis: Long? = null,
    /** Ordem de destaque na página inicial (0 = primeiro card). */
    val position: Int = Int.MAX_VALUE,
    /** true quando veio do fallback (RSS/Google News), não da homepage. */
    val fromFallback: Boolean = false
) {
    val id: String get() = link
}

/**
 * Configuração de uma fonte. Para adicionar um portal novo, basta acrescentar
 * um item em [NewsSources.all] — nenhum outro código precisa mudar.
 */
data class SourceConfig(
    val name: String,
    val homepageUrl: String,
    /** Sufixos de host aceitos nos links extraídos (ex.: "g1.globo.com"). */
    val hostSuffixes: List<String>,
    val defaultCategory: Category,
    /** Se definido, só aceita links cujo caminho começa com este prefixo. */
    val requiredPathPrefix: String? = null,
    /** RSS usado apenas se a varredura da homepage falhar ou vier vazia. */
    val fallbackRssUrl: String? = null,
    val fallbackLabel: String? = null
)

data class SourceOutcome(
    val sourceName: String,
    val items: List<NewsItem>,
    val error: String? = null,
    val usedFallback: Boolean = false
)

data class NewsResult(
    val items: List<NewsItem>,
    val outcomes: List<SourceOutcome>,
    val fetchedAtMillis: Long
) {
    val failedSources: List<SourceOutcome> get() = outcomes.filter { it.error != null }
}
