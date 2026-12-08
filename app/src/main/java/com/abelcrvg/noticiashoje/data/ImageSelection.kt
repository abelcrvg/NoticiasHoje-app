package com.abelcrvg.noticiashoje.data

import java.net.URI
import java.text.Normalizer
import java.util.Locale

/**
 * Regras conservadoras para não associar a foto de uma notícia a outra.
 *
 * Módulos de "mais lidas/recomendadas" e cards promocionais costumam
 * reaproveitar a mesma imagem em várias matérias. Quando a associação não
 * é confiável, é melhor mostrar o card/leitor sem imagem do que com a
 * foto errada.
 */

private val IMAGE_STOPWORDS = setOf(
    "a", "ao", "aos", "as", "com", "da", "das", "de", "do", "dos", "e", "em",
    "entre", "foi", "foram", "ja", "mais", "mas", "na", "nas", "no", "nos",
    "o", "os", "para", "pela", "pelas", "pelo", "pelos", "por", "que", "se",
    "sem", "ser", "sobre", "sua", "suas", "seu", "seus", "um", "uma", "uns",
    "umas", "the", "and", "for", "with", "from", "that", "this"
)

private val PROMOTIONAL_IMAGE_MARKERS = listOf(
    "mais-lidas", "mais_lidas", "most-read", "most_read", "recomend",
    "related", "relacionad", "webstory", "web-story", "web_story",
    "stories", "outbrain", "taboola", "leia-tambem", "leia_tambem",
    "veja-tambem", "veja_tambem", "promo", "banner", "newsletter",
    "assine", "paywall"
)


private val IMAGE_NOISE_MARKERS = listOf(
    "logo", "logotipo", "avatar", "author", "autor", "byline", "reporter",
    "jornalista", "colunista", "headshot", "portrait", "retrato", "profile",
    "perfil", "icon", "icone", "favicon", "sprite", "placeholder",
    "tracking", "pixel", "1x1", "transparent", "transparente", "spacer",
    "blank.gif", "blank.png", "loading", "lazyload", "qrcode", "qr-code",
    "whatsapp", "share-icon", "social-share", "default-image",
    "default_image", "no-image", "no_image", "sem-foto", "sem_foto"
)

private val IMAGE_TRACKING_PARAMS = setOf(
    "fbclid", "gclid", "dclid", "msclkid", "mc_cid", "mc_eid", "igshid",
    "ref", "referrer", "source", "campaign", "output", "outputtype"
)

private val IMAGE_DIMENSION_REGEX =
    Regex("""(?:^|[^0-9])([0-9]{1,5})x([0-9]{1,5})(?:[^0-9]|$)""")
private val IMAGE_WIDTH_PARAM_REGEX = Regex(
    """(?:^|[?&/_-])(?:(?:w|width|largura)[=_/]([0-9]{1,5})|w([0-9]{3,5}))(?:[^0-9]|$)"""
)
private val IMAGE_HEIGHT_PARAM_REGEX = Regex(
    """(?:^|[?&/_-])(?:(?:h|height|altura)[=_/]([0-9]{1,5})|h([0-9]{3,5}))(?:[^0-9]|$)"""
)
private val COMBINING_MARKS_REGEX = Regex("\\p{Mn}+")
private val HEADLINE_TOKEN_REGEX = Regex("[a-z0-9]+")

/**
 * Normaliza e valida uma URL de imagem vinda de card, JSON, RSS, meta tag
 * ou cache antigo.
 *
 * Corrige os casos que faziam a foto simplesmente não aparecer:
 * URL relativa/protocol-relative, entidades HTML, barras escapadas de JSON,
 * espaços, http bloqueado pelo Android (cleartext desligado) e parâmetros
 * de rastreio. Rejeita data:/blob:, logo/avatar/placeholder/ícone, SVG/ICO
 * (sem decodificador no app e quase sempre marca/ícone) e miniatura
 * explicitamente pequena demais para card/leitor. Parâmetros de tamanho e
 * assinatura são preservados: removê-los pode quebrar CDN assinada ou
 * devolver a foto original gigante.
 */
