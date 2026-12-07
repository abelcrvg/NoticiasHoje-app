package com.abelcrvg.noticiashoje.data

/**
 * Lista configurável de fontes.
 *
 * A fonte principal dos destaques é sempre a varredura da página inicial
 * pública. O RSS (ou Google News RSS) complementa a quantidade quando a
 * homepage rende poucos itens e vira fallback quando ela bloqueia, muda
 * de estrutura ou não rende itens aproveitáveis.
 * Para adicionar um portal, basta acrescentar um [SourceConfig] aqui.
 */
object NewsSources {

    val all: List<SourceConfig> = listOf(
        // ---- Notícias gerais -------------------------------------------------
        SourceConfig(
            name = "G1",
            homepageUrl = "https://g1.globo.com/",
            hostSuffixes = listOf("g1.globo.com"),
            defaultCategory = Category.GERAL,
            requiredPathContains = "/noticia/",
            fallbackRssUrl = "https://g1.globo.com/rss/g1/",
            fallbackLabel = "RSS do G1",
            assumeSaoPauloTimeZone = true
        ),
        SourceConfig(
            name = "UOL Notícias",
            homepageUrl = "https://noticias.uol.com.br/",
            hostSuffixes = listOf("uol.com.br"),
            defaultCategory = Category.GERAL,
            excludedPathFragments = listOf(
                "/blog/", "/colunas/", "/coluna/", "/opiniao/", "/videos/", "/podcasts/"
            ),
            fallbackRssUrl = "https://rss.uol.com.br/feed/noticias.xml",
            fallbackLabel = "RSS do UOL Notícias",
            assumeSaoPauloTimeZone = true
        ),
        SourceConfig(
            name = "CNN Brasil",
            homepageUrl = "https://www.cnnbrasil.com.br/",
            hostSuffixes = listOf("cnnbrasil.com.br"),
            defaultCategory = Category.GERAL,
            fallbackRssUrl = "https://www.cnnbrasil.com.br/feed/",
            fallbackLabel = "RSS da CNN Brasil",
            assumeSaoPauloTimeZone = true
        ),
        SourceConfig(
            name = "Agência Brasil",
            homepageUrl = "https://agenciabrasil.ebc.com.br/",
            hostSuffixes = listOf("agenciabrasil.ebc.com.br"),
            defaultCategory = Category.BRASIL,
            fallbackRssUrl = "https://agenciabrasil.ebc.com.br/rss/ultimasnoticias/feed.xml",
            fallbackLabel = "RSS da Agência Brasil",
            assumeSaoPauloTimeZone = true
        ),
        SourceConfig(
            name = "BBC News Brasil",
            homepageUrl = "https://www.bbc.com/portuguese",
            hostSuffixes = listOf("bbc.com"),
            defaultCategory = Category.MUNDO,
            fallbackRssUrl = "https://feeds.bbci.co.uk/portuguese/rss.xml",
            fallbackLabel = "RSS da BBC News Brasil"
        ),

        // ---- Esportes ---------------------------------------------------------
        SourceConfig(
            name = "ge — Globo Esporte",
            homepageUrl = "https://ge.globo.com/",
            hostSuffixes = listOf("ge.globo.com"),
            defaultCategory = Category.ESPORTES,
            requiredPathContains = "/noticia/",
            // Não foi encontrado um RSS direto confiável do ge; o fallback
            // é a consulta pública do Google News restrita ao domínio.
            fallbackRssUrl = "https://news.google.com/rss/search?q=site%3Age.globo.com&hl=pt-BR&gl=BR&ceid=BR%3Apt-419",
            fallbackLabel = "Google News (site:ge.globo.com)",
            assumeSaoPauloTimeZone = true
        ),

        // ---- Tecnologia -------------------------------------------------------
        SourceConfig(
            name = "Tecnoblog",
            homepageUrl = "https://tecnoblog.net/",
            hostSuffixes = listOf("tecnoblog.net"),
            defaultCategory = Category.TECNOLOGIA,
            fallbackRssUrl = "https://tecnoblog.net/feed/",
            fallbackLabel = "RSS do Tecnoblog",
            assumeSaoPauloTimeZone = true
        ),
        SourceConfig(
            name = "Canaltech",
            homepageUrl = "https://canaltech.com.br/",
            hostSuffixes = listOf("canaltech.com.br"),
            defaultCategory = Category.TECNOLOGIA,
            fallbackRssUrl = "https://canaltech.com.br/rss/",
            fallbackLabel = "RSS do Canaltech",
            assumeSaoPauloTimeZone = true
        ),
        SourceConfig(
            name = "TecMundo",
            // O TecMundo passou a ficar dentro do portal do Estadão
            // (estadao.com.br/tecmundo); o endereço antigo redireciona.
            // O prefixo de caminho evita misturar matérias de outras
            // editorias do Estadão. Se a listagem exigir assinatura,
            // a fonte falha isolada e entra o fallback.
            homepageUrl = "https://www.estadao.com.br/tecmundo/",
            hostSuffixes = listOf("estadao.com.br", "tecmundo.com.br"),
            defaultCategory = Category.TECNOLOGIA,
            requiredPathPrefix = "/tecmundo",
            excludedPathFragments = listOf("/voxel/", "/videos/", "/galeria/"),
            fallbackRssUrl = "https://news.google.com/rss/search?q=site%3Aestadao.com.br%2Ftecmundo&hl=pt-BR&gl=BR&ceid=BR%3Apt-419",
            fallbackLabel = "Google News (site:estadao.com.br/tecmundo)",
            assumeSaoPauloTimeZone = true
        ),

        // ---- Jogos ------------------------------------------------------------
        SourceConfig(
            name = "IGN Brasil",
            homepageUrl = "https://br.ign.com/",
            hostSuffixes = listOf("ign.com"),
            defaultCategory = Category.JOGOS,
            excludedPathFragments = listOf(
                "/tag/", "/autor/", "/videos/", "/video/", "/podcasts/", "/listas/"
            ),
            fallbackRssUrl = "https://br.ign.com/feed.xml",
            fallbackLabel = "RSS do IGN Brasil",
            assumeSaoPauloTimeZone = true
        ),
        SourceConfig(
            name = "GameVicio",
            homepageUrl = "https://www.gamevicio.com/",
            hostSuffixes = listOf("gamevicio.com"),
            defaultCategory = Category.JOGOS,
            fallbackRssUrl = "https://www.gamevicio.com/feed/",
            fallbackLabel = "RSS do GameVicio",
            assumeSaoPauloTimeZone = true
        ),
        SourceConfig(
            name = "Voxel",
            // Seção de games do TecMundo. Com a mudança do TecMundo para
            // dentro do Estadão, este endereço pode redirecionar; os dois
            // hosts são aceitos e o fallback cobre o caso de bloqueio.
            homepageUrl = "https://www.tecmundo.com.br/voxel",
            hostSuffixes = listOf("tecmundo.com.br", "estadao.com.br"),
            defaultCategory = Category.JOGOS,
            requiredPathContains = "/voxel/",
            excludedPathFragments = listOf("/videos/", "/galeria/", "/lista/"),
            fallbackRssUrl = "https://news.google.com/rss/search?q=site%3Atecmundo.com.br%2Fvoxel&hl=pt-BR&gl=BR&ceid=BR%3Apt-419",
            fallbackLabel = "Google News (site:tecmundo.com.br/voxel)",
            assumeSaoPauloTimeZone = true
        )
    )
}
