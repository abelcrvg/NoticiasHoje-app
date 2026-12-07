package com.abelcrvg.noticiashoje

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.abelcrvg.noticiashoje.data.Category
import com.abelcrvg.noticiashoje.data.FavoritesStore
import com.abelcrvg.noticiashoje.data.NewsItem
import com.abelcrvg.noticiashoje.data.NewsRepository
import com.abelcrvg.noticiashoje.data.NewsResult
import com.abelcrvg.noticiashoje.data.NewsSources
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NoticiasHojeTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    NoticiasHojeApp()
                }
            }
        }
    }
}

@Composable
private fun NoticiasHojeTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dark -> dynamicDarkColorScheme(context)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

private enum class CategoryFilter(val label: String, val category: Category?) {
    TODAS("Todas", null),
    GERAL("Geral", Category.GERAL),
    ESPORTES("Esportes", Category.ESPORTES),
    BRASIL("Brasil", Category.BRASIL),
    MUNDO("Mundo", Category.MUNDO),
    TECNOLOGIA("Tecnologia", Category.TECNOLOGIA),
    JOGOS("Jogos", Category.JOGOS),
    FAVORITOS("Favoritos", null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoticiasHojeApp() {
    val context = LocalContext.current
    val repository = remember { NewsRepository() }
    val favoritesStore = remember { FavoritesStore(context) }
    val scope = rememberCoroutineScope()

    var result by remember { mutableStateOf<NewsResult?>(null) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf(CategoryFilter.TODAS) }
    var sourceFilter by remember { mutableStateOf<String?>(null) }
    var favorites by remember { mutableStateOf(favoritesStore.load()) }
    var selected by remember { mutableStateOf<NewsItem?>(null) }

    fun refresh(force: Boolean) {
        scope.launch {
            if (result == null) loading = true else refreshing = true
            runCatching { repository.load(forceRefresh = force) }
                .onSuccess { result = it }
            loading = false
            refreshing = false
        }
    }

    LaunchedEffect(Unit) { refresh(force = false) }

    fun toggleFavorite(item: NewsItem) {
        favorites = if (favorites.any { it.link == item.link }) {
            favorites.filterNot { it.link == item.link }
        } else {
            listOf(item) + favorites
        }
        favoritesStore.save(favorites)
    }

    val favoriteLinks = favorites.map { it.link }.toSet()

    BackHandler(enabled = selected != null) { selected = null }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = selected?.sourceName ?: "Notícias Hoje",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    if (selected != null) {
                        IconButton(onClick = { selected = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                        }
                    }
                },
                actions = {
                    if (selected == null) {
                        IconButton(onClick = { refresh(force = true) }, enabled = !refreshing) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Atualizar notícias")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val current = selected
            if (current != null) {
                ReaderScreen(
                    item = current,
                    isFavorite = current.link in favoriteLinks,
                    onToggleFavorite = { toggleFavorite(current) }
                )
            } else {
                HomeScreen(
                    result = result,
                    loading = loading,
                    refreshing = refreshing,
                    query = query,
                    onQueryChange = { query = it },
                    categoryFilter = categoryFilter,
                    onCategoryChange = { categoryFilter = it },
                    sourceFilter = sourceFilter,
                    onSourceChange = { sourceFilter = it },
                    favorites = favorites,
                    favoriteLinks = favoriteLinks,
                    onToggleFavorite = ::toggleFavorite,
                    onOpen = { selected = it },
                    onRetry = { refresh(force = true) }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(
    result: NewsResult?,
    loading: Boolean,
    refreshing: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    categoryFilter: CategoryFilter,
    onCategoryChange: (CategoryFilter) -> Unit,
    sourceFilter: String?,
    onSourceChange: (String?) -> Unit,
    favorites: List<NewsItem>,
    favoriteLinks: Set<String>,
    onToggleFavorite: (NewsItem) -> Unit,
    onOpen: (NewsItem) -> Unit,
    onRetry: () -> Unit
) {
    val baseItems = if (categoryFilter == CategoryFilter.FAVORITOS) {
        favorites
    } else {
        result?.items.orEmpty()
    }
    val visible = baseItems.filter { item ->
        val categoryOk = categoryFilter.category == null || item.category == categoryFilter.category
        val sourceOk = sourceFilter == null || item.sourceName == sourceFilter
        val queryOk = query.isBlank() ||
            item.title.contains(query, ignoreCase = true) ||
            item.summary.contains(query, ignoreCase = true) ||
            item.sourceName.contains(query, ignoreCase = true)
        categoryOk && sourceOk && queryOk
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text("Buscar nas manchetes") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Filled.Close, contentDescription = "Limpar busca")
                    }
                }
            },
            singleLine = true
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(CategoryFilter.entries) { filter ->
                FilterChip(
                    selected = categoryFilter == filter,
                    onClick = { onCategoryChange(filter) },
                    label = { Text(filter.label) }
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = sourceFilter == null,
                    onClick = { onSourceChange(null) },
                    label = { Text("Todas as fontes") }
                )
            }
            items(NewsSources.all) { source ->
                FilterChip(
                    selected = sourceFilter == source.name,
                    onClick = { onSourceChange(source.name) },
                    label = { Text(source.name) }
                )
            }
        }

        if (refreshing) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Text("  Atualizando…", style = MaterialTheme.typography.bodySmall)
            }
        }

        when {
            loading && result == null -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text("Varrendo as páginas iniciais…")
                    }
                }
            }
            result != null && result.items.isEmpty() && categoryFilter != CategoryFilter.FAVORITOS -> {
                ErrorState(
                    message = "Não foi possível carregar as notícias. Verifique sua conexão e tente de novo.",
                    details = result.failedSources.joinToString("\n") { "${it.sourceName}: ${it.error}" },
                    onRetry = onRetry
                )
            }
            visible.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = when {
                            categoryFilter == CategoryFilter.FAVORITOS ->
                                "Nenhum favorito ainda. Toque na estrela de uma notícia para salvar aqui."
                            query.isNotBlank() -> "Nada encontrado para \"$query\"."
                            else -> "Nenhuma notícia neste filtro."
                        },
                        modifier = Modifier.padding(24.dp)
                    )
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val warnings = result?.failedSources.orEmpty()
                    if (warnings.isNotEmpty() && categoryFilter != CategoryFilter.FAVORITOS) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer
                                )
                            ) {
                                Text(
                                    text = warnings.joinToString("\n") { "${it.sourceName}: ${it.error}" },
                                    modifier = Modifier.padding(12.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                    items(visible, key = { it.link }) { item ->
                        NewsCard(
                            item = item,
                            isFavorite = item.link in favoriteLinks,
                            onToggleFavorite = { onToggleFavorite(item) },
                            onOpen = { onOpen(item) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NewsCard(
    item: NewsItem,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onOpen: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Column {
            if (!item.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = item.imageUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentScale = ContentScale.Crop
                )
            }
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.sourceName,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(onClick = onToggleFavorite, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = if (isFavorite) "Remover dos favoritos" else "Salvar nos favoritos"
                        )
                    }
                }
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (item.summary.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = item.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = listOfNotNull(
                        item.category.label,
                        formatTime(item.publishedAtMillis),
                        if (item.fromFallback) "via fallback" else null
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ReaderScreen(
    item: NewsItem,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit
) {
    val context = LocalContext.current
    var showWebView by remember(item.link) { mutableStateOf(false) }

    BackHandler(enabled = showWebView) { showWebView = false }

    if (showWebView) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = "${item.sourceName} • ${item.link}",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewClient = WebViewClient()
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        loadUrl(item.link)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        if (!item.imageUrl.isNullOrBlank()) {
            AsyncImage(
                model = item.imageUrl,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                contentScale = ContentScale.Crop
            )
            Spacer(Modifier.height(16.dp))
        }
        Text(
            text = item.sourceName,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = listOfNotNull(item.category.label, formatTime(item.publishedAtMillis))
                .joinToString(" • "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (item.summary.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            Text(text = item.summary, style = MaterialTheme.typography.bodyLarge)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Matéria original: ${item.link}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = { showWebView = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Ler a matéria completa no app")
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onToggleFavorite, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Text(if (isFavorite) "  Favoritado" else "  Favoritar")
            }
            OutlinedButton(
                onClick = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, item.title)
                        putExtra(Intent.EXTRA_TEXT, "${item.title}\n${item.link}")
                    }
                    context.startActivity(Intent.createChooser(intent, "Compartilhar notícia"))
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("  Compartilhar")
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.link)))
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("  Abrir no navegador")
        }
    }
}

@Composable
private fun ErrorState(message: String, details: String, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(message, style = MaterialTheme.typography.titleMedium)
            if (details.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry) { Text("Tentar de novo") }
        }
    }
}

private fun formatTime(millis: Long?): String? {
    if (millis == null || millis <= 0) return null
    val now = System.currentTimeMillis()
    val diffMinutes = (now - millis) / 60_000
    return when {
        diffMinutes < 1 -> "agora"
        diffMinutes < 60 -> "há $diffMinutes min"
        diffMinutes < 24 * 60 -> {
            val hours = diffMinutes / 60
            if (hours == 1L) "há 1 hora" else "há $hours horas"
        }
        else -> {
            val sameYear = Calendar.getInstance().get(Calendar.YEAR) ==
                Calendar.getInstance().apply { timeInMillis = millis }.get(Calendar.YEAR)
            val pattern = if (sameYear) "dd/MM 'às' HH:mm" else "dd/MM/yyyy 'às' HH:mm"
            SimpleDateFormat(pattern, Locale("pt", "BR")).format(Date(millis))
        }
    }
}
