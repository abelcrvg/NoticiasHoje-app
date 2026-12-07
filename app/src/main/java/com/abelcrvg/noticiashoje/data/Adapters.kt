package com.abelcrvg.noticiashoje.data

import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.charset.Charset
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Adaptadores de fonte.
 *
 * Fonte principal: varredura da página inicial pública do portal.
 * Extrai apenas metadados dos cards (título, URL, imagem de capa, seção e
 * horário quando presentes). O texto da matéria só é buscado quando o
 * usuário abre a notícia no leitor nativo (ver ArticleExtractor).
 *
 * Limites respeitados aqui:
 * - sem burlar paywall, login, captcha ou qualquer bloqueio;
 * - se a homepage responder com erro/bloqueio, a fonte falha isolada e o
 *   repositório tenta o fallback (RSS/Google News) daquela fonte;
 * - User-Agent honesto do app e timeouts curtos.
 */
interface NewsSourceAdapter {
    suspend fun fetch(): List<NewsItem>
}

private const val USER_AGENT = "NoticiasHoje/0.3.2 (prototipo Android; leitor nativo com atribuicao da fonte)"

internal fun httpGet(url: String, accept: String): String {
    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 12_000
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", USER_AGENT)
        setRequestProperty("Accept", accept)
        setRequestProperty("Accept-Language", "pt-BR,pt;q=0.9")
    }
    try {
        val code = connection.responseCode
        if (code !in 200..299) {
            throw HttpStatusException(code)
        }
        val charset = connection.contentType
            ?.substringAfter("charset=", "")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { runCatching { Charset.forName(it) }.getOrNull() }
            ?: Charsets.UTF_8
        return BufferedReader(InputStreamReader(connection.inputStream, charset)).use { it.readText() }
    } finally {
        connection.disconnect()
    }
}

/** Remove parâmetros de rastreio e fragmento para deduplicar por URL canônica. */
internal fun canonicalUrl(raw: String): String {
    return runCatching {
        val uri = URI(raw.trim())
        val query = uri.rawQuery
            ?.split("&")
            ?.filter { part ->
                val key = part.substringBefore("=").lowercase()
                !key.startsWith("utm_") && key !in setOf("fbclid", "gclid", "output", "ref")
            }
            ?.joinToString("&")
            ?.takeIf { it.isNotEmpty() }
        URI(uri.scheme, uri.authority, uri.path?.trimEnd('/'), query, null).toString()
    }.getOrDefault(raw.trim())
}

internal fun stripHtml(html: String): String {
    val noTags = html
        .replace(Regex("(?is)<script.*?</script>"), " ")
        .replace(Regex("(?is)<style.*?</style>"), " ")
        .replace(Regex("(?s)<[^>]+>"), " ")
    return decodeEntities(noTags).replace(Regex("\\s+"), " ").trim()
}

internal fun decodeEntities(text: String): String {
    var result = text
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
    result = Regex("&#(\\d+);").replace(result) { match ->
        match.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: match.value
    }
    result = Regex("&#x([0-9a-fA-F]+);").replace(result) { match ->
        match.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: match.value
    }
    return result
}

/**
 * Interpreta somente uma data de publicação confiável.
 *
 * Exige hora e fuso/offset explícitos (ISO 8601 ou RFC 822) e consome a
 * string inteira. Data sem hora, sem fuso, inferida da URL ou apenas de
 * atualização não vira horário de postagem: retorna null e a UI omite o
 * campo. O resultado é epoch millis; a formatação usa o fuso do aparelho.
 */
internal fun parseReliablePublishedAtMillis(
    raw: String?,
    nowMillis: Long = System.currentTimeMillis()
): Long? {
    if (raw.isNullOrBlank()) return null
    var value = raw.trim()

    // Alguns JSONs de homepage trazem epoch em segundos/millis. Só aceita
    // tamanhos inequívocos e dentro de uma faixa plausível.
    if (value.all { it.isDigit() } && value.length in listOf(10, 13)) {
        val epoch = value.toLongOrNull() ?: return null
        val millis = if (value.length == 10) epoch * 1_000L else epoch
        return millis.takeIf { isPlausiblePublishedAt(it, nowMillis) }
    }

    // Normaliza frações ISO com mais de 3 dígitos para milissegundos.
    value = Regex("""^(\d{4}-\d{2}-\d{2}[T ]\d{2}:\d{2}:\d{2})\.(\d+)(.*)$""")
        .replace(value) { match ->
            val fraction = match.groupValues[2].take(3).padEnd(3, '0')
            "${match.groupValues[1]}.$fraction${match.groupValues[3]}"
        }

    val patterns = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        "dd MMM yyyy HH:mm:ss Z",
        "dd MMM yyyy HH:mm:ss zzz",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXX",
        "yyyy-MM-dd'T'HH:mm:ssXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd HH:mm:ss.SSSXXX",
        "yyyy-MM-dd HH:mm:ssXXX",
        "yyyy-MM-dd HH:mm:ss.SSSXX",
        "yyyy-MM-dd HH:mm:ssXX",
        "yyyy-MM-dd HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd HH:mm:ss'Z'"
    )
    for (pattern in patterns) {
        val formatter = SimpleDateFormat(pattern, Locale.US).apply {
            isLenient = false
            if (pattern.endsWith("'Z'")) timeZone = TimeZone.getTimeZone("UTC")
        }
        val position = ParsePosition(0)
        val parsed = runCatching { formatter.parse(value, position) }.getOrNull()
        if (parsed != null && position.index == value.length) {
            return parsed.time.takeIf { isPlausiblePublishedAt(it, nowMillis) }
        }
    }
    return null
}

