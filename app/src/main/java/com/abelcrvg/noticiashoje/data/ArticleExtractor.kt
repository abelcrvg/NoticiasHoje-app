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
import org.jsoup.parser.Parser
import java.net.URI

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
            cache[item.link]?.let { cached ->
                if (now - cached.fetchedAtMillis < CACHE_TTL_MILLIS) return cached.content
            }
        }
        val content = filterRepeatedInternalImages(item, extractor.fetch(item))
        cache[item.link] = Cached(content, System.currentTimeMillis())
        return content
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
                if (key !in internalImageOwners) internalImageOwners[key] = item.link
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
    }
}

class ArticleExtractionException(message: String) : Exception(message)

class ArticleExtractor {

    suspend fun fetch(item: NewsItem): ArticleContent = withContext(Dispatchers.IO) {
        val html = try {
            fetchHtmlWithRetry(item.link)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val failure = e.toSourceFailure()
            throw ArticleExtractionException(
                "Não foi possível baixar a matéria de ${item.sourceName} agora. " +
                    "${failure.message} Tente de novo ou abra o original."
            )
        }
        extract(item, html)
    }

    /** Uma nova tentativa curta só para falha transitória de conexão/DNS/timeout. */
    private suspend fun fetchHtmlWithRetry(url: String): String {
        return try {
            httpGet(url, "text/html,application/xhtml+xml")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!e.toSourceFailure().retryable) throw e
            delay(1_100L)
            httpGet(url, "text/html,application/xhtml+xml")
        }
    }

    internal fun extract(item: NewsItem, html: String): ArticleContent {
        val doc = Jsoup.parse(html, item.link)
        val jsonLd = extractJsonLd(doc, item)
        val meta = extractMeta(doc, item)
        val htmlBlocks = extractHtmlBlocks(doc, item.title)
        val jsonLdBlocks = jsonLd?.let { splitBodyText(it.bodyText) }.orEmpty()

        val blocks = cleanBlocks(
            if (totalChars(jsonLdBlocks) >= totalChars(htmlBlocks)) jsonLdBlocks else htmlBlocks
        )

        val restricted = isRestricted(doc, jsonLd)
        if (totalChars(blocks) < MIN_BODY_CHARS) {
            throw ArticleExtractionException(
                if (restricted) {
                    "Esta matéria parece restrita a assinantes ou exige login em " +
                        "${item.sourceName}, e o conteúdo público acessível é curto demais " +
                        "para o leitor. Você pode abrir o original no navegador."
                } else {
                    "Não consegui extrair o texto desta matéria de ${item.sourceName}. " +
                        "A página pode ter mudado de estrutura ou bloqueado a leitura. " +
                        "Tente de novo ou abra o original no navegador."
                }
            )
        }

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
            resolveUrl(item.link, rawUrl)?.let { resolved -> resolved to alt }
        }
        val selectedImage = imageCandidates.firstOrNull { (candidate, alt) ->
            isUsableImageUrl(candidate) &&
                !isPromotionalImageUrl(candidate) &&
                !imageAltLooksLikeOtherHeadline(alt, title)
        }
        val imageUrl = selectedImage?.first
        val metaImageUrl = resolveUrl(item.link, meta.imageUrl)
        val imageCaption = meta.imageCaption
            ?.takeIf {
                imageUrl != null &&
                    normalizedImageKey(imageUrl) == normalizedImageKey(metaImageUrl) &&
                    !imageAltLooksLikeOtherHeadline(it, title)
            }
            ?.let { normalizeText(it) }
            ?.takeIf { it.isNotBlank() }
        val mainImageKey = normalizedImageKey(imageUrl)
        val finalBlocks = blocks.filterNot { block ->
            block is ArticleBlock.Image &&
                mainImageKey != null &&
                normalizedImageKey(block.url) == mainImageKey
        }

        return ArticleContent(
            title = title,
            subtitle = subtitle,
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
            note = if (restricted) {
                "Parte desta matéria pode estar restrita a assinantes. " +
                    "Mostrando apenas o conteúdo publicamente acessível."
            } else {
                null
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
            imageUrl = imageFromJson(best),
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

    private fun imageFromJson(node: JSONObject): String? {
        for (key in listOf("image", "thumbnailUrl", "thumbnail", "imageUrl")) {
            when (val value = node.opt(key)) {
                is String -> if (value.isNotBlank()) return value
                is JSONObject -> value.optString("url").takeIf { it.isNotBlank() }?.let { return it }
                is JSONArray -> for (i in 0 until value.length()) {
                    when (val entry = value.opt(i)) {
                        is String -> if (entry.isNotBlank()) return entry
                        is JSONObject -> entry.optString("url")
                            .takeIf { it.isNotBlank() }?.let { return it }
                    }
                }
            }
        }
        return null
    }

    /** articleBody pode vir com HTML e entidades; preserva parágrafos e subtítulos. */
    private fun splitBodyText(raw: String): List<ArticleBlock> {
        if (raw.isBlank()) return emptyList()
        val withBreaks = raw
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
                val value = doc.selectFirst("meta[property=$key]")?.attr("content")
                    ?: doc.selectFirst("meta[name=$key]")?.attr("content")
                    ?: doc.selectFirst("meta[itemprop=$key]")?.attr("content")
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
            imageUrl = meta("og:image", "twitter:image", "twitter:image:src"),
            imageAlt = meta("og:image:alt", "twitter:image:alt"),
            // Legenda só do alt estruturado da própria imagem principal;
            // a primeira figura da página pode ser de recomendadas.
            imageCaption = meta("og:image:alt", "twitter:image:alt"),
            author = meta("article:author", "author", "twitter:creator")
                ?.takeUnless { it.startsWith("http") }
                ?: doc.selectFirst("[rel=author], [class*=author-name], [class*=byline]")
                    ?.text()?.trim()?.takeIf { it.length in 3..80 },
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

    private fun extractHtmlBlocks(doc: Document, articleTitle: String): List<ArticleBlock> {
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
            .take(12)

        var bestBlocks: List<ArticleBlock> = emptyList()
        var bestScore = 0
        for (candidate in candidates) {
            val blocks = blocksFromContainer(candidate, articleTitle)
            val score = totalChars(blocks) - linkTextLength(candidate)
            if (score > bestScore) {
                bestScore = score
                bestBlocks = blocks
            }
        }
        if (totalChars(bestBlocks) >= MIN_BODY_CHARS) return bestBlocks

        // Último recurso: corpo inteiro da página, ainda removendo o ruído.
        val body = doc.body() ?: return bestBlocks
        val bodyBlocks = blocksFromContainer(body, articleTitle)
        return if (totalChars(bodyBlocks) > totalChars(bestBlocks)) bodyBlocks else bestBlocks
    }

    private fun blocksFromContainer(
        container: Element,
        articleTitle: String
    ): List<ArticleBlock> {
        val clone = container.clone()
        clone.select(JUNK_SELECTORS).remove()
        val blocks = mutableListOf<ArticleBlock>()
        val seenImages = mutableSetOf<String>()
        for (element in clone.select("h2, h3, p, blockquote, ul, ol, figure")) {
            when (element.tagName()) {
                "h2", "h3" -> {
                    val text = normalizeText(element.text())
                    if (text.length in 4..140 && !isBoilerplate(text)) {
                        blocks += ArticleBlock.Heading(
                            text,
                            level = if (element.tagName() == "h2") 2 else 3
                        )
                    }
                }
                "blockquote" -> {
                    val text = normalizeText(element.text()).trim('"', '“', '”')
                    if (text.length >= 20 && !isBoilerplate(text)) {
                        blocks += ArticleBlock.Quote(text)
                    }
                }
                "ul", "ol" -> {
                    val items = element.select("> li").map { normalizeText(it.text()) }
                        .filter { it.length >= 12 && !isBoilerplate(it) }
                    if (items.isNotEmpty()) {
                        blocks += ArticleBlock.ListBlock(
                            items = items,
                            ordered = element.tagName() == "ol"
                        )
                    }
                }
                "figure" -> {
                    if (isInRelatedModule(element)) continue
                    val img = element.selectFirst("img") ?: continue
                    val url = imageUrlFromElement(img, container.baseUri()) ?: continue
                    if (isPromotionalImageUrl(url)) continue
                    val caption = element.selectFirst("figcaption")?.text()
                        ?.let { normalizeText(it) }?.takeIf { it.isNotBlank() }
                    // Alt/legenda com cara de manchete de outra notícia ou
                    // figura linkada para outra matéria: é card de
                    // recomendadas, não foto desta matéria.
                    if (imageAltLooksLikeOtherHeadline(img.attr("alt"), articleTitle)) continue
                    if (imageAltLooksLikeOtherHeadline(caption, articleTitle)) continue
                    if (figureLinksToOtherArticle(element, container.baseUri())) continue
                    val imageKey = normalizedImageKey(url) ?: url
                    if (!seenImages.add(imageKey)) continue
                    blocks += ArticleBlock.Image(url, caption)
                }
                else -> { // p
                    // Parágrafo dentro de citação/lista já entra pelo bloco pai.
                    if (element.parents().any { it.tagName() in setOf("blockquote", "li") }) continue
                    val text = normalizeText(element.text())
                    if (text.length < MIN_PARAGRAPH_CHARS) continue
                    if (isBoilerplate(text)) continue
                    // Parágrafo que é quase só links costuma ser menu/relacionados.
                    val linkChars = element.select("a").sumOf { it.text().length }
                    if (linkChars > text.length * 0.6) continue
                    blocks += ArticleBlock.Paragraph(text)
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
                "[class*=content-text], article, main"
            host.endsWith("uol.com.br") ->
                "[class*=article-body], article, main"
            host.endsWith("bbc.com") ->
                "article, [data-component=text-block], main"
            host.endsWith("cnnbrasil.com.br") ->
                ".entry-content, .single-content, article, main"
            else -> "article, main"
        }
    }

    private fun imageUrlFromElement(img: Element, baseUri: String): String? {
        val context = (img.className() + " " + img.id() + " " + img.attr("alt")).lowercase()
        if (AUTHOR_IMAGE_TERMS.any { it in context }) return null
        val srcset = img.attr("srcset").ifBlank { img.attr("data-srcset") }
        val fromSrcset = srcset.split(",")
            .mapNotNull { candidate ->
                val parts = candidate.trim().split(Regex("\\s+"))
                val width = parts.lastOrNull()?.removeSuffix("w")?.toIntOrNull() ?: 0
                parts.firstOrNull()?.takeIf { it.isNotBlank() }?.let { width to it }
            }
            .maxByOrNull { it.first }?.second
        val raw = fromSrcset
            ?: listOf("data-src", "data-lazy-src", "data-original", "src")
                .firstNotNullOfOrNull { img.attr(it).takeIf { value -> value.isNotBlank() } }
            ?: return null
        return resolveUrl(baseUri, raw)?.takeIf { isUsableImageUrl(it) }
    }

    /** Filtro simples de imagens decorativas/autor/logo (referência: newsrss). */
    private fun isUsableImageUrl(url: String): Boolean {
        val lower = url.lowercase()
        if (!lower.startsWith("http")) return false
        if (IMAGE_NOISE.any { it in lower }) return false
        Regex("(?:^|[^0-9])([0-9]{2,4})x([0-9]{2,4})(?:[^0-9]|$)").find(lower)?.let { match ->
            val width = match.groupValues[1].toIntOrNull() ?: return false
            val height = match.groupValues[2].toIntOrNull() ?: return false
            if (width < 240 || height < 120) return false
        }
        return true
    }

    private fun linkTextLength(container: Element): Int =
        container.select("a").sumOf { it.text().length }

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
                    cleaned += ArticleBlock.Paragraph(text)
                }
                is ArticleBlock.Heading -> {
                    val text = normalizeText(block.text)
                    if (text.isBlank() || isBoilerplate(text)) continue
                    cleaned += block.copy(text = text)
                }
                is ArticleBlock.Quote -> {
                    val text = normalizeText(block.text)
                    if (text.length < 20 || isBoilerplate(text)) continue
                    cleaned += ArticleBlock.Quote(text)
                }
                is ArticleBlock.ListBlock -> {
                    val items = block.items.map { normalizeText(it) }
                        .filter { it.length >= 12 && !isBoilerplate(it) }
                        .filter { it.lowercase().take(160) !in paragraphKeys }
                    if (items.isEmpty()) continue
                    cleaned += block.copy(items = items)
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
        val clean = Parser.unescapeEntities(raw.trim(), false)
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
        const val MIN_PARAGRAPH_CHARS = 40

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

        val IMAGE_NOISE = AUTHOR_IMAGE_TERMS + listOf(
            "logo", "icon", "sprite", "pixel", "tracking", "placeholder",
            "favicon", "1x1", "transparent", "whatsapp", "qrcode", "qr-code",
            "share-icon", "social-share"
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
