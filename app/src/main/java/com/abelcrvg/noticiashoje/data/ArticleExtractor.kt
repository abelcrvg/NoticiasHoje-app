package com.abelcrvg.noticiashoje.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import java.net.URI
import java.text.Normalizer
import java.util.Locale

/**
 * Leitor nativo: baixa a página da matéria e extrai o conteúdo principal
 * para exibição na interface do próprio app (sem WebView do portal).
 *
 * Camadas de extração, da mais estruturada para a mais heurística:
 * 1. JSON-LD da matéria (articleBody/headline/description/image/
 *    datePublished/author), quando o portal publica;
 * 2. Metadados Open Graph/Twitter e meta tags de artigo (título, resumo,
 *    imagem, autor, data);
 * 3. Heurística de HTML: escolhe o contêiner com maior densidade de texto
 *    de artigo (article/main ou divs de corpo de matéria) e coleta
 *    parágrafos e subtítulos (h2/h3) em ordem, removendo menus, anúncios,
 *    relacionados, compartilhar e textos repetidos/curtos demais.
 *
 * O corpo exibido é o mais completo entre JSON-LD e heurística; título,
 * resumo, imagem, autor e data são completados entre as camadas.
 *
 * Limites: não burla paywall, login ou captcha. Se o conteúdo estiver
 * restrito, mostra só o que estiver publicamente acessível e avisa; se a
 * extração vier vazia ou curta demais, lança erro para a tela oferecer
 * tentar de novo ou abrir o original no navegador. O artigo extraído fica
 * só em cache curto em memória, para leitura no aparelho — sem servidor
 * nem redistribuição.
 */
class ArticleRepository(
    private val extractor: ArticleExtractor = ArticleExtractor()
) {
    private data class Cached(val content: ArticleContent, val fetchedAtMillis: Long)

    private val cache = mutableMapOf<String, Cached>()
    private val cacheLock = Any()

    /**
     * Imagens internas já vistas e a matéria dona de cada uma. A mesma
     * foto interna aparecendo em outra matéria costuma ser módulo de
     * recomendadas/mais lidas do portal, então ela é removida das
     * matérias seguintes.
     */
    private val internalImageOwners = mutableMapOf<String, String>()

    suspend fun load(item: NewsItem, forceRefresh: Boolean = false): ArticleContent {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            // Leitor e download offline podem pedir ao mesmo tempo; o
            // mapa comum sem trava podia lançar erro genérico e derrubar
            // a abertura. A busca em si roda fora da trava.
            synchronized(cacheLock) {
                cache[item.link]?.let { cached ->
                    if (now - cached.fetchedAtMillis < CACHE_TTL_MILLIS) {
                        return cached.content
                    }
                }
            }
        }
        val fetched = extractor.fetch(item)
        return synchronized(cacheLock) {
            // Filtro de foto repetida é acessório: se falhar, entrega a
            // matéria como extraída em vez de erro genérico no leitor.
            val content = runCatching {
                filterRepeatedInternalImages(item, fetched)
            }.getOrDefault(fetched)
            cache[item.link] = Cached(content, System.currentTimeMillis())
            // Cache em memória limitado: guardar toda matéria aberta na
            // sessão segurava texto/imagens e piorava o travamento.
            while (cache.size > MAX_CACHED_ARTICLES) {
                cache.remove(cache.keys.first())
            }
            content
        }
    }

    private fun filterRepeatedInternalImages(
        item: NewsItem,
        content: ArticleContent
    ): ArticleContent {
        val filteredBlocks = content.blocks.filterNot { block ->
            if (block !is ArticleBlock.Image) return@filterNot false
            val key = normalizedImageKey(block.url) ?: return@filterNot false
            val owner = internalImageOwners[key]
            owner != null && owner != item.link
        }
        filteredBlocks.filterIsInstance<ArticleBlock.Image>().forEach { block ->
            normalizedImageKey(block.url)?.let { key ->
                if (key !in internalImageOwners) {
                internalImageOwners[key] = item.link
                while (internalImageOwners.size > 500) {
                    internalImageOwners.remove(internalImageOwners.keys.first())
                }
            }
            }
        }
        return if (filteredBlocks == content.blocks) {
            content
        } else {
            content.copy(blocks = filteredBlocks)
        }
    }

    private companion object {
        const val CACHE_TTL_MILLIS = 30 * 60 * 1000L
        const val MAX_CACHED_ARTICLES = 24
    }
}

class ArticleExtractionException(message: String) : Exception(message)

class ArticleExtractor {

    suspend fun fetch(item: NewsItem): ArticleContent = withContext(Dispatchers.IO) {
        val downloaded = try {
            fetchHtmlWithRetry(item.link, originReferer(item.link))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val failure = e.toSourceFailure()
            throw ArticleExtractionException(
                "Não foi possível baixar a matéria de ${item.sourceName} agora. " +
                    "${failure.message} Tente de novo ou abra o original."
            )
        }
        // Complemento via Google News RSS entra com link de
        // redirecionamento. Se o HTTP não redirecionar sozinho e a
        // página intermediária declarar o canônico do portal, busca
        // esse endereço público uma vez; sem isso a extração rodava
        // sobre a página do Google e nenhuma matéria abria.
        val canonical = canonicalArticleUrl(downloaded)
        val resolved = if (canonical != null &&
            canonicalUrl(canonical) != canonicalUrl(downloaded.finalUrl)
        ) {
            try {
                fetchHtmlWithRetry(canonical, originReferer(canonical))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                downloaded
            }
        } else {
            downloaded
        }
        val effectiveItem = if (resolved.finalUrl.startsWith("http")) {
            item.copy(link = resolved.finalUrl)
        } else {
            item
        }
        extractSafely(effectiveItem, resolved.body)
    }

    /**
     * Extração completa com rede de segurança: se qualquer camada
     * (JSON-LD, cores CSS, transferência de formatação, contêiner)
     * lançar exceção inesperada, cai para a leitura simples dos
     * parágrafos públicos da página em vez de mostrar erro seco para
     * matéria que baixou. Só vira erro quando nem a leitura simples
     * encontra texto público aproveitável.
     */
    private fun extractSafely(item: NewsItem, html: String): ArticleContent {
        return try {
            extract(item, html)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ArticleExtractionException) {
            extractSimple(item, html) ?: throw e
        } catch (_: Exception) {
            extractSimple(item, html) ?: throw ArticleExtractionException(
                "Não consegui extrair o texto desta matéria de " +
                    "${item.sourceName}. Tente de novo ou abra o original."
            )
        }
    }

    /**
     * Leitura simples e conservadora: título/resumo estruturados e os
     * parágrafos visíveis da página, em ordem, sem módulos de
     * relacionadas e sem inventar texto. Serve de reserva quando a
     * extração rica falha; prévia curta ganha aviso e "Ver original".
     */
    private fun extractSimple(item: NewsItem, html: String): ArticleContent? {
        return runCatching {
            val doc = Jsoup.parse(html, item.link)
            val meta = runCatching { extractMeta(doc, item) }.getOrNull()
            val title = cleanTitle(
                firstNotBlank(meta?.title, item.title),
                item.sourceName
            ).ifBlank { item.title }
            val summary = listOfNotNull(meta?.description, item.summary)
                .map { normalizeText(it) }
                .firstOrNull {
                    it.length >= 10 && !it.equals(title, ignoreCase = true)
                }
            val seen = mutableSetOf<String>()
            val paragraphs = doc.select("article p, main p, p")
                .filter { element ->
                    !isInRelatedModule(element) &&
                        element.parents().none {
                            it.tagName() in setOf("blockquote", "li", "nav", "header", "footer", "aside")
                        }
                }
                .map { normalizeText(it.text()) }
                .filter { text ->
                    text.length >= MIN_PARAGRAPH_CHARS &&
                        !isBoilerplate(text) &&
                        seen.add(text.lowercase().take(160))
                }
                .take(200)
            val blocks = when {
                paragraphs.isNotEmpty() ->
                    paragraphs.map { ArticleBlock.Paragraph(it) }
                summary != null -> listOf(ArticleBlock.Paragraph(summary))
                else -> emptyList()
            }
            if (blocks.isEmpty() && summary == null) return@runCatching null
            val imageUrl = listOf(meta?.imageUrl, item.imageUrl)
                .firstNotNullOfOrNull { normalizeImageUrl(it, item.link) }
                ?.takeIf { isUsableImageUrl(it) && !isPromotionalImageUrl(it) }
            val bodyChars = totalChars(blocks)
            ArticleContent(
                title = title,
                subtitle = summary?.takeUnless { candidate ->
                    blocks.filterIsInstance<ArticleBlock.Paragraph>()
                        .any { it.text.equals(candidate, ignoreCase = true) }
                },
                sourceName = item.sourceName,
                author = meta?.author
                    ?.let { normalizeText(it).removePrefix("Por ").removePrefix("por ") }
                    ?.takeIf { it.isNotBlank() },
                publishedAtMillis = meta?.publishedAtMillis
                    ?: item.publishedAtMillis.takeIf { item.publishedAtVerified },
                publishedAtVerified = meta?.publishedAtMillis != null ||
                    (item.publishedAtVerified && item.publishedAtMillis != null),
                imageUrl = imageUrl,
                imageCaption = null,
                blocks = blocks,
                originalUrl = item.link,
                note = if (bodyChars < MIN_BODY_CHARS) {
                    "Não consegui extrair o texto completo desta matéria. " +
                        "Mostrando a prévia pública; use “Ver original” " +
                        "para ler no site ou tente de novo mais tarde."
                } else {
                    null
                }
            )
        }.getOrNull()
    }

    /** Origem da matéria como Referer, como ao navegar do portal. */
    private fun originReferer(url: String): String? {
        val uri = runCatching { URI(normalizeFetchUrl(url) ?: url) }.getOrNull()
            ?: return null
        val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
        return "https://$host/"
    }

    /** Canônico declarado numa página intermediária de redirecionamento. */
    private fun canonicalArticleUrl(downloaded: HttpGetResult): String? {
        val host = runCatching {
            URI(downloaded.finalUrl).host.orEmpty().lowercase()
        }.getOrDefault("")
        if (host != "news.google.com" && !host.endsWith(".news.google.com")) {
            return null
        }
        val doc = runCatching {
            Jsoup.parse(downloaded.body, downloaded.finalUrl)
        }.getOrNull() ?: return null
        val candidates = listOf(
            doc.selectFirst("link[rel=canonical]")?.attr("href"),
            doc.selectFirst("meta[property=og:url]")?.attr("content"),
            doc.selectFirst("meta[http-equiv=refresh]")?.attr("content")
                ?.substringAfter("url=", "")
                ?.trim()
                ?.trim('"', '\'')
        )
        return candidates.firstNotNullOfOrNull { raw ->
            resolveUrl(downloaded.finalUrl, raw)?.takeIf { candidate ->
                val candidateHost = runCatching {
                    URI(candidate).host.orEmpty().lowercase()
                }.getOrDefault("")
                candidateHost.isNotBlank() &&
                    candidateHost != "news.google.com" &&
                    !candidateHost.endsWith(".google.com")
            }
        }
    }