private fun isPlausiblePublishedAt(millis: Long, nowMillis: Long): Boolean =
    millis >= MIN_PLAUSIBLE_PUBLISHED_AT_MILLIS &&
        millis <= nowMillis + MAX_FUTURE_PUBLISHED_SKEW_MILLIS

private const val MIN_PLAUSIBLE_PUBLISHED_AT_MILLIS = 946_684_800_000L // 2000-01-01 UTC
private const val MAX_FUTURE_PUBLISHED_SKEW_MILLIS = 15L * 60 * 1000

internal fun inferCategory(url: String, fallback: Category): Category {
    val path = runCatching { URI(url).path?.lowercase() ?: "" }.getOrDefault("")
    return when {
        listOf("esporte", "futebol", "formula-1", "nba", "tenis", "olimpiadas", "cartola")
            .any { it in path } -> Category.ESPORTES
        listOf("jogos", "games", "game", "voxel", "playstation", "xbox", "nintendo")
            .any { it in path } -> Category.JOGOS
        listOf("tecnologia", "tech", "celular", "internet", "software", "hardware", "inteligencia-artificial", "ciencia")
            .any { it in path } -> Category.TECNOLOGIA
        listOf("mundo", "internacional", "world").any { it in path } -> Category.MUNDO
        listOf("brasil", "politica", "economia", "cidades", "saude", "educacao")
            .any { it in path } -> Category.BRASIL
        else -> fallback
    }
}

/**
 * Varredura da homepage.
 *
 * Ordem de extração:
 * 1. cards/links (<a>) visíveis da página inicial, na ordem em que
 *    aparecem (destaque editorial atual);
 * 2. JSON estruturado embutido na página (JSON-LD e __NEXT_DATA__), para
 *    completar metadados do mesmo card e acrescentar itens não capturados
 *    como âncora, sem passar na frente dos destaques visíveis.
 */
class HomepageAdapter(private val config: SourceConfig) : NewsSourceAdapter {

    override suspend fun fetch(): List<NewsItem> {
        val html = httpGet(config.homepageUrl, "text/html,application/xhtml+xml")
        val items = mutableListOf<NewsItem>()
        items += extractFromAnchors(html)
        items += extractFromEmbeddedJson(html)
        val deduped = dedupe(items)
        if (deduped.isEmpty()) {
            throw EmptySourceException("Nenhuma manchete reconhecida na página inicial")
        }
        // Mesma foto em várias manchetes = módulo genérico/recomendado,
        // não a imagem de cada matéria. A posição final é sequencial na
        // ordem extraída da homepage (âncoras visíveis primeiro; JSON só
        // enriquece/complementa), preservando o destaque editorial sem
        // inventar recência para itens sem data confiável.
        return clearRepeatedCardImages(deduped)
            .take(MAX_ITEMS)
            .mapIndexed { index, item -> item.copy(position = index) }
    }

    private fun dedupe(items: List<NewsItem>): List<NewsItem> {
        val byLink = LinkedHashMap<String, NewsItem>()
        for (item in items) {
            val existing = byLink[item.link]
            if (existing == null) {
                byLink[item.link] = item
            } else {
                // Mantém a primeira ocorrência (maior destaque) e completa lacunas.
                val verifiedDate = when {
                    existing.publishedAtVerified -> existing.publishedAtMillis
                    item.publishedAtVerified -> item.publishedAtMillis
                    else -> null
                }
                byLink[item.link] = existing.copy(
                    summary = existing.summary.ifBlank { item.summary },
                    imageUrl = existing.imageUrl ?: item.imageUrl,
                    publishedAtMillis = verifiedDate,
                    publishedAtVerified = verifiedDate != null
                )
            }
        }
        return byLink.values.toList()
    }