internal fun normalizeImageUrl(rawUrl: String?, baseUrl: String? = null): String? {
    var value = rawUrl?.trim().orEmpty()
    if (value.isBlank()) return null
    value = decodeImageEntities(value)
        .replace("\\/", "/")
        .trim()
        .trim('"', '\'', '<', '>')
        .replace(" ", "%20")
    if (value.isBlank()) return null
    val lowerValue = value.lowercase(Locale.ROOT)
    if (lowerValue.startsWith("data:") || lowerValue.startsWith("blob:") ||
        lowerValue.startsWith("javascript:") || lowerValue.startsWith("about:")
    ) {
        return null
    }
    if (value.startsWith("//")) value = "https:$value"

    val resolved = runCatching {
        val uri = URI(value)
        if (uri.isAbsolute) {
            uri
        } else {
            val base = baseUrl?.trim()?.takeIf { it.isNotBlank() } ?: return@runCatching null
            URI(base).resolve(uri)
        }
    }.getOrNull() ?: return null

    val scheme = resolved.scheme?.lowercase(Locale.ROOT)
    if (scheme != "http" && scheme != "https") return null
    val host = resolved.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return null
    if (host.isBlank() || (!host.contains('.') && host != "localhost")) return null
    val path = resolved.rawPath.orEmpty().ifBlank { "/" }
    val cleanQuery = resolved.rawQuery
        ?.split("&")
        ?.filter { part ->
            val key = part.substringBefore("=").lowercase(Locale.ROOT)
            key.isNotBlank() && !key.startsWith("utm_") &&
                key !in IMAGE_TRACKING_PARAMS
        }
        ?.joinToString("&")
        ?.takeIf { it.isNotBlank() }
    val port = resolved.port.takeIf { it != -1 && it != 80 && it != 443 }
    val authority = buildString {
        resolved.rawUserInfo?.takeIf { it.isNotBlank() }?.let { append(it).append('@') }
        append(host)
        if (port != null) append(':').append(port)
    }
    // http vira https: com usesCleartextTraffic=false o Coil nem tenta
    // baixar a versão http, e os CDNs de foto dos portais servem https.
    val normalized = "https://$authority$path" +
        (cleanQuery?.let { "?$it" } ?: "")
    return normalized.takeIf { isUsableImageUrl(it) }
}

private fun decodeImageEntities(value: String): String {
    var result = value
        .replace("&amp;", "&", ignoreCase = true)
        .replace("&quot;", "\"", ignoreCase = true)
        .replace("&#39;", "'")
        .replace("&apos;", "'", ignoreCase = true)
        .replace("&lt;", "<", ignoreCase = true)
        .replace("&gt;", ">", ignoreCase = true)
    result = Regex("&#(\\d+);").replace(result) { match ->
        match.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: match.value
    }
    result = Regex("&#x([0-9a-fA-F]+);", RegexOption.IGNORE_CASE).replace(result) { match ->
        match.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: match.value
    }
    return result
}

/** true para foto plausível de matéria; false para ruído/miniatura. */
internal fun isUsableImageUrl(rawUrl: String?): Boolean {
    val url = rawUrl?.trim().orEmpty()
    if (url.isBlank()) return false
    val lower = url.lowercase(Locale.ROOT)
    if (!lower.startsWith("https://") && !lower.startsWith("http://")) return false
    val path = runCatching { URI(url).path.orEmpty().lowercase(Locale.ROOT) }
        .getOrDefault(lower.substringBefore('?'))
    if (path.endsWith(".svg") || path.endsWith(".ico")) return false
    if (IMAGE_NOISE_MARKERS.any { it in lower }) return false
    if (isPromotionalImageUrl(url)) return false

    IMAGE_DIMENSION_REGEX.find(lower)?.let { match ->
        val width = match.groupValues[1].toIntOrNull() ?: return false
        val height = match.groupValues[2].toIntOrNull() ?: return false
        // 16x9/4x3 são proporções, não tamanho em pixels.
        if (width > 32 || height > 32) {
            if (width < 240 || height < 120) return false
        }
    }
    IMAGE_WIDTH_PARAM_REGEX.find(lower)?.groupValues
        ?.drop(1)?.firstOrNull { it.isNotBlank() }
        ?.toIntOrNull()?.let { width -> if (width in 1 until 240) return false }
    IMAGE_HEIGHT_PARAM_REGEX.find(lower)?.groupValues
        ?.drop(1)?.firstOrNull { it.isNotBlank() }
        ?.toIntOrNull()?.let { height -> if (height in 1 until 120) return false }
    return true
}

