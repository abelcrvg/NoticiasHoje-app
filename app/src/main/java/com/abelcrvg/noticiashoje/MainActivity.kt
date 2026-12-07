package com.abelcrvg.noticiashoje

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.abelcrvg.noticiashoje.data.ArticleBlock
import com.abelcrvg.noticiashoje.data.ArticleContent
import com.abelcrvg.noticiashoje.data.ArticleRepository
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

private sealed interface ReaderState {
    data object Loading : ReaderState
    data class Success(val content: ArticleContent) : ReaderState
    data class Error(val message: String) : ReaderState
}

@Composable
private fun ReaderScreen(
    item: NewsItem,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit
) {
    val context = LocalContext.current
    val articleRepository = remember { ArticleRepository() }
    var retryKey by remember(item.link) { mutableStateOf(0) }
    var state by remember(item.link) { mutableStateOf<ReaderState>(ReaderState.Loading) }

    LaunchedEffect(item.link, retryKey) {
        state = ReaderState.Loading
        state = try {
            ReaderState.Success(
                articleRepository.load(item, forceRefresh = retryKey > 0)
            )
        } catch (e: Exception) {
            ReaderState.Error(
                e.message ?: "Não foi possível carregar esta matéria no leitor."
            )
        }
    }

    fun openOriginal() {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.link)))
    }

    fun share() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, item.title)
            putExtra(Intent.EXTRA_TEXT, "${item.title}\n${item.link}")
        }
        context.startActivity(Intent.createChooser(intent, "Compartilhar notícia"))
    }

    when (val current = state) {
        is ReaderState.Loading -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 22.dp, vertical = 28.dp)
            ) {
                Text(
                    text = item.sourceName,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 36.sp
                )
                Spacer(Modifier.height(28.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    Text(
                        text = "  Carregando a matéria no leitor…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        is ReaderState.Error -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 28.dp)
            ) {
                Text(
                    text = item.sourceName,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 36.sp
                )
                if (item.summary.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = item.summary,
                        style = MaterialTheme.typography.bodyLarge,
                        lineHeight = 28.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(24.dp))
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Text(
                        text = current.message,
                        modifier = Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
                Spacer(Modifier.height(20.dp))
                Button(onClick = { retryKey++ }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  Tentar de novo")
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = ::openOriginal, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  Ver original em ${item.sourceName}")
                }
            }
        }

        is ReaderState.Success -> {
            ArticleReader(
                content = current.content,
                isFavorite = isFavorite,
                onToggleFavorite = onToggleFavorite,
                onShare = ::share,
                onOpenOriginal = ::openOriginal
            )
        }
    }
}

@Composable
private fun ArticleReader(
    content: ArticleContent,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onShare: () -> Unit,
    onOpenOriginal: () -> Unit
) {
    val listState = rememberLazyListState()
    val progress by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount.coerceAtLeast(1)
            (listState.firstVisibleItemIndex.toFloat() / (total - 1).coerceAtLeast(1))
                .coerceIn(0f, 1f)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 48.dp)
        ) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = content.sourceName,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = content.title,
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 34.sp,
                        lineHeight = 40.sp
                    )
                    content.subtitle?.takeIf { it.isNotBlank() }?.let { subtitle ->
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontSize = 20.sp,
                            lineHeight = 28.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    val byline = listOfNotNull(
                        content.author?.takeIf { it.isNotBlank() }?.let { "Por $it" },
                        formatTime(content.publishedAtMillis)
                    ).joinToString(" • ")
                    if (byline.isNotBlank()) {
                        Text(
                            text = byline,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    content.note?.let { note ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Text(
                                text = note,
                                modifier = Modifier.padding(12.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onToggleFavorite) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(if (isFavorite) "  Favoritado" else "  Favoritar")
                        }
                        OutlinedButton(onClick = onShare) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("  Compartilhar")
                        }
                    }
                }
            }

            if (!content.imageUrl.isNullOrBlank()) {
                item {
                    Column {
                        AsyncImage(
                            model = content.imageUrl,
                            contentDescription = content.imageCaption ?: content.title,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp),
                            contentScale = ContentScale.Crop
                        )
                        content.imageCaption?.takeIf { it.isNotBlank() }?.let { caption ->
                            Text(
                                text = caption,
                                modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }

            itemsIndexed(content.blocks) { _, block ->
                ReaderBlock(block)
            }

            item {
                Column(
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider()
                    Text(
                        text = "Fonte: ${content.sourceName}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(onClick = onOpenOriginal) {
                        Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("  Ver original")
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderBlock(block: ArticleBlock) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when (block) {
            is ArticleBlock.Paragraph -> Text(
                text = block.text,
                style = MaterialTheme.typography.bodyLarge,
                fontSize = 19.sp,
                lineHeight = 32.sp
            )

            is ArticleBlock.Heading -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = block.text,
                    style = if (block.level <= 2) {
                        MaterialTheme.typography.headlineSmall
                    } else {
                        MaterialTheme.typography.titleLarge
                    },
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 32.sp
                )
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .height(3.dp)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }

            is ArticleBlock.Quote -> Row(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .heightIn(min = 56.dp)
                        .background(MaterialTheme.colorScheme.primary)
                )
                Text(
                    text = "“${block.text}”",
                    modifier = Modifier.padding(start = 16.dp),
                    style = MaterialTheme.typography.titleLarge,
                    fontStyle = FontStyle.Italic,
                    lineHeight = 30.sp
                )
            }

            is ArticleBlock.ListBlock -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                block.items.forEachIndexed { index, text ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = if (block.ordered) "${index + 1}." else "•",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp,
                            lineHeight = 31.sp
                        )
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodyLarge,
                            fontSize = 19.sp,
                            lineHeight = 31.sp
                        )
                    }
                }
            }

            is ArticleBlock.Image -> Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                AsyncImage(
                    model = block.url,
                    contentDescription = block.caption,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    contentScale = ContentScale.Crop
                )
                block.caption?.takeIf { it.isNotBlank() }?.let { caption ->
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Spacer(Modifier.height(20.dp))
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
