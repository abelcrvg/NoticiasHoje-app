package com.abelcrvg.noticiashoje.data

import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.charset.Charset
import java.text.Normalizer
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream
import java.util.zip.InflaterInputStream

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

private const val USER_AGENT = "NoticiasHoje/0.7.1 (prototipo Android; leitor nativo com atribuicao da fonte)"

/** Corpo baixado e URL final depois dos redirecionamentos HTTP. */
internal data class HttpGetResult(val body: String, val finalUrl: String)

internal fun httpGet(
    url: String,
    accept: String,
    maxBytes: Int? = null,
    connectTimeoutMillis: Int = 10_000,
    readTimeoutMillis: Int = 12_000,
    referer: String? = null
): String = httpGetWithFinalUrl(
    url, accept, maxBytes, connectTimeoutMillis, readTimeoutMillis, referer
).body

/**
 * GET com redirects seguidos manualmente.
 *
 * O HttpURLConnection só segue redirect dentro do mesmo protocolo e até
 * cinco saltos: link http -> https (ou https -> http -> https, comum em
 * encurtador/Google News/portal que trocou de domínio) parava num 3xx e
 * o leitor mostrava erro para matéria pública. Aqui cada salto é uma
 * nova conexão, com teto de saltos, Location relativo resolvido, http
 * promovido para https (cleartext é bloqueado no app) e os cookies que
 * o próprio portal manda na cadeia devolvidos no salto seguinte — sem
 * guardar cookie depois da requisição. Não contorna login/paywall/
 * captcha: resposta final de bloqueio continua virando erro classificado.
 */
internal fun httpGetWithFinalUrl(
    url: String,
    accept: String,
    maxBytes: Int? = null,
    connectTimeoutMillis: Int = 10_000,
    readTimeoutMillis: Int = 12_000,
    referer: String? = null
): HttpGetResult {
    var currentUrl = normalizeFetchUrl(url)
        ?: throw IOException("Endereço inválido")
    val cookies = LinkedHashMap<String, String>()
    var redirectCount = 0
    while (true) {
        val connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", accept)
            setRequestProperty("Accept-Language", "pt-BR,pt;q=0.9")
            // Só anuncia o que sabemos descomprimir. Sem isto, parte dos
            // CDNs devolve corpo comprimido que vira texto ilegível e a
            // extração cai na tela de erro mesmo com a matéria pública.
            setRequestProperty("Accept-Encoding", "gzip, deflate")
            if (!referer.isNullOrBlank()) {
                setRequestProperty("Referer", referer)
            }
            if (cookies.isNotEmpty()) {
                setRequestProperty(
                    "Cookie",
                    cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
                )
            }
        }
        try {
            val code = connection.responseCode
            // Cookies da cadeia (ex.: balanceador/CDN) valem só para os
            // saltos desta requisição.
            connection.headerFields.entries
                .filter { it.key?.equals("Set-Cookie", ignoreCase = true) == true }
                .flatMap { it.value.orEmpty() }
                .forEach { header ->
                    val pair = header.substringBefore(';').trim()
                    val name = pair.substringBefore('=', "").trim()
                    val value = pair.substringAfter('=', "").trim()
                    if (name.isNotEmpty() && value.isNotEmpty()) {
                        cookies[name] = value
                    }
                }
            if (code in REDIRECT_CODES) {
                val location = connection.getHeaderField("Location")
                if (location.isNullOrBlank() || redirectCount >= MAX_REDIRECTS) {
                    throw HttpStatusException(code)
                }
                redirectCount++
                currentUrl = resolveRedirectUrl(currentUrl, location)
                    ?: throw HttpStatusException(code)
                continue
            }
            if (code !in 200..299) {
                throw HttpStatusException(code)
            }
            val bytes = readResponseBytes(connection, maxBytes)
            val charset = responseCharset(connection.contentType, bytes)
            return HttpGetResult(
                body = String(bytes, charset),
                // Link de redirecionamento (ex.: Google News RSS) precisa
                // virar a URL do portal para a extração usar a base certa.
                finalUrl = currentUrl
            )
        } finally {
            connection.disconnect()
        }
    }
}

private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
private const val MAX_REDIRECTS = 8

/**
 * Percent-encoda espaço, acento e caracteres ilegais em URL, preservando
 * escapes %XX já existentes. Sem isto, slug com acento/caractere especial
 * fazia URI(...) lançar exceção e a matéria nem era baixada.
 */
internal fun encodeIllegalUrlChars(value: String): String {
    val output = StringBuilder(value.length)
    for (char in value) {
        val illegal = char.code <= 0x20 || char.code > 0x7E ||
            char in setOf('"', '<', '>', '\\', '^', '`', '{', '|', '}')
        if (!illegal) {
            output.append(char)
        } else {
            for (byte in char.toString().toByteArray(Charsets.UTF_8)) {
                output.append('%')
                output.append(
                    (byte.toInt() and 0xFF).toString(16).uppercase(Locale.ROOT)
                        .padStart(2, '0')
                )
            }
        }
    }
    return output.toString()
}

/** URL buscável: entidades/espaços limpos, // e www. completados, https. */
internal fun normalizeFetchUrl(raw: String?): String? {
    var value = raw?.trim().orEmpty()
    if (value.isBlank()) return null
    value = encodeIllegalUrlChars(
        decodeEntities(value)
            .replace("\\/", "/")
            .trim()
            .trim('"', '\'', '<', '>')
    )
    if (value.startsWith("//")) value = "https:$value"
    if (value.startsWith("www.", ignoreCase = true)) value = "https://$value"
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    if (scheme != "http" && scheme != "https") return null
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.')
        ?.takeIf { it.isNotBlank() } ?: return null
    val port = uri.port.takeIf { it != -1 && it != 80 && it != 443 }
    val authority = buildString {
        uri.rawUserInfo?.takeIf { it.isNotBlank() }?.let { append(it).append('@') }
        append(host)
        if (port != null) append(':').append(port)
    }
    // http vira https: usesCleartextTraffic=false bloqueia http no
    // Android, e os portais servem a mesma página em https.
    return "https://$authority${uri.rawPath.orEmpty().ifBlank { "/" }}" +
        (uri.rawQuery?.takeIf { it.isNotBlank() }?.let { "?$it" } ?: "")
}

private fun resolveRedirectUrl(currentUrl: String, location: String): String? {
    val resolved = runCatching {
        URI(currentUrl).resolve(
            encodeIllegalUrlChars(decodeEntities(location.trim()))
        )
            .toString()
    }.getOrNull() ?: return null
    return normalizeFetchUrl(resolved)
}