/**
 * Escolhe a melhor candidata de um srcset/data-srcset para a largura alvo.
 *
 * O parser segue a regra do HTML (URL termina no espaço; descritor vai até
 * a vírgula), então URL de CDN com vírgulas no caminho/query não é quebrada
 * como acontecia com split(","). Prefere a menor imagem que já cobre o
 * alvo; se nenhuma cobre, a maior. WebP/JPEG/PNG vencem AVIF em empate
 * prático, porque AVIF só decodifica em Android mais novo.
 */
internal fun bestImageFromSrcset(
    srcset: String?,
    baseUrl: String? = null,
    targetWidth: Int = 900
): String? {
    val candidates = parseSrcset(srcset)
        .mapNotNull { (raw, descriptorWidth) ->
            val normalized = normalizeImageUrl(raw, baseUrl) ?: return@mapNotNull null
            val width = descriptorWidth ?: imageWidthHint(normalized) ?: 0
            SrcsetCandidate(normalized, width)
        }
        .distinctBy { it.url }
    if (candidates.isEmpty()) return null
    val covering = candidates.filter { it.width >= targetWidth }
    return if (covering.isNotEmpty()) {
        covering.minWithOrNull(
            compareBy<SrcsetCandidate> { it.width }
                .thenBy { imageFormatPenalty(it.url) }
        )?.url
    } else {
        candidates.maxWithOrNull(
            compareBy<SrcsetCandidate> { it.width }
                .thenBy { -imageFormatPenalty(it.url) }
        )?.url
    }
}

private data class SrcsetCandidate(val url: String, val width: Int)

private fun parseSrcset(srcset: String?): List<Pair<String, Int?>> {
    val value = srcset?.trim().orEmpty()
    if (value.isBlank()) return emptyList()
    val candidates = mutableListOf<Pair<String, Int?>>()
    var index = 0
    while (index < value.length) {
        while (index < value.length && (value[index].isWhitespace() || value[index] == ',')) {
            index++
        }
        if (index >= value.length) break
        val urlStart = index
        while (index < value.length && !value[index].isWhitespace()) index++
        var url = value.substring(urlStart, index)
        var descriptor: String? = null
        if (url.endsWith(",")) {
            url = url.trimEnd(',')
        } else {
            while (index < value.length && value[index].isWhitespace()) index++
            val descriptorStart = index
            while (index < value.length && value[index] != ',') index++
            descriptor = value.substring(descriptorStart, index).trim()
                .takeIf { it.isNotBlank() }
            if (index < value.length && value[index] == ',') index++
        }
        if (url.isNotBlank()) {
            candidates += url to descriptorWidth(descriptor)
        }
    }
    return candidates
}

private fun descriptorWidth(descriptor: String?): Int? {
    val token = descriptor?.trim()?.lowercase(Locale.ROOT) ?: return null
    return when {
        token.endsWith("w") -> token.dropLast(1).toIntOrNull()
        token.endsWith("x") -> token.dropLast(1).toDoubleOrNull()
            ?.let { (it * 400).toInt() }
        else -> null
    }
}

private fun imageWidthHint(url: String): Int? {
    val lower = url.lowercase(Locale.ROOT)
    IMAGE_DIMENSION_REGEX.find(lower)?.groupValues?.getOrNull(1)
        ?.toIntOrNull()?.takeIf { it > 32 }?.let { return it }
    return IMAGE_WIDTH_PARAM_REGEX.find(lower)?.groupValues
        ?.drop(1)?.firstOrNull { it.isNotBlank() }?.toIntOrNull()
}

private fun imageFormatPenalty(url: String): Int {
    val path = url.substringBefore('?').lowercase(Locale.ROOT)
    return when {
        path.endsWith(".avif") -> 2
        path.endsWith(".gif") -> 1
        else -> 0
    }
}

/** Limpa/normaliza a foto de um item salvo ou recém-extraído. */
internal fun NewsItem.withNormalizedImage(): NewsItem {
    val normalized = normalizeImageUrl(imageUrl, link)
    return if (normalized == imageUrl) this else copy(imageUrl = normalized)
}

/** Chave estável da imagem, ignorando parâmetros de tamanho/rastreio. */
internal fun normalizedImageKey(rawUrl: String?): String? {
    if (rawUrl.isNullOrBlank()) return null
    return runCatching {
        val uri = URI(normalizeImageUrl(rawUrl) ?: rawUrl.trim())
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path.orEmpty().lowercase().trimEnd('/')
        if (host.isBlank() || path.isBlank()) {
            rawUrl.trim().lowercase().substringBefore('?').substringBefore('#')
        } else {
            "$host$path"
        }
    }.getOrDefault(
        rawUrl.trim().lowercase().substringBefore('?').substringBefore('#')
    ).takeIf { it.isNotBlank() }
}

