package com.abelcrvg.noticiashoje.data

/** De onde o item veio na coleta atual. Cache preserva a origem original. */
enum class NewsOrigin {
    HOMEPAGE,
    SUPPLEMENT,
    FALLBACK
}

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
    /**
     * true só quando [publishedAtMillis] veio de evidência de publicação
     * associada à própria matéria/card: campo estruturado, atributo do
     * card, texto visível inequívoco do card ou metadado da matéria.
     * Datas inferidas da URL, de atualização, coleta ou cache antigo ficam
     * false e nunca são exibidas como horário de postagem.
     */
    val publishedAtVerified: Boolean = false,
    /** Ordem de destaque na página inicial (0 = primeiro card). */
    val position: Int = Int.MAX_VALUE,
    /** Homepage, complemento RSS após a homepage ou fallback por falha. */
    val origin: NewsOrigin = NewsOrigin.HOMEPAGE,
    /**
     * Primeira vez que o app viu esta URL. Serve só para acumular e
     * expirar o cache; nunca é exibido como horário de publicação.
     */
    val firstSeenAtMillis: Long = 0L
) {
    val id: String get() = link
    val fromFallback: Boolean get() = origin == NewsOrigin.FALLBACK
    val fromSupplement: Boolean get() = origin == NewsOrigin.SUPPLEMENT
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
    /** Se definido, só aceita links cujo caminho contém este trecho (ex.: "/noticia/"). */
    val requiredPathContains: String? = null,
    /** Trechos de caminho rejeitados (blogs, colunas, tags, vídeos etc.). */
    val excludedPathFragments: List<String> = emptyList(),
    /**
     * RSS público usado como complemento de quantidade quando a homepage
     * rende poucos itens e como fallback se ela falhar ou vier vazia.
     * Os destaques continuam vindo da homepage.
     */
    val fallbackRssUrl: String? = null,
    val fallbackLabel: String? = null,
    /**
     * Portal brasileiro conhecido: data completa com hora, mas sem offset,
     * pode ser interpretada em America/Sao_Paulo quando associada ao card.
     * Fontes personalizadas/desconhecidas não ganham essa presunção.
     */
    val assumeSaoPauloTimeZone: Boolean = false
)

data class SourceOutcome(
    val sourceName: String,
    val items: List<NewsItem>,
    /** Falha já classificada em pt-BR; null quando a fonte carregou. */
    val failure: SourceFailure? = null,
    val usedFallback: Boolean = false
)

data class NewsResult(
    val items: List<NewsItem>,
    val outcomes: List<SourceOutcome>,
    val fetchedAtMillis: Long,
    /** true quando itens salvos de fontes que falharam continuam na lista. */
    val hasCachedItemsFromFailedSources: Boolean = false
) {
    val failedSources: List<SourceOutcome> get() = outcomes.filter { it.failure != null }
}

/** Blocos do leitor nativo, na ordem editorial da matéria. */
sealed interface ArticleBlock {
    data class Paragraph(val text: String) : ArticleBlock
    data class Heading(val text: String, val level: Int = 2) : ArticleBlock
    data class Quote(val text: String) : ArticleBlock
    data class ListBlock(val items: List<String>, val ordered: Boolean = false) : ArticleBlock
    data class Image(val url: String, val caption: String? = null) : ArticleBlock
}

/** Matéria extraída para leitura nativa dentro do app. */
data class ArticleContent(
    val title: String,
    val subtitle: String?,
    val sourceName: String,
    val author: String?,
    val publishedAtMillis: Long?,
    /** Ver [NewsItem.publishedAtVerified]. */
    val publishedAtVerified: Boolean = false,
    val imageUrl: String?,
    val imageCaption: String?,
    val blocks: List<ArticleBlock>,
    val originalUrl: String,
    /** Aviso quando o conteúdo público parece parcial/restrito. */
    val note: String? = null
)