    private fun isArticleUrl(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        if (config.hostSuffixes.none { host.endsWith(it) }) return false
        val path = uri.path?.lowercase() ?: return false
        if (path.isBlank() || path == "/") return false
        if (config.requiredPathPrefix != null &&
            !path.startsWith(config.requiredPathPrefix)
        ) return false
        if (config.requiredPathContains != null &&
            config.requiredPathContains !in path
        ) return false
        if (config.excludedPathFragments.any { it in path }) return false
        if (listOf(
                "/login", "/assine", "/busca", "/search", "/tag/", "/tags/",
                "/autor/", "/feed", "/rss", "/podcast", "/newsletter"
            ).any { it in path }
        ) return false
        val segments = path.split("/").filter { it.isNotBlank() }
        if (segments.size < 2) return false
        val last = segments.last()
        return "noticia" in path ||
            path.endsWith(".ghtml") || path.endsWith(".html") || path.endsWith(".htm") ||
            segments.size >= 3 ||
            (last.contains("-") && last.length > 15)
    }

    private fun resolve(href: String): String? {
        val clean = decodeEntities(href.trim())
        if (clean.isEmpty() || clean.startsWith("#") || clean.startsWith("javascript:")) return null
        return runCatching { URI(config.homepageUrl).resolve(clean).toString() }.getOrNull()
    }

    // ---- JSON embutido (enriquecimento/complemento) -----------------------