internal fun isPromotionalImageUrl(rawUrl: String?): Boolean {
    val lower = rawUrl.orEmpty().lowercase()
    return PROMOTIONAL_IMAGE_MARKERS.any { it in lower }
}

/**
 * true quando o alt/legenda parece a manchete de outra notícia: texto
 * longo, com várias palavras de conteúdo e quase nenhuma em comum com o
 * título da matéria. Alt curto ou crédito de foto não é rejeitado aqui.
 */
internal fun imageAltLooksLikeOtherHeadline(alt: String?, articleTitle: String): Boolean {
    val cleanAlt = alt?.trim().orEmpty()
    if (cleanAlt.length < 35) return false
    val lower = cleanAlt.lowercase()
    if (lower.startsWith("foto:") || lower.startsWith("foto ") ||
        lower.startsWith("imagem:") || lower.startsWith("crédito") ||
        lower.startsWith("credito")
    ) {
        return false
    }
    val altTokens = headlineTokens(cleanAlt)
    val titleTokens = headlineTokens(articleTitle)
    if (altTokens.size < 5 || titleTokens.size < 3) return false
    return tokenContainment(altTokens, titleTokens) < 0.12
}

internal fun headlineSimilarity(first: String?, second: String?): Double {
    val firstTokens = headlineTokens(first.orEmpty())
    val secondTokens = headlineTokens(second.orEmpty())
    if (firstTokens.isEmpty() || secondTokens.isEmpty()) return 0.0
    return tokenContainment(firstTokens, secondTokens)
}

private fun tokenContainment(first: Set<String>, second: Set<String>): Double {
    val smaller = minOf(first.size, second.size)
    if (smaller == 0) return 0.0
    return first.intersect(second).size.toDouble() / smaller.toDouble()
}

private fun headlineTokens(text: String): Set<String> {
    val withoutAccents = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        .replace(COMBINING_MARKS_REGEX, "")
    return HEADLINE_TOKEN_REGEX
        .findAll(withoutAccents)
        .map { it.value }
        .filter { it.length >= 3 && it !in IMAGE_STOPWORDS }
        .toSet()
}

/**
 * Se a mesma imagem aparece em 3+ manchetes diferentes, ela provavelmente
 * veio de um módulo genérico/recomendado da homepage (ou do cache antigo),
 * não de cada matéria. Nesse caso, limpa a imagem desses cards.
 */
internal fun clearRepeatedCardImages(items: List<NewsItem>): List<NewsItem> {
    val normalizedItems = items.map { it.withNormalizedImage() }
    val linksByImage = mutableMapOf<String, MutableSet<String>>()
    for (item in normalizedItems) {
        val key = normalizedImageKey(item.imageUrl) ?: continue
        linksByImage.getOrPut(key) { mutableSetOf() } += item.link
    }
    val repeated = linksByImage
        .filterValues { links -> links.size >= 3 }
        .keys
    if (repeated.isEmpty()) return normalizedItems
    return normalizedItems.map { item ->
        if (normalizedImageKey(item.imageUrl) in repeated) {
            item.copy(imageUrl = null)
        } else {
            item
        }
    }
}

/** Escolhe entre candidatas com largura conhecida (JSON/RSS) para o alvo. */
internal fun chooseBestImageUrl(
    candidates: List<Pair<String?, Int?>>,
    baseUrl: String? = null,
    targetWidth: Int = 900
): String? {
    val normalized = candidates.mapNotNull { (raw, width) ->
        val url = normalizeImageUrl(raw, baseUrl) ?: return@mapNotNull null
        SrcsetCandidate(url, width?.takeIf { it > 0 } ?: imageWidthHint(url) ?: 0)
    }.distinctBy { it.url }
    if (normalized.isEmpty()) return null
    val covering = normalized.filter { it.width >= targetWidth }
    return if (covering.isNotEmpty()) {
        covering.minWithOrNull(
            compareBy<SrcsetCandidate> { it.width }
                .thenBy { imageFormatPenalty(it.url) }
        )?.url
    } else {
        normalized.maxWithOrNull(
            compareBy<SrcsetCandidate> { it.width }
                .thenBy { -imageFormatPenalty(it.url) }
        )?.url
    }
}
