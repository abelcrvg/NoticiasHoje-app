package com.abelcrvg.noticiashoje.data

import java.net.URI
import java.text.Normalizer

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

/** Chave estável da imagem, ignorando parâmetros de tamanho/rastreio. */
internal fun normalizedImageKey(rawUrl: String?): String? {
    if (rawUrl.isNullOrBlank()) return null
    return runCatching {
        val uri = URI(rawUrl.trim())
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
        .replace(Regex("\\p{Mn}+"), "")
    return Regex("[a-z0-9]+")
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
    val linksByImage = mutableMapOf<String, MutableSet<String>>()
    for (item in items) {
        val key = normalizedImageKey(item.imageUrl) ?: continue
        linksByImage.getOrPut(key) { mutableSetOf() } += item.link
    }
    val repeated = linksByImage
        .filterValues { links -> links.size >= 3 }
        .keys
    if (repeated.isEmpty()) return items
    return items.map { item ->
        if (normalizedImageKey(item.imageUrl) in repeated) {
            item.copy(imageUrl = null)
        } else {
            item
        }
    }
}