/** Lê o corpo descomprimindo gzip/deflate, respeitando o teto de bytes. */
private fun readResponseBytes(
    connection: HttpURLConnection,
    maxBytes: Int?
): ByteArray {
    val encoding = connection.contentEncoding?.lowercase(Locale.ROOT).orEmpty()
    val rawInput = connection.inputStream
    val input: InputStream = when {
        "gzip" in encoding -> GZIPInputStream(rawInput)
        "deflate" in encoding -> InflaterInputStream(rawInput)
        else -> rawInput
    }
    return input.use { stream ->
        if (maxBytes == null) {
            stream.readBytes()
        } else {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var remaining = maxBytes
            while (remaining > 0) {
                val read = stream.read(buffer, 0, minOf(buffer.size, remaining))
                if (read < 0) break
                output.write(buffer, 0, read)
                remaining -= read
            }
            output.toByteArray()
        }
    }
}

/**
 * Charset do cabeçalho; sem ele, o declarado no começo do HTML
 * (<meta charset>); sem nenhum, UTF-8. Portal antigo em ISO-8859-1 sem
 * charset no cabeçalho virava texto quebrado e podia derrubar a
 * extração/casamento de título.
 */
private fun responseCharset(contentType: String?, bytes: ByteArray): Charset {
    val fromHeader = contentType
        ?.substringAfter("charset=", "")
        ?.substringBefore(';')
        ?.trim()
        ?.trim('"', '\'')
        ?.takeIf { it.isNotEmpty() }
    charsetOrNull(fromHeader)?.let { return it }
    val head = String(
        bytes.copyOf(minOf(bytes.size, 4096)),
        Charsets.ISO_8859_1
    )
    val fromMeta = Regex(
        """(?i)<meta[^>]+charset\s*=\s*["']?\s*([a-zA-Z0-9._-]+)"""
    ).find(head)?.groupValues?.getOrNull(1)
    charsetOrNull(fromMeta)?.let { return it }
    // Feed XML declara o charset no prólogo: <?xml ... encoding="..."?>
    val fromXmlProlog = Regex(
        """(?i)^\s*<\?xml[^>]*encoding\s*=\s*["']([a-zA-Z0-9._-]+)["']"""
    ).find(head)?.groupValues?.getOrNull(1)
    return charsetOrNull(fromXmlProlog) ?: Charsets.UTF_8
}

private fun charsetOrNull(name: String?): Charset? =
    name?.takeIf { it.isNotBlank() }
        ?.let { runCatching { Charset.forName(it) }.getOrNull() }

/**
 * URL canônica para deduplicar a mesma matéria vinda da homepage, do RSS
 * complementar e do cache: https, host minúsculo sem "www.", sem porta
 * padrão, sem fragmento/barra final e sem parâmetros de rastreio.
 */