    /**
     * Uma nova tentativa curta para falha transitória ou bloqueio
     * temporário (403/406/429/5xx), alternando o Referer. Continua
     * sendo uma busca pública comum, com User-Agent honesto: se o
     * portal mantiver o bloqueio, o erro classificado é mostrado.
     */
    private suspend fun fetchHtmlWithRetry(
        url: String,
        referer: String?
    ): HttpGetResult {
        val accept = "text/html,application/xhtml+xml," +
            "application/xml;q=0.9,*/*;q=0.8"
        return try {
            httpGetWithFinalUrl(
                url, accept,
                maxBytes = MAX_ARTICLE_BYTES,
                connectTimeoutMillis = 10_000,
                readTimeoutMillis = 20_000,
                referer = referer
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val failure = e.toSourceFailure()
            val worthRetrying = failure.retryable ||
                failure.httpCode?.let { it in setOf(401, 403, 406, 429) } == true
            if (!worthRetrying) throw e
            delay(1_100L)
            httpGetWithFinalUrl(
                url, accept,
                maxBytes = MAX_ARTICLE_BYTES,
                connectTimeoutMillis = 10_000,
                readTimeoutMillis = 20_000,
                referer = if (referer == null) originReferer(url) else null
            )
        }
    }

    internal fun extract(item: NewsItem, html: String): ArticleContent {
        val doc = Jsoup.parse(html, item.link)
        // Cada camada é isolada: JSON-LD quebrado, CSS gigante ou
        // transferência de formatação com problema não podem derrubar
        // a abertura inteira quando outra camada tem o texto.
        val jsonLd = runCatching { extractJsonLd(doc, item) }.getOrNull()
        val meta = runCatching { extractMeta(doc, item) }.getOrElse {
            MetaArticle(null, null, null, null, null, null, null)
        }
        val cssColors = runCatching { extractCssColors(doc) }
            .getOrDefault(CssColors.EMPTY)
        val htmlBlocks = runCatching {
            extractHtmlBlocks(doc, item.title, cssColors)
        }.getOrDefault(emptyList())
        val jsonLdBlocks = jsonLd?.let { article ->
            runCatching { splitBodyText(article.bodyText, item.link) }
                .getOrElse { plainParagraphBlocks(article.bodyText) }
        }.orEmpty()

        val chosenBlocks = runCatching {
            chooseBlocks(jsonLdBlocks, htmlBlocks)
        }.getOrElse {
            if (totalChars(htmlBlocks) >= totalChars(jsonLdBlocks)) {
                htmlBlocks
            } else {
                jsonLdBlocks
            }
        }
        val blocks = runCatching { cleanBlocks(chosenBlocks) }
            .getOrElse { chosenBlocks }

        val restricted = runCatching { isRestricted(doc, jsonLd) }
            .getOrDefault(false)
        val bodyTooShort = totalChars(blocks) < MIN_BODY_CHARS

        val title = cleanTitle(
            firstNotBlank(jsonLd?.headline, meta.title, item.title),
            item.sourceName
        )
        val subtitle = listOfNotNull(jsonLd?.description, meta.description, item.summary)
            .map { normalizeText(it) }
            .firstOrNull { candidate ->
                candidate.length >= 20 &&
                    !candidate.equals(title, ignoreCase = true) &&
                    !blocks.filterIsInstance<ArticleBlock.Paragraph>().firstOrNull()?.text
                        ?.startsWith(candidate.take(60), ignoreCase = true).orFalse()
            }
        // Imagem principal só de fonte estruturada da própria matéria
        // (JSON-LD conferido contra URL/título, Open Graph) ou da foto do
        // card. Sem fallback para "primeira imagem de article/main": em
        // vários portais essa é a foto de um módulo de mais
        // lidas/recomendadas, repetida em matérias de outros assuntos.
        // Sem confiança, o leitor fica sem imagem principal.
        val imageCandidates = listOf(
            jsonLd?.imageUrl to jsonLd?.imageAlt,
            meta.imageUrl to meta.imageAlt,
            item.imageUrl to null
        ).mapNotNull { (rawUrl, alt) ->
            normalizeImageUrl(rawUrl, item.link)?.let { resolved -> resolved to alt }
        }
        val selectedImage = imageCandidates.firstOrNull { (candidate, alt) ->
            isUsableImageUrl(candidate) &&
                !isPromotionalImageUrl(candidate) &&
                !imageAltLooksLikeOtherHeadline(alt, title)
        }
        val imageUrl = selectedImage?.first
        val metaImageUrl = normalizeImageUrl(meta.imageUrl, item.link)
        val imageCaption = meta.imageCaption
            ?.takeIf {
                imageUrl != null &&
                    normalizedImageKey(imageUrl) == normalizedImageKey(metaImageUrl) &&
                    !imageAltLooksLikeOtherHeadline(it, title)
            }
            ?.let { normalizeText(it) }
            ?.takeIf { it.isNotBlank() }
        val mainImageKey = normalizedImageKey(imageUrl)
        val extractedBlocks = blocks.filterNot { block ->
            block is ArticleBlock.Image &&
                mainImageKey != null &&
                normalizedImageKey(block.url) == mainImageKey
        }
        // Corpo completo não extraído não é erro seco quando há prévia
        // pública: mostra título/resumo/trechos que vieram, com aviso e
        // "Ver original" no rodapé do leitor. Sem nenhum texto público
        // aproveitável, aí sim a tela de erro oferece tentar de novo.
        val publicSummary = listOfNotNull(
            jsonLd?.description, meta.description, item.summary
        ).map { normalizeText(it) }
            .firstOrNull { it.length >= 10 && !it.equals(title, ignoreCase = true) }
        val finalBlocks = when {
            !bodyTooShort -> extractedBlocks
            extractedBlocks.any { it !is ArticleBlock.Image } -> extractedBlocks
            publicSummary != null ->
                listOf(ArticleBlock.Paragraph(publicSummary))
            // A página baixou e tem título/foto públicos: abre como
            // prévia com aviso e "Ver original" em vez de erro seco.
            title.isNotBlank() || imageUrl != null -> extractedBlocks
            else -> throw ArticleExtractionException(
                if (restricted) {
                    "Esta matéria parece restrita a assinantes ou exige login em " +
                        "${item.sourceName}, e não há prévia pública para o leitor. " +
                        "Você pode abrir o original no navegador."
                } else {
                    "Não consegui extrair o texto desta matéria de ${item.sourceName}. " +
                        "A página pode ter mudado de estrutura ou bloqueado a leitura. " +
                        "Tente de novo ou abra o original no navegador."
                }
            )
        }

        return ArticleContent(
            title = title,
            subtitle = subtitle?.takeUnless { candidate ->
                bodyTooShort && finalBlocks.filterIsInstance<ArticleBlock.Paragraph>()
                    .any { it.text.equals(candidate, ignoreCase = true) }
            },
            sourceName = item.sourceName,
            author = firstNotBlank(jsonLd?.author, meta.author)
                ?.let { normalizeText(it).removePrefix("Por ").removePrefix("por ") }
                ?.takeIf { it.isNotBlank() },
            publishedAtMillis = jsonLd?.publishedAtMillis
                ?: meta.publishedAtMillis
                ?: item.publishedAtMillis.takeIf { item.publishedAtVerified },
            publishedAtVerified = jsonLd?.publishedAtMillis != null ||
                meta.publishedAtMillis != null ||
                (item.publishedAtVerified && item.publishedAtMillis != null),
            imageUrl = imageUrl,
            imageCaption = imageCaption,
            blocks = finalBlocks,
            originalUrl = item.link,
            note = when {
                bodyTooShort && restricted ->
                    "Parte desta matéria pode estar restrita a assinantes. " +
                        "Mostrando apenas a prévia publicamente acessível; " +
                        "use “Ver original” para ler no site."
                bodyTooShort ->
                    "Não consegui extrair o texto completo desta matéria. " +
                        "Mostrando a prévia pública; use “Ver original” " +
                        "para ler no site ou tente de novo mais tarde."
                restricted ->
                    "Parte desta matéria pode estar restrita a assinantes. " +
                        "Mostrando apenas o conteúdo publicamente acessível."
                else -> null
            }
        )
    }

    // ---- Camada 1: JSON-LD -------------------------------------------------

    private data class JsonLdArticle(
        val headline: String?,
        val description: String?,
        val bodyText: String,
        val imageUrl: String?,
        val imageAlt: String?,
        val author: String?,
        val publishedAtMillis: Long?,
        val accessibleForFree: Boolean?
    )

    private fun extractJsonLd(doc: Document, item: NewsItem): JsonLdArticle? {
        val candidates = mutableListOf<JSONObject>()
        for (script in doc.select("script[type=application/ld+json]")) {
            val text = script.data().trim()
            if (text.isEmpty()) continue
            runCatching {
                val root: Any = if (text.startsWith("[")) JSONArray(text) else JSONObject(text)
                collectJsonLd(root, candidates)
            }
        }
        if (candidates.isEmpty()) return null

        // A página pode trazer JSON-LD de matérias recomendadas junto do
        // da matéria aberta. Só aceita objeto que case com a URL ou com o
        // título; havendo vários sem casamento, ignora o JSON-LD inteiro
        // em vez de importar título/foto de outra notícia.
        val scored = candidates.map { candidate ->
            candidate to jsonLdMatchScore(candidate, item)
        }
        val matching = scored.filter { (_, score) -> score > 0.0 }
        val pool = when {
            matching.isNotEmpty() -> matching
            candidates.size == 1 -> scored
            else -> emptyList()
        }
        val best = pool.maxWithOrNull(
            compareBy<Pair<JSONObject, Double>> { it.second }
                .thenBy { it.first.optString("articleBody").length }
        )?.first ?: return null
        return JsonLdArticle(
            headline = best.optString("headline").ifBlank { best.optString("name") }
                .takeIf { it.isNotBlank() },
            description = best.optString("description")
                .ifBlank { best.optString("alternativeHeadline") }
                .takeIf { it.isNotBlank() },
            bodyText = best.optString("articleBody"),
            imageUrl = imageFromJson(best, item.link),
            imageAlt = imageAltFromJson(best),
            author = authorFromJson(best.opt("author")),
            // Sem casamento de URL/título, o objeto pode ser de uma
            // recomendada: não importa a data dele. dateModified também
            // não é horário de postagem.
            publishedAtMillis = if (matching.isNotEmpty()) {
                parseCardPublishedAtMillis(
                    raw = best.optString("datePublished"),
                    assumeSaoPauloTimeZone = assumeSaoPauloTimeZoneFor(item),
                    allowBareTime = false
                )
            } else {
                null
            },
            accessibleForFree = when {
                best.has("isAccessibleForFree") -> best.optBoolean("isAccessibleForFree", true)
                else -> null
            }
        )
    }

    private fun collectJsonLd(node: Any?, out: MutableList<JSONObject>) {
        when (node) {
            is JSONObject -> {
                val type = node.optString("@type").lowercase()
                val hasBody = node.optString("articleBody").isNotBlank()
                if (hasBody || "article" in type || "reportage" in type) {
                    out += node
                }
                val keys = node.keys()
                while (keys.hasNext()) collectJsonLd(node.opt(keys.next()), out)
            }
            is JSONArray -> for (i in 0 until node.length()) collectJsonLd(node.opt(i), out)
        }
    }

    private fun jsonLdMatchScore(candidate: JSONObject, item: NewsItem): Double {
        val itemKey = canonicalUrl(item.link)
        val candidateUrls = mutableListOf<String>()
        for (key in listOf("url", "@id")) {
            candidate.optString(key).takeIf { it.startsWith("http") }
                ?.let { candidateUrls += it }
        }
        when (val mainEntity = candidate.opt("mainEntityOfPage")) {
            is String -> if (mainEntity.startsWith("http")) candidateUrls += mainEntity
            is JSONObject -> {
                for (key in listOf("@id", "url")) {
                    mainEntity.optString(key).takeIf { it.startsWith("http") }
                        ?.let { candidateUrls += it }
                }
            }
        }
        if (candidateUrls.any { canonicalUrl(it) == itemKey }) return 100.0

        val headline = candidate.optString("headline")
            .ifBlank { candidate.optString("name") }
        val similarity = headlineSimilarity(headline, item.title)
        return if (similarity >= 0.55) 60.0 + similarity * 20.0 else 0.0
    }

    private fun imageAltFromJson(node: JSONObject): String? {
        for (key in listOf("image", "thumbnailUrl", "thumbnail", "imageUrl")) {
            val value = node.opt(key) ?: continue
            val objects = when (value) {
                is JSONObject -> listOf(value)
                is JSONArray -> (0 until value.length())
                    .mapNotNull { value.opt(it) as? JSONObject }
                else -> emptyList()
            }
            for (obj in objects) {
                for (altKey in listOf("caption", "name", "alternativeHeadline", "description")) {
                    obj.optString(altKey).takeIf { it.isNotBlank() }
                        ?.let { return normalizeText(it) }
                }
            }
        }
        return null
    }

    private fun authorFromJson(value: Any?): String? = when (value) {
        is String -> value.takeIf { it.isNotBlank() }
        is JSONObject -> value.optString("name").takeIf { it.isNotBlank() }
        is JSONArray -> (0 until value.length())
            .mapNotNull { authorFromJson(value.opt(it)) }
            .distinct()
            .joinToString(", ")
            .takeIf { it.isNotBlank() }
        else -> null
    }

    private fun imageFromJson(node: JSONObject, baseUrl: String): String? {
        val candidates = mutableListOf<Pair<String?, Int?>>()
        fun collect(value: Any?) {
            when (value) {
                is String -> candidates += value to null
                is JSONObject -> {
                    val width = listOf("width", "imageWidth")
                        .firstNotNullOfOrNull { key ->
                            value.optString(key).toIntOrNull()
                                ?: value.optInt(key, 0).takeIf { it > 0 }
                        }
                    for (key in listOf("url", "contentUrl", "thumbnailUrl", "src")) {
                        value.optString(key).takeIf { it.isNotBlank() }
                            ?.let { candidates += it to width }
                    }
                }
                is JSONArray -> for (i in 0 until value.length()) {
                    collect(value.opt(i))
                }
            }
        }
        for (key in listOf("image", "thumbnailUrl", "thumbnail", "imageUrl")) {
            collect(node.opt(key))
        }
        return chooseBestImageUrl(candidates, baseUrl, targetWidth = 1200)
    }

    /** Parágrafos puros de um corpo em texto, sem formatação. */
    private fun plainParagraphBlocks(raw: String): List<ArticleBlock> {
        if (raw.isBlank()) return emptyList()
        val text = Parser.unescapeEntities(
            stripHtmlPreservingBreaks(
                raw.replace(Regex("(?i)</p>\\s*<p[^>]*>"), "\n\n")
                    .replace(Regex("(?i)<br\\s*/?>\\s*<br\\s*/?>"), "\n\n")
            ),
            false
        )
        return text.split(Regex("\n\\s*\n"))
            .map { normalizeText(it) }
            .filter { it.length >= MIN_PARAGRAPH_CHARS && !isBoilerplate(it) }
            .map { ArticleBlock.Paragraph(it) }
    }

    /**
     * articleBody pode vir em texto puro ou com HTML. Com marcação, os
     * blocos são extraídos do fragmento preservando negrito, itálico,
     * cor, sublinhado/tachado e links inline; sem marcação, mantém o
     * comportamento anterior de separar parágrafos e subtítulos.
     */
    private fun splitBodyText(raw: String, baseUri: String): List<ArticleBlock> {
        if (raw.isBlank()) return emptyList()
        val decoded = if (!HTML_TAG_REGEX.containsMatchIn(raw) &&
            raw.contains("&lt;", ignoreCase = true)
        ) {
            Parser.unescapeEntities(raw, false)
        } else {
            raw
        }
        if (HTML_TAG_REGEX.containsMatchIn(decoded)) {
            val fragment = Jsoup.parseBodyFragment(decoded, baseUri)
            val body = fragment.body()
            val fragmentCss = extractCssColors(fragment)
            body?.select(JUNK_SELECTORS)?.remove()
            if (body != null) {
                val blocks = mutableListOf<ArticleBlock>()
                val blockElements = body.select(
                    "h2, h3, p, blockquote, ul, ol, div, section"
                ).filter { element ->
                    element.parents().none {
                        it.tagName() in setOf("blockquote", "li")
                    } && (element.tagName().lowercase() !in setOf("div", "section") ||
                        isLeafTextBlock(element))
                }
                if (blockElements.isEmpty()) {
                    val formatted = extractFormattedText(body, baseUri, cssColors = fragmentCss)
                    if (formatted.text.isNotBlank()) {
                        blocks += ArticleBlock.Paragraph(formatted.text, formatted.spans)
                    }
                } else {
                    for (element in blockElements) {
                        when (element.tagName()) {
                            "h2", "h3" -> {
                                val formatted = extractFormattedText(element, baseUri, cssColors = fragmentCss)
                                if (formatted.text.isNotBlank()) {
                                    blocks += ArticleBlock.Heading(
                                        formatted.text,
                                        level = if (element.tagName() == "h2") 2 else 3,
                                        spans = formatted.spans
                                    )
                                }
                            }
                            "blockquote" -> {
                                val formatted = trimFormattedQuotes(
                                    extractFormattedText(element, baseUri, cssColors = fragmentCss)
                                )
                                if (formatted.text.isNotBlank()) {
                                    blocks += ArticleBlock.Quote(
                                        formatted.text,
                                        formatted.spans
                                    )
                                }
                            }
                            "ul", "ol" -> {
                                val formattedItems = element.select("> li")
                                    .map { extractFormattedText(it, baseUri, cssColors = fragmentCss) }
                                    .filter { it.text.isNotBlank() }
                                if (formattedItems.isNotEmpty()) {
                                    blocks += ArticleBlock.ListBlock(
                                        items = formattedItems.map { it.text },
                                        ordered = element.tagName() == "ol",
                                        itemSpans = formattedItems.map { it.spans }
                                    )
                                }
                            }
                            else -> {
                                val formatted = extractFormattedText(element, baseUri, cssColors = fragmentCss)
                                if (formatted.text.isNotBlank()) {
                                    blocks += ArticleBlock.Paragraph(
                                        formatted.text,
                                        formatted.spans
                                    )
                                }
                            }
                        }
                    }
                }
                if (blocks.isNotEmpty()) return blocks
            }
        }

        val withBreaks = decoded
            .replace(Regex("(?i)</p>\\s*<p[^>]*>"), "\n\n")
            .replace(Regex("(?i)<br\\s*/?>\\s*<br\\s*/?>"), "\n\n")
            .replace(Regex("(?i)<h[23][^>]*>"), "\n\n## ")
            .replace(Regex("(?i)</h[23]>"), "\n\n")
        val text = Parser.unescapeEntities(stripHtmlPreservingBreaks(withBreaks), false)
        return text.split(Regex("\\n\\s*\\n"))
            .map { normalizeText(it) }
            .filter { it.isNotBlank() }
            .map { paragraph ->
                if (paragraph.startsWith("## ")) {
                    ArticleBlock.Heading(paragraph.removePrefix("## ").trim(), level = 2)
                } else {
                    ArticleBlock.Paragraph(paragraph)
                }
            }
    }

    private fun stripHtmlPreservingBreaks(html: String): String {
        return html
            .replace(Regex("(?is)<script.*?</script>"), " ")
            .replace(Regex("(?is)<style.*?</style>"), " ")
            .replace(Regex("(?s)<[^>]+>"), " ")
    }

    // ---- Camada 2: Open Graph / meta tags -----------------------------------

    private data class MetaArticle(
        val title: String?,
        val description: String?,
        val imageUrl: String?,
        val imageAlt: String?,
        val imageCaption: String?,
        val author: String?,
        val publishedAtMillis: Long?
    )

    private fun extractMeta(doc: Document, item: NewsItem): MetaArticle {
        fun meta(vararg keys: String): String? {
            for (key in keys) {
                val value = doc.selectFirst("meta[property=\"$key\"]")?.attr("content")
                    ?: doc.selectFirst("meta[name=\"$key\"]")?.attr("content")
                    ?: doc.selectFirst("meta[itemprop=\"$key\"]")?.attr("content")
                if (!value.isNullOrBlank()) return Parser.unescapeEntities(value.trim(), false)
            }
            return null
        }
        return MetaArticle(
            title = meta("og:title", "twitter:title")
                ?: doc.selectFirst("h1")?.text()?.trim()?.takeIf { it.isNotBlank() },
            description = meta("og:description", "twitter:description", "description")
                ?: doc.selectFirst(
                    "[class*=subtitle], [class*=subheadline], [class*=standfirst], .dek, " +
                        "[data-component=standfirst]"
                )?.text()?.trim()?.takeIf { it.length >= 20 },
            imageUrl = meta(
                "og:image:secure_url", "og:image:url", "og:image",
                "twitter:image", "twitter:image:src", "image"
            ),
            imageAlt = meta("og:image:alt", "twitter:image:alt"),
            // Legenda só do alt estruturado da própria imagem principal;
            // a primeira figura da página pode ser de recomendadas.
            imageCaption = meta("og:image:alt", "twitter:image:alt"),
            author = meta("article:author", "author", "twitter:creator")
                ?.takeUnless { it.startsWith("http") }
                ?: doc.selectFirst(
                    "[data-component=byline-block] [data-component=name], " +
                        "[rel=author], [class*=author-name], [class*=byline]"
                )?.text()?.trim()?.takeIf { it.length in 3..80 },
            // Só metadado explícito de publicação. article:modified_time
            // e o primeiro <time> da página (que pode ser de relacionada
            // ou de atualização) não são apresentados como postagem.
            publishedAtMillis = parseCardPublishedAtMillis(
                raw = meta("article:published_time", "datePublished")
                    ?: doc.selectFirst("time[itemprop=datePublished][datetime]")
                        ?.attr("datetime"),
                assumeSaoPauloTimeZone = assumeSaoPauloTimeZoneFor(item),
                allowBareTime = false
            )
        )
    }

    // ---- Camada 3: heurística de HTML ----------------------------------------

    private fun extractHtmlBlocks(
        doc: Document,
        articleTitle: String,
        cssColors: CssColors
    ): List<ArticleBlock> {
        val candidates = LinkedHashSet<Element>()
        // Seletores conhecidos por portal (referência: newsrss), depois o genérico.
        candidates += doc.select(profileBodySelectors(doc.baseUri()))
        candidates += doc.select(
            "article, main, [itemprop=articleBody], [role=main], " +
                "[data-testid*=article-body], [data-testid*=article-content], " +
                ".article-body, .article__body, .article-content, .article__content, " +
                ".story-body, .post-content, .entry-content, .c-entry-content"
        )
        candidates += doc.select("div, section")
            .filter { element ->
                val marker = (element.className() + " " + element.id()).lowercase()
                CONTAINER_KEYWORDS.any { it in marker } && element.text().length > 500
            }
            .sortedByDescending { it.text().length }
            .take(8)

        var bestBlocks: List<ArticleBlock> = emptyList()
        var bestScore = 0
        // Contêineres repetidos/aninhados com o mesmo texto não precisam
        // ser extraídos de novo; em página grande isso multiplicava o
        // trabalho e atrasava a abertura.
        val seenCandidateKeys = mutableSetOf<String>()
        for (candidate in candidates.take(24)) {
            val candidateText = candidate.text()
            val key = candidateText.length.toString() + ":" +
                candidateText.take(120) + ":" + candidateText.takeLast(120)
            if (!seenCandidateKeys.add(key)) continue
            // Um contêiner problemático não derruba os demais.
            val blocks = runCatching {
                blocksFromContainer(candidate, articleTitle, cssColors)
            }.getOrDefault(emptyList())
            val score = blockScore(blocks)
            if (score > bestScore) {
                bestScore = score
                bestBlocks = blocks
            }
        }
        // No Globo (G1/ge), cada parágrafo costuma ser um elemento
        // content-text separado. Avaliar só contêineres fazia um único
        // parágrafo competir com article/main cheio de relacionados;
        // quando o JSON-LD em texto puro vencia, os links do HTML se
        // perdiam. Os elementos de texto do perfil, em ordem, são uma
        // versão autoritativa do corpo quando têm tamanho comparável.
        val profileBlocks = runCatching {
            profileTextBlocks(doc, articleTitle, cssColors)
        }.getOrDefault(emptyList())
        if (totalChars(profileBlocks) >= MIN_BODY_CHARS &&
            (bestBlocks.isEmpty() ||
                totalChars(profileBlocks) >= totalChars(bestBlocks) * 0.55)
        ) {
            return profileBlocks
        }
        if (totalChars(bestBlocks) >= MIN_BODY_CHARS) return bestBlocks

        // Parágrafos visíveis da página inteira, fora de módulos de
        // relacionadas: cobre portal cujo contêiner não casou com
        // nenhum seletor conhecido.
        val paragraphBlocks = runCatching {
            blocksFromElements(
                elements = doc.select("p").filter { !isInRelatedModule(it) },
                baseUri = doc.baseUri(),
                articleTitle = articleTitle,
                cssColors = cssColors,
                ancestorContainer = null
            )
        }.getOrDefault(emptyList())
        if (totalChars(paragraphBlocks) > totalChars(bestBlocks)) {
            bestBlocks = paragraphBlocks
            if (totalChars(bestBlocks) >= MIN_BODY_CHARS) return bestBlocks
        }

        // Último recurso: corpo inteiro da página, ainda removendo o ruído.
        val body = doc.body() ?: return bestBlocks
        val bodyBlocks = runCatching {
            blocksFromContainer(body, articleTitle, cssColors)
        }.getOrDefault(emptyList())
        return if (totalChars(bodyBlocks) > totalChars(bestBlocks)) bodyBlocks else bestBlocks
    }

    /**
     * Alguns portais colocam o parágrafo num <div>/<section> com spans e
     * links, sem <p>. Aceita só o bloco "folha" (sem outro bloco de texto
     * dentro) para capturar esses trechos e seus links sem duplicar os
     * parágrafos que já entram pelos elementos filhos.
     */
    private fun isLeafTextBlock(element: Element): Boolean {
        if (element.tagName().lowercase() !in setOf("div", "section")) return false
        if (element.text().trim().length < MIN_PARAGRAPH_CHARS) return false
        return element.select("p, h2, h3, blockquote, ul, ol, figure, div, section")
            .none { it.text().isNotBlank() }
    }

    private fun blocksFromContainer(
        container: Element,
        articleTitle: String,
        cssColors: CssColors
    ): List<ArticleBlock> {
        val clone = container.clone()
        clone.select(JUNK_SELECTORS).remove()
        return blocksFromElements(
            elements = clone.select(
                "h2, h3, p, blockquote, ul, ol, figure, div, section"
            ),
            baseUri = container.baseUri(),
            articleTitle = articleTitle,
            cssColors = cssColors,
            ancestorContainer = clone
        )
    }

    /**
     * Elementos de texto conhecidos do portal em ordem de documento.
     * No Globo, content-text marca cada parágrafo; juntar todos evita
     * depender de um contêiner pai que também traz relacionados.
     */
    private fun profileTextBlocks(
        doc: Document,
        articleTitle: String,
        cssColors: CssColors
    ): List<ArticleBlock> {
        val host = runCatching {
            URI(doc.baseUri()).host.orEmpty().lowercase()
        }.getOrDefault("")
        val selector = when {
            host.endsWith("g1.globo.com") || host.endsWith("ge.globo.com") ->
                "[class*=content-text]"
            host.endsWith("uol.com.br") ->
                "[class*=article-body] p, [class*=article-text] p"
            host.endsWith("bbc.com") ->
                // Estrutura pública da BBC: cada parágrafo/subtítulo vem
                // num bloco data-component próprio, em ordem no article.
                "[data-component=text-block] p, " +
                    "[data-component=subheadline-block] h2, " +
                    "[data-component=subheadline-block] h3, " +
                    "[data-component=unordered-list-block] ul, " +
                    "[data-component=ordered-list-block] ol, " +
                    "[data-component=quote-block] blockquote"
            else -> return emptyList()
        }
        val selected = doc.select(selector).filter { element ->
            val minChars = if (element.tagName() in setOf("h2", "h3")) {
                4
            } else {
                MIN_PARAGRAPH_CHARS
            }
            element.text().trim().length >= minChars &&
                !isInRelatedModule(element)
        }
        if (selected.size < 2) return emptyList()
        // Se pai e filho casam (div.content-text > p.content-text__container),
        // fica só o mais interno com texto, sem duplicar o parágrafo.
        val innermost = selected.filter { element ->
            selected.none { other ->
                other !== element && other.parents().contains(element)
            }
        }
        return blocksFromElements(
            elements = innermost,
            baseUri = doc.baseUri(),
            articleTitle = articleTitle,
            cssColors = cssColors,
            ancestorContainer = null
        )
    }

    /** Pontua corpo extraído sem punir links editoriais do próprio texto. */
    private fun blockScore(blocks: List<ArticleBlock>): Int {
        val spanCount = blocks.sumOf { block ->
            when (block) {
                is ArticleBlock.Paragraph -> block.spans.size
                is ArticleBlock.Heading -> block.spans.size
                is ArticleBlock.Quote -> block.spans.size
                is ArticleBlock.ListBlock -> block.itemSpans.sumOf { it.size }
                is ArticleBlock.Image -> 0
            }
        }
        return totalChars(blocks) + min(spanCount * 24, 480)
    }

    private fun blocksFromElements(
        elements: List<Element>,
        baseUri: String,
        articleTitle: String,
        cssColors: CssColors,
        ancestorContainer: Element?
    ): List<ArticleBlock> {
        val blocks = mutableListOf<ArticleBlock>()
        val seenImages = mutableSetOf<String>()
        fun inheritedFor(element: Element): InlineStyle =
            ancestorContainer?.let { ancestorStyle(element, it, cssColors) }
                ?: InlineStyle()
        for (element in elements) {
            if (element.tagName().lowercase() in setOf("div", "section") &&
                !isLeafTextBlock(element)
            ) {
                continue
            }
            when (element.tagName()) {
                "h2", "h3" -> {
                    val formatted = extractFormattedText(element, baseUri, inheritedFor(element), cssColors)
                    val text = formatted.text
                    if (text.length in 4..140 && !isBoilerplate(text)) {
                        blocks += ArticleBlock.Heading(
                            text,
                            level = if (element.tagName() == "h2") 2 else 3,
                            spans = formatted.spans
                        )
                    }
                }
                "blockquote" -> {
                    val formatted = trimFormattedQuotes(
                        extractFormattedText(element, baseUri, inheritedFor(element), cssColors)
                    )
                    val text = formatted.text
                    if (text.length >= 20 && !isBoilerplate(text)) {
                        blocks += ArticleBlock.Quote(text, formatted.spans)
                    }
                }
                "ul", "ol" -> {
                    val formattedItems = element.select("> li")
                        .map { extractFormattedText(it, baseUri, inheritedFor(it), cssColors) }
                        .filter { it.text.length >= 12 && !isBoilerplate(it.text) }
                    if (formattedItems.isNotEmpty()) {
                        blocks += ArticleBlock.ListBlock(
                            items = formattedItems.map { it.text },
                            ordered = element.tagName() == "ol",
                            itemSpans = formattedItems.map { it.spans }
                        )
                    }
                }
                "figure" -> {
                    if (isInRelatedModule(element)) continue
                    val img = element.selectFirst("img") ?: continue
                    val url = imageUrlFromElement(img, baseUri) ?: continue
                    if (isPromotionalImageUrl(url)) continue
                    val caption = element.selectFirst("figcaption")?.text()
                        ?.let { normalizeText(it) }?.takeIf { it.isNotBlank() }
                    // Alt/legenda com cara de manchete de outra notícia ou
                    // figura linkada para outra matéria: é card de
                    // recomendadas, não foto desta matéria.
                    if (imageAltLooksLikeOtherHeadline(img.attr("alt"), articleTitle)) continue
                    if (imageAltLooksLikeOtherHeadline(caption, articleTitle)) continue
                    if (figureLinksToOtherArticle(element, baseUri)) continue
                    val imageKey = normalizedImageKey(url) ?: url
                    if (!seenImages.add(imageKey)) continue
                    blocks += ArticleBlock.Image(url, caption)
                }
                else -> { // p
                    // Parágrafo dentro de citação/lista já entra pelo bloco pai.
                    if (element.parents().any { it.tagName() in setOf("blockquote", "li") }) continue
                    val formatted = extractFormattedText(element, baseUri, inheritedFor(element), cssColors)
                    val text = formatted.text
                    if (text.length < MIN_PARAGRAPH_CHARS) continue
                    if (isBoilerplate(text)) continue
                    // Parágrafo que é quase só links costuma ser menu/relacionados.
                    val linkChars = element.select("a").sumOf { it.text().length }
                    if (linkChars > text.length * 0.88) continue
                    blocks += ArticleBlock.Paragraph(text, formatted.spans)
                }
            }
        }
        return blocks
    }

    /** true se a figura está dentro de módulo de relacionadas/mais lidas etc. */
    private fun isInRelatedModule(element: Element): Boolean {
        val chain = listOf(element) + element.parents()
        return chain.any { node ->
            val marker = listOf(
                node.className(),
                node.id(),
                node.attr("aria-label"),
                node.attr("data-testid"),
                node.attr("data-component"),
                node.attr("data-section")
            ).joinToString(" ").lowercase()
            RELATED_MODULE_MARKERS.any { it in marker }
        }
    }

    /** Figura dentro de link para outra matéria é card, não foto do texto. */
    private fun figureLinksToOtherArticle(figure: Element, baseUri: String): Boolean {
        val anchor = figure.selectFirst("a[href]")
            ?: figure.parents().firstOrNull { it.tagName() == "a" && it.hasAttr("href") }
            ?: return false
        val href = resolveUrl(baseUri, anchor.attr("href")) ?: return false
        val path = runCatching { URI(href).path.orEmpty().lowercase() }.getOrDefault("")
        if (listOf(".jpg", ".jpeg", ".png", ".webp", ".gif", ".avif").any { path.endsWith(it) }) {
            return false
        }
        if (canonicalUrl(href) == canonicalUrl(baseUri)) return false
        val segments = path.split("/").filter { it.isNotBlank() }
        return segments.size >= 2
    }

    /** Seletores de corpo conhecidos por portal; o restante é heurística genérica. */
    private fun profileBodySelectors(baseUri: String): String {
        val host = runCatching { URI(baseUri).host.orEmpty().lowercase() }.getOrDefault("")
        return when {
            host.endsWith("g1.globo.com") || host.endsWith("ge.globo.com") ->
                ".mc-body, .mc-article-body, article, main"
            host.endsWith("uol.com.br") ->
                "[class*=article-body], article, main"
            host.endsWith("bbc.com") ->
                // text-block é cada parágrafo, não contêiner do corpo;
                // como candidato isolado competia com article/main.
                "article, main"
            host.endsWith("cnnbrasil.com.br") ->
                ".entry-content, .single-content, article, main"
            else -> "article, main"
        }
    }

    private fun imageUrlFromElement(img: Element, baseUri: String): String? {
        val context = (img.className() + " " + img.id() + " " + img.attr("alt")).lowercase()
        if (AUTHOR_IMAGE_TERMS.any { it in context }) return null
        val declaredWidth = img.attr("width").toIntOrNull()
        val declaredHeight = img.attr("height").toIntOrNull()
        if ((declaredWidth != null && declaredWidth in 1 until 240) ||
            (declaredHeight != null && declaredHeight in 1 until 120)
        ) {
            return null
        }
        // <picture><source srcset> costuma trazer a versão boa; o <img>
        // pode estar com placeholder preguiçoso no src.
        val pictureSources = img.parent()
            ?.takeIf { it.tagName().equals("picture", ignoreCase = true) }
            ?.select("source")
            .orEmpty()
        val srcsets = (listOf(img) + pictureSources).flatMap { element ->
            listOf("data-srcset", "srcset").mapNotNull { attr ->
                element.attr(attr).takeIf { it.isNotBlank() }
            }
        }
        if (srcsets.isNotEmpty()) {
            bestImageFromSrcset(
                srcsets.joinToString(", "),
                baseUri,
                targetWidth = 1200
            )?.let { return it }
        }
        for (attr in listOf(
            "data-src", "data-lazy-src", "data-original", "data-image",
            "data-img", "data-url", "data-thumb", "data-thumbnail", "src"
        )) {
            normalizeImageUrl(img.attr(attr), baseUri)?.let { return it }
        }
        return null
    }

    // ---- Formatação inline ----------------------------------------------------


    /**
     * Cores de classe definidas em <style> na própria página, de forma
     * leve: regras simples com classe/id/tag e seletor descendente,
     * incluindo var(--cor). Não baixa CSS externo nem tenta ser um
     * motor CSS completo; serve para o destaque colorido que o portal
     * define por classe em vez de style inline.
     */
    private class CssColors(rules: List<Rule>) {
        data class Compound(
            val tag: String?,
            val ids: List<String>,
            val classes: List<String>
        )

        data class Rule(
            val compounds: List<Compound>,
            val colorArgb: Int,
            val specificity: Int,
            val order: Int
        )

        // Índice pela última parte do seletor: página de portal traz
        // milhares de regras em <style> e testar todas, recompilando
        // regex, para cada elemento do texto travava a abertura de
        // qualquer matéria. Agora só entram regras cuja classe/id/tag
        // final pode casar com o elemento, já parseadas uma única vez.
        private val byClass: Map<String, List<Rule>>
        private val byId: Map<String, List<Rule>>
        private val byTag: Map<String, List<Rule>>
        private val universal: List<Rule>
        private val cache = java.util.IdentityHashMap<Element, Int?>()

        init {
            val classIndex = mutableMapOf<String, MutableList<Rule>>()
            val idIndex = mutableMapOf<String, MutableList<Rule>>()
            val tagIndex = mutableMapOf<String, MutableList<Rule>>()
            val universalRules = mutableListOf<Rule>()
            for (rule in rules) {
                val last = rule.compounds.lastOrNull() ?: continue
                when {
                    last.classes.isNotEmpty() ->
                        classIndex.getOrPut(last.classes.first()) { mutableListOf() } += rule
                    last.ids.isNotEmpty() ->
                        idIndex.getOrPut(last.ids.first()) { mutableListOf() } += rule
                    last.tag != null ->
                        tagIndex.getOrPut(last.tag) { mutableListOf() } += rule
                    else -> universalRules += rule
                }
            }
            // Teto por chave: seletor genérico repetido milhares de
            // vezes não pode voltar a travar a extração. Ficam as
            // regras de maior especificidade e, no empate, as últimas.
            fun capped(
                index: Map<String, MutableList<Rule>>
            ): Map<String, List<Rule>> = index.mapValues { (_, list) ->
                list.sortedWith(
                    compareByDescending<Rule> { it.specificity }
                        .thenByDescending { it.order }
                ).take(MAX_RULES_PER_KEY)
            }
            byClass = capped(classIndex)
            byId = capped(idIndex)
            byTag = capped(tagIndex)
            universal = universalRules.sortedWith(
                compareByDescending<Rule> { it.specificity }
                    .thenByDescending { it.order }
            ).take(MAX_RULES_PER_KEY)
        }

        fun colorFor(element: Element): Int? {
            if (cache.containsKey(element)) return cache[element]
            val candidates = LinkedHashSet<Rule>()
            candidates += universal
            byTag[element.tagName().lowercase()]?.let { candidates += it }
            if (element.id().isNotBlank()) {
                byId[element.id()]?.let { candidates += it }
            }
            for (className in element.classNames()) {
                byClass[className]?.let { candidates += it }
            }
            val color = candidates.asSequence()
                .filter { rule -> matches(element, rule.compounds) }
                .maxWithOrNull(
                    compareBy<Rule> { it.specificity }.thenBy { it.order }
                )?.colorArgb
            if (cache.size < MAX_CACHE_ENTRIES) cache[element] = color
            return color
        }

        private fun matches(element: Element, compounds: List<Compound>): Boolean {
            if (compounds.isEmpty() ||
                !matchesCompound(element, compounds.last())
            ) {
                return false
            }
            var ancestorIndex = 0
            val ancestors = element.parents().asReversed()
            for (compound in compounds.dropLast(1)) {
                var found = false
                while (ancestorIndex < ancestors.size) {
                    val ancestor = ancestors[ancestorIndex++]
                    if (matchesCompound(ancestor, compound)) {
                        found = true
                        break
                    }
                }
                if (!found) return false
            }
            return true
        }

        private fun matchesCompound(element: Element, compound: Compound): Boolean {
            if (compound.tag != null &&
                !element.tagName().equals(compound.tag, ignoreCase = true)
            ) {
                return false
            }
            if (compound.ids.any { it != element.id() }) return false
            return compound.classes.all { it in element.classNames() }
        }

        companion object {
            val EMPTY = CssColors(emptyList())
            private const val MAX_CACHE_ENTRIES = 8_000
            private const val MAX_RULES_PER_KEY = 250

            private val ATTRIBUTE_REGEX = Regex("""\[[^\]]*]""")
            private val PSEUDO_REGEX = Regex(""":{1,2}[a-zA-Z-]+(\([^)]*\))?""")
            private val TAG_REGEX = Regex("""^[a-zA-Z][a-zA-Z0-9-]*""")
            private val ID_REGEX = Regex("""#([a-zA-Z0-9_-]+)""")
            private val CLASS_REGEX = Regex("""\.([a-zA-Z0-9_-]+)""")

            fun parseCompound(raw: String): Compound {
                val cleaned = raw
                    .replace(ATTRIBUTE_REGEX, "")
                    .replace(PSEUDO_REGEX, "")
                    .trim()
                if (cleaned.isEmpty() || cleaned == "*") {
                    return Compound(null, emptyList(), emptyList())
                }
                return Compound(
                    tag = TAG_REGEX.find(cleaned)?.value?.lowercase(),
                    ids = ID_REGEX.findAll(cleaned).map { it.groupValues[1] }.toList(),
                    classes = CLASS_REGEX.findAll(cleaned)
                        .map { it.groupValues[1] }.toList()
                )
            }
        }
    }

    private fun extractCssColors(doc: Document): CssColors {
        // Teto de segurança: cor por classe é enfeite do leitor, nunca
        // pode segurar a abertura da matéria em página com CSS gigante.
        val css = doc.select("style").joinToString("\n") { it.data() }
            .take(MAX_CSS_CHARS)
            .replace(Regex("""(?s)/\*.*?\*/"""), " ")
        if (css.isBlank()) return CssColors.EMPTY

        val variables = mutableMapOf<String, String>()
        val ruleRegex = Regex("""([^{}]+)\{([^{}]*)}""")
        val rawRules = ruleRegex.findAll(css).take(MAX_CSS_RULES).toList()
        for (match in rawRules) {
            for (declaration in match.groupValues[2].split(';')) {
                val separator = declaration.indexOf(':')
                if (separator <= 0) continue
                val property = declaration.substring(0, separator).trim()
                if (property.startsWith("--")) {
                    variables[property] = declaration.substring(separator + 1)
                        .trim().removeSuffix("!important").trim()
                }
            }
        }

        fun resolveVariables(value: String, depth: Int = 0): String {
            if (depth > 4) return value
            val varMatch = Regex(
                """var\(\s*(--[a-zA-Z0-9_-]+)\s*(?:,([^)]*))?\)"""
            ).find(value) ?: return value
            val replacement = variables[varMatch.groupValues[1]]
                ?: varMatch.groupValues[2].trim()
            if (replacement.isBlank()) return value
            return resolveVariables(
                value.replaceRange(varMatch.range, replacement),
                depth + 1
            )
        }

        val rules = mutableListOf<CssColors.Rule>()
        var order = 0
        for (match in rawRules) {
            if (rules.size >= MAX_CSS_RULES) break
            val declarations = match.groupValues[2]
            val colorValue = declarations.split(';').mapNotNull { declaration ->
                val separator = declaration.indexOf(':')
                if (separator <= 0) return@mapNotNull null
                val property = declaration.substring(0, separator).trim().lowercase()
                if (property != "color") return@mapNotNull null
                declaration.substring(separator + 1).trim()
                    .removeSuffix("!important").trim()
            }.lastOrNull() ?: continue
            val color = parseCssColor(resolveVariables(colorValue)) ?: continue
            for (rawSelector in match.groupValues[1].split(',')) {
                val selector = rawSelector.trim()
                if (selector.isBlank() || selector.startsWith("@") ||
                    ":hover" in selector || ":focus" in selector ||
                    ":active" in selector || ":visited" in selector
                ) {
                    continue
                }
                val rawCompounds = selector
                    .replace(Regex("""\s*[>+~]\s*"""), " ")
                    .split(Regex("""\s+"""))
                    .filter { it.isNotBlank() }
                if (rawCompounds.isEmpty() || rawCompounds.size > 5) continue
                // Só regras ancoradas em classe/id: regra genérica de
                // tag (a { color: ... }) já é coberta pela cor do portal
                // e regra de p/body pintaria o texto inteiro.
                if (rawCompounds.none { '.' in it || '#' in it }) continue
                val compounds = rawCompounds.map { CssColors.parseCompound(it) }
                val specificity = compounds.sumOf { compound ->
                    compound.ids.size * 100 +
                        compound.classes.size * 10 +
                        if (compound.tag != null) 1 else 0
                }
                rules += CssColors.Rule(compounds, color, specificity, order++)
            }
        }
        return if (rules.isEmpty()) CssColors.EMPTY else CssColors(rules)
    }

    private fun isInlineJunkElement(element: Element): Boolean {
        val marker = listOf(
            element.className(), element.id(),
            element.attr("data-testid"), element.attr("data-component")
        ).joinToString(" ").lowercase()
        return RELATED_MODULE_MARKERS.any { it in marker } ||
            listOf("share", "social", "newsletter", "publicidade", "advert")
                .any { it in marker }
    }

    private fun isColoredHighlightElement(element: Element): Boolean {
        val tag = element.tagName().lowercase()
        if (tag !in setOf("a", "span", "strong", "b", "em", "i", "font")) {
            return false
        }
        return element.classNames().any { className ->
            val name = className.lowercase()
            name == "link" || name.endsWith("--link") ||
                name.endsWith("-link") || name.endsWith("_link") ||
                name.contains("destaque") || name.contains("highlight")
        }
    }

    private data class InlineStyle(
        val bold: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val strikethrough: Boolean = false,
        val colorArgb: Int? = null,
        val linkUrl: String? = null,
        val link: Boolean = false
    ) {
        val hasStyle: Boolean
            get() = bold || italic || underline || strikethrough ||
                colorArgb != null || link || !linkUrl.isNullOrBlank()

        fun toSpan(start: Int, end: Int): InlineTextSpan = InlineTextSpan(
            start = start,
            end = end,
            bold = bold,
            italic = italic,
            underline = underline,
            strikethrough = strikethrough,
            colorArgb = colorArgb,
            linkUrl = linkUrl,
            link = link
        )
    }

    private data class FormattedText(
        val text: String,
        val spans: List<InlineTextSpan> = emptyList()
    )

    private data class TextSegment(val text: String, val style: InlineStyle)

    /**
     * Extrai o texto puro de um elemento junto dos trechos formatados.
     * Reconhece <strong>/<b>, <em>/<i>, <u>/<ins>, <s>/<strike>/<del>,
     * <font color>, style inline (color, font-weight, font-style,
     * text-decoration) e links <a href> http/https, inclusive combinados
     * e herdados de elementos pais dentro do bloco.
     */
    private fun extractFormattedText(
        element: Element,
        baseUri: String,
        inherited: InlineStyle = InlineStyle(),
        cssColors: CssColors = CssColors.EMPTY
    ): FormattedText {
        val segments = mutableListOf<TextSegment>()

        fun append(text: String, style: InlineStyle) {
            if (text.isEmpty()) return
            val last = segments.lastOrNull()
            if (last != null && last.style == style) {
                segments[segments.lastIndex] = last.copy(text = last.text + text)
            } else {
                segments += TextSegment(text, style)
            }
        }

        fun visit(node: Node, inherited: InlineStyle) {
            when (node) {
                is TextNode -> append(node.wholeText, inherited)
                is Element -> {
                    val tag = node.tagName().lowercase()
                    if (tag in INLINE_JUNK_TAGS) return
                    if (node !== element && isInlineJunkElement(node)) return
                    if (tag == "br") {
                        append(" ", inherited)
                        return
                    }
                    val style = styleForElement(node, inherited, baseUri, cssColors)
                    val blockLike = tag in BLOCK_LIKE_TAGS
                    if (blockLike) append(" ", style)
                    for (child in node.childNodes()) visit(child, style)
                    if (blockLike) append(" ", style)
                }
                else -> Unit // comentários, dados etc. não são texto da matéria
            }
        }

        visit(element, inherited)
        return normalizeSegments(segments)
    }


    /**
     * Estilo herdado de elementos entre o contêiner do corpo e o bloco
     * (ex.: uma div com color envolvendo os parágrafos). Não inclui
     * html/body/article/main nem link ancestral, para não pintar o texto
     * inteiro com a cor padrão do site nem transformar o bloco em link.
     */
    private fun ancestorStyle(
        element: Element,
        container: Element,
        cssColors: CssColors
    ): InlineStyle {
        val chain = mutableListOf<Element>()
        var current = element.parent()
        while (current != null) {
            chain += current
            if (current == container) break
            current = current.parent()
        }
        var style = InlineStyle()
        for (ancestor in chain.asReversed()) {
            val tag = ancestor.tagName().lowercase()
            if (tag in setOf("html", "body", "article", "main", "a")) continue
            style = styleForElement(ancestor, style, container.baseUri(), cssColors)
        }
        return style
    }

    private fun styleForElement(
        element: Element,
        inherited: InlineStyle,
        baseUri: String,
        cssColors: CssColors = CssColors.EMPTY
    ): InlineStyle {
        var style = inherited
        when (element.tagName().lowercase()) {
            "strong", "b" -> style = style.copy(bold = true)
            "em", "i" -> style = style.copy(italic = true)
            "u", "ins" -> style = style.copy(underline = true)
            "s", "strike", "del" -> style = style.copy(strikethrough = true)
            "font" -> parseCssColor(element.attr("color"))?.let { color ->
                style = style.copy(colorArgb = color)
            }
            "a" -> {
                val href = listOf("href", "data-href", "data-url", "data-link")
                    .firstNotNullOfOrNull { attr ->
                        element.attr(attr).trim().takeIf {
                            it.isNotBlank() && it != "#"
                        }
                    }.orEmpty()
                val resolved = resolveUrl(baseUri, href)
                    ?: element.absUrl("href").takeIf { it.startsWith("http") }
                val scheme = resolved?.let {
                    runCatching { URI(it).scheme?.lowercase() }.getOrNull()
                }
                // A cor herdada do parágrafo/contêiner é a cor neutra do
                // corpo, não a cor do link. Limpa aqui para o leitor usar
                // a cor de link do portal; classe CSS, style inline do
                // próprio <a> ou descendente ainda pode definir a cor.
                // Mesmo sem href abrível, continua sendo frase linkada
                // no site: marca link para ganhar cor/sublinhado, sem
                // inventar um destino de toque.
                style = style.copy(
                    colorArgb = null,
                    linkUrl = resolved?.takeIf { scheme == "http" || scheme == "https" },
                    link = true
                )
            }
        }

        // Cor por classe é enfeite: falha aqui nunca derruba o texto.
        runCatching { cssColors.colorFor(element) }.getOrNull()?.let { color ->
            style = style.copy(colorArgb = color)
        }
        if (isColoredHighlightElement(element)) {
            // Evidência no HTML de destaque/link por classe (ex.:
            // strong.destaque, span.content-text__container--link).
            // Não pinta negrito comum: só classe explicitamente de
            // link/destaque em elemento inline.
            style = style.copy(link = true)
        }
        if (element.attr("role").equals("link", ignoreCase = true)) {
            style = style.copy(link = true)
        }

        val inlineStyle = element.attr("style")
        if (inlineStyle.isNotBlank()) {
            for (declaration in inlineStyle.split(';')) {
                val separator = declaration.indexOf(':')
                if (separator <= 0) continue
                val property = declaration.substring(0, separator).trim().lowercase()
                val value = declaration.substring(separator + 1).trim()
                    .removeSuffix("!important").trim().lowercase()
                when (property) {
                    "color" -> parseCssColor(value)?.let { color ->
                        style = style.copy(colorArgb = color)
                    }
                    "font-weight" -> {
                        val weight = value.toIntOrNull()
                        style = when {
                            value == "bold" || value == "bolder" ||
                                (weight != null && weight >= 600) ->
                                style.copy(bold = true)
                            value == "normal" || value == "lighter" ||
                                (weight != null && weight <= 500) ->
                                style.copy(bold = false)
                            else -> style
                        }
                    }
                    "font-style" -> style = when {
                        value.startsWith("italic") || value.startsWith("oblique") ->
                            style.copy(italic = true)
                        value == "normal" -> style.copy(italic = false)
                        else -> style
                    }
                    "text-decoration", "text-decoration-line" -> {
                        style = when {
                            value == "none" -> style.copy(
                                underline = false,
                                strikethrough = false
                            )
                            else -> style.copy(
                                underline = style.underline || "underline" in value,
                                strikethrough = style.strikethrough ||
                                    "line-through" in value
                            )
                        }
                    }
                }
            }
        }
        return style
    }

    /** Colapsa espaços e apara as pontas remapeando os intervalos. */
    private fun normalizeSegments(segments: List<TextSegment>): FormattedText {
        val output = StringBuilder()
        val styles = mutableListOf<InlineStyle>()
        for (segment in segments) {
            for (char in segment.text) {
                if (char.isWhitespace() || char == '\u00A0') {
                    if (output.isNotEmpty() && output.last() != ' ') {
                        output.append(' ')
                        styles += segment.style
                    }
                } else {
                    output.append(char)
                    styles += segment.style
                }
            }
        }
        while (output.isNotEmpty() && output.last() == ' ') {
            output.deleteCharAt(output.lastIndex)
            styles.removeAt(styles.lastIndex)
        }
        val text = output.toString()
        if (text.isEmpty()) return FormattedText("")

        val spans = mutableListOf<InlineTextSpan>()
        var runStart = 0
        for (index in 1..text.length) {
            if (index == text.length || styles[index] != styles[runStart]) {
                val style = styles[runStart]
                if (style.hasStyle) {
                    var start = runStart
                    var end = index
                    while (start < end && text[start] == ' ') start++
                    while (end > start && text[end - 1] == ' ') end--
                    if (start < end) spans += style.toSpan(start, end)
                }
                runStart = index
            }
        }
        return FormattedText(text, spans)
    }

    /** Remove aspas das pontas da citação ajustando os intervalos. */
    private fun trimFormattedQuotes(formatted: FormattedText): FormattedText {
        var start = 0
        var end = formatted.text.length
        while (start < end && formatted.text[start] in QUOTE_CHARS) start++
        while (end > start && formatted.text[end - 1] in QUOTE_CHARS) end--
        if (start == 0 && end == formatted.text.length) return formatted
        val text = formatted.text.substring(start, end)
        val spans = formatted.spans.mapNotNull { span ->
            val clippedStart = max(span.start, start)
            val clippedEnd = min(span.end, end)
            if (clippedStart >= clippedEnd) {
                null
            } else {
                span.copy(start = clippedStart - start, end = clippedEnd - start)
            }
        }
        return FormattedText(text, spans)
    }

    /**
     * Mantém os intervalos válidos depois da normalização final. Se a
     * normalização mudar algo além de espaços (ex.: entidade decodificada
     * de novo), descarta a formatação em vez de estilizar trecho errado.
     */
    private fun remapSpansAfterNormalize(
        original: String,
        normalized: String,
        spans: List<InlineTextSpan>
    ): List<InlineTextSpan> {
        if (spans.isEmpty() || normalized.isEmpty()) return emptyList()
        fun valid(span: InlineTextSpan): InlineTextSpan? {
            val start = span.start.coerceIn(0, normalized.length)
            val end = span.end.coerceIn(0, normalized.length)
            return if (start < end && span.hasStyle) {
                span.copy(start = start, end = end)
            } else {
                null
            }
        }
        if (original == normalized) return spans.mapNotNull(::valid)

        // Reconstrói a normalização só de espaços guardando, para cada
        // caractere de saída, o índice dele no texto original.
        val output = StringBuilder()
        val sourceIndexes = mutableListOf<Int>()
        for ((index, char) in original.withIndex()) {
            if (char.isWhitespace() || char == '\u00A0') {
                if (output.isNotEmpty() && output.last() != ' ') {
                    output.append(' ')
                    sourceIndexes += index
                }
            } else {
                output.append(char)
                sourceIndexes += index
            }
        }
        while (output.isNotEmpty() && output.last() == ' ') {
            output.deleteCharAt(output.lastIndex)
            sourceIndexes.removeAt(sourceIndexes.lastIndex)
        }
        if (output.toString() != normalized) {
            // Entidade decodificada ou pontuação ajustada na limpeza:
            // relocaliza cada frase no texto final em vez de descartar
            // todos os spans (era outro caminho de perder a cor do link).
            val normalizedTokens = tokenizeForMatch(normalized)
            var tokenCursor = 0
            return spans.mapNotNull { span ->
                if (span.start < 0 || span.end > original.length ||
                    span.start >= span.end
                ) {
                    return@mapNotNull null
                }
                val phraseTokens = tokenizeForMatch(
                    original.substring(span.start, span.end)
                ).map { it.normalized }
                val match = findTokenPhrase(
                    normalizedTokens,
                    phraseTokens,
                    tokenCursor
                ) ?: findTokenPhrase(normalizedTokens, phraseTokens, 0)
                    ?: return@mapNotNull null
                tokenCursor = match.third
                valid(span.copy(start = match.first, end = match.second))
            }
        }

        return spans.mapNotNull { span ->
            val start = sourceIndexes.indexOfFirst { it >= span.start }
            val endExclusive = sourceIndexes.indexOfLast { it < span.end } + 1
            if (start < 0 || endExclusive <= start) {
                null
            } else {
                valid(span.copy(start = start, end = endExclusive))
            }
        }
    }

    /** Cor CSS em hex, rgb()/rgba(), hsl()/hsla() ou nome comum, em ARGB. */
    private fun parseCssColor(raw: String?): Int? {
        val value = raw?.trim()?.lowercase()?.removeSuffix("!important")?.trim()
            .orEmpty()
        if (value.isEmpty() || value in setOf(
                "transparent", "currentcolor", "inherit", "initial", "unset", "none"
            )
        ) {
            return null
        }
        NAMED_COLORS[value]?.let { return it }

        if (value.startsWith("#")) {
            val hex = value.drop(1)
            if (!hex.all { it in '0'..'9' || it in 'a'..'f' }) return null
            fun channel(pair: String): Int = pair.toInt(16)
            return when (hex.length) {
                3 -> argb(
                    channel("${hex[0]}${hex[0]}"),
                    channel("${hex[1]}${hex[1]}"),
                    channel("${hex[2]}${hex[2]}")
                )
                4 -> argb(
                    channel("${hex[0]}${hex[0]}"),
                    channel("${hex[1]}${hex[1]}"),
                    channel("${hex[2]}${hex[2]}")
                )
                6 -> argb(
                    channel(hex.substring(0, 2)),
                    channel(hex.substring(2, 4)),
                    channel(hex.substring(4, 6))
                )
                8 -> argb(
                    channel(hex.substring(0, 2)),
                    channel(hex.substring(2, 4)),
                    channel(hex.substring(4, 6))
                )
                else -> null
            }
        }

        val function = Regex("""^(rgba?|hsla?)\((.*)\)$""").matchEntire(value)
            ?: return null
        val parts = function.groupValues[2]
            .replace('/', ',')
            .split(',', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (parts.size < 3) return null
        return if (function.groupValues[1].startsWith("rgb")) {
            fun component(part: String): Int? = if (part.endsWith("%")) {
                part.dropLast(1).toDoubleOrNull()
                    ?.let { (it.coerceIn(0.0, 100.0) * 255.0 / 100.0).roundToInt() }
            } else {
                part.toDoubleOrNull()?.roundToInt()?.coerceIn(0, 255)
            }
            val red = component(parts[0]) ?: return null
            val green = component(parts[1]) ?: return null
            val blue = component(parts[2]) ?: return null
            argb(red, green, blue)
        } else {
            val hue = parts[0].removeSuffix("deg").toDoubleOrNull() ?: return null
            val saturation = parts[1].removeSuffix("%").toDoubleOrNull()
                ?.div(100.0)?.coerceIn(0.0, 1.0) ?: return null
            val lightness = parts[2].removeSuffix("%").toDoubleOrNull()
                ?.div(100.0)?.coerceIn(0.0, 1.0) ?: return null
            hslToArgb(hue, saturation, lightness)
        }
    }

    private fun argb(red: Int, green: Int, blue: Int): Int =
        (0xFF shl 24) or (red.coerceIn(0, 255) shl 16) or
            (green.coerceIn(0, 255) shl 8) or blue.coerceIn(0, 255)

    private fun hslToArgb(hue: Double, saturation: Double, lightness: Double): Int {
        val normalizedHue = ((hue % 360.0) + 360.0) % 360.0 / 60.0
        val chroma = (1.0 - abs(2.0 * lightness - 1.0)) * saturation
        val x = chroma * (1.0 - abs(normalizedHue % 2.0 - 1.0))
        val (red, green, blue) = when {
            normalizedHue < 1.0 -> Triple(chroma, x, 0.0)
            normalizedHue < 2.0 -> Triple(x, chroma, 0.0)
            normalizedHue < 3.0 -> Triple(0.0, chroma, x)
            normalizedHue < 4.0 -> Triple(0.0, x, chroma)
            normalizedHue < 5.0 -> Triple(x, 0.0, chroma)
            else -> Triple(chroma, 0.0, x)
        }
        val match = lightness - chroma / 2.0
        return argb(
            ((red + match) * 255.0).roundToInt(),
            ((green + match) * 255.0).roundToInt(),
            ((blue + match) * 255.0).roundToInt()
        )
    }

    /**
     * Escolhe o corpo mais completo e transfere a formatação da outra
     * versão por frase. Antes, JSON-LD em texto puro só recebia os
     * spans se o parágrafo HTML casasse quase inteiro (score e tamanho
     * >= 0,88/0,9); no Globo, parágrafos juntados/separados e
     * pontuação diferente faziam o casamento falhar e a frase linkada
     * perdia a cor do portal (verde do ge, vermelho do G1).
     */
    private fun chooseBlocks(
        jsonLdBlocks: List<ArticleBlock>,
        htmlBlocks: List<ArticleBlock>
    ): List<ArticleBlock> {
        if (jsonLdBlocks.isEmpty()) return htmlBlocks
        if (htmlBlocks.isEmpty()) return jsonLdBlocks
        val jsonChars = totalChars(jsonLdBlocks)
        val htmlChars = totalChars(htmlBlocks)
        val merged = when {
            htmlChars > jsonChars -> transferFormatting(htmlBlocks, jsonLdBlocks)
            htmlChars >= jsonChars * 0.9 && hasInlineFormatting(htmlBlocks) ->
                transferFormatting(htmlBlocks, jsonLdBlocks)
            else -> transferFormatting(jsonLdBlocks, htmlBlocks)
        }
        // Imagens internas só existem na versão HTML; entram no fim para
        // não perder a foto sem duplicar texto.
        val htmlImages = htmlBlocks.filterIsInstance<ArticleBlock.Image>()
            .filter { image ->
                merged.filterIsInstance<ArticleBlock.Image>().none {
                    normalizedImageKey(it.url) == normalizedImageKey(image.url)
                }
            }
        return merged + htmlImages
    }

    private data class TextUnitRef(
        val blockIndex: Int,
        val itemIndex: Int?,
        val text: String,
        val spans: MutableList<InlineTextSpan>
    )

    private fun textUnits(blocks: List<ArticleBlock>): List<TextUnitRef> {
        val units = mutableListOf<TextUnitRef>()
        blocks.forEachIndexed { blockIndex, block ->
            when (block) {
                is ArticleBlock.Paragraph -> units += TextUnitRef(
                    blockIndex, null, block.text, block.spans.toMutableList()
                )
                is ArticleBlock.Heading -> units += TextUnitRef(
                    blockIndex, null, block.text, block.spans.toMutableList()
                )
                is ArticleBlock.Quote -> units += TextUnitRef(
                    blockIndex, null, block.text, block.spans.toMutableList()
                )
                is ArticleBlock.ListBlock -> block.items.forEachIndexed { itemIndex, item ->
                    units += TextUnitRef(
                        blockIndex,
                        itemIndex,
                        item,
                        block.itemSpans.getOrNull(itemIndex).orEmpty().toMutableList()
                    )
                }
                is ArticleBlock.Image -> Unit
            }
        }
        return units
    }

    /**
     * Copia spans da versão secundária para a primária localizando a
     * frase de cada span no texto primário, em ordem. Aceita parágrafo
     * juntado/separado entre as versões e diferença de pontuação,
     * acento e espaços; não duplica texto nem pinta trecho sem a frase.
     */
    private fun transferFormatting(
        primary: List<ArticleBlock>,
        secondary: List<ArticleBlock>
    ): List<ArticleBlock> {
        val primaryUnits = textUnits(primary)
        val secondaryUnits = textUnits(secondary)
        if (primaryUnits.isEmpty() ||
            secondaryUnits.none { it.spans.isNotEmpty() }
        ) {
            return primary
        }
        val primaryTokens = primaryUnits.map { tokenizeForMatch(it.text) }
        var unitCursor = 0
        var tokenCursor = 0

        for (secondaryUnit in secondaryUnits) {
            for (span in secondaryUnit.spans.sortedBy { it.start }) {
                if (!span.hasStyle ||
                    span.start < 0 || span.end > secondaryUnit.text.length ||
                    span.start >= span.end
                ) {
                    continue
                }
                val phrase = secondaryUnit.text.substring(span.start, span.end)
                val phraseTokens = tokenizeForMatch(phrase).map { it.normalized }
                if (phraseTokens.isEmpty()) continue

                var placed = false
                // Procura no bloco atual e nos próximos: a ordem editorial
                // é a mesma nas duas versões, então não precisa varrer a
                // matéria inteira nem arriscar casar frase repetida longe.
                val lastUnit = min(primaryUnits.lastIndex, unitCursor + 3)
                for (unitIndex in unitCursor..lastUnit) {
                    val fromToken = if (unitIndex == unitCursor) tokenCursor else 0
                    val match = findTokenPhrase(
                        primaryTokens[unitIndex],
                        phraseTokens,
                        fromToken
                    ) ?: continue
                    val unit = primaryUnits[unitIndex]
                    mergeTransferredSpan(
                        unit.spans,
                        span.copy(start = match.first, end = match.second)
                    )
                    unitCursor = unitIndex
                    tokenCursor = match.third
                    placed = true
                    break
                }
                if (!placed) {
                    // Span de bloco que só existe na versão secundária
                    // (relacionada, legenda etc.): ignora sem avançar o
                    // cursor, para não pular os spans seguintes válidos.
                    continue
                }
            }
        }

        val spansByBlock = primaryUnits.groupBy { it.blockIndex }
        return primary.mapIndexed { blockIndex, block ->
            val units = spansByBlock[blockIndex].orEmpty()
            when (block) {
                is ArticleBlock.Paragraph -> block.copy(
                    spans = units.firstOrNull()?.spans
                        ?.sortedBy { it.start }.orEmpty()
                )
                is ArticleBlock.Heading -> block.copy(
                    spans = units.firstOrNull()?.spans
                        ?.sortedBy { it.start }.orEmpty()
                )
                is ArticleBlock.Quote -> block.copy(
                    spans = units.firstOrNull()?.spans
                        ?.sortedBy { it.start }.orEmpty()
                )
                is ArticleBlock.ListBlock -> block.copy(
                    itemSpans = block.items.indices.map { itemIndex ->
                        units.firstOrNull { it.itemIndex == itemIndex }
                            ?.spans?.sortedBy { it.start }.orEmpty()
                    }
                )
                is ArticleBlock.Image -> block
            }
        }
    }

    private fun mergeTransferredSpan(
        spans: MutableList<InlineTextSpan>,
        incoming: InlineTextSpan
    ) {
        val overlapIndex = spans.indexOfFirst { existing ->
            existing.start < incoming.end && incoming.start < existing.end &&
                (existing.start == incoming.start && existing.end == incoming.end ||
                    overlapRatio(existing, incoming) >= 0.8)
        }
        if (overlapIndex < 0) {
            spans += incoming
            return
        }
        val existing = spans[overlapIndex]
        spans[overlapIndex] = existing.copy(
            start = min(existing.start, incoming.start),
            end = max(existing.end, incoming.end),
            bold = existing.bold || incoming.bold,
            italic = existing.italic || incoming.italic,
            underline = existing.underline || incoming.underline,
            strikethrough = existing.strikethrough || incoming.strikethrough,
            colorArgb = existing.colorArgb ?: incoming.colorArgb,
            linkUrl = existing.linkUrl ?: incoming.linkUrl,
            link = existing.link || incoming.link
        )
    }

    private fun overlapRatio(first: InlineTextSpan, second: InlineTextSpan): Double {
        val overlap = min(first.end, second.end) - max(first.start, second.start)
        if (overlap <= 0) return 0.0
        return overlap.toDouble() /
            min(first.end - first.start, second.end - second.start).toDouble()
    }

    private data class MatchToken(
        val normalized: String,
        val start: Int,
        val end: Int
    )

    private fun tokenizeForMatch(text: String): List<MatchToken> =
        Regex("""[\p{L}\p{N}]+""").findAll(text).map { match ->
            MatchToken(
                normalized = Normalizer.normalize(
                    match.value.lowercase(Locale.ROOT),
                    Normalizer.Form.NFD
                ).replace(Regex("""\p{M}+"""), ""),
                start = match.range.first,
                end = match.range.last + 1
            )
        }.filter { it.normalized.isNotBlank() }.toList()

    /**
     * Localiza a frase (tokens normalizados) a partir de [fromToken].
     * Retorna início/fim em caracteres e o próximo token. Exato primeiro;
     * com 4+ tokens aceita janela com pelo menos 85% dos tokens em
     * ordem, para diferença de uma palavra/pontuação entre versões.
     */
    private fun findTokenPhrase(
        tokens: List<MatchToken>,
        phraseTokens: List<String>,
        fromToken: Int
    ): Triple<Int, Int, Int>? {
        if (tokens.isEmpty() || phraseTokens.isEmpty()) return null
        val startAt = fromToken.coerceIn(0, tokens.size)
        for (index in startAt..tokens.size - phraseTokens.size) {
            var matches = true
            for (offset in phraseTokens.indices) {
                if (tokens[index + offset].normalized != phraseTokens[offset]) {
                    matches = false
                    break
                }
            }
            if (matches) {
                return Triple(
                    tokens[index].start,
                    tokens[index + phraseTokens.lastIndex].end,
                    index + phraseTokens.size
                )
            }
        }
        if (phraseTokens.size < 4) return null
        val required = max(3, (phraseTokens.size * 0.85).toInt())
        var best: Triple<Int, Int, Int>? = null
        var bestMatched = 0
        for (index in startAt until tokens.size) {
            val windowEnd = min(tokens.size, index + phraseTokens.size + 2)
            var phraseIndex = 0
            var firstMatched = -1
            var lastMatched = -1
            for (tokenIndex in index until windowEnd) {
                if (phraseIndex < phraseTokens.size &&
                    tokens[tokenIndex].normalized == phraseTokens[phraseIndex]
                ) {
                    if (firstMatched < 0) firstMatched = tokenIndex
                    lastMatched = tokenIndex
                    phraseIndex++
                }
            }
            if (phraseIndex >= required && phraseIndex > bestMatched &&
                firstMatched >= 0
            ) {
                bestMatched = phraseIndex
                best = Triple(
                    tokens[firstMatched].start,
                    tokens[lastMatched].end,
                    lastMatched + 1
                )
                if (bestMatched == phraseTokens.size) break
            }
        }
        return best
    }

    private fun hasInlineFormatting(blocks: List<ArticleBlock>): Boolean =
        blocks.any { block ->
            when (block) {
                is ArticleBlock.Paragraph -> block.spans.isNotEmpty()
                is ArticleBlock.Heading -> block.spans.isNotEmpty()
                is ArticleBlock.Quote -> block.spans.isNotEmpty()
                is ArticleBlock.ListBlock -> block.itemSpans.any { it.isNotEmpty() }
                is ArticleBlock.Image -> false
            }
        }

    // ---- Limpeza e utilidades -------------------------------------------------

    private fun cleanBlocks(blocks: List<ArticleBlock>): List<ArticleBlock> {
        val seen = mutableSetOf<String>()
        val paragraphKeys = blocks.filterIsInstance<ArticleBlock.Paragraph>()
            .map { it.text.lowercase().take(160) }.toSet()
        val cleaned = mutableListOf<ArticleBlock>()
        for (block in blocks) {
            val key = when (block) {
                is ArticleBlock.Paragraph -> "p:" + block.text.lowercase().take(160)
                is ArticleBlock.Heading -> "h:" + block.text.lowercase().take(160)
                is ArticleBlock.Quote -> "q:" + block.text.lowercase().take(160)
                is ArticleBlock.ListBlock -> "l:" + block.items.joinToString("|").lowercase().take(160)
                is ArticleBlock.Image -> "i:" + (normalizedImageKey(block.url) ?: block.url.lowercase())
            }
            if (!seen.add(key)) continue
            when (block) {
                is ArticleBlock.Paragraph -> {
                    val text = normalizeText(block.text)
                    if (text.length < MIN_PARAGRAPH_CHARS || isBoilerplate(text)) continue
                    cleaned += ArticleBlock.Paragraph(
                        text,
                        remapSpansAfterNormalize(block.text, text, block.spans)
                    )
                }
                is ArticleBlock.Heading -> {
                    val text = normalizeText(block.text)
                    if (text.isBlank() || isBoilerplate(text)) continue
                    cleaned += block.copy(
                        text = text,
                        spans = remapSpansAfterNormalize(block.text, text, block.spans)
                    )
                }
                is ArticleBlock.Quote -> {
                    val text = normalizeText(block.text)
                    if (text.length < 20 || isBoilerplate(text)) continue
                    cleaned += ArticleBlock.Quote(
                        text,
                        remapSpansAfterNormalize(block.text, text, block.spans)
                    )
                }
                is ArticleBlock.ListBlock -> {
                    val formattedItems = block.items.mapIndexed { index, item ->
                        val text = normalizeText(item)
                        text to remapSpansAfterNormalize(
                            item,
                            text,
                            block.itemSpans.getOrNull(index).orEmpty()
                        )
                    }.filter { (text, _) ->
                        text.length >= 12 && !isBoilerplate(text) &&
                            text.lowercase().take(160) !in paragraphKeys
                    }
                    if (formattedItems.isEmpty()) continue
                    cleaned += block.copy(
                        items = formattedItems.map { it.first },
                        itemSpans = formattedItems.map { it.second }
                    )
                }
                is ArticleBlock.Image -> cleaned += block
            }
        }
        while (cleaned.lastOrNull() is ArticleBlock.Heading) {
            cleaned.removeAt(cleaned.lastIndex)
        }
        return cleaned
    }

    private fun isBoilerplate(text: String): Boolean {
        val lower = text.lowercase()
        return BOILERPLATE.any { it in lower }
    }

    private fun isRestricted(doc: Document, jsonLd: JsonLdArticle?): Boolean {
        if (jsonLd?.accessibleForFree == false) return true
        val tier = doc.selectFirst("meta[property=article:content_tier]")
            ?.attr("content")?.lowercase().orEmpty()
        if (tier in setOf("metered", "locked", "paid", "subscriber")) return true
        val pageText = doc.body()?.text()?.lowercase().orEmpty()
        return RESTRICTED_MARKERS.any { it in pageText }
    }

    private fun cleanTitle(raw: String?, sourceName: String): String {
        var title = normalizeText(raw.orEmpty())
        val sourceBase = sourceName.substringBefore(" —").trim()
        for (separator in listOf(" | ", " - ", " – ", " — ")) {
            val suffix = separator + sourceBase
            if (title.endsWith(suffix, ignoreCase = true)) {
                title = title.dropLast(suffix.length).trim()
            }
        }
        return title
    }

    private fun resolveUrl(base: String, raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var clean = Parser.unescapeEntities(raw.trim(), false)
            .replace('\\', '/')
            .replace(" ", "%20")
        if (clean.startsWith("#") ||
            clean.startsWith("javascript:", ignoreCase = true) ||
            clean.startsWith("mailto:", ignoreCase = true) ||
            clean.startsWith("tel:", ignoreCase = true)
        ) {
            return null
        }
        if (clean.startsWith("www.", ignoreCase = true)) {
            clean = "https://$clean"
        }
        return runCatching { URI(base).resolve(clean).toString() }.getOrNull()
            ?.takeIf { it.startsWith("http") }
    }

    private fun firstNotBlank(vararg values: String?): String? =
        values.firstOrNull { !it.isNullOrBlank() }?.trim()

    private fun normalizeText(text: String): String =
        Parser.unescapeEntities(text, false)
            .replace('\u00A0', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun totalChars(blocks: List<ArticleBlock>): Int = blocks.sumOf { block ->
        when (block) {
            is ArticleBlock.Paragraph -> block.text.length
            is ArticleBlock.Quote -> block.text.length
            is ArticleBlock.ListBlock -> block.items.sumOf { it.length }
            is ArticleBlock.Heading, is ArticleBlock.Image -> 0
        }
    }

    private fun Boolean?.orFalse(): Boolean = this == true

    private companion object {
        const val MIN_BODY_CHARS = 280
        const val MAX_ARTICLE_BYTES = 8 * 1024 * 1024
        const val MIN_PARAGRAPH_CHARS = 40
        const val MAX_CSS_CHARS = 1_500_000
        const val MAX_CSS_RULES = 6_000

        val HTML_TAG_REGEX = Regex(
            "(?i)<\\s*(p|h[1-6]|blockquote|ul|ol|li|strong|b|em|i|u|ins|s|strike|del|a|span|font|br)\\b[^>]*>"
        )

        val INLINE_JUNK_TAGS = setOf(
            "script", "style", "noscript", "svg", "button", "form", "input",
            "select", "textarea", "iframe", "video", "audio", "nav", "header",
            "footer", "aside"
        )

        val BLOCK_LIKE_TAGS = setOf(
            "p", "div", "section", "article", "blockquote", "li", "ul", "ol",
            "h1", "h2", "h3", "h4", "h5", "h6", "figure", "figcaption", "tr"
        )

        val QUOTE_CHARS = setOf('"', '“', '”')

        /** Nomes de cor CSS mais comuns em matérias, em ARGB opaco. */
        val NAMED_COLORS: Map<String, Int> = mapOf(
            "black" to 0xFF000000.toInt(),
            "white" to 0xFFFFFFFF.toInt(),
            "red" to 0xFFFF0000.toInt(),
            "darkred" to 0xFF8B0000.toInt(),
            "crimson" to 0xFFDC143C.toInt(),
            "firebrick" to 0xFFB22222.toInt(),
            "orange" to 0xFFFFA500.toInt(),
            "darkorange" to 0xFFFF8C00.toInt(),
            "orangered" to 0xFFFF4500.toInt(),
            "gold" to 0xFFFFD700.toInt(),
            "yellow" to 0xFFFFFF00.toInt(),
            "green" to 0xFF008000.toInt(),
            "darkgreen" to 0xFF006400.toInt(),
            "lime" to 0xFF00FF00.toInt(),
            "limegreen" to 0xFF32CD32.toInt(),
            "seagreen" to 0xFF2E8B57.toInt(),
            "teal" to 0xFF008080.toInt(),
            "blue" to 0xFF0000FF.toInt(),
            "darkblue" to 0xFF00008B.toInt(),
            "navy" to 0xFF000080.toInt(),
            "royalblue" to 0xFF4169E1.toInt(),
            "steelblue" to 0xFF4682B4.toInt(),
            "skyblue" to 0xFF87CEEB.toInt(),
            "deepskyblue" to 0xFF00BFFF.toInt(),
            "purple" to 0xFF800080.toInt(),
            "darkviolet" to 0xFF9400D3.toInt(),
            "violet" to 0xFFEE82EE.toInt(),
            "magenta" to 0xFFFF00FF.toInt(),
            "fuchsia" to 0xFFFF00FF.toInt(),
            "pink" to 0xFFFFC0CB.toInt(),
            "hotpink" to 0xFFFF69B4.toInt(),
            "deeppink" to 0xFFFF1493.toInt(),
            "brown" to 0xFFA52A2A.toInt(),
            "saddlebrown" to 0xFF8B4513.toInt(),
            "chocolate" to 0xFFD2691E.toInt(),
            "gray" to 0xFF808080.toInt(),
            "grey" to 0xFF808080.toInt(),
            "darkgray" to 0xFFA9A9A9.toInt(),
            "darkgrey" to 0xFFA9A9A9.toInt(),
            "dimgray" to 0xFF696969.toInt(),
            "dimgrey" to 0xFF696969.toInt(),
            "lightgray" to 0xFFD3D3D3.toInt(),
            "lightgrey" to 0xFFD3D3D3.toInt(),
            "silver" to 0xFFC0C0C0.toInt(),
            "maroon" to 0xFF800000.toInt(),
            "olive" to 0xFF808000.toInt(),
            "aqua" to 0xFF00FFFF.toInt(),
            "cyan" to 0xFF00FFFF.toInt(),
            "darkcyan" to 0xFF008B8B.toInt(),
            "indigo" to 0xFF4B0082.toInt(),
            "coral" to 0xFFFF7F50.toInt(),
            "salmon" to 0xFFFA8072.toInt(),
            "tomato" to 0xFFFF6347.toInt(),
            "turquoise" to 0xFF40E0D0.toInt(),
            "darkturquoise" to 0xFF00CED1.toInt(),
            "forestgreen" to 0xFF228B22.toInt(),
            "mediumblue" to 0xFF0000CD.toInt(),
            "slateblue" to 0xFF6A5ACD.toInt(),
            "darkslateblue" to 0xFF483D8B.toInt(),
            "mediumvioletred" to 0xFFC71585.toInt(),
            "darkmagenta" to 0xFF8B008B.toInt(),
            "darkorchid" to 0xFF9932CC.toInt(),
            "orchid" to 0xFFDA70D6.toInt(),
            "plum" to 0xFFDDA0DD.toInt(),
            "goldenrod" to 0xFFDAA520.toInt(),
            "darkgoldenrod" to 0xFFB8860B.toInt(),
            "peru" to 0xFFCD853F.toInt(),
            "sienna" to 0xFFA0522D.toInt(),
            "tan" to 0xFFD2B48C.toInt(),
            "khaki" to 0xFFF0E68C.toInt(),
            "darkkhaki" to 0xFFBDB76B.toInt(),
            "yellowgreen" to 0xFF9ACD32.toInt(),
            "olivedrab" to 0xFF6B8E23.toInt(),
            "darkolivegreen" to 0xFF556B2F.toInt(),
            "springgreen" to 0xFF00FF7F.toInt(),
            "mediumseagreen" to 0xFF3CB371.toInt(),
            "darkseagreen" to 0xFF8FBC8F.toInt(),
            "lightseagreen" to 0xFF20B2AA.toInt(),
            "cadetblue" to 0xFF5F9EA0.toInt(),
            "cornflowerblue" to 0xFF6495ED.toInt(),
            "dodgerblue" to 0xFF1E90FF.toInt(),
            "lightblue" to 0xFFADD8E6.toInt(),
            "midnightblue" to 0xFF191970.toInt(),
            "slategray" to 0xFF708090.toInt(),
            "slategrey" to 0xFF708090.toInt(),
            "darkslategray" to 0xFF2F4F4F.toInt(),
            "darkslategrey" to 0xFF2F4F4F.toInt(),
            "lightslategray" to 0xFF778899.toInt(),
            "lightslategrey" to 0xFF778899.toInt()
        )

        val CONTAINER_KEYWORDS = listOf(
            "article-body", "article__body", "article-content", "article__content",
            "content-text", "materia", "texto", "post-content", "entry-content",
            "story-body", "c-article", "single-content", "field-name-body",
            "article-text", "news-content", "conteudo"
        )

        const val JUNK_SELECTORS =
            "script, style, noscript, nav, header, footer, aside, form, button, " +
                "iframe, svg, video, audio, [class*=related], [class*=recomend], " +
                "[class*=relacionad], [class*=mais-lidas], [class*=mais_lidas], " +
                "[class*=most-read], [class*=most_read], [class*=webstor], " +
                "[class*=carousel], [class*=outbrain], [class*=taboola], " +
                "[class*=leia-tambem], [class*=veja-tambem], " +
                "[class*=share], [class*=social], [class*=newsletter], " +
                "[class*=advert], [class*=publicidade], [class*=banner], " +
                "[class*=sidebar], [class*=paywall], [class*=assine], " +
                "[id*=related], [id*=recomend], [id*=mais-lidas], " +
                "[id*=share], [id*=newsletter], [id*=sidebar], " +
                "[class*=comments], [class*=comentarios]"

        val RELATED_MODULE_MARKERS = listOf(
            "related", "recomend", "relacionad", "mais-lidas", "mais_lidas",
            "most-read", "most_read", "webstor", "stories", "carousel",
            "outbrain", "taboola", "leia-tambem", "leia_tambem",
            "veja-tambem", "veja_tambem", "more-news", "other-news",
            "latest-news", "ultimas-noticias", "sidebar"
        )

        val BOILERPLATE = listOf(
            "leia também", "leia tambem", "veja também", "veja tambem",
            "saiba mais", "compartilhe", "compartilhar no", "siga o canal",
            "siga-nos", "assine já", "assine agora", "publicidade",
            "continua após a publicidade", "continua depois da publicidade",
            "receba as principais notícias", "cadastre-se", "faça login",
            "todos os direitos reservados", "copyright", "cookies",
            "clique aqui", "baixe o app", "baixe nosso app"
        )

        val AUTHOR_IMAGE_TERMS = listOf(
            "avatar", "author", "autor", "byline", "reporter", "jornalista",
            "colunista", "headshot", "portrait", "retrato", "profile", "perfil"
        )


        val RESTRICTED_MARKERS = listOf(
            "conteúdo exclusivo para assinantes",
            "conteudo exclusivo para assinantes",
            "assine para continuar lendo",
            "assine para ler",
            "faça login para continuar",
            "faca login para continuar",
            "já é assinante? faça login",
            "somente para assinantes"
        )
    }
}
