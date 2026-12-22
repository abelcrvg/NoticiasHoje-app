package com.abelcrvg.noticiashoje.data

/**
 * Lista configurável de fontes.
 *
 * A fonte principal dos destaques é sempre a varredura da página inicial
 * pública. Como um único RSS costuma trazer só 10–20 itens (parte repetida
 * da homepage), a quantidade é complementada em sequência — RSS geral,
 * página de últimas notícias/editorias e feeds de editoria ou páginas
 * seguintes do próprio portal — até a fonte atingir a meta de itens
 * únicos ou o teto de requisições por fonte. O RSS geral também vira
 * fallback quando a homepage bloqueia, muda de estrutura ou não rende
 * itens aproveitáveis.
 * Para adicionar um portal, basta acrescentar um [SourceConfig] aqui.
 */
object NewsSources {

    /**
     * Consulta pública do Google News restrita a um domínio/caminho.
     * Serve de rede de segurança quando o portal não tem RSS confiável.
     */
    private fun googleNewsSite(site: String): String =
        "https://news.google.com/rss/search?q=site%3A" +
            site.replace("/", "%2F") + "&hl=pt-BR&gl=BR&ceid=BR%3Apt-419"

    val all: List<SourceConfig> = listOf(
        // ---- Notícias gerais -------------------------------------------------
        SourceConfig(
            name = "G1",
            homepageUrl = "https://g1.globo.com/",
            hostSuffixes = listOf("g1.globo.com"),
            defaultCategory = Category.GERAL,
            requiredPathContains = "/noticia/",
            alsoAllowedPathFragments = listOf("/ao-vivo/"),
            fallbackRssUrl = "https://g1.globo.com/rss/g1/",
            fallbackLabel = "RSS do G1",
            supplements = listOf(
                SupplementSource(
                    "https://g1.globo.com/ultimas-noticias/",
                    SupplementKind.LISTING, "Últimas notícias do G1"
                ),
                // Continuação do feed da homepage ("Veja mais").
                SupplementSource(
                    "https://g1.globo.com/index/feed/pagina-2.ghtml",
                    SupplementKind.LISTING, "Feed da homepage do G1 (página 2)"
                ),
                SupplementSource(
                    "https://g1.globo.com/rss/g1/politica/",
                    SupplementKind.RSS, "RSS de Política do G1"
                ),
                SupplementSource(
                    "https://g1.globo.com/rss/g1/economia/",
                    SupplementKind.RSS, "RSS de Economia do G1"
                )
            ),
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
            supplements = listOf(
                SupplementSource(
                    "https://noticias.uol.com.br/ultimas-noticias/",
                    SupplementKind.LISTING, "Últimas notícias do UOL"
                ),
                SupplementSource(
                    "https://rss.uol.com.br/feed/economia.xml",
                    SupplementKind.RSS, "RSS de Economia do UOL"
                ),
                SupplementSource(
                    "https://noticias.uol.com.br/politica/",
                    SupplementKind.LISTING, "Editoria de Política do UOL"
                )
            ),
            assumeSaoPauloTimeZone = true
        ),
        SourceConfig(
            name = "CNN Brasil",
            homepageUrl = "https://www.cnnbrasil.com.br/",
            hostSuffixes = listOf("cnnbrasil.com.br"),
            defaultCategory = Category.GERAL,
            fallbackRssUrl = "https://www.cnnbrasil.com.br/feed/",
            fallbackLabel = "RSS da CNN Brasil",
            supplements = listOf(
                SupplementSource(
                    "https://www.cnnbrasil.com.br/ultimas-noticias/",
                    SupplementKind.LISTING, "Últimas notícias da CNN Brasil"
                ),
                // Feed WordPress paginado: cada página traz o bloco
                // seguinte de notícias, sem repetir a primeira.
                SupplementSource(
                    "https://www.cnnbrasil.com.br/feed/?paged=2",
                    SupplementKind.RSS, "RSS da CNN Brasil (página 2)"
                ),
                SupplementSource(
                    "https://www.cnnbrasil.com.br/feed/?paged=3",
                    SupplementKind.RSS, "RSS da CNN Brasil (página 3)"
                )
            ),
            assumeSaoPauloTimeZone = true
        ),
        SourceConfig(
            name = "Agência Brasil",
            homepageUrl = "https://agenciabrasil.ebc.com.br/",
            hostSuffixes = listOf("agenciabrasil.ebc.com.br"),
            defaultCategory = Category.BRASIL,
            fallbackRssUrl = "https://agenciabrasil.ebc.com.br/rss/ultimasnoticias/feed.xml",
            fallbackLabel = "RSS da Agência Brasil",
            supplements = listOf(
                SupplementSource(
                    "https://agenciabrasil.ebc.com.br/rss/economia/feed.xml",
                    SupplementKind.RSS, "RSS de Economia da Agência Brasil"
                ),
                SupplementSource(
                    "https://agenciabrasil.ebc.com.br/rss/politica/feed.xml",
                    SupplementKind.RSS, "RSS de Política da Agência Brasil"
                ),
                SupplementSource(
                    "https://agenciabrasil.ebc.com.br/ultimasnoticias",
                    SupplementKind.LISTING, "Últimas notícias da Agência Brasil"
                )
            ),
            assumeSaoPauloTimeZone = true
        ),
        SourceConfig(
            name = "BBC News Brasil",
            homepageUrl = "https://www.bbc.com/portuguese",
            hostSuffixes = listOf("bbc.com"),
            defaultCategory = Category.MUNDO,
            excludedPathFragments = listOf("/topics/", "/podcasts/", "/live/"),
            fallbackRssUrl = "https://feeds.bbci.co.uk/portuguese/rss.xml",
            fallbackLabel = "RSS da BBC News Brasil",
            supplements = listOf(
                // A BBC não publica feeds por editoria em português; o
                // complemento seguinte é a consulta pública do Google
                // News restrita ao domínio, e depois a editoria
                // Internacional do próprio portal.
                SupplementSource(
                    "https://news.google.com/rss/search?q=site%3Abbc.com%2Fportuguese&hl=pt-BR&gl=BR&ceid=BR%3Apt-419",
                    SupplementKind.RSS, "Google News (site:bbc.com/portuguese)"
                ),
                SupplementSource(
                    "https://www.bbc.com/portuguese/topics/cmdm4ynm24kt",
                    SupplementKind.LISTING, "Internacional da BBC News Brasil"
                )
            )
        ),

        SourceConfig(
            name = "Folha de S.Paulo",
            homepageUrl = "https://www.folha.uol.com.br/",
            hostSuffixes = listOf("folha.uol.com.br"),
            defaultCategory = Category.GERAL,
            excludedPathFragments = listOf(
                "/opiniao/", "/colunas/", "/colunistas/", "/blogs/",
                "/folhinha/", "/videos/", "/podcasts/", "/fsp/", "/acervo/"
            ),
            fallbackRssUrl = "https://feeds.folha.uol.com.br/emcimadahora/rss091.xml",
            fallbackLabel = "RSS da Folha (Em cima da hora)",
            supplements = listOf(
                SupplementSource(
                    "https://feeds.folha.uol.com.br/mercado/rss091.xml",
                    SupplementKind.RSS, "RSS de Mercado da Folha"
                ),
                SupplementSource(
                    "https://feeds.folha.uol.com.br/mundo/rss091.xml",
                    SupplementKind.RSS, "RSS de Mundo da Folha"
                ),
                SupplementSource(
                    googleNewsSite("folha.uol.com.br"),
                    SupplementKind.RSS, "Google News (site:folha.uol.com.br)"
                )
            ),
            assumeSaoPauloTimeZone = true
        ),
        SourceConfig(
            name = "Poder360",
            homepageUrl = "https://www.poder360.com.br/",
            hostSuffixes = listOf("poder360.com.br"),
            defaultCategory = Category.BRASIL,
            excludedPathFragments = listOf(
                "/author/", "/candidato/", "/videos/", "/video/", "/podcasts/"
            ),
            fallbackRssUrl = "https://www.poder360.com.br/feed/",
            fallbackLabel = "RSS do Poder360",
            supplements = listOf(
                SupplementSource(
                    "https://www.poder360.com.br/feed/?paged=2",
                    SupplementKind.RSS, "RSS do Poder360 (página 2)"
                ),
                SupplementSource(
                    "https://www.poder360.com.br/feed/?paged=3",
                    SupplementKind.RSS, "RSS do Poder360 (página 3)"
                )
            ),
            assumeSaoPauloTimeZone = true
        ),
        SourceConfig(
            name = "Metrópoles",
            homepageUrl = "https://www.metropoles.com/",
            hostSuffixes = listOf("metropoles.com"),
            defaultCategory = Category.GERAL,
            excludedPathFragments = listOf(
                "/colunas/", "/videos/", "/video/", "/podcasts/", "/guia/"
            ),
            fallbackRssUrl = googleNewsSite("metropoles.com"),
            fallbackLabel = "Google News (site:metropoles.com)",
            supplements = listOf(
                SupplementSource(
                    "https://www.metropoles.com/feed",
                    SupplementKind.RSS, "RSS do Metrópoles"
                )
            ),
            assumeSaoPauloTimeZone = true
        ),
        SourceConfig(
            name = "DW Brasil",
            homepageUrl = "https://www.dw.com/pt-br/",
            hostSuffixes = listOf("dw.com"),
            defaultCategory = Category.MUNDO,
            requiredPathContains = "/pt-br/",
            excludedPathFragments = listOf("/video", "/podcast", "/audio"),
            fallbackRssUrl = googleNewsSite("dw.com/pt-br"),
            fallbackLabel = "Google News (site:dw.com/pt-br)",
            supplements = listOf(
                SupplementSource(
                    "https://rss.dw.com/xml/rss-br-all",
                    SupplementKind.RSS, "RSS da DW Brasil"
                )
            )
        ),
        SourceConfig(
            name = "Exame",
            homepageUrl = "https://exame.com/",
            hostSuffixes = listOf("exame.com"),
            defaultCategory = Category.BRASIL,
            excludedPathFragments = listOf(
                "/colunistas/", "/videos/", "/podcast", "/newsletters/", "/exame-in/"
            ),
            fallbackRssUrl = googleNewsSite("exame.com"),
            fallbackLabel = "Google News (site:exame.com)",
            supplements = listOf(
                SupplementSource(
                    "https://exame.com/feed/",
                    SupplementKind.RSS, "RSS da Exame"
                ),
                SupplementSource(
                    "https://exame.com/feed/?paged=2",
                    SupplementKind.RSS, "RSS da Exame (página 2)"
                )
            ),
            assumeSaoPauloTimeZone = true
        ),

        // ---- Esportes ---------------------------------------------------------
        SourceConfig(
            name = "ge — Globo Esporte",
            homepageUrl = "https://ge.globo.com/",
            hostSuffixes = listOf("ge.globo.com"),
            defaultCategory = Category.ESPORTES,
            requiredPathContains = "/noticia/",
            alsoAllowedPathFragments = listOf("/ao-vivo/"),
            // Não foi encontrado um RSS direto confiável do ge; o fallback
            // é a consulta pública do Google News restrita ao domínio.
            fallbackRssUrl = "https://news.google.com/rss/search?q=site%3Age.globo.com&hl=pt-BR&gl=BR&ceid=BR%3Apt-419",
            fallbackLabel = "Google News (site:ge.globo.com)",
            supplements = listOf(
                SupplementSource(
                    "https://ge.globo.com/futebol/",
                    SupplementKind.LISTING, "Editoria de Futebol do ge"
                ),
                // Continuação do feed da homepage ("Veja mais").
                SupplementSource(
                    "https://ge.globo.com/index/feed/pagina-2.ghtml",
                    SupplementKind.LISTING, "Feed da homepage do ge (página 2)"
                ),
                SupplementSource(
                    "https://ge.globo.com/index/feed/pagina-3.ghtml",
                    SupplementKind.LISTING, "Feed da homepage do ge (página 3)"
                ),
                SupplementSource(
                    "https://news.google.com/rss/search?q=site%3Age.globo.com%2Ffutebol&hl=pt-BR&gl=BR&ceid=BR%3Apt-419",
                    SupplementKind.RSS, "Google News (site:ge.globo.com/futebol)"
                )
            ),
            assumeSaoPauloTimeZone = true
        ),

        SourceConfig(
            name = "ESPN Brasil",
            homepageUrl = "https://www.espn.com.br/",
            hostSuffixes = listOf("espn.com.br"),
            defaultCategory = Category.ESPORTES,
            // Matérias da ESPN têm sempre "/_/id/<número>/" no caminho.
            requiredPathContains = "/id/",
            excludedPathFragments = listOf("/video/", "/blogs/", "/fantasy/"),
            fallbackRssUrl = googleNewsSite("espn.com.br"),
            fallbackLabel = "Google News (site:espn.com.br)",
            supplements = listOf(
                SupplementSource(
                    "https://www.espn.com.br/espn/rss/news",
                    SupplementKind.RSS, "RSS da ESPN Brasil"
                ),
                SupplementSource(
                    "https://www.espn.com.br/futebol/",
                    SupplementKind.LISTING, "Editoria de Futebol da ESPN Brasil"
                )
            ),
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
            supplements = listOf(
                SupplementSource(
                    "https://tecnoblog.net/feed/?paged=2",
                    SupplementKind.RSS, "RSS do Tecnoblog (página 2)"
                ),
                SupplementSource(
                    "https://tecnoblog.net/feed/?paged=3",
                    SupplementKind.RSS, "RSS do Tecnoblog (página 3)"
                ),
                SupplementSource(
                    "https://tecnoblog.net/noticias/",
                    SupplementKind.LISTING, "Editoria de Notícias do Tecnoblog"
                )
            ),
            assumeSaoPauloTimeZone = true
        ),
        SourceConfig(
            name = "Canaltech",
            homepageUrl = "https://canaltech.com.br/",
            hostSuffixes = listOf("canaltech.com.br"),
            defaultCategory = Category.TECNOLOGIA,
            fallbackRssUrl = "https://canaltech.com.br/rss/",
            fallbackLabel = "RSS do Canaltech",
            supplements = listOf(
                SupplementSource(
                    "https://canaltech.com.br/apps/",
                    SupplementKind.LISTING, "Editoria de Apps do Canaltech"
                ),
                SupplementSource(
                    "https://canaltech.com.br/software/",
                    SupplementKind.LISTING, "Editoria de Software do Canaltech"
                ),
                SupplementSource(
                    "https://canaltech.com.br/rss/apps/",
                    SupplementKind.RSS, "RSS de Apps do Canaltech"
                )
            ),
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
            // O prefixo só vale dentro do Estadão; links para
            // tecmundo.com.br já são do portal e não o têm.
            requiredPathPrefixHostSuffix = "estadao.com.br",
            excludedPathFragments = listOf("/voxel/", "/videos/", "/galeria/"),
            fallbackRssUrl = "https://news.google.com/rss/search?q=site%3Aestadao.com.br%2Ftecmundo&hl=pt-BR&gl=BR&ceid=BR%3Apt-419",
            fallbackLabel = "Google News (site:estadao.com.br/tecmundo)",
            supplements = listOf(
                SupplementSource(
                    "https://www.tecmundo.com.br/ultimas-noticias",
                    SupplementKind.LISTING, "Últimas notícias do TecMundo"
                ),
                SupplementSource(
                    "https://news.google.com/rss/search?q=site%3Atecmundo.com.br%20-voxel&hl=pt-BR&gl=BR&ceid=BR%3Apt-419",
                    SupplementKind.RSS, "Google News (site:tecmundo.com.br)"
                )
            ),
            assumeSaoPauloTimeZone = true
        ),

        SourceConfig(
            name = "Olhar Digital",
            homepageUrl = "https://olhardigital.com.br/",
            hostSuffixes = listOf("olhardigital.com.br"),
            defaultCategory = Category.TECNOLOGIA,
            excludedPathFragments = listOf("/videos/", "/video/", "/podcast", "/colunistas/"),
            fallbackRssUrl = "https://olhardigital.com.br/feed/",
            fallbackLabel = "RSS do Olhar Digital",
            supplements = listOf(
                SupplementSource(
                    "https://olhardigital.com.br/feed/?paged=2",
                    SupplementKind.RSS, "RSS do Olhar Digital (página 2)"
                ),
                SupplementSource(
                    "https://olhardigital.com.br/feed/?paged=3",
                    SupplementKind.RSS, "RSS do Olhar Digital (página 3)"
                )
            ),
            assumeSaoPauloTimeZone = true
        ),
        SourceConfig(
            name = "Adrenaline",
            homepageUrl = "https://adrenaline.com.br/",
            hostSuffixes = listOf("adrenaline.com.br"),
            defaultCategory = Category.TECNOLOGIA,
            excludedPathFragments = listOf("/videos/", "/video/", "/podcast", "/review-"),
            fallbackRssUrl = "https://adrenaline.com.br/feed/",
            fallbackLabel = "RSS do Adrenaline",
            supplements = listOf(
                SupplementSource(
                    "https://adrenaline.com.br/feed/?paged=2",
                    SupplementKind.RSS, "RSS do Adrenaline (página 2)"
                ),
                SupplementSource(
                    googleNewsSite("adrenaline.com.br"),
                    SupplementKind.RSS, "Google News (site:adrenaline.com.br)"
                )
            ),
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
            supplements = listOf(
                SupplementSource(
                    "https://br.ign.com/news",
                    SupplementKind.LISTING, "Notícias do IGN Brasil"
                ),
                SupplementSource(
                    "https://news.google.com/rss/search?q=site%3Abr.ign.com&hl=pt-BR&gl=BR&ceid=BR%3Apt-419",
                    SupplementKind.RSS, "Google News (site:br.ign.com)"
                )
            ),
            assumeSaoPauloTimeZone = true
        ),
        SourceConfig(
            name = "GameVicio",
            homepageUrl = "https://www.gamevicio.com/",
            hostSuffixes = listOf("gamevicio.com"),
            defaultCategory = Category.JOGOS,
            fallbackRssUrl = "https://www.gamevicio.com/feed/",
            fallbackLabel = "RSS do GameVicio",
            supplements = listOf(
                SupplementSource(
                    "https://www.gamevicio.com/feed/?paged=2",
                    SupplementKind.RSS, "RSS do GameVicio (página 2)"
                ),
                SupplementSource(
                    "https://www.gamevicio.com/feed/?paged=3",
                    SupplementKind.RSS, "RSS do GameVicio (página 3)"
                ),
                SupplementSource(
                    "https://www.gamevicio.com/page/2/",
                    SupplementKind.LISTING, "Página 2 do GameVicio"
                )
            ),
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
            supplements = listOf(
                SupplementSource(
                    "https://www.tecmundo.com.br/voxel/ultimas-noticias",
                    SupplementKind.LISTING, "Últimas notícias do Voxel"
                ),
                SupplementSource(
                    "https://news.google.com/rss/search?q=site%3Atecmundo.com.br%2Fvoxel%20games&hl=pt-BR&gl=BR&ceid=BR%3Apt-419",
                    SupplementKind.RSS, "Google News (Voxel games)"
                )
            ),
            assumeSaoPauloTimeZone = true
        ),
        SourceConfig(
            name = "Nintendo Blast",
            homepageUrl = "https://www.nintendoblast.com.br/",
            hostSuffixes = listOf("nintendoblast.com.br"),
            defaultCategory = Category.JOGOS,
            excludedPathFragments = listOf("/videos/", "/podcast", "/tag/"),
            fallbackRssUrl = "https://www.nintendoblast.com.br/feed",
            fallbackLabel = "RSS do Nintendo Blast",
            supplements = listOf(
                SupplementSource(
                    "https://www.nintendoblast.com.br/feed?paged=2",
                    SupplementKind.RSS, "RSS do Nintendo Blast (página 2)"
                ),
                SupplementSource(
                    googleNewsSite("nintendoblast.com.br"),
                    SupplementKind.RSS, "Google News (site:nintendoblast.com.br)"
                )
            ),
            assumeSaoPauloTimeZone = true
        )
    )
}