internal fun canonicalUrl(raw: String): String {
    return runCatching {
        val clean = encodeIllegalUrlChars(decodeEntities(raw.trim()))
        val uri = URI(clean)
        val host = uri.host?.lowercase()?.removePrefix("www.")
            ?: return@runCatching raw.trim()
        val query = uri.rawQuery
            ?.split("&")
            ?.filter { part ->
                val key = part.substringBefore("=").lowercase()
                !key.startsWith("utm_") && key !in setOf(
                    "fbclid", "gclid", "output", "ref", "ocid", "outputtype"
                )
            }
            ?.sorted()
            ?.joinToString("&")
            ?.takeIf { it.isNotEmpty() }
        val port = uri.port.takeIf { it != -1 && it != 80 && it != 443 }
        val authority = if (port == null) host else "$host:$port"
        // Caminho/query crus: remontar com URI(...) decodificava %2F e
        // outros escapes do slug e o link guardado deixava de ser o da
        // matéria (404/bloqueio ao abrir no leitor).
        val path = uri.rawPath.orEmpty().trimEnd('/').ifBlank { "/" }
        "https://$authority$path" + (query?.let { "?$it" } ?: "")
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
private val SAO_PAULO_TIME_ZONE: TimeZone = TimeZone.getTimeZone("America/Sao_Paulo")

private fun normalizeForTimeParsing(raw: String): String {
    val withoutAccents = Normalizer.normalize(raw, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
    return withoutAccents
        .lowercase(Locale.ROOT)
        .replace(Regex("\\s+"), " ")
        .trim()
}

/**
 * Data/hora associada ao card da homepage.
 *
 * Além do formato estrito de [parseReliablePublishedAtMillis], aceita:
 * - texto relativo inequívoco do próprio card ("há 35 minutos");
 * - data completa com hora sem offset em portal brasileiro conhecido,
 *   interpretada em America/Sao_Paulo;
 * - "hoje/ontem às 12h30" e, quando [allowBareTime], "12h30" isolado no
 *   card de portal brasileiro conhecido (ocorrência mais recente).
 *
 * Continua rejeitando data só da URL, meia-noite inventada, atualização/
 * modificação, coleta/cache e qualquer valor sem associação clara ao card.
 */
internal fun parseCardPublishedAtMillis(
    raw: String?,
    assumeSaoPauloTimeZone: Boolean,
    nowMillis: Long = System.currentTimeMillis(),
    allowBareTime: Boolean = false
): Long? {
    if (raw.isNullOrBlank()) return null
    parseReliablePublishedAtMillis(raw, nowMillis)?.let { return it }

    val value = decodeEntities(raw).trim()
    // Epoch decimal em segundos (ex.: data-timestamp="173... .123").
    if (Regex("""\d{10}\.\d{1,6}""").matches(value)) {
        val millis = (value.toDoubleOrNull()?.times(1_000.0))?.toLong()
        if (millis != null && isPlausiblePublishedAt(millis, nowMillis)) return millis
    }

    parseVisibleCardPublishedAtMillis(
        segments = listOf(value),
        assumeSaoPauloTimeZone = assumeSaoPauloTimeZone,
        nowMillis = nowMillis,
        allowBareTime = allowBareTime,
        extractFullDates = false
    )?.let { return it }

    if (!assumeSaoPauloTimeZone) return null

    var normalized = normalizeForTimeParsing(value)
        .removePrefix("publicado em ")
        .removePrefix("publicada em ")
        .removePrefix("postado em ")
        .removePrefix("postada em ")
        .replace(Regex("""\b(\d{1,2})h(\d{2})\b"""), "$1:$2")
        .replace(Regex("""\b(\d{1,2})h\b"""), "$1:00")
        .replace(" as ", " ")
        .replace(",", " ")
        .replace(" - ", " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    // Frações com mais de 3 dígitos viram milissegundos.
    normalized = Regex("""^(\d{4}-\d{2}-\d{2}[T ]\d{2}:\d{2}:\d{2})\.(\d+)$""")
        .replace(normalized) { match ->
            val fraction = match.groupValues[2].take(3).padEnd(3, '0')
            "${match.groupValues[1]}.$fraction"
        }

    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSS",
        "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd'T'HH:mm",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd HH:mm",
        "dd/MM/yyyy HH:mm:ss",
        "dd/MM/yyyy HH:mm",
        "dd/MM/yy HH:mm",
        "dd-MM-yyyy HH:mm:ss",
        "dd-MM-yyyy HH:mm",
        "dd 'de' MMMM 'de' yyyy HH:mm:ss",
        "dd 'de' MMMM 'de' yyyy HH:mm",
        "dd 'de' MMM 'de' yyyy HH:mm"
    )
    for (pattern in patterns) {
        val formatter = SimpleDateFormat(pattern, Locale("pt", "BR")).apply {
            isLenient = false
            timeZone = SAO_PAULO_TIME_ZONE
        }
        val position = ParsePosition(0)
        val parsed = runCatching { formatter.parse(normalized, position) }.getOrNull()
        if (parsed != null && position.index == normalized.length) {
            return parsed.time.takeIf { isPlausiblePublishedAt(it, nowMillis) }
        }
    }
    return null
}

/**
 * Horário visível em segmentos curtos do próprio card. Segmentos longos
 * (título/resumo) e frases de atualização são ignorados para não importar
 * um "há X horas" que faz parte do assunto da notícia.
 */
internal fun parseVisibleCardPublishedAtMillis(
    segments: List<String>,
    assumeSaoPauloTimeZone: Boolean,
    nowMillis: Long = System.currentTimeMillis(),
    allowBareTime: Boolean = true,
    excludedText: String? = null,
    extractFullDates: Boolean = true
): Long? {
    val candidates = mutableListOf<Long>()
    val excluded = excludedText?.let { normalizeForTimeParsing(it) }.orEmpty()

    for (segment in segments) {
        val cleanSegment = decodeEntities(segment).replace(Regex("\\s+"), " ").trim()
        if (cleanSegment.isBlank() || cleanSegment.length > 90) continue
        val normalizedSegment = normalizeForTimeParsing(cleanSegment)
        if (excluded.isNotBlank() &&
            (normalizedSegment == excluded || normalizedSegment in excluded)
        ) {
            continue
        }
        if (listOf("atualizado", "atualizada", "modificado", "modificada")
                .any { it in normalizedSegment }
        ) {
            continue
        }

        // Um segmento pode ser "Política • há 2 horas": testa cada parte.
        val parts = normalizedSegment
            .split(Regex("""\s*[•|]\s*"""))
            .map { it.trim().trim('-', '–', '—', ' ') }
            .filter { it.isNotBlank() }
        for (part in parts) {
            visibleTimeCandidate(part, assumeSaoPauloTimeZone, nowMillis, allowBareTime)
                ?.let { candidates += it }
        }

        // Data completa dentro de segmento curto do card.
        if (!extractFullDates) continue
        val fullDatePatterns = listOf(
            Regex(
                """\b\d{4}-\d{2}-\d{2}[T ]\d{2}:\d{2}(?::\d{2})?(?:\.\d+)?(?:Z|[+-]\d{2}:?\d{2})?\b""",
                RegexOption.IGNORE_CASE
            ),
            Regex(
                """\b\d{1,2}/\d{1,2}/\d{2,4}(?:,| -| as)?\s*\d{1,2}(?::|h)\d{2}(?::\d{2})?\b"""
            ),
            Regex(
                """\b\d{1,2} de [a-z]{3,9} de \d{4}(?:,| -| as)?\s*\d{1,2}(?::|h)\d{2}(?::\d{2})?\b"""
            )
        )
        for (pattern in fullDatePatterns) {
            for (match in pattern.findAll(normalizedSegment)) {
                parseCardPublishedAtMillis(
                    raw = match.value,
                    assumeSaoPauloTimeZone = assumeSaoPauloTimeZone,
                    nowMillis = nowMillis,
                    allowBareTime = false
                )?.let { candidates += it }
            }
        }
    }

    val distinct = candidates.distinct().sorted()
    if (distinct.isEmpty()) return null
    // Relativo arredondado e hora exata podem diferir alguns minutos;
    // divergência maior indica associação ambígua e o horário é omitido.
    if (distinct.last() - distinct.first() > 90L * 60 * 1000) return null
    return distinct.first()
}

private fun visibleTimeCandidate(
    part: String,
    assumeSaoPauloTimeZone: Boolean,
    nowMillis: Long,
    allowBareTime: Boolean
): Long? {
    val value = part
        .removePrefix("publicado ")
        .removePrefix("publicada ")
        .removePrefix("postado ")
        .removePrefix("postada ")
        .removePrefix("em ")
        .trim()

    if (value == "agora" || value == "agora mesmo") return nowMillis

    val relativePatterns = listOf(
        Regex(
            """^(?:ha|faz)\s+(\d{1,3})\s*(min|minuto|minutos|h|hora|horas|dia|dias|semana|semanas|mes|meses|ano|anos)$"""
        ),
        Regex(
            """^(\d{1,3})\s*(min|minuto|minutos|h|hora|horas|dia|dias|semana|semanas|mes|meses|ano|anos)\s+atras$"""
        )
    )
    for (pattern in relativePatterns) {
        val match = pattern.matchEntire(value) ?: continue
        val amount = match.groupValues[1].toLongOrNull() ?: return null
        val unitMillis = when (match.groupValues[2]) {
            "min", "minuto", "minutos" -> 60_000L
            "h", "hora", "horas" -> 60L * 60 * 1000
            "dia", "dias" -> 24L * 60 * 60 * 1000
            "semana", "semanas" -> 7L * 24 * 60 * 60 * 1000
            "mes", "meses" -> 30L * 24 * 60 * 60 * 1000
            else -> 365L * 24 * 60 * 60 * 1000
        }
        val maxAmount = when (match.groupValues[2]) {
            "min", "minuto", "minutos" -> 10_080L
            "h", "hora", "horas" -> 720L
            "dia", "dias" -> 90L
            "semana", "semanas" -> 52L
            "mes", "meses" -> 24L
            else -> 5L
        }
        if (amount !in 0..maxAmount) return null
        return (nowMillis - amount * unitMillis)
            .takeIf { isPlausiblePublishedAt(it, nowMillis) }
    }

    if (!assumeSaoPauloTimeZone) return null

    val dayTime = Regex("""^(hoje|ontem)(?:,| as| -)?\s*(\d{1,2})(?::|h)(\d{2})$""")
        .matchEntire(value)
    if (dayTime != null) {
        val hour = dayTime.groupValues[2].toIntOrNull() ?: return null
        val minute = dayTime.groupValues[3].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        val calendar = Calendar.getInstance(SAO_PAULO_TIME_ZONE).apply {
            timeInMillis = nowMillis
            if (dayTime.groupValues[1] == "ontem") add(Calendar.DAY_OF_YEAR, -1)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return calendar.timeInMillis.takeIf { isPlausiblePublishedAt(it, nowMillis) }
    }

    if (!allowBareTime) return null
    val bareTime = Regex("""^(\d{1,2})(?::|h)(\d{2})(?:min)?$""").matchEntire(value)
        ?: return null
    val hour = bareTime.groupValues[1].toIntOrNull() ?: return null
    val minute = bareTime.groupValues[2].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    val calendar = Calendar.getInstance(SAO_PAULO_TIME_ZONE).apply {
        timeInMillis = nowMillis
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        // Hora isolada no card é a ocorrência mais recente desse horário.
        if (timeInMillis > nowMillis + MAX_FUTURE_PUBLISHED_SKEW_MILLIS) {
            add(Calendar.DAY_OF_YEAR, -1)
        }
    }
    return calendar.timeInMillis.takeIf { isPlausiblePublishedAt(it, nowMillis) }
}

/** Portais brasileiros conhecidos para metadados da matéria aberta. */
internal fun assumeSaoPauloTimeZoneFor(item: NewsItem): Boolean {
    val knownSources = setOf(
        "G1", "UOL Notícias", "CNN Brasil", "Agência Brasil",
        "ge — Globo Esporte", "Tecnoblog", "Canaltech", "TecMundo",
        "IGN Brasil", "GameVicio", "Voxel", "Folha de S.Paulo", "Poder360",
        "Metrópoles", "Exame", "ESPN Brasil", "Olhar Digital", "Adrenaline",
        "Nintendo Blast"
    )
    if (item.sourceName in knownSources) return true
    val host = runCatching { URI(item.link).host?.lowercase() }.getOrNull().orEmpty()
    return listOf(
        "g1.globo.com", "ge.globo.com", "uol.com.br", "cnnbrasil.com.br",
        "agenciabrasil.ebc.com.br", "tecnoblog.net", "canaltech.com.br",
        "estadao.com.br", "tecmundo.com.br", "br.ign.com", "gamevicio.com",
        "folha.uol.com.br", "poder360.com.br", "metropoles.com", "exame.com",
        "espn.com.br", "olhardigital.com.br", "adrenaline.com.br",
        "nintendoblast.com.br"
    ).any { host == it || host.endsWith(".$it") }
}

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

/** Regras de caminho/host da fonte, compartilhadas por homepage e RSS direto. */
internal fun SourceConfig.isArticleUrl(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val host = uri.host?.lowercase() ?: return false
    if (hostSuffixes.none { host == it || host.endsWith(".$it") }) return false
    val path = uri.path?.lowercase() ?: return false
    if (path.isBlank() || path == "/") return false
    val prefixApplies = requiredPathPrefix != null &&
        (requiredPathPrefixHostSuffix == null ||
            host == requiredPathPrefixHostSuffix ||
            host.endsWith(".$requiredPathPrefixHostSuffix"))
    if (prefixApplies && !path.startsWith(requiredPathPrefix!!)) return false
    if (requiredPathContains != null && requiredPathContains !in path &&
        alsoAllowedPathFragments.none { it in path }
    ) return false
    if (excludedPathFragments.any { it in path }) return false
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
        (last.contains("-") && last.length > 10)
}

/**
 * Aceitação de link vindo de RSS direto do portal. O feed já é uma lista
 * curada de matérias do próprio site, então não se exige o formato de
 * slug da homepage (que descartava matérias de slug curto ou permalink
 * de um segmento só): basta host da fonte, caminho não excluído e um
 * segmento final com cara de matéria. Regras de prefixo/contém da fonte
 * continuam valendo.
 */
internal fun SourceConfig.isRssArticleUrl(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val host = uri.host?.lowercase() ?: return false
    if (hostSuffixes.none { host == it || host.endsWith(".$it") }) return false
    val path = uri.path?.lowercase() ?: return false
    if (path.isBlank() || path == "/") return false
    val prefixApplies = requiredPathPrefix != null &&
        (requiredPathPrefixHostSuffix == null ||
            host == requiredPathPrefixHostSuffix ||
            host.endsWith(".$requiredPathPrefixHostSuffix"))
    if (prefixApplies && !path.startsWith(requiredPathPrefix!!)) return false
    if (requiredPathContains != null && requiredPathContains !in path &&
        alsoAllowedPathFragments.none { it in path }
    ) return false
    if (excludedPathFragments.any { it in path }) return false
    if (listOf(
            "/login", "/assine", "/busca", "/search", "/tag/", "/tags/",
            "/autor/", "/feed", "/rss", "/podcast", "/newsletter", "/topics/"
        ).any { it in path }
    ) return false
    val segments = path.split("/").filter { it.isNotBlank() }
    if (segments.isEmpty()) return false
    val last = segments.last().substringBefore(".")
    return segments.size >= 2 || last.length >= 12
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
class HomepageAdapter(
    private val config: SourceConfig,
    /** Página varrida: homepage ou listagem complementar (últimas/editoria). */
    private val pageUrl: String = config.homepageUrl,
    private val origin: NewsOrigin = NewsOrigin.HOMEPAGE
) : NewsSourceAdapter {

    // Contadores desta varredura (uma instância por busca de página).
    private var linksRead = 0
    private var ignoredHeadlineLike = 0
    private val ignoredSamples = LinkedHashMap<String, String>()

    /**
     * Guarda amostra de link do próprio portal que parece manchete mas foi
     * barrado pelas regras de caminho, para a tela de saúde mostrar o que
     * a varredura está deixando passar.
     */
    private fun noteIgnored(url: String, innerHtml: String) {
        val uri = runCatching { URI(url) }.getOrNull() ?: return
        val host = uri.host?.lowercase() ?: return
        if (config.hostSuffixes.none { host == it || host.endsWith(".$it") }) return
        val text = stripHtml(innerHtml)
        if (text.length !in MIN_TITLE..MAX_TITLE) return
        ignoredHeadlineLike++
        if (ignoredSamples.size < MAX_IGNORED_SAMPLES) {
            val shown = host.removePrefix("www.") + (uri.path ?: "")
            ignoredSamples.putIfAbsent(shown.take(110), text.take(90))
        }
    }

    override suspend fun fetch(): List<NewsItem> {
        val html = httpGet(
            pageUrl,
            "text/html,application/xhtml+xml",
            maxBytes = MAX_PAGE_BYTES,
            connectTimeoutMillis = if (origin == NewsOrigin.HOMEPAGE) 10_000 else 6_000,
            readTimeoutMillis = if (origin == NewsOrigin.HOMEPAGE) 12_000 else 8_000
        )
        val items = mutableListOf<NewsItem>()
        items += extractFromAnchors(html)
        items += extractFromEmbeddedJson(html)
        val deduped = applyCardDomTimes(dedupe(items), html)
        if (origin == NewsOrigin.HOMEPAGE) {
            ScanDiagnostics.record(
                HomepageScanReport(
                    sourceName = config.name,
                    pageUrl = pageUrl,
                    linksRead = linksRead,
                    accepted = deduped.size,
                    ignoredHeadlineLike = ignoredHeadlineLike,
                    ignoredSamples = ignoredSamples.entries
                        .map { it.value to it.key },
                    atMillis = System.currentTimeMillis()
                )
            )
        }
        if (deduped.isEmpty()) {
            throw EmptySourceException("Nenhuma manchete reconhecida na página")
        }
        // Mesma foto em várias manchetes = módulo genérico/recomendado,
        // não a imagem de cada matéria. A posição final é sequencial na
        // ordem extraída da homepage (âncoras visíveis primeiro; JSON só
        // enriquece/complementa), preservando o destaque editorial sem
        // inventar recência para itens sem data confiável.
        return clearRepeatedCardImages(deduped)
            .take(MAX_ITEMS)
            .mapIndexed { index, item -> item.copy(position = index, origin = origin) }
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
                    imageUrl = normalizeImageUrl(existing.imageUrl, existing.link)
                        ?: normalizeImageUrl(item.imageUrl, item.link),
                    publishedAtMillis = verifiedDate,
                    publishedAtVerified = verifiedDate != null
                )
            }
        }
        return byLink.values.toList()
    }

    private fun isArticleUrl(url: String): Boolean = config.isArticleUrl(url)

    private fun resolve(href: String): String? {
        val clean = decodeEntities(href.trim())
        if (clean.isEmpty() || clean.startsWith("#") || clean.startsWith("javascript:")) return null
        return runCatching { URI(pageUrl).resolve(clean).toString() }.getOrNull()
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
            "publishDate", "publicationDate", "publishedDate",
            "publication_date", "publish_at", "publishedTime",
            "timeAgo", "publishedAgo", "dateText"
        )) {
            val raw = when (val value = node.opt(key)) {
                is String -> if (key in setOf("timeAgo", "publishedAgo")) {
                    val shorthand = Regex(
                        """^(\d{1,3})\s*(min|minuto|minutos|h|hora|horas|dia|dias)$""",
                        RegexOption.IGNORE_CASE
                    ).matchEntire(value.trim())
                    if (shorthand != null) {
                        "há ${shorthand.groupValues[1]} ${shorthand.groupValues[2]}"
                    } else {
                        value
                    }
                } else {
                    value
                }
                is Number -> {
                    val asDouble = value.toDouble()
                    if (asDouble % 1.0 == 0.0) asDouble.toLong().toString() else value.toString()
                }
                else -> null
            }
            parseCardPublishedAtMillis(
                raw = raw,
                assumeSaoPauloTimeZone = config.assumeSaoPauloTimeZone,
                allowBareTime = true
            )?.let { return it }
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
        return chooseBestImageUrl(candidates, pageUrl, targetWidth = 900)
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

        val items = mutableListOf<NewsItem>()
        var position = 0
        for (match in anchorRegex.findAll(html)) {
            val attrs = match.groupValues[1]
            val inner = match.groupValues[2]
            val href = hrefRegex.find(attrs)?.groupValues?.get(1) ?: continue
            val resolved = resolve(href) ?: continue
            linksRead++
            if (!isArticleUrl(resolved)) {
                noteIgnored(resolved, inner)
                continue
            }

            val imageMatches = imgRegex.findAll(inner).toList()
            val imgAttrs = imageMatches.firstOrNull()?.groupValues?.get(1).orEmpty()
            val pictureSourceAttrs = Regex(
                """<source\b([^>]*)>""", RegexOption.IGNORE_CASE
            ).findAll(inner).map { it.groupValues[1] }.toList()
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
            val imageUrl = extractImageUrl(imgAttrs, pictureSourceAttrs)?.takeUnless { candidate ->
                ambiguousCard ||
                    isPromotionalImageUrl(candidate) ||
                    imageAltLooksLikeOtherHeadline(imgAlt, title)
            }
            // Horário do banner/card: atributos e texto visível do próprio
            // link. Módulo com várias manchetes não tem associação segura.
            val publishedAt = if (headings.size <= 2) {
                publishedAtFromCardHtml(attrs, inner, title)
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
            if (items.size >= MAX_ITEMS * 3) break
        }
        return items
    }

    private data class CardTimeCandidate(val millis: Long, val exact: Boolean)

    /**
     * Evidência de horário dentro do HTML de um único card: atributos
     * estruturados primeiro; depois texto visível curto do próprio card.
     * Atributos de atualização/modificação são ignorados.
     */
    private fun publishedAtFromCardHtml(
        anchorAttrs: String,
        innerHtml: String,
        title: String
    ): Long? {
        val candidates = mutableListOf<CardTimeCandidate>()
        val html = "<a $anchorAttrs>$innerHtml</a>"
        val tagRegex = Regex(
            """<([a-z][a-z0-9:-]*)\b([^>]*)>""",
            RegexOption.IGNORE_CASE
        )
        val attrRegex = Regex(
            """([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))"""
        )
        val acceptedAttrs = setOf(
            "data-published-at", "data-published", "data-date-published",
            "data-publication-date", "data-publish-date", "data-published-date",
            "data-post-date", "data-pubdate", "data-date", "data-time",
            "data-timestamp"
        )

        for (tagMatch in tagRegex.findAll(html)) {
            val tag = tagMatch.groupValues[1].lowercase()
            val attrs = attrRegex.findAll(tagMatch.groupValues[2])
                .associate { match ->
                    match.groupValues[1].lowercase() to decodeEntities(
                        match.groupValues[2].ifBlank {
                            match.groupValues[3].ifBlank { match.groupValues[4] }
                        }
                    )
                }
            val itemprop = attrs["itemprop"].orEmpty().lowercase()
            val property = attrs["property"].orEmpty().lowercase()
            val name = attrs["name"].orEmpty().lowercase()

            for ((attrName, attrValue) in attrs) {
                if (listOf("modified", "updated", "update").any { it in attrName }) continue
                val isAccepted = attrName in acceptedAttrs ||
                    (attrName == "datetime" &&
                        (tag == "time" || "datepublished" in itemprop)) ||
                    (attrName == "content" &&
                        ("datepublished" in itemprop ||
                            property == "article:published_time" ||
                            name == "datepublished")) ||
                    (attrName == "title" && tag == "time")
                if (!isAccepted) continue
                parseCardPublishedAtMillis(
                    raw = attrValue,
                    assumeSaoPauloTimeZone = config.assumeSaoPauloTimeZone,
                    allowBareTime = true
                )?.let { candidates += CardTimeCandidate(it, exact = true) }
            }
        }

        val exactCandidates = candidates.filter { it.exact }.map { it.millis }.distinct()
        if (exactCandidates.isNotEmpty()) {
            return exactCandidates.singleOrNull()
                ?: exactCandidates.takeIf {
                    (it.maxOrNull() ?: 0L) - (it.minOrNull() ?: 0L) <= 2L * 60 * 1000
                }?.minOrNull()
        }

        val segments = innerHtml
            .replace(Regex("(?is)<script.*?</script>"), "\n")
            .replace(Regex("(?is)<style.*?</style>"), "\n")
            .replace(Regex("(?s)<[^>]+>"), "\n")
            .lines()
            .map { decodeEntities(it).replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotBlank() }
        return parseVisibleCardPublishedAtMillis(
            segments = segments,
            assumeSaoPauloTimeZone = config.assumeSaoPauloTimeZone,
            allowBareTime = true,
            excludedText = title
        )
    }

    /**
     * Muitos portais colocam o horário como irmão do link do título, dentro
     * do contêiner do card. Sobe poucos níveis a partir de cada âncora e só
     * usa o contêiner se ele tiver uma única URL de matéria e no máximo título/subtítulo — assim não importa horário de recomendadas/módulos.
     */
    private fun applyCardDomTimes(items: List<NewsItem>, html: String): List<NewsItem> {
        if (items.all { it.publishedAtVerified }) return items
        val candidatesByLink = mutableMapOf<String, MutableList<Long>>()
        runCatching {
            val doc = Jsoup.parse(html, pageUrl)
            for (anchor in doc.select("a[href]")) {
                val resolved = resolve(anchor.attr("href")) ?: continue
                if (!isArticleUrl(resolved)) continue
                val link = canonicalUrl(resolved)
                val contexts = listOf(anchor) + anchor.parents()
                    .filter { it.tagName() in setOf("article", "li", "div", "section") }
                    .take(7)
                for (context in contexts) {
                    if (!isSingleArticleCardContext(context, link)) continue
                    val title = cardContextTitle(context, anchor)
                    val publishedAt = publishedAtFromCardHtml(
                        anchorAttrs = "",
                        innerHtml = context.outerHtml(),
                        title = title
                    )
                    if (publishedAt != null) {
                        candidatesByLink.getOrPut(link) { mutableListOf() } += publishedAt
                        break
                    }
                }
            }
        }

        return items.map { item ->
            if (item.publishedAtVerified && item.publishedAtMillis != null) {
                item
            } else {
                val distinct = candidatesByLink[item.link].orEmpty().distinct().sorted()
                val publishedAt = when {
                    distinct.isEmpty() -> null
                    distinct.last() - distinct.first() <= 90L * 60 * 1000 -> distinct.first()
                    else -> null
                }
                item.copy(
                    publishedAtMillis = publishedAt,
                    publishedAtVerified = publishedAt != null
                )
            }
        }
    }

    private fun isSingleArticleCardContext(context: Element, expectedLink: String): Boolean {
        if (context.text().length > 1_600) return false
        val articleLinks = context.select("a[href]")
            .mapNotNull { resolve(it.attr("href")) }
            .filter { isArticleUrl(it) }
            .map { canonicalUrl(it) }
            .distinct()
        if (articleLinks != listOf(expectedLink)) return false
        val headings = context.select("h1, h2, h3, h4, h5")
            .map { it.text().replace(Regex("\\s+"), " ").trim() }
            .filter { it.length in MIN_TITLE..MAX_TITLE }
            .distinct()
        return headings.size <= 2
    }

    private fun cardContextTitle(context: Element, anchor: Element): String {
        val heading = context.selectFirst("h1, h2, h3, h4, h5")
            ?.text()
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            .orEmpty()
        if (heading.isNotBlank()) return heading
        return anchor.text().replace(Regex("\\s+"), " ").trim()
    }

    /**
     * Foto do card: srcset/data-srcset do <img> e do <picture><source>
     * primeiro (melhor candidata para a largura do card), depois atributos
     * preguiçosos (data-src etc.) e só então o src — que em site com lazy
     * load costuma ser placeholder transparente. Tudo normalizado/valido:
     * relativa, protocol-relative e http viram https utilizável; logo,
     * avatar, placeholder e miniatura são descartados.
     */
    private fun extractImageUrl(
        imgAttrs: String,
        pictureSourceAttrs: List<String> = emptyList()
    ): String? {
        val srcsets = (listOf(imgAttrs) + pictureSourceAttrs).flatMap { attrs ->
            listOf("data-srcset", "srcset").mapNotNull { attr ->
                htmlAttrValue(attrs, attr)
            }
        }
        if (srcsets.isNotEmpty()) {
            bestImageFromSrcset(
                srcsets.joinToString(", "),
                pageUrl,
                targetWidth = 900
            )?.let { return it }
        }
        for (attr in listOf(
            "data-src", "data-lazy-src", "data-original", "data-image",
            "data-img", "data-url", "data-thumb", "data-thumbnail", "src"
        )) {
            normalizeImageUrl(htmlAttrValue(imgAttrs, attr), pageUrl)
                ?.let { return it }
        }
        return null
    }

    private fun htmlAttrValue(attrs: String, name: String): String? {
        val match = Regex(
            """(?:^|\s)${Regex.escape(name)}\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""",
            RegexOption.IGNORE_CASE
        ).find(attrs) ?: return null
        return match.groupValues.drop(1).firstOrNull { it.isNotBlank() }
            ?.let { decodeEntities(it) }
    }

    companion object {
        private const val MIN_TITLE = 18
        private const val MAX_TITLE = 220
        private const val MAX_ITEMS = 80
        private const val MAX_IGNORED_SAMPLES = 12
        private const val MAX_PAGE_BYTES = 5 * 1024 * 1024
        private val NAV_WORDS = listOf("assine", "entrar", "menu", "veja mais", "leia mais")
    }
}

/**
 * RSS público da fonte (inclui Google News RSS). Entra como complemento
 * de quantidade depois da homepage quando ela rende poucos itens, ou como
 * fallback quando a homepage falha/vem vazia. Mostra título/resumo do feed
 * e link original; não substitui os destaques da página inicial.
 */
class RssFallbackAdapter(
    private val config: SourceConfig,
    private val origin: NewsOrigin = NewsOrigin.FALLBACK,
    /** Feed buscado: RSS geral, de editoria ou página seguinte do feed. */
    private val feedUrl: String? = config.fallbackRssUrl
) : NewsSourceAdapter {

    override suspend fun fetch(): List<NewsItem> {
        val url = feedUrl
            ?: throw EmptySourceException("Fonte sem alternativa de atualização")
        val xml = httpGet(
            url,
            "application/rss+xml,application/xml,text/xml",
            maxBytes = MAX_FEED_BYTES,
            connectTimeoutMillis = if (origin == NewsOrigin.FALLBACK) 10_000 else 6_000,
            readTimeoutMillis = if (origin == NewsOrigin.FALLBACK) 12_000 else 8_000
        )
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
        val imageCandidates = mutableListOf<Pair<String?, Int?>>()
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
                            title = ""; link = ""; description = ""; pubDate = ""; imageCandidates.clear()
                        }
                        "media:thumbnail", "media:content", "enclosure",
                        "media:group" -> {
                            if (inItem) {
                                val type = parser.getAttributeValue(null, "type")
                                    .orEmpty().lowercase()
                                val medium = parser.getAttributeValue(null, "medium")
                                    .orEmpty().lowercase()
                                val url = parser.getAttributeValue(null, "url")
                                val looksImage = type.startsWith("image") ||
                                    medium == "image" || currentTag == "media:thumbnail" ||
                                    url?.substringBefore('?')?.lowercase()?.let { path ->
                                        listOf(".jpg", ".jpeg", ".png", ".webp", ".avif", ".gif")
                                            .any { path.endsWith(it) }
                                    } == true
                                if (looksImage && !url.isNullOrBlank()) {
                                    imageCandidates += url to
                                        parser.getAttributeValue(null, "width")
                                            ?.toIntOrNull()
                                }
                            }
                        }
                        "itunes:image", "image" -> {
                            if (inItem) {
                                parser.getAttributeValue(null, "href")
                                    ?.let { imageCandidates += it to null }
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
                            "description", "summary", "content:encoded", "content" ->
                                description += text
                            "pubdate", "published", "dc:date" -> pubDate += text
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name?.lowercase()
                    if ((tag == "item" || tag == "entry") && inItem) {
                        val isGoogleNewsFeed = feedUrl
                            ?.contains("news.google.com", ignoreCase = true) == true
                        val plainTitle = stripHtml(title)
                        val sourceSuffix = " - ${config.name.substringBefore(" —")}"
                        // Google News sempre acrescenta " - Veículo" ao título
                        // (às vezes com outra grafia do nome). Sem remover,
                        // a mesma matéria da homepage não casava por título
                        // e aparecia duplicada, com o sufixo à mostra.
                        val cleanTitle = when {
                            isGoogleNewsFeed ->
                                plainTitle.substringBeforeLast(" - ", plainTitle)
                            plainTitle.endsWith(sourceSuffix, ignoreCase = true) ->
                                plainTitle.dropLast(sourceSuffix.length)
                            else -> plainTitle
                        }.trim()
                        val rawLink = decodeEntities(link.trim())
                        val resolvedLink = runCatching {
                            URI(config.homepageUrl).resolve(rawLink).toString()
                        }.getOrDefault(rawLink)
                        val cleanLink = canonicalUrl(resolvedLink)
                        // RSS direto do portal segue as mesmas regras de
                        // caminho da homepage. Google News RSS traz link de
                        // redirecionamento do próprio Google, então não dá
                        // para aplicar host/caminho do portal nesse caso.
                        val linkOk = cleanLink.startsWith("http") &&
                            (isGoogleNewsFeed || config.isRssArticleUrl(cleanLink))
                        if (cleanTitle.length >= 10 && linkOk) {
                            val publishedAt = parseCardPublishedAtMillis(
                                raw = pubDate,
                                assumeSaoPauloTimeZone = config.assumeSaoPauloTimeZone,
                                allowBareTime = false
                            )
                            // media:*/enclosure primeiro; se o feed só
                            // traz a foto dentro do HTML da descrição,
                            // usa a primeira imagem válida dela. Tudo
                            // normalizado (relativa/http/miniatura).
                            val descriptionImages = Regex(
                                """<img\b[^>]*(?:data-src|src)\s*=\s*["']([^"']+)["']""",
                                RegexOption.IGNORE_CASE
                            ).findAll(decodeEntities(description))
                                .map { it.groupValues[1] to null }
                                .take(3)
                                .toList()
                            val imageUrl = chooseBestImageUrl(
                                imageCandidates + descriptionImages,
                                cleanLink,
                                targetWidth = 900
)
                            items += NewsItem(
                                title = cleanTitle,
                                link = cleanLink,
                                sourceName = config.name,
                                category = inferCategory(cleanLink, config.defaultCategory),
                                summary = stripHtml(description).take(280),
                                imageUrl = imageUrl,
                                publishedAtMillis = publishedAt,
                                publishedAtVerified = publishedAt != null,
                                position = position++,
                                origin = origin
                            )
                        }
                        inItem = false
                    }
                    currentTag = null
                }
            }
            event = parser.next()
        }
        return clearRepeatedCardImages(items).take(MAX_RSS_ITEMS)
    }

    private companion object {
        const val MAX_RSS_ITEMS = 80
        const val MAX_FEED_BYTES = 3 * 1024 * 1024
    }
}

