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
 * Complemento de quantidade de uma fonte: página pública de últimas
 * notícias/editoria (HTML, extraída como a homepage) ou feed RSS público
 * (geral, de editoria ou página seguinte de um feed WordPress).
 * Complementos só entram depois dos destaques da homepage, em sequência,
 * até a fonte atingir a meta de itens únicos ou o teto de requisições.
 */
enum class SupplementKind { RSS, LISTING }

data class SupplementSource(
    val url: String,
    val kind: SupplementKind,
    val label: String
)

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
    /**
     * Se definido, [requiredPathPrefix] só é exigido neste sufixo de host.
     * Ex.: TecMundo dentro do Estadão exige "/tecmundo" em
     * estadao.com.br, mas os links para tecmundo.com.br já são do portal
     * e não têm esse prefixo — exigi-lo lá descartava quase tudo.
     */
    val requiredPathPrefixHostSuffix: String? = null,
    /** Se definido, só aceita links cujo caminho contém este trecho (ex.: "/noticia/"). */
    val requiredPathContains: String? = null,
    /**
     * Outros trechos aceitos mesmo sem [requiredPathContains]. Ex.: no G1 e
     * no ge, as coberturas ao vivo ficam em "/ao-vivo/" e não têm
     * "/noticia/" no caminho, então eram descartadas justamente nas
     * notícias mais quentes do dia.
     */
    val alsoAllowedPathFragments: List<String> = emptyList(),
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
     * Complementos de quantidade além do [fallbackRssUrl], na ordem em que
     * devem ser tentados: últimas notícias, editorias principais e feeds
     * de editoria/páginas seguintes do próprio portal. Um único RSS costuma
     * trazer só 10–20 itens (parte repetida da homepage), então o
     * repositório segue complementando até a meta de itens únicos da fonte
     * ou o teto de requisições por fonte. Falha de um complemento é
     * isolada e não gera aviso quando a homepage funcionou.
     */
    val supplements: List<SupplementSource> = emptyList(),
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
    val usedFallback: Boolean = false,
    /** Quando esta fonte terminou de responder na varredura. */
    val fetchedAtMillis: Long = 0L
)

data class NewsResult(
    val items: List<NewsItem>,
    val outcomes: List<SourceOutcome>,
    val fetchedAtMillis: Long,
    /** true quando itens salvos de fontes que falharam continuam na lista. */
    val hasCachedItemsFromFailedSources: Boolean = false,
    /** true quando é só o cache (sem varredura nova nesta chamada). */
    val fromCache: Boolean = false
) {
    val failedSources: List<SourceOutcome> get() = outcomes.filter { it.failure != null }
}

/** Progresso de uma atualização: quantas fontes já responderam. */
data class RefreshProgress(
    val completedSources: Int,
    val totalSources: Int,
    /** Última fonte que respondeu, para a tela mostrar andamento útil. */
    val lastSourceName: String? = null
) {
    val fraction: Float
        get() = if (totalSources <= 0) 1f
        else completedSources.toFloat() / totalSources.toFloat()
}

/**
 * Trecho formatado dentro do texto puro de um bloco do leitor.
 *
 * [start] é inclusivo e [end] é exclusivo, nos índices do texto do bloco.
 * O texto puro continua sendo a fonte para resumo, busca e tradução; os
 * trechos só acrescentam a apresentação (negrito, itálico, cor etc.) que
 * a matéria tinha no site. [colorArgb] guarda a cor do site em ARGB.
 */
data class InlineTextSpan(
    val start: Int,
    val end: Int,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val colorArgb: Int? = null,
    val linkUrl: String? = null,
    /**
     * true quando o trecho era link/destaque clicável no site, mesmo se
     * o href era relativo quebrado, fragmento ou outro esquema sem
     * abertura segura. Nesse caso ele ganha cor/sublinhado do portal,
     * mas não vira alvo de toque.
     */
    val link: Boolean = false
) {
    val hasStyle: Boolean
        get() = bold || italic || underline || strikethrough ||
            colorArgb != null || link || !linkUrl.isNullOrBlank()
}

/** Blocos do leitor nativo, na ordem editorial da matéria. */
sealed interface ArticleBlock {
    data class Paragraph(
        val text: String,
        val spans: List<InlineTextSpan> = emptyList()
    ) : ArticleBlock

    data class Heading(
        val text: String,
        val level: Int = 2,
        val spans: List<InlineTextSpan> = emptyList()
    ) : ArticleBlock

    data class Quote(
        val text: String,
        val spans: List<InlineTextSpan> = emptyList()
    ) : ArticleBlock

    data class ListBlock(
        val items: List<String>,
        val ordered: Boolean = false,
        /** Trechos formatados de cada item, na mesma ordem de [items]. */
        val itemSpans: List<List<InlineTextSpan>> = emptyList()
    ) : ArticleBlock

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