    private fun extractFromEmbeddedJson(html: String): List<NewsItem> {
        val found = mutableListOf<NewsItem>()
        val scriptRegex = Regex(
            """<script[^>]*(?:type\s*=\s*["']application/ld\+json["']|id\s*=\s*["']__NEXT_DATA__["'])[^>]*>(.*?)</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        for (match in scriptRegex.findAll(html)) {
            val jsonText = match.groupValues[1].trim()
            if (jsonText.isEmpty()) continue
            runCatching {
                val root: Any = if (jsonText.startsWith("[")) JSONArray(jsonText) else JSONObject(jsonText)
                collectFromJson(root, found)
            }
        }
        return found.mapIndexed { index, item -> item.copy(position = index) }
    }

    private fun collectFromJson(node: Any?, out: MutableList<NewsItem>) {
        when (node) {
            is JSONObject -> {
                val title = listOf("headline", "title", "name")
                    .firstNotNullOfOrNull { key -> node.optString(key).takeIf { it.isNotBlank() } }
                val url = listOf("url", "link", "href", "@id")
                    .firstNotNullOfOrNull { key -> node.optString(key).takeIf { it.startsWith("http") } }
                if (title != null && url != null) {
                    val resolved = resolve(url)
                    val cleanTitle = stripHtml(title)
                    if (resolved != null && cleanTitle.length >= MIN_TITLE && isArticleUrl(resolved)) {
                        val publishedAt = trustedJsonPublishedAt(node)
                        out += NewsItem(
                            title = cleanTitle,
                            link = canonicalUrl(resolved),
                            sourceName = config.name,
                            category = inferCategory(resolved, config.defaultCategory),
                            summary = stripHtml(node.optString("description")),
                            imageUrl = trustedJsonImage(node, cleanTitle),
                            publishedAtMillis = publishedAt,
                            publishedAtVerified = publishedAt != null
                        )
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) collectFromJson(node.opt(keys.next()), out)
            }
            is JSONArray -> {
                for (i in 0 until node.length()) collectFromJson(node.opt(i), out)
            }
        }
    }

    /**
     * Data do JSON só quando é campo explícito de publicação no mesmo
     * objeto do título/URL. Objetos de lista/página podem carregar a data
     * de um destaque ou da própria página; dateModified/updatedAt nunca
     * são tratados como postagem.
     */
    private fun trustedJsonPublishedAt(node: JSONObject): Long? {
        val type = node.optString("@type").lowercase()
        if (listOf(
                "itemlist", "collectionpage", "webpage", "website",
                "breadcrumblist", "organization", "person"
            ).any { it in type }
        ) {
            return null
        }
        if (node.has("itemListElement")) return null
        for (key in listOf(
            "datePublished", "publishedAt", "published_at",
            "publishDate", "publicationDate"
        )) {
            val raw = when (val value = node.opt(key)) {
                is String -> value
                is Number -> value.toString()
                else -> null
            }
            parseReliablePublishedAtMillis(raw)?.let { return it }
        }
        return null
    }

    /**
     * Só usa imagem do JSON quando ela pertence ao próprio objeto da
     * manchete. Objetos de lista/página (ItemList, WebPage etc.) podem
     * trazer a foto de um destaque/recomendado e contaminar vários cards.
     */
    private fun trustedJsonImage(node: JSONObject, title: String): String? {
        val type = node.optString("@type").lowercase()
        if (listOf("itemlist", "collectionpage", "webpage", "website", "breadcrumblist")
                .any { it in type }
        ) {
            return null
        }
        if (node.has("itemListElement")) return null
        val candidate = imageFromJson(node) ?: return null
        if (isPromotionalImageUrl(candidate)) return null
        if (imageAltLooksLikeOtherHeadline(imageAltFromJson(node), title)) return null
        return candidate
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
                    obj.optString(altKey).takeIf { it.isNotBlank() }?.let { return stripHtml(it) }
                }
            }
        }
        return null
    }

    private fun imageFromJson(node: JSONObject): String? {
        for (key in listOf("image", "thumbnailUrl", "thumbnail", "imageUrl")) {
            val value = node.opt(key) ?: continue
            when (value) {
                is String -> if (value.startsWith("http")) return value
                is JSONObject -> value.optString("url").takeIf { it.startsWith("http") }?.let { return it }
                is JSONArray -> {
                    for (i in 0 until value.length()) {
                        val entry = value.opt(i)
                        if (entry is String && entry.startsWith("http")) return entry
                        if (entry is JSONObject) {
                            entry.optString("url").takeIf { it.startsWith("http") }?.let { return it }
                        }
                    }
                }
            }
        }
        return null
    }

    // ---- Cards/links visíveis da homepage ---------------------------------

    private fun extractFromAnchors(html: String): List<NewsItem> {
        val anchorRegex = Regex(
            """<a\b([^>]*)>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val hrefRegex = Regex("""href\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val titleAttrRegex = Regex("""title\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val imgRegex = Regex("""<img\b([^>]*)>""", RegexOption.IGNORE_CASE)
        val timeRegex = Regex("""datetime\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

        val items = mutableListOf<NewsItem>()
        var position = 0
        for (match in anchorRegex.findAll(html)) {
            val attrs = match.groupValues[1]
            val inner = match.groupValues[2]
            val href = hrefRegex.find(attrs)?.groupValues?.get(1) ?: continue
            val resolved = resolve(href) ?: continue
            if (!isArticleUrl(resolved)) continue

            val imageMatches = imgRegex.findAll(inner).toList()
            val imgAttrs = imageMatches.firstOrNull()?.groupValues?.get(1).orEmpty()
            val imgAlt = Regex("""alt\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
                .find(imgAttrs)?.groupValues?.get(1)?.let { stripHtml(it) }.orEmpty()
            val text = stripHtml(inner)
            val attrTitle = titleAttrRegex.find(attrs)?.groupValues?.get(1)?.let { stripHtml(it) }.orEmpty()
            val headings = Regex(
                "<h[1-5][^>]*>(.*?)</h[1-5]>",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            ).findAll(inner)
                .map { stripHtml(it.groupValues[1]) }
                .filter { it.length in MIN_TITLE..MAX_TITLE }
                .distinct()
                .toList()

            // Título do card vem do heading/atributo/texto; o alt da foto
            // é o último recurso, para não trocar a manchete pela legenda
            // de uma imagem recomendada.
            val title = listOf(headings.firstOrNull().orEmpty(), attrTitle, text, imgAlt)
                .firstOrNull { it.length in MIN_TITLE..MAX_TITLE }
                ?: continue
            if (NAV_WORDS.any { title.equals(it, ignoreCase = true) }) continue

            val summary = if (text.length > title.length + 20) {
                text.removePrefix(title).trim().take(280)
            } else {
                ""
            }
            // Âncora com várias manchetes/imagens é um módulo agregado:
            // a associação foto↔matéria é ambígua, então fica sem foto.
            val ambiguousCard = headings.size > 1 || imageMatches.size > 1
            val imageUrl = extractImageUrl(imgAttrs)?.takeUnless { candidate ->
                ambiguousCard ||
                    isPromotionalImageUrl(candidate) ||
                    imageAltLooksLikeOtherHeadline(imgAlt, title)
            }
            val datetimeValues = timeRegex.findAll(inner)
                .map { it.groupValues[1] }
                .distinct()
                .toList()
            // Só confia no <time> do próprio card quando a associação é
            // inequívoca. Sem hora/fuso explícitos, ou com vários tempos
            // num módulo agregado, o card fica sem horário.
            val publishedAt = if (headings.size <= 1 && datetimeValues.size == 1) {
                parseReliablePublishedAtMillis(datetimeValues.single())
            } else {
                null
            }

            items += NewsItem(
                title = title,
                link = canonicalUrl(resolved),
                sourceName = config.name,
                category = inferCategory(resolved, config.defaultCategory),
                summary = summary,
                imageUrl = imageUrl,
                publishedAtMillis = publishedAt,
                publishedAtVerified = publishedAt != null,
                position = position++
            )
            if (items.size >= MAX_ITEMS * 2) break
        }
        return items
    }

    private fun extractImageUrl(imgAttrs: String): String? {
        for (attr in listOf("data-src", "data-original", "src")) {
            val value = Regex("""$attr\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(imgAttrs)?.groupValues?.get(1)
            if (!value.isNullOrBlank() && !value.startsWith("data:")) {
                resolve(value)?.takeIf { isUsableCardImage(it) }?.let { return it }
            }
        }
        val srcset = Regex("""srcset\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(imgAttrs)?.groupValues?.get(1)
        return srcset?.split(",")?.map { it.trim().substringBefore(" ") }
            ?.mapNotNull { resolve(it) }
            ?.firstOrNull { isUsableCardImage(it) }
    }

    private fun isUsableCardImage(url: String): Boolean {
        val lower = url.lowercase()
        return listOf(
            "logo", "avatar", "icon", "favicon", "sprite", "placeholder",
            "profile", "author", "tracking", "pixel", "1x1", "transparent"
        ).none { it in lower }
    }

    companion object {
        private const val MIN_TITLE = 18
        private const val MAX_TITLE = 220
        private const val MAX_ITEMS = 60
        private val NAV_WORDS = listOf("assine", "entrar", "menu", "veja mais", "leia mais")
    }
}

/**
 * Fallback RSS (inclui Google News RSS). Usado só quando a varredura da
 * homepage falha ou vem vazia. Mostra título/resumo do feed e link original.
 */
class RssFallbackAdapter(private val config: SourceConfig) : NewsSourceAdapter {

    override suspend fun fetch(): List<NewsItem> {
        val url = config.fallbackRssUrl
            ?: throw EmptySourceException("Fonte sem alternativa de atualização")
        val xml = httpGet(url, "application/rss+xml,application/xml,text/xml")
        val items = parseRss(xml)
        if (items.isEmpty()) throw EmptySourceException("Alternativa sem manchetes aproveitáveis")
        return items
    }

    private fun parseRss(xml: String): List<NewsItem> {
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(xml.reader())
        }
        val items = mutableListOf<NewsItem>()
        var inItem = false
        var title = ""
        var link = ""
        var description = ""
        var pubDate = ""
        var image: String? = null
        var currentTag: String? = null
        var position = 0

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name?.lowercase()
                    when (currentTag) {
                        "item", "entry" -> {
                            inItem = true
                            title = ""; link = ""; description = ""; pubDate = ""; image = null
                        }
                        "media:thumbnail", "media:content", "enclosure" -> {
                            if (inItem && image == null) {
                                image = parser.getAttributeValue(null, "url")
                            }
                        }
                        "link" -> {
                            if (inItem && link.isBlank()) {
                                parser.getAttributeValue(null, "href")?.let { link = it }
                            }
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inItem) {
                        val text = parser.text?.trim().orEmpty()
                        when (currentTag) {
                            "title" -> title += text
                            "link" -> if (link.isBlank()) link += text
                            "description", "summary" -> description += text
                            "pubdate", "published", "dc:date" -> pubDate += text
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name?.lowercase()
                    if ((tag == "item" || tag == "entry") && inItem) {
                        val cleanTitle = stripHtml(title)
                            .removeSuffix(" - ${config.name.substringBefore(" —")}")
                            .trim()
                        val cleanLink = canonicalUrl(decodeEntities(link.trim()))
                        if (cleanTitle.isNotBlank() && cleanLink.startsWith("http")) {
                            val publishedAt = parseReliablePublishedAtMillis(pubDate)
                            items += NewsItem(
                                title = cleanTitle,
                                link = cleanLink,
                                sourceName = config.name,
                                category = inferCategory(cleanLink, config.defaultCategory),
                                summary = stripHtml(description).take(280),
                                imageUrl = image?.takeUnless { isPromotionalImageUrl(it) },
                                publishedAtMillis = publishedAt,
                                publishedAtVerified = publishedAt != null,
                                position = position++,
                                fromFallback = true
                            )
                        }
                        inItem = false
                    }
                    currentTag = null
                }
            }
            event = parser.next()
        }
        return clearRepeatedCardImages(items).take(60)
    }
}