/**
 * Busca só os metadados de publicação da própria matéria, lendo o começo
 * do HTML. Usado de forma limitada pelo repositório para os destaques do
 * banner/card que a homepage não datou; não baixa o artigo inteiro nem
 * tenta contornar bloqueio/paywall.
 */
internal fun fetchArticlePublishedAtMillis(
    item: NewsItem,
    assumeSaoPauloTimeZone: Boolean
): Long? {
    val html = httpGet(
        url = item.link,
        accept = "text/html,application/xhtml+xml",
        maxBytes = 512 * 1024,
        connectTimeoutMillis = 3_500,
        readTimeoutMillis = 4_500
    )

    val metaCandidates = mutableListOf<Long>()
    val metaRegex = Regex("""<meta\b([^>]*)>""", RegexOption.IGNORE_CASE)
    val attrRegex = Regex(
        """([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))"""
    )
    for (match in metaRegex.findAll(html)) {
        val attrs = attrRegex.findAll(match.groupValues[1])
            .associate { attr ->
                attr.groupValues[1].lowercase() to decodeEntities(
                    attr.groupValues[2].ifBlank {
                        attr.groupValues[3].ifBlank { attr.groupValues[4] }
                    }
                )
            }
        val key = listOf(attrs["property"], attrs["name"], attrs["itemprop"])
            .firstOrNull { !it.isNullOrBlank() }
            ?.lowercase()
        if (key !in setOf("article:published_time", "datepublished", "date_published")) {
            continue
        }
        parseCardPublishedAtMillis(
            raw = attrs["content"],
            assumeSaoPauloTimeZone = assumeSaoPauloTimeZone,
            allowBareTime = false
        )?.let { metaCandidates += it }
    }
    val distinctMeta = metaCandidates.distinct()
    if (distinctMeta.size == 1) return distinctMeta.single()
    if (distinctMeta.size > 1 &&
        (distinctMeta.maxOrNull() ?: 0L) - (distinctMeta.minOrNull() ?: 0L) <= 2L * 60 * 1000
    ) {
        return distinctMeta.minOrNull()
    }

    val timeRegex = Regex(
        """<time\b[^>]*itemprop\s*=\s*["']datePublished["'][^>]*datetime\s*=\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    val timeCandidates = timeRegex.findAll(html)
        .mapNotNull {
            parseCardPublishedAtMillis(
                raw = it.groupValues[1],
                assumeSaoPauloTimeZone = assumeSaoPauloTimeZone,
                allowBareTime = false
            )
        }
        .distinct()
        .toList()
    if (timeCandidates.size == 1) return timeCandidates.single()

    // JSON-LD: só importa datePublished de objeto que casa com URL/título
    // da matéria; objeto único de artigo também é aceito.
    val jsonCandidates = mutableListOf<Pair<Int, Long>>()
    val scriptRegex = Regex(
        """<script[^>]*type\s*=\s*["']application/ld\+json["'][^>]*>(.*?)</script>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    for (match in scriptRegex.findAll(html)) {
        val jsonText = match.groupValues[1].trim()
        if (jsonText.isEmpty()) continue
        runCatching {
            val root: Any = if (jsonText.startsWith("[")) {
                JSONArray(jsonText)
            } else {
                JSONObject(jsonText)
            }
            collectArticleDateCandidates(
                node = root,
                item = item,
                assumeSaoPauloTimeZone = assumeSaoPauloTimeZone,
                out = jsonCandidates
            )
        }
    }
    val matching = jsonCandidates.filter { it.first > 0 }
    val pool = when {
        matching.isNotEmpty() -> matching
        jsonCandidates.size == 1 -> jsonCandidates
        else -> emptyList()
    }
    return pool.maxByOrNull { it.first }?.second
}

private fun collectArticleDateCandidates(
    node: Any?,
    item: NewsItem,
    assumeSaoPauloTimeZone: Boolean,
    out: MutableList<Pair<Int, Long>>
) {
    when (node) {
        is JSONObject -> {
            val rawDate = node.optString("datePublished")
            if (rawDate.isNotBlank()) {
                val publishedAt = parseCardPublishedAtMillis(
                    raw = rawDate,
                    assumeSaoPauloTimeZone = assumeSaoPauloTimeZone,
                    allowBareTime = false
                )
                if (publishedAt != null) {
                    out += articleDateMatchScore(node, item) to publishedAt
                }
            }
            val keys = node.keys()
            while (keys.hasNext()) {
                collectArticleDateCandidates(
                    node.opt(keys.next()),
                    item,
                    assumeSaoPauloTimeZone,
                    out
                )
            }
        }
        is JSONArray -> {
            for (i in 0 until node.length()) {
                collectArticleDateCandidates(
                    node.opt(i),
                    item,
                    assumeSaoPauloTimeZone,
                    out
                )
            }
        }
    }
}

private fun articleDateMatchScore(node: JSONObject, item: NewsItem): Int {
    val itemLink = canonicalUrl(item.link)
    val urls = mutableListOf<String>()
    for (key in listOf("url", "@id")) {
        node.optString(key).takeIf { it.startsWith("http") }?.let { urls += it }
    }
    when (val mainEntity = node.opt("mainEntityOfPage")) {
        is String -> if (mainEntity.startsWith("http")) urls += mainEntity
        is JSONObject -> {
            for (key in listOf("@id", "url")) {
                mainEntity.optString(key).takeIf { it.startsWith("http") }
                    ?.let { urls += it }
            }
        }
    }
    if (urls.any { canonicalUrl(it) == itemLink }) return 100

    val headline = node.optString("headline").ifBlank { node.optString("name") }
    val similarity = headlineTokenSimilarity(headline, item.title)
    return if (similarity >= 0.55) 60 + (similarity * 20).toInt() else 0
}

private fun headlineTokenSimilarity(a: String, b: String): Double {
    fun tokens(text: String): Set<String> = normalizeForTimeParsing(stripHtml(text))
        .split(Regex("[^a-z0-9]+"))
        .filter { it.length > 2 }
        .toSet()
    val left = tokens(a)
    val right = tokens(b)
    if (left.isEmpty() || right.isEmpty()) return 0.0
    return left.intersect(right).size.toDouble() / left.union(right).size.toDouble()
}
