package com.abelcrvg.noticiashoje.data

import android.content.Context
import androidx.compose.ui.text.font.FontFamily
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URI

// ---------------------------------------------------------------------------
// Configurações de leitura e aparência
// ---------------------------------------------------------------------------

enum class ThemeMode(val label: String) {
    SYSTEM("Sistema"),
    LIGHT("Claro"),
    DARK("Escuro")
}

/** Paletas de cor do app inteiro, nos modos claro e escuro. */
enum class ColorPalette(val label: String) {
    AZUL("Azul"),
    VERDE("Verde"),
    ROXO("Roxo")
}

enum class ReaderFont(val label: String, val family: FontFamily) {
    SANS("Padrão", FontFamily.SansSerif),
    SERIF("Serifada", FontFamily.Serif),
    MONO("Mono", FontFamily.Monospace),
    CURSIVE("Cursiva", FontFamily.Cursive)
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val colorPalette: ColorPalette = ColorPalette.AZUL,
    val readerFont: ReaderFont = ReaderFont.SANS,
    /** Escala do texto do leitor (1.0 = tamanho padrão). */
    val readerFontScale: Float = 1.0f,
    /** Esconde notícias já lidas da tela inicial (histórico continua). */
    val hideReadOnHome: Boolean = false,
    /** Notifica notícia nova que casa com palavra seguida. */
    val keywordAlertsEnabled: Boolean = false,
    /** Velocidade da leitura em voz alta (0,75x a 1,5x). */
    val speechRate: Float = 1.0f
)

class SettingsStore(context: Context) {
    private val prefs =
        context.applicationContext.getSharedPreferences("configuracoes", Context.MODE_PRIVATE)

    fun load(): AppSettings = AppSettings(
        themeMode = runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_THEME, ThemeMode.SYSTEM.name)!!)
        }.getOrDefault(ThemeMode.SYSTEM),
        colorPalette = runCatching {
            ColorPalette.valueOf(prefs.getString(KEY_PALETTE, ColorPalette.AZUL.name)!!)
        }.getOrDefault(ColorPalette.AZUL),
        readerFont = runCatching {
            ReaderFont.valueOf(prefs.getString(KEY_FONT, ReaderFont.SANS.name)!!)
        }.getOrDefault(ReaderFont.SANS),
        readerFontScale = prefs.getFloat(KEY_SCALE, 1.0f).coerceIn(MIN_SCALE, MAX_SCALE),
        hideReadOnHome = prefs.getBoolean(KEY_HIDE_READ, false),
        keywordAlertsEnabled = prefs.getBoolean(KEY_KEYWORD_ALERTS, false),
        speechRate = prefs.getFloat(KEY_SPEECH_RATE, 1.0f)
            .coerceIn(MIN_SPEECH_RATE, MAX_SPEECH_RATE)
    )

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_THEME, settings.themeMode.name)
            .putString(KEY_PALETTE, settings.colorPalette.name)
            .putString(KEY_FONT, settings.readerFont.name)
            .putFloat(KEY_SCALE, settings.readerFontScale.coerceIn(MIN_SCALE, MAX_SCALE))
            .putBoolean(KEY_HIDE_READ, settings.hideReadOnHome)
            .putBoolean(KEY_KEYWORD_ALERTS, settings.keywordAlertsEnabled)
            .putFloat(
                KEY_SPEECH_RATE,
                settings.speechRate.coerceIn(MIN_SPEECH_RATE, MAX_SPEECH_RATE)
            )
            .apply()
    }

    companion object {
        const val MIN_SCALE = 0.85f
        const val MAX_SCALE = 1.5f
        const val MIN_SPEECH_RATE = 0.75f
        const val MAX_SPEECH_RATE = 1.5f
        private const val KEY_THEME = "tema"
        private const val KEY_PALETTE = "paleta_cor"
        private const val KEY_FONT = "fonte_leitor"
        private const val KEY_SCALE = "tamanho_leitor"
        private const val KEY_HIDE_READ = "ocultar_lidas_inicio"
        private const val KEY_KEYWORD_ALERTS = "alertas_palavras_seguidas"
        private const val KEY_SPEECH_RATE = "velocidade_voz"
    }
}

// ---------------------------------------------------------------------------
// Saúde das fontes (último resultado conhecido de cada varredura)
// ---------------------------------------------------------------------------

enum class SourceHealthStatus {
    OK,
    FALLBACK,
    FAILED,
    NOT_UPDATED
}

data class SourceHealth(
    val sourceName: String,
    val status: SourceHealthStatus = SourceHealthStatus.NOT_UPDATED,
    /** Itens trazidos pela última varredura; null se nunca varreu. */
    val fetchedItemCount: Int? = null,
    val lastAttemptAtMillis: Long? = null,
    val lastSuccessAtMillis: Long? = null,
    /** Mensagem já classificada em pt-BR, sem texto técnico cru. */
    val failureMessage: String? = null
)

/**
 * Persiste o último estado conhecido de cada fonte para a tela de saúde
 * continuar útil ao reabrir o app. Só é gravado ao fim de uma varredura
 * real; abrir a tela ou usar o cache não inventa horário nem estado.
 */
class SourceHealthStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("saude_fontes", Context.MODE_PRIVATE)

    fun load(): List<SourceHealth> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { i ->
                val obj = array.getJSONObject(i)
                SourceHealth(
                    sourceName = obj.optString("fonte"),
                    status = runCatching {
                        SourceHealthStatus.valueOf(obj.optString("estado"))
                    }.getOrDefault(SourceHealthStatus.NOT_UPDATED),
                    fetchedItemCount = obj.optInt("itens", -1)
                        .takeIf { it >= 0 },
                    lastAttemptAtMillis = obj.optLong("tentativa", 0L)
                        .takeIf { it > 0 },
                    lastSuccessAtMillis = obj.optLong("sucesso", 0L)
                        .takeIf { it > 0 },
                    failureMessage = obj.optString("erro")
                        .takeIf { it.isNotBlank() }
                )
            }.filter { it.sourceName.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    /** Mescla os resultados de uma varredura concluída com o histórico. */
    fun record(outcomes: List<SourceOutcome>) {
        if (outcomes.isEmpty()) return
        val byName = load().associateBy { it.sourceName }.toMutableMap()
        val now = System.currentTimeMillis()
        outcomes.forEach { outcome ->
            val previous = byName[outcome.sourceName]
            val attemptAt = outcome.fetchedAtMillis.takeIf { it > 0 } ?: now
            val succeeded = outcome.failure == null
            byName[outcome.sourceName] = SourceHealth(
                sourceName = outcome.sourceName,
                status = when {
                    !succeeded -> SourceHealthStatus.FAILED
                    outcome.usedFallback -> SourceHealthStatus.FALLBACK
                    else -> SourceHealthStatus.OK
                },
                fetchedItemCount = outcome.items.size,
                lastAttemptAtMillis = attemptAt,
                lastSuccessAtMillis = if (succeeded) {
                    attemptAt
                } else {
                    previous?.lastSuccessAtMillis
                },
                failureMessage = outcome.failure?.message
            )
        }
        val array = JSONArray()
        byName.values.forEach { health ->
            array.put(
                JSONObject()
                    .put("fonte", health.sourceName)
                    .put("estado", health.status.name)
                    .put("itens", health.fetchedItemCount ?: -1)
                    .put("tentativa", health.lastAttemptAtMillis ?: 0L)
                    .put("sucesso", health.lastSuccessAtMillis ?: 0L)
                    .put("erro", health.failureMessage.orEmpty())
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val KEY = "ultimo_estado"
    }
}

// ---------------------------------------------------------------------------
// Fontes personalizadas (site qualquer adicionado pelo usuário)
// ---------------------------------------------------------------------------

data class CustomSource(
    val name: String,
    val homepageUrl: String,
    val enabled: Boolean = true
) {
    /** Adaptador genérico de homepage para o site adicionado. */
    fun toSourceConfig(): SourceConfig {
        val host = runCatching { URI(homepageUrl).host?.lowercase() }.getOrNull()
            .orEmpty()
            .removePrefix("www.")
        // Complementos genéricos de quantidade a partir da raiz do site:
        // caminhos comuns de feed/últimas notícias. Se não existirem, a
        // falha é isolada e a fonte continua só com a homepage.
        val root = if (host.isBlank()) "" else "https://$host"
        return SourceConfig(
            name = name,
            homepageUrl = homepageUrl,
            hostSuffixes = listOf(host).filter { it.isNotBlank() },
            defaultCategory = Category.GERAL,
            excludedPathFragments = listOf(
                "/blog/", "/colunas/", "/coluna/", "/opiniao/", "/videos/",
                "/podcasts/", "/tag/", "/autor/"
            ),
            supplements = if (root.isBlank()) {
                emptyList()
            } else {
                listOf(
                    SupplementSource(
                        "$root/feed/", SupplementKind.RSS, "Feed do site"
                    ),
                    SupplementSource(
                        "$root/ultimas-noticias/",
                        SupplementKind.LISTING, "Últimas notícias do site"
                    ),
                    SupplementSource(
                        "$root/rss", SupplementKind.RSS, "RSS do site"
                    )
                ).filter { it.url != homepageUrl }
            }
        )
    }
}

/**
 * Valida e normaliza o endereço digitado. Aceita com ou sem esquema
 * ("exemplo.com", "www.exemplo.com/noticias") e devolve a URL https
 * final, ou null se não parecer um site válido.
 */
fun normalizeHomepageUrl(raw: String): String? {
    var value = raw.trim()
    if (value.isEmpty() || value.contains(' ')) return null
    if (!value.contains("://")) value = "https://$value"
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    if (uri.scheme?.lowercase() !in listOf("http", "https")) return null
    val host = uri.host?.lowercase() ?: return null
    if (!host.contains('.') || host.startsWith(".") || host.endsWith(".")) return null
    val path = uri.path?.takeIf { it.isNotBlank() } ?: "/"
    return "https://$host$path"
}

/** Nome sugerido a partir do domínio, quando o usuário não digita um nome. */
fun suggestedSourceName(homepageUrl: String): String {
    val host = runCatching { URI(homepageUrl).host?.lowercase() }.getOrNull()
        .orEmpty()
        .removePrefix("www.")
    val base = host.substringBefore('.')
    return base.replaceFirstChar { it.uppercase() }.ifBlank { host }
}

class CustomSourcesStore(context: Context) {
    private val prefs =
        context.applicationContext.getSharedPreferences("fontes_personalizadas", Context.MODE_PRIVATE)

    fun load(): List<CustomSource> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { i ->
                val obj = array.getJSONObject(i)
                CustomSource(
                    name = obj.optString("name"),
                    homepageUrl = obj.optString("url"),
                    enabled = obj.optBoolean("enabled", true)
                )
            }.filter { it.name.isNotBlank() && it.homepageUrl.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    fun save(sources: List<CustomSource>) {
        val array = JSONArray()
        for (source in sources) {
            array.put(
                JSONObject()
                    .put("name", source.name)
                    .put("url", source.homepageUrl)
                    .put("enabled", source.enabled)
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val KEY = "fontes"
    }
}

// ---------------------------------------------------------------------------
// Listas persistentes de notícias (ler mais tarde / lidas)
// ---------------------------------------------------------------------------

internal fun NewsItem.toJson(): JSONObject = JSONObject()
    .put("title", title)
    .put("link", link)
    .put("source", sourceName)
    .put("category", category.name)
    .put("summary", summary)
    .put("image", imageUrl ?: "")
    .put("publishedAt", publishedAtMillis?.takeIf { publishedAtVerified } ?: 0L)
    .put("publishedAtVerified", publishedAtVerified && publishedAtMillis != null)
    .put("position", position)
    .put("origin", origin.name)
    .put("fromFallback", fromFallback)
    .put("firstSeenAt", firstSeenAtMillis)

internal fun newsItemFromJson(obj: JSONObject): NewsItem? {
    val link = obj.optString("link")
    if (link.isBlank()) return null
    return NewsItem(
        title = obj.optString("title"),
        link = link,
        sourceName = obj.optString("source"),
        category = runCatching { Category.valueOf(obj.optString("category")) }
            .getOrDefault(Category.GERAL),
        summary = obj.optString("summary"),
        imageUrl = normalizeImageUrl(obj.optString("image"), link),
        // Cache/listas de versões antigas não têm provenance: a data
        // salva podia vir da URL, de dateModified ou de associação
        // errada, então é descartada em vez de exibida.
        publishedAtMillis = obj.optLong("publishedAt", 0L)
            .takeIf { it > 0 && obj.optBoolean("publishedAtVerified", false) },
        publishedAtVerified = obj.optBoolean("publishedAtVerified", false) &&
            obj.optLong("publishedAt", 0L) > 0,
        position = obj.optInt("position", Int.MAX_VALUE),
        origin = runCatching { NewsOrigin.valueOf(obj.optString("origin")) }
            .getOrDefault(
                if (obj.optBoolean("fromFallback", false)) {
                    NewsOrigin.FALLBACK
                } else {
                    NewsOrigin.HOMEPAGE
                }
            ),
        firstSeenAtMillis = obj.optLong("firstSeenAt", 0L)
    )
}

/** Lista de notícias salva no aparelho, mais recentes primeiro. */
class StoredItems(context: Context, prefsName: String, private val maxItems: Int = 300) {
    private val prefs =
        context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun load(): List<NewsItem> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { i ->
                // Item corrompido isolado não derruba a lista inteira.
                runCatching {
                    array.optJSONObject(i)?.let(::newsItemFromJson)
                }.getOrNull()
            }.filterNotNull()
        }.getOrDefault(emptyList())
    }

    fun save(items: List<NewsItem>) {
        val array = JSONArray()
        for (item in items.distinctBy { it.link }.take(maxItems)) {
            array.put(item.toJson())
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val KEY = "itens"
    }
}

/** "Ler mais tarde" (substitui os favoritos da versão anterior). */
class SavedStore(context: Context) {
    private val store = StoredItems(context, "ler_mais_tarde")
    private val legacy = StoredItems(context, "favoritos")

    fun load(): List<NewsItem> {
        val current = store.load()
        if (current.isNotEmpty()) return current
        // Migra os favoritos antigos na primeira abertura.
        val old = legacy.load()
        if (old.isNotEmpty()) store.save(old)
        return old
    }

    fun save(items: List<NewsItem>) = store.save(items)
}

/** Notícias já lidas, para a aba "Lidas" e a coloração cinza na lista. */
class ReadStore(context: Context) {
    private val store = StoredItems(context, "lidas")
    fun load(): List<NewsItem> = store.load()
    fun save(items: List<NewsItem>) = store.save(items)
}

// ---------------------------------------------------------------------------
// Cache persistente do feed
// ---------------------------------------------------------------------------

data class CachedFeed(
    val items: List<NewsItem>,
    val fetchedAtMillis: Long,
    /** Assinatura das fontes ativas quando o cache foi gerado. */
    val sourcesSignature: String
)

/**
 * Cache do feed em arquivo próprio, com escrita atômica.
 *
 * Antes ele vivia como uma string gigante em SharedPreferences e era
 * gravado com apply(): além de disputar a abertura do app com o parse do
 * XML de preferências, fechar/matar o app logo após atualizar podia
 * perder a gravação assíncrona. O arquivo temporário é sincronizado e
 * renomeado por cima do anterior, então uma interrupção no meio da
 * escrita preserva o último feed válido. Cache antigo em
 * SharedPreferences continua sendo lido e migrado, sem apagar itens.
 */
class FeedCacheStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs =
        appContext.getSharedPreferences("cache_feed", Context.MODE_PRIVATE)
    private val cacheFile = File(appContext.filesDir, FILE_NAME)
    private val tempFile = File(appContext.filesDir, "$FILE_NAME.tmp")

    @Synchronized
    fun load(): CachedFeed? {
        val fromFile = runCatching {
            if (cacheFile.isFile) parse(cacheFile.readText()) else null
        }.getOrNull()
        if (fromFile != null) return fromFile

        // Migração: versões anteriores guardavam o feed em
        // SharedPreferences. Ele continua válido e é mostrado na
        // abertura; a cópia em arquivo só substitui o legado depois de
        // gravada com sucesso.
        val legacy = prefs.getString(KEY, null)?.let(::parse) ?: return null
        if (save(legacy.items, legacy.fetchedAtMillis, legacy.sourcesSignature)) {
            prefs.edit().remove(KEY).apply()
        }
        return legacy
    }

    private fun parse(raw: String): CachedFeed? = runCatching {
        val obj = JSONObject(raw)
        val array = obj.optJSONArray("items") ?: JSONArray()
        val items = List(array.length()) { i ->
            // Um item corrompido/sem título/link é descartado sozinho;
            // ele nunca invalida as demais notícias já carregadas.
            runCatching {
                array.optJSONObject(i)?.let(::newsItemFromJson)
            }.getOrNull()
        }.filterNotNull()
            .filter { it.title.isNotBlank() && it.link.isNotBlank() }
            .distinctBy { it.link }
            .take(MAX_ITEMS)
        CachedFeed(
            items = items,
            fetchedAtMillis = obj.optLong("fetchedAt", 0L),
            sourcesSignature = obj.optString("signature")
        )
    }.getOrNull()?.takeIf { it.items.isNotEmpty() }

    @Synchronized
    fun save(
        items: List<NewsItem>,
        fetchedAtMillis: Long,
        sourcesSignature: String
    ): Boolean {
        if (items.isEmpty()) return false
        val array = JSONArray()
        for (item in items.distinctBy { it.link }.take(MAX_ITEMS)) {
            array.put(item.toJson())
        }
        val raw = JSONObject()
            .put("schemaVersion", SCHEMA_VERSION)
            .put("items", array)
            .put("fetchedAt", fetchedAtMillis)
            .put("signature", sourcesSignature)
            .toString()
        return runCatching {
            FileOutputStream(tempFile).use { output ->
                output.write(raw.toByteArray(Charsets.UTF_8))
                output.flush()
                output.channel.force(true)
            }
            if (!tempFile.renameTo(cacheFile)) {
                // Alguns sistemas de arquivo não renomeiam por cima de
                // um destino existente.
                if (cacheFile.exists() && !cacheFile.delete()) {
                    error("Não foi possível substituir o cache do feed")
                }
                if (!tempFile.renameTo(cacheFile)) {
                    error("Não foi possível gravar o cache do feed")
                }
            }
            true
        }.getOrElse {
            runCatching { tempFile.delete() }
            // Último recurso síncrono: commit() confirma a escrita em
            // vez de depender do apply() assíncrono.
            prefs.edit().putString(KEY, raw).commit()
        }
    }

    companion object {
        /** Teto global do feed salvo (todas as fontes). */
        const val MAX_ITEMS = 1400
        /** Teto por fonte, para uma fonte não dominar o cache inteiro. */
        const val MAX_ITEMS_PER_SOURCE = 80
        /** Mínimo retido por fonte antes de preencher o restante do teto. */
        const val MIN_ITEMS_PER_SOURCE = 50
        // Schema antigo continua legível e visível ao abrir. Ele não
        // força recarregamento: notícia já carregada só atualiza por
        // pedido manual ou mudança de fontes.
        private const val SCHEMA_VERSION = 6
        private const val KEY = "feed"
        private const val FILE_NAME = "cache_feed.json"
    }
}

// ---------------------------------------------------------------------------
// Cache de traduções (por artigo)
// ---------------------------------------------------------------------------

class TranslationCacheStore(context: Context) {
    private val prefs =
        context.applicationContext.getSharedPreferences("cache_traducoes", Context.MODE_PRIVATE)

    fun load(link: String): ArticleContent? {
        val raw = prefs.getString(KEY, null) ?: return null
        return runCatching {
            val entry = JSONObject(raw).optJSONObject(link) ?: return null
            articleContentFromJson(entry.getJSONObject("content"))
        }.getOrNull()
    }

    fun save(link: String, content: ArticleContent) {
        runCatching {
            val root = prefs.getString(KEY, null)?.let { JSONObject(it) } ?: JSONObject()
            root.put(
                link,
                JSONObject()
                    .put("savedAt", System.currentTimeMillis())
                    .put("content", content.toJson())
            )
            // Mantém só as traduções mais recentes.
            val keys = root.keys().asSequence().toList()
            if (keys.size > MAX_ENTRIES) {
                keys.sortedBy { root.optJSONObject(it)?.optLong("savedAt", 0L) ?: 0L }
                    .take(keys.size - MAX_ENTRIES)
                    .forEach { root.remove(it) }
            }
            prefs.edit().putString(KEY, root.toString()).apply()
        }
    }

    private companion object {
        const val KEY = "traducoes"
        const val MAX_ENTRIES = 30
    }
}

internal fun ArticleContent.toJson(): JSONObject {
    val blocksJson = JSONArray()
    for (block in blocks) {
        blocksJson.put(
            when (block) {
                is ArticleBlock.Paragraph ->
                    JSONObject().put("type", "p").put("text", block.text)
                        .put("spans", inlineSpansToJson(block.spans))
                is ArticleBlock.Heading ->
                    JSONObject().put("type", "h").put("text", block.text)
                        .put("level", block.level)
                        .put("spans", inlineSpansToJson(block.spans))
                is ArticleBlock.Quote ->
                    JSONObject().put("type", "q").put("text", block.text)
                        .put("spans", inlineSpansToJson(block.spans))
                is ArticleBlock.ListBlock ->
                    JSONObject().put("type", "list").put("ordered", block.ordered)
                        .put("items", JSONArray(block.items))
                        .put(
                            "itemSpans",
                            JSONArray().apply {
                                block.items.indices.forEach { index ->
                                    put(
                                        inlineSpansToJson(
                                            block.itemSpans.getOrNull(index).orEmpty()
                                        )
                                    )
                                }
                            }
                        )
                is ArticleBlock.Image ->
                    JSONObject().put("type", "img").put("url", block.url)
                        .put("caption", block.caption ?: "")
            }
        )
    }
    return JSONObject()
        .put("title", title)
        .put("subtitle", subtitle ?: "")
        .put("source", sourceName)
        .put("author", author ?: "")
        .put("publishedAt", publishedAtMillis?.takeIf { publishedAtVerified } ?: 0L)
        .put("publishedAtVerified", publishedAtVerified && publishedAtMillis != null)
        .put("image", imageUrl ?: "")
        .put("imageCaption", imageCaption ?: "")
        .put("originalUrl", originalUrl)
        .put("note", note ?: "")
        .put("blocks", blocksJson)
}

private fun inlineSpansToJson(spans: List<InlineTextSpan>): JSONArray =
    JSONArray().apply {
        for (span in spans) {
            put(
                JSONObject()
                    .put("s", span.start)
                    .put("e", span.end)
                    .put("b", span.bold)
                    .put("i", span.italic)
                    .put("u", span.underline)
                    .put("st", span.strikethrough)
                    .apply {
                        span.colorArgb?.let { put("c", it) }
                        span.linkUrl?.takeIf { it.isNotBlank() }?.let { put("l", it) }
                        if (span.link) put("lk", true)
                    }
            )
        }
    }

private fun inlineSpansFromJson(array: JSONArray?, textLength: Int): List<InlineTextSpan> {
    if (array == null) return emptyList()
    return List(array.length()) { index -> array.optJSONObject(index) }
        .filterNotNull()
        .mapNotNull { obj ->
            val start = obj.optInt("s", -1).coerceIn(0, textLength)
            val end = obj.optInt("e", -1).coerceIn(0, textLength)
            if (start >= end) {
                null
            } else {
                InlineTextSpan(
                    start = start,
                    end = end,
                    bold = obj.optBoolean("b", false),
                    italic = obj.optBoolean("i", false),
                    underline = obj.optBoolean("u", false),
                    strikethrough = obj.optBoolean("st", false),
                    colorArgb = if (obj.has("c")) obj.optInt("c") else null,
                    linkUrl = obj.optString("l").takeIf { it.isNotBlank() },
                    link = obj.optBoolean("lk", false)
                ).takeIf { it.hasStyle }
            }
        }
}

internal fun articleContentFromJson(obj: JSONObject): ArticleContent {
    val blocksJson = obj.optJSONArray("blocks") ?: JSONArray()
    val blocks = List(blocksJson.length()) { i -> i }.mapNotNull { i ->
        val b = blocksJson.getJSONObject(i)
        when (b.optString("type")) {
            "h" -> {
                val text = b.optString("text")
                ArticleBlock.Heading(
                    text,
                    b.optInt("level", 2),
                    inlineSpansFromJson(b.optJSONArray("spans"), text.length)
                )
            }
            "q" -> {
                val text = b.optString("text")
                ArticleBlock.Quote(
                    text,
                    inlineSpansFromJson(b.optJSONArray("spans"), text.length)
                )
            }
            "list" -> {
                val itemsJson = b.optJSONArray("items") ?: JSONArray()
                val items = List(itemsJson.length()) { j -> itemsJson.optString(j) }
                val itemSpansJson = b.optJSONArray("itemSpans")
                ArticleBlock.ListBlock(
                    items = items,
                    ordered = b.optBoolean("ordered", false),
                    // Artigos antigos não têm itemSpans: abrem sem formatação.
                    itemSpans = items.mapIndexed { index, item ->
                        inlineSpansFromJson(
                            itemSpansJson?.optJSONArray(index),
                            item.length
                        )
                    }
                )
            }
            "img" -> normalizeImageUrl(
                b.optString("url"),
                obj.optString("originalUrl")
            )?.let { url ->
                ArticleBlock.Image(
                    url = url,
                    caption = b.optString("caption").takeIf { it.isNotBlank() }
                )
            }
            else -> {
                val text = b.optString("text")
                ArticleBlock.Paragraph(
                    text,
                    inlineSpansFromJson(b.optJSONArray("spans"), text.length)
                )
            }
        }
    }
    return ArticleContent(
        title = obj.optString("title"),
        subtitle = obj.optString("subtitle").takeIf { it.isNotBlank() },
        sourceName = obj.optString("source"),
        author = obj.optString("author").takeIf { it.isNotBlank() },
        publishedAtMillis = obj.optLong("publishedAt", 0L)
            .takeIf { it > 0 && obj.optBoolean("publishedAtVerified", false) },
        publishedAtVerified = obj.optBoolean("publishedAtVerified", false) &&
            obj.optLong("publishedAt", 0L) > 0,
        imageUrl = normalizeImageUrl(
            obj.optString("image"),
            obj.optString("originalUrl")
        ),
        imageCaption = obj.optString("imageCaption").takeIf { it.isNotBlank() },
        blocks = blocks,
        originalUrl = obj.optString("originalUrl"),
        note = obj.optString("note").takeIf { it.isNotBlank() }
    )
}

// ---------------------------------------------------------------------------
// Histórico de buscas recentes
// ---------------------------------------------------------------------------

/**
 * Buscas recentes da tela inicial, da mais nova para a mais antiga, sem
 * duplicar (comparação ignorando acentos e maiúsculas). Tocar numa
 * busca do histórico repete a busca; dá para limpar tudo.
 */
class SearchHistoryStore(context: Context) {
    private val prefs =
        context.applicationContext.getSharedPreferences("historico_buscas", Context.MODE_PRIVATE)

    fun load(): List<String> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { i -> array.optString(i) }
                .filter { it.isNotBlank() }
                .distinctBy { normalizeForMatch(it) }
                .take(MAX_ENTRIES)
        }.getOrDefault(emptyList())
    }

    /** Registra a busca no topo do histórico e devolve a lista nova. */
    fun add(query: String): List<String> {
        val clean = query.trim().replace(Regex("\\s+"), " ")
        if (clean.length < 2) return load()
        val updated = (listOf(clean) + load().filterNot {
            normalizeForMatch(it) == normalizeForMatch(clean)
        }).take(MAX_ENTRIES)
        save(updated)
        return updated
    }

    fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    private fun save(entries: List<String>) {
        val array = JSONArray()
        entries.forEach { array.put(it) }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    companion object {
        const val MAX_ENTRIES = 12
        private const val KEY = "buscas"
    }
}

// ---------------------------------------------------------------------------
// Palavras-chave seguidas
// ---------------------------------------------------------------------------

class KeywordStore(context: Context) {
    private val prefs =
        context.applicationContext.getSharedPreferences("palavras_seguidas", Context.MODE_PRIVATE)

    fun load(): List<String> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { i -> array.optString(i) }
                .filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    fun save(keywords: List<String>) {
        val array = JSONArray()
        keywords.distinctBy { it.lowercase() }.take(MAX_KEYWORDS)
            .forEach { array.put(it) }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    companion object {
        const val MAX_KEYWORDS = 30
        private const val KEY = "palavras"
    }
}

/**
 * URLs já vistas pelo sistema de alertas de palavras seguidas. Serve para
 * notificar só notícia realmente nova: ao ativar os alertas, o feed atual
 * é marcado como visto (sem notificar o passado) e cada atualização
 * seguinte compara com este conjunto.
 */
class KeywordAlertStore(context: Context) {
    private val prefs =
        context.applicationContext.getSharedPreferences("alertas_palavras", Context.MODE_PRIVATE)

    fun isInitialized(): Boolean = prefs.getBoolean(KEY_INITIALIZED, false)

    fun seenLinks(): Set<String> {
        val raw = prefs.getString(KEY_SEEN, null) ?: return emptySet()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { i -> array.optString(i) }
                .filter { it.isNotBlank() }
                .toSet()
        }.getOrDefault(emptySet())
    }

    /** Marca [links] como vistos, mantendo os mais recentes até o teto. */
    fun markSeen(links: Collection<String>) {
        if (links.isEmpty()) return
        val merged = (links + seenLinks()).distinct().take(MAX_SEEN)
        val array = JSONArray()
        merged.forEach { array.put(it) }
        prefs.edit()
            .putString(KEY_SEEN, array.toString())
            .putBoolean(KEY_INITIALIZED, true)
            .apply()
    }

    private companion object {
        const val KEY_SEEN = "urls_vistas"
        const val KEY_INITIALIZED = "inicializado"
        const val MAX_SEEN = 2_000
    }
}

// ---------------------------------------------------------------------------
// Artigos baixados para ler mais tarde offline
// ---------------------------------------------------------------------------

/**
 * Texto completo extraído dos itens de "Ler mais tarde", guardado no
 * aparelho para abrir sem internet. A imagem continua por URL (cache do
 * carregador de imagens); o texto e os metadados ficam locais.
 */
class OfflineArticleStore(context: Context) {
    private val prefs =
        context.applicationContext.getSharedPreferences("artigos_offline", Context.MODE_PRIVATE)

    fun load(link: String): ArticleContent? {
        val raw = prefs.getString(KEY, null) ?: return null
        return runCatching {
            val entry = JSONObject(raw).optJSONObject(link) ?: return null
            articleContentFromJson(entry.getJSONObject("content"))
        }.getOrNull()
    }

    fun downloadedLinks(): Set<String> {
        val raw = prefs.getString(KEY, null) ?: return emptySet()
        return runCatching { JSONObject(raw).keys().asSequence().toSet() }
            .getOrDefault(emptySet())
    }

    /** Retorna false se o artigo for grande demais para guardar. */
    fun save(link: String, content: ArticleContent): Boolean {
        val contentJson = content.toJson()
        if (contentJson.toString().length > MAX_ARTICLE_CHARS) return false
        return runCatching {
            val root = prefs.getString(KEY, null)?.let { JSONObject(it) } ?: JSONObject()
            root.put(
                link,
                JSONObject()
                    .put("savedAt", System.currentTimeMillis())
                    .put("content", contentJson)
            )
            prune(root)
            prefs.edit().putString(KEY, root.toString()).apply()
            true
        }.getOrDefault(false)
    }

    fun remove(link: String) {
        runCatching {
            val raw = prefs.getString(KEY, null) ?: return
            val root = JSONObject(raw)
            if (root.has(link)) {
                root.remove(link)
                prefs.edit().putString(KEY, root.toString()).apply()
            }
        }
    }

    /** Limita quantidade e tamanho total, removendo os mais antigos. */
    private fun prune(root: JSONObject) {
        fun oldestFirst(): List<String> = root.keys().asSequence().toList()
            .sortedBy { root.optJSONObject(it)?.optLong("savedAt", 0L) ?: 0L }

        while (root.length() > MAX_ARTICLES) {
            root.remove(oldestFirst().first())
        }
        while (root.length() > 1 && root.toString().length > MAX_TOTAL_CHARS) {
            root.remove(oldestFirst().first())
        }
    }

    private companion object {
        const val KEY = "artigos"
        const val MAX_ARTICLES = 50
        const val MAX_ARTICLE_CHARS = 400_000
        const val MAX_TOTAL_CHARS = 8_000_000
    }
}

// ---------------------------------------------------------------------------
// Posições de rolagem (lista principal e leitor)
// ---------------------------------------------------------------------------

class PositionStore(context: Context) {
    private val prefs =
        context.applicationContext.getSharedPreferences("posicoes", Context.MODE_PRIVATE)

    /**
     * Frações do leitor em memória: salvar a cada 1% lido não pode reler e
     * reparsear o JSON inteiro na thread principal durante a rolagem.
     * Quem chama grava fora da thread principal; aqui só serializa o mapa
     * já carregado.
     */
    private var readerFractions: MutableMap<String, Pair<Float, Long>>? = null

    @Synchronized
    private fun loadReaderFractions(): MutableMap<String, Pair<Float, Long>> {
        readerFractions?.let { return it }
        val loaded = mutableMapOf<String, Pair<Float, Long>>()
        runCatching {
            val raw = prefs.getString(KEY_READER, null)
            if (!raw.isNullOrBlank()) {
                val root = JSONObject(raw)
                val keys = root.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val entry = root.optJSONObject(key) ?: continue
                    loaded[key] = entry.optDouble("fraction", 0.0).toFloat()
                        .coerceIn(0f, 1f) to entry.optLong("savedAt", 0L)
                }
            }
        }
        readerFractions = loaded
        return loaded
    }

    /** Índice e deslocamento do primeiro item visível da lista principal. */
    fun loadFeedPosition(): Pair<Int, Int> =
        prefs.getInt(KEY_FEED_INDEX, 0) to prefs.getInt(KEY_FEED_OFFSET, 0)

    fun saveFeedPosition(index: Int, offset: Int) {
        prefs.edit()
            .putInt(KEY_FEED_INDEX, index.coerceAtLeast(0))
            .putInt(KEY_FEED_OFFSET, offset.coerceAtLeast(0))
            .apply()
    }

    /** Fração lida do artigo (0..1), para restaurar mesmo com outra fonte. */
    fun loadReaderFraction(link: String): Float =
        loadReaderFractions()[link]?.first ?: 0f

    @Synchronized
    fun saveReaderFraction(link: String, fraction: Float) {
        runCatching {
            val fractions = loadReaderFractions()
            fractions[link] = fraction.coerceIn(0f, 1f) to
                System.currentTimeMillis()
            if (fractions.size > MAX_READER_ENTRIES) {
                fractions.entries.sortedBy { it.value.second }
                    .take(fractions.size - MAX_READER_ENTRIES)
                    .forEach { fractions.remove(it.key) }
            }
            val root = JSONObject()
            for ((key, value) in fractions) {
                root.put(
                    key,
                    JSONObject()
                        .put("fraction", value.first.toDouble())
                        .put("savedAt", value.second)
                )
            }
            prefs.edit().putString(KEY_READER, root.toString()).apply()
        }
    }

    private companion object {
        const val KEY_FEED_INDEX = "feed_indice"
        const val KEY_FEED_OFFSET = "feed_deslocamento"
        const val KEY_READER = "leitor_fracoes"
        const val MAX_READER_ENTRIES = 100
    }
}
