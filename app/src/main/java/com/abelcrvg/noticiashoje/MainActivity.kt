package com.abelcrvg.noticiashoje

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Shapes
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.compose.LocalImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.abelcrvg.noticiashoje.data.AppSettings
import com.abelcrvg.noticiashoje.data.ArticleBlock
import com.abelcrvg.noticiashoje.data.ArticleContent
import com.abelcrvg.noticiashoje.data.ArticleExtractionException
import com.abelcrvg.noticiashoje.data.ArticleRepository
import com.abelcrvg.noticiashoje.data.ArticleSpeaker
import com.abelcrvg.noticiashoje.data.ArticleSummaryGenerator
import com.abelcrvg.noticiashoje.data.ArticleTranslator
import com.abelcrvg.noticiashoje.data.BriefingEntry
import com.abelcrvg.noticiashoje.data.Category
import com.abelcrvg.noticiashoje.data.ColorPalette
import com.abelcrvg.noticiashoje.data.CustomSource
import com.abelcrvg.noticiashoje.data.CustomSourcesStore
import com.abelcrvg.noticiashoje.data.EXTRA_OPEN_FOLLOWING
import com.abelcrvg.noticiashoje.data.InlineTextSpan
import com.abelcrvg.noticiashoje.data.KeywordMatcher
import com.abelcrvg.noticiashoje.data.KeywordAlertStore
import com.abelcrvg.noticiashoje.data.KeywordStore
import com.abelcrvg.noticiashoje.data.NewsGroup
import com.abelcrvg.noticiashoje.data.NewsItem
import com.abelcrvg.noticiashoje.data.NewsRepository
import com.abelcrvg.noticiashoje.data.NewsResult
import com.abelcrvg.noticiashoje.data.NewsSources
import com.abelcrvg.noticiashoje.data.OfflineArticleStore
import com.abelcrvg.noticiashoje.data.PositionStore
import com.abelcrvg.noticiashoje.data.ReadStore
import com.abelcrvg.noticiashoje.data.ReaderFont
import com.abelcrvg.noticiashoje.data.RefreshProgress
import com.abelcrvg.noticiashoje.data.SavedStore
import com.abelcrvg.noticiashoje.data.SearchHistoryStore
import com.abelcrvg.noticiashoje.data.SearchPeriod
import com.abelcrvg.noticiashoje.data.SearchPeriodFilter
import com.abelcrvg.noticiashoje.data.SettingsStore
import com.abelcrvg.noticiashoje.data.ScanDiagnostics
import com.abelcrvg.noticiashoje.data.SourceHealth
import com.abelcrvg.noticiashoje.data.SourceHealthStatus
import com.abelcrvg.noticiashoje.data.SourceHealthStore
import com.abelcrvg.noticiashoje.data.SpeechState
import com.abelcrvg.noticiashoje.data.ThemeMode
import com.abelcrvg.noticiashoje.data.TranslationCacheStore
import com.abelcrvg.noticiashoje.data.buildDailyBriefing
import com.abelcrvg.noticiashoje.data.canPostNotifications
import com.abelcrvg.noticiashoje.data.failureWarning
import com.abelcrvg.noticiashoje.data.groupSimilarNews
import com.abelcrvg.noticiashoje.data.looksEnglish
import com.abelcrvg.noticiashoje.data.matchesSearchTerms
import com.abelcrvg.noticiashoje.data.normalizeImageUrl
import com.abelcrvg.noticiashoje.data.searchTerms
import com.abelcrvg.noticiashoje.data.normalizeHomepageUrl
import com.abelcrvg.noticiashoje.data.notifyKeywordMatches
import com.abelcrvg.noticiashoje.data.sourceBrandColorArgb
import com.abelcrvg.noticiashoje.data.sourceLinkColorArgb
import com.abelcrvg.noticiashoje.data.suggestedSourceName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.text.SimpleDateFormat
import java.util.concurrent.TimeUnit
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    /** Incrementa quando a notificação de palavra seguida é tocada. */
    private var followingRequest by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra(EXTRA_OPEN_FOLLOWING, false) == true) {
            followingRequest++
            intent.removeExtra(EXTRA_OPEN_FOLLOWING)
        }
        val settingsStore = SettingsStore(this)
        setContent {
            var settings by remember { mutableStateOf(settingsStore.load()) }
            val imageLoader = remember { buildImageLoader(this@MainActivity) }
            val settingsSaveScope = rememberCoroutineScope()
            NoticiasHojeTheme(settings.themeMode, settings.colorPalette) {
              CompositionLocalProvider(LocalImageLoader provides imageLoader) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    NoticiasHojeApp(
                        followingRequest = followingRequest,
                        settings = settings,
                        onSettingsChange = { updated ->
                            settings = updated
                            // Slider de fonte/voz dispara várias vezes:
                            // grava fora da thread principal.
                            settingsSaveScope.launch(Dispatchers.IO) {
                                settingsStore.save(updated)
                            }
                        }
                    )
                }
              }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_FOLLOWING, false)) {
            followingRequest++
            intent.removeExtra(EXTRA_OPEN_FOLLOWING)
        }
    }
}

@Composable
private fun NoticiasHojeTheme(
    themeMode: ThemeMode,
    colorPalette: ColorPalette,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    // Paleta escolhida pelo usuário vale no app inteiro; sem cor dinâmica
    // do sistema sobrescrevendo a escolha em aparelhos mais novos.
    val scheme = paletteColorScheme(colorPalette, dark)
    val context = LocalContext.current
    SideEffect {
        val activity = context as? Activity ?: return@SideEffect
        val window = activity.window
        window.statusBarColor = scheme.background.toArgb()
        window.navigationBarColor = scheme.surface.toArgb()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(colorScheme = scheme, shapes = AppShapes, content = content)
}

/**
 * Idade do feed salvo a partir da qual abrir o app dispara uma varredura
 * em segundo plano. Use Long.MAX_VALUE para voltar a atualizar só no
 * toque em "Atualizar".
 */
private const val AUTO_REFRESH_AFTER_MILLIS = 30L * 60 * 1000

/** Cantos mais generosos em cards, menus e diálogos. */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

/** Fonte com serifa usada nas manchetes, para um ar editorial de jornal. */
private val HeadlineFont = FontFamily.Serif

/** Marca no topo: "Notícias" em destaque, "Hoje" na cor primária e a data. */
@Composable
private fun BrandTitle() {
    val primary = MaterialTheme.colorScheme.primary
    val today = remember {
        SimpleDateFormat("EEEE, d 'de' MMMM", Locale("pt", "BR"))
            .format(Date())
            .replaceFirstChar { it.uppercase() }
    }
    Column {
        Text(
            text = buildAnnotatedString {
                append("Notícias ")
                withStyle(SpanStyle(color = primary)) { append("Hoje") }
            },
            style = MaterialTheme.typography.titleLarge,
            fontFamily = HeadlineFont,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = today,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Três paletas (Azul, Verde e Roxo) em claro e escuro. Parte do esquema
 * Material 3 padrão e troca os papéis principais, mantendo contraste de
 * texto, notícias lidas em cinza (onSurfaceVariant), destaques de palavra
 * seguida (secondaryContainer/primary) e estados de erro/aviso.
 */
private fun paletteColorScheme(palette: ColorPalette, dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return when (palette) {
        ColorPalette.AZUL -> if (dark) {
            base.copy(
                primary = Color(0xFFA8C7FA),
                onPrimary = Color(0xFF062E6F),
                primaryContainer = Color(0xFF0842A0),
                onPrimaryContainer = Color(0xFFD3E3FD),
                secondary = Color(0xFF9ECAFF),
                onSecondary = Color(0xFF003258),
                secondaryContainer = Color(0xFF24384D),
                onSecondaryContainer = Color(0xFFDCE8F7),
                tertiary = Color(0xFF7DD3FC),
                onTertiary = Color(0xFF00344D),
                tertiaryContainer = Color(0xFF004B6B),
                onTertiaryContainer = Color(0xFFC2E8FF),
                background = Color(0xFF101418),
                onBackground = Color(0xFFE2E8F0),
                surface = Color(0xFF101418),
                onSurface = Color(0xFFE2E8F0),
                surfaceVariant = Color(0xFF2A3138),
                onSurfaceVariant = Color(0xFFC2C9D1),
                outline = Color(0xFF8A939E),
                outlineVariant = Color(0xFF414A54),
                surfaceContainerLowest = Color(0xFF0B0F13),
                surfaceContainerLow = Color(0xFF161C22),
                surfaceContainer = Color(0xFF1A2129),
                surfaceContainerHigh = Color(0xFF242D36),
                surfaceContainerHighest = Color(0xFF2E3944),
                surfaceBright = Color(0xFF343F4A),
                surfaceDim = Color(0xFF101418),
                inverseSurface = Color(0xFFE2E8F0),
                inverseOnSurface = Color(0xFF1A2129),
                inversePrimary = Color(0xFF0B57D0)
            )
        } else {
            base.copy(
                primary = Color(0xFF0B57D0),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFD3E3FD),
                onPrimaryContainer = Color(0xFF041E49),
                secondary = Color(0xFF00639B),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFFDCE8F7),
                onSecondaryContainer = Color(0xFF102A43),
                tertiary = Color(0xFF006A6A),
                onTertiary = Color(0xFFFFFFFF),
                tertiaryContainer = Color(0xFF9FF1F1),
                onTertiaryContainer = Color(0xFF002020),
                background = Color(0xFFF8FAFD),
                onBackground = Color(0xFF1A1C1E),
                surface = Color(0xFFF8FAFD),
                onSurface = Color(0xFF1A1C1E),
                surfaceVariant = Color(0xFFE1E7EF),
                onSurfaceVariant = Color(0xFF44474E),
                outline = Color(0xFF74777F),
                outlineVariant = Color(0xFFC4C7CF),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFF2F6FC),
                surfaceContainer = Color(0xFFEAF0F8),
                surfaceContainerHigh = Color(0xFFE4EBF5),
                surfaceContainerHighest = Color(0xFFDDE6F2),
                surfaceBright = Color(0xFFF8FAFD),
                surfaceDim = Color(0xFFD8DEE8),
                inverseSurface = Color(0xFF2E3136),
                inverseOnSurface = Color(0xFFF0F4FA),
                inversePrimary = Color(0xFFA8C7FA)
            )
        }

        ColorPalette.VERDE -> if (dark) {
            base.copy(
                primary = Color(0xFF7BD88F),
                onPrimary = Color(0xFF0A3818),
                primaryContainer = Color(0xFF14532D),
                onPrimaryContainer = Color(0xFFC4EED0),
                secondary = Color(0xFFA7D7A8),
                onSecondary = Color(0xFF17351B),
                secondaryContainer = Color(0xFF263B2A),
                onSecondaryContainer = Color(0xFFDCEBDD),
                tertiary = Color(0xFF7DD3C8),
                onTertiary = Color(0xFF003731),
                tertiaryContainer = Color(0xFF00504A),
                onTertiaryContainer = Color(0xFFB8F1E8),
                background = Color(0xFF101510),
                onBackground = Color(0xFFE1E8E1),
                surface = Color(0xFF101510),
                onSurface = Color(0xFFE1E8E1),
                surfaceVariant = Color(0xFF2B332B),
                onSurfaceVariant = Color(0xFFC1C9C1),
                outline = Color(0xFF8B958B),
                outlineVariant = Color(0xFF424A42),
                surfaceContainerLowest = Color(0xFF0B100B),
                surfaceContainerLow = Color(0xFF161D16),
                surfaceContainer = Color(0xFF1A221A),
                surfaceContainerHigh = Color(0xFF242E24),
                surfaceContainerHighest = Color(0xFF2E3A2E),
                surfaceBright = Color(0xFF344034),
                surfaceDim = Color(0xFF101510),
                inverseSurface = Color(0xFFE1E8E1),
                inverseOnSurface = Color(0xFF1A221A),
                inversePrimary = Color(0xFF146C2E)
            )
        } else {
            base.copy(
                primary = Color(0xFF146C2E),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFC4EED0),
                onPrimaryContainer = Color(0xFF072711),
                secondary = Color(0xFF386A20),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFFDCEBDD),
                onSecondaryContainer = Color(0xFF17351B),
                tertiary = Color(0xFF006A6A),
                onTertiary = Color(0xFFFFFFFF),
                tertiaryContainer = Color(0xFF9FF1E8),
                onTertiaryContainer = Color(0xFF00201D),
                background = Color(0xFFF7FBF7),
                onBackground = Color(0xFF191D19),
                surface = Color(0xFFF7FBF7),
                onSurface = Color(0xFF191D19),
                surfaceVariant = Color(0xFFDEE5DE),
                onSurfaceVariant = Color(0xFF424942),
                outline = Color(0xFF727972),
                outlineVariant = Color(0xFFC2C9C2),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFF1F7F1),
                surfaceContainer = Color(0xFFE9F2E9),
                surfaceContainerHigh = Color(0xFFE2EDE2),
                surfaceContainerHighest = Color(0xFFDAE7DA),
                surfaceBright = Color(0xFFF7FBF7),
                surfaceDim = Color(0xFFD9E2D9),
                inverseSurface = Color(0xFF2E332E),
                inverseOnSurface = Color(0xFFF0F5F0),
                inversePrimary = Color(0xFF7BD88F)
            )
        }

        ColorPalette.ROXO -> if (dark) {
            base.copy(
                primary = Color(0xFFD0BCFF),
                onPrimary = Color(0xFF381E72),
                primaryContainer = Color(0xFF4F378B),
                onPrimaryContainer = Color(0xFFEADDFF),
                secondary = Color(0xFFCCC2DC),
                onSecondary = Color(0xFF332D41),
                secondaryContainer = Color(0xFF3A334D),
                onSecondaryContainer = Color(0xFFE8DEF8),
                tertiary = Color(0xFFEFB8C8),
                onTertiary = Color(0xFF633B48),
                tertiaryContainer = Color(0xFF7D5260),
                onTertiaryContainer = Color(0xFFFFD8E4),
                background = Color(0xFF141118),
                onBackground = Color(0xFFE7E0EC),
                surface = Color(0xFF141118),
                onSurface = Color(0xFFE7E0EC),
                surfaceVariant = Color(0xFF322E3A),
                onSurfaceVariant = Color(0xFFCAC4D0),
                outline = Color(0xFF948F9A),
                outlineVariant = Color(0xFF48454F),
                surfaceContainerLowest = Color(0xFF0F0D13),
                surfaceContainerLow = Color(0xFF1D1A24),
                surfaceContainer = Color(0xFF211E2A),
                surfaceContainerHigh = Color(0xFF2B2735),
                surfaceContainerHighest = Color(0xFF363140),
                surfaceBright = Color(0xFF3B3646),
                surfaceDim = Color(0xFF141118),
                inverseSurface = Color(0xFFE7E0EC),
                inverseOnSurface = Color(0xFF211E2A),
                inversePrimary = Color(0xFF6750A4)
            )
        } else {
            base.copy(
                primary = Color(0xFF6750A4),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFEADDFF),
                onPrimaryContainer = Color(0xFF21005D),
                secondary = Color(0xFF625B71),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFFE8DEF8),
                onSecondaryContainer = Color(0xFF1D192B),
                tertiary = Color(0xFF7D5260),
                onTertiary = Color(0xFFFFFFFF),
                tertiaryContainer = Color(0xFFFFD8E4),
                onTertiaryContainer = Color(0xFF31111D),
                background = Color(0xFFFBF8FF),
                onBackground = Color(0xFF1D1B20),
                surface = Color(0xFFFBF8FF),
                onSurface = Color(0xFF1D1B20),
                surfaceVariant = Color(0xFFE7E0EC),
                onSurfaceVariant = Color(0xFF49454F),
                outline = Color(0xFF7A757F),
                outlineVariant = Color(0xFFCAC4D0),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFF7F2FA),
                surfaceContainer = Color(0xFFF3EDF7),
                surfaceContainerHigh = Color(0xFFECE6F0),
                surfaceContainerHighest = Color(0xFFE6E0E9),
                surfaceBright = Color(0xFFFBF8FF),
                surfaceDim = Color(0xFFDED8E1),
                inverseSurface = Color(0xFF322F35),
                inverseOnSurface = Color(0xFFF5EFF7),
                inversePrimary = Color(0xFFD0BCFF)
            )
        }
    }
}

private fun palettePreviewColor(palette: ColorPalette): Color = when (palette) {
    ColorPalette.AZUL -> Color(0xFF0B57D0)
    ColorPalette.VERDE -> Color(0xFF146C2E)
    ColorPalette.ROXO -> Color(0xFF6750A4)
}

private enum class CategoryFilter(val label: String, val category: Category?) {
    TODAS("Todas", null),
    GERAL("Geral", Category.GERAL),
    ESPORTES("Esportes", Category.ESPORTES),
    BRASIL("Brasil", Category.BRASIL),
    MUNDO("Mundo", Category.MUNDO),
    TECNOLOGIA("Tecnologia", Category.TECNOLOGIA),
    JOGOS("Jogos", Category.JOGOS)
}

private enum class AppTab(val label: String, val icon: ImageVector) {
    INICIO("Início", Icons.Filled.Home),
    LER_MAIS_TARDE("Ler mais tarde", Icons.Filled.Bookmark),
    LIDAS("Lidas", Icons.Filled.DoneAll),
    CONFIGURACOES("Configurações", Icons.Filled.Settings)
}

private data class InitialData(
    val customSources: List<CustomSource>,
    val saved: List<NewsItem>,
    val readItems: List<NewsItem>,
    val keywords: List<String>,
    val downloadedLinks: Set<String>,
    val sourceHealth: List<SourceHealth>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoticiasHojeApp(
    followingRequest: Int,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit
) {
    val context = LocalContext.current
    val repository = remember { NewsRepository(context) }
    val savedStore = remember { SavedStore(context) }
    val readStore = remember { ReadStore(context) }
    val customSourcesStore = remember { CustomSourcesStore(context) }
    val keywordStore = remember { KeywordStore(context) }
    val keywordAlertStore = remember { KeywordAlertStore(context) }
    val offlineStore = remember { OfflineArticleStore(context) }
    val positionStore = remember { PositionStore(context) }
    val sourceHealthStore = remember { SourceHealthStore(context) }
    val articleRepository = remember { ArticleRepository() }
    val scope = rememberCoroutineScope()

    // Feed salvo entra no estado inicial, antes da primeira tela: abrir
    // o app mostra as notícias já carregadas, sem spinner, sem esperar
    // as demais listas locais e sem recarregar pela rede. Só lidas/
    // salvas/fontes personalizadas/saúde carregam em background.
    val initialCachedResult = remember { repository.cachedResult() }
    var customSources by remember { mutableStateOf<List<CustomSource>>(emptyList()) }
    var result by remember { mutableStateOf(initialCachedResult) }
    var loading by remember { mutableStateOf(initialCachedResult == null) }
    var initialDataLoaded by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var refreshProgress by remember { mutableStateOf<RefreshProgress?>(null) }
    var refreshJob by remember { mutableStateOf<Job?>(null) }
    var query by remember { mutableStateOf("") }
    var searchPeriod by remember { mutableStateOf(SearchPeriod.TUDO) }
    var onlyUnread by remember { mutableStateOf(false) }
    var categoryFilter by remember { mutableStateOf(CategoryFilter.TODAS) }
    var sourceFilter by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf<List<NewsItem>>(emptyList()) }
    var readItems by remember { mutableStateOf<List<NewsItem>>(emptyList()) }
    var selected by remember { mutableStateOf<NewsItem?>(null) }
    var tab by remember { mutableStateOf(AppTab.INICIO) }
    var keywords by remember { mutableStateOf<List<String>>(emptyList()) }
    var followingOnly by remember { mutableStateOf(false) }
    var downloadedLinks by remember { mutableStateOf<Set<String>>(emptySet()) }
    var sourceHealth by remember { mutableStateOf<List<SourceHealth>>(emptyList()) }

    // Posição da lista principal restaurada ao reabrir o app.
    val initialFeedPosition = remember { positionStore.loadFeedPosition() }
    val feedListState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialFeedPosition.first
            .coerceIn(
                0,
                ((initialCachedResult?.items?.size ?: 1) - 1).coerceAtLeast(0)
            ),
        initialFirstVisibleItemScrollOffset = initialFeedPosition.second
    )
    LaunchedEffect(feedListState) {
        snapshotFlow {
            feedListState.firstVisibleItemIndex to
                feedListState.firstVisibleItemScrollOffset
        }.collectLatest { (index, offset) ->
            // Só grava quando a rolagem assenta; antes era uma escrita de
            // SharedPreferences a cada pixel rolado.
            delay(600L)
            withContext(Dispatchers.IO) {
                positionStore.saveFeedPosition(index, offset)
            }
        }
    }

    val activeSourceConfigs = remember(customSources) {
        NewsSources.all +
            customSources.filter { it.enabled }.map { it.toSourceConfig() }
    }
    val activeSourceNames = remember(activeSourceConfigs) {
        activeSourceConfigs.map { it.name }
    }

    fun activeSources() = activeSourceConfigs

    suspend fun checkKeywordAlerts(
        updated: NewsResult,
        keywordsSnapshot: List<String>,
        alertsEnabled: Boolean
    ) = withContext(Dispatchers.Default) {
        if (!alertsEnabled || keywordsSnapshot.isEmpty()) return@withContext
        if (!keywordAlertStore.isInitialized()) {
            // Primeira vez: marca o feed atual como visto, sem notificar
            // notícias que já estavam aí antes dos alertas existirem.
            keywordAlertStore.markSeen(updated.items.map { it.link })
            return@withContext
        }
        val seen = keywordAlertStore.seenLinks()
        val matcher = KeywordMatcher(keywordsSnapshot)
        val matches = updated.items
            .filter { it.link !in seen }
            .mapNotNull { item ->
                matcher.match(item)?.let { item to it }
            }
        if (matches.isNotEmpty()) {
            notifyKeywordMatches(context, matches)
        }
        keywordAlertStore.markSeen(updated.items.map { it.link })
    }

    fun refresh(
        force: Boolean,
        sourcesOverride: List<com.abelcrvg.noticiashoje.data.SourceConfig>? = null
    ) {
        // Uma atualização por vez: toques repetidos não duplicam buscas.
        if (refreshJob?.isActive == true) return
        val keywordsSnapshot = keywords
        val alertsEnabled = settings.keywordAlertsEnabled
        refreshJob = scope.launch {
            if (result == null) loading = true else refreshing = true
            try {
                val updated = repository.load(
                    sourcesOverride ?: activeSources(),
                    forceRefresh = force,
                    onProgress = { progress -> refreshProgress = progress },
                    onPartialResult = { partial ->
                        // Lista progressiva: fontes que já responderam
                        // entram na tela sem esperar as demais.
                        if (partial.items.isNotEmpty()) result = partial
                    }
                )
                result = updated
                sourceHealth = withContext(Dispatchers.IO) {
                    sourceHealthStore.load()
                }
                if (!updated.fromCache) {
                    checkKeywordAlerts(updated, keywordsSnapshot, alertsEnabled)
                }
                // Atualização manual: volta ao topo, sem restaurar
                // a posição antiga sobre um feed novo.
                if (force) feedListState.scrollToItem(0)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Mantém o feed salvo na tela; o erro por fonte já vem
                // classificado no resultado quando a varredura roda.
            } finally {
                loading = false
                refreshing = false
                refreshProgress = null
            }
        }
    }

    fun handleSettingsChange(updated: AppSettings) {
        if (updated.keywordAlertsEnabled && !settings.keywordAlertsEnabled) {
            // Ao ativar, o feed atual vira "já visto": só notícia que
            // aparecer depois disso gera notificação.
            val links = result?.items.orEmpty().map { it.link }
            scope.launch(Dispatchers.IO) {
                keywordAlertStore.markSeen(links)
            }
        }
        onSettingsChange(updated)
    }

    // Ao abrir: o feed salvo já está em `result` desde a primeira tela.
    // Aqui só entram as listas locais secundárias. Rede na abertura só
    // se ainda não houver nenhuma notícia salva ou se as fontes tiverem
    // mudado desde o cache; idade do cache nunca recarrega sozinha.
    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            InitialData(
                customSources = customSourcesStore.load(),
                saved = savedStore.load(),
                readItems = readStore.load(),
                keywords = keywordStore.load(),
                downloadedLinks = offlineStore.downloadedLinks(),
                sourceHealth = sourceHealthStore.load()
            )
        }
        customSources = loaded.customSources
        saved = loaded.saved
        readItems = loaded.readItems
        keywords = loaded.keywords
        downloadedLinks = loaded.downloadedLinks
        sourceHealth = loaded.sourceHealth
        initialDataLoaded = true
        val initialSources = NewsSources.all + loaded.customSources
            .filter { it.enabled }.map { it.toSourceConfig() }
        if (initialCachedResult == null ||
            !repository.cachedFeedMatchesSources(initialSources)
        ) {
            loading = result == null
            refresh(force = false, sourcesOverride = initialSources)
        } else {
            loading = false
            // A lista salva aparece na hora; se já tem mais de
            // AUTO_REFRESH_AFTER_MILLIS, uma varredura roda em segundo
            // plano e as notícias novas entram por cima, sem spinner.
            val cacheAge = System.currentTimeMillis() -
                (initialCachedResult?.fetchedAtMillis ?: 0L)
            if (cacheAge > AUTO_REFRESH_AFTER_MILLIS) {
                refresh(force = true, sourcesOverride = initialSources)
            }
        }
    }

    // Toque na notificação de palavra seguida: abre no filtro Seguindo.
    LaunchedEffect(followingRequest) {
        if (followingRequest > 0) {
            selected = null
            tab = AppTab.INICIO
            followingOnly = true
        }
    }

    fun updateCustomSources(updated: List<CustomSource>) {
        customSources = updated
        scope.launch(Dispatchers.IO) { customSourcesStore.save(updated) }
        val updatedActive = NewsSources.all + updated
            .filter { it.enabled }.map { it.toSourceConfig() }
        if (sourceFilter != null &&
            updatedActive.none { it.name == sourceFilter }
        ) {
            sourceFilter = null
        }
        refresh(force = true, sourcesOverride = updatedActive)
    }

    fun downloadForOffline(item: NewsItem, savedSnapshot: List<NewsItem>) {
        scope.launch {
            runCatching { articleRepository.load(item) }
                .onSuccess { content ->
                    // Só guarda se o item continuar salvo.
                    if (savedSnapshot.any { it.link == item.link }) {
                        downloadedLinks = withContext(Dispatchers.IO) {
                            offlineStore.save(item.link, content)
                            offlineStore.downloadedLinks()
                        }
                    }
                }
            // Falha de download não perde o item salvo: ele fica sem o
            // selo "baixado" e pode ser baixado ao abrir com internet.
        }
    }

    fun toggleSaved(item: NewsItem) {
        if (saved.any { it.link == item.link }) {
            val updated = saved.filterNot { it.link == item.link }
            saved = updated
            scope.launch(Dispatchers.IO) {
                savedStore.save(updated)
                offlineStore.remove(item.link)
                downloadedLinks = offlineStore.downloadedLinks()
            }
        } else {
            val updated = listOf(item) + saved
            saved = updated
            scope.launch(Dispatchers.IO) { savedStore.save(updated) }
            downloadForOffline(item, updated)
        }
    }

    fun onReaderContentLoaded(item: NewsItem, content: ArticleContent) {
        if (saved.any { it.link == item.link } && item.link !in downloadedLinks) {
            scope.launch(Dispatchers.IO) {
                offlineStore.save(item.link, content)
                downloadedLinks = offlineStore.downloadedLinks()
            }
        }
    }

    fun updateKeywords(updated: List<String>) {
        keywords = updated
        scope.launch(Dispatchers.IO) { keywordStore.save(updated) }
        if (updated.isEmpty()) followingOnly = false
    }

    fun markRead(item: NewsItem) {
        if (readItems.none { it.link == item.link }) {
            val updated = (listOf(item) + readItems).take(300)
            readItems = updated
            scope.launch(Dispatchers.IO) { readStore.save(updated) }
        }
    }

    fun markUnread(item: NewsItem) {
        val updated = readItems.filterNot { it.link == item.link }
        readItems = updated
        scope.launch(Dispatchers.IO) { readStore.save(updated) }
    }

    fun open(item: NewsItem) {
        markRead(item)
        selected = item
    }

    val savedLinks = remember(saved) { saved.map { it.link }.toSet() }
    val readLinks = remember(readItems) { readItems.map { it.link }.toSet() }
    val feedCountsBySource = remember(result) {
        result?.items.orEmpty().groupingBy { it.sourceName }.eachCount()
    }

    BackHandler(enabled = selected != null) { selected = null }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val selectedItem = selected
                    if (selectedItem != null) {
                        SourceNameLabel(
                            sourceName = selectedItem.sourceName,
                            style = MaterialTheme.typography.labelLarge
                        )
                    } else {
                        BrandTitle()
                    }
                },
                navigationIcon = {
                    if (selected != null) {
                        IconButton(onClick = { selected = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                        }
                    }
                },
                actions = {
                    if (selected == null && tab == AppTab.INICIO) {
                        IconButton(onClick = { refresh(force = true) }, enabled = !refreshing && !loading) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Atualizar notícias")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            if (selected == null) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    AppTab.entries.forEach { item ->
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { tab = item },
                            icon = { Icon(item.icon, contentDescription = item.label) },
                            label = {
                                Text(
                                    item.label,
                                    maxLines = 1,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (tab == item) {
                                        FontWeight.Bold
                                    } else {
                                        FontWeight.Medium
                                    }
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        )
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val current = selected
            when {
                current != null -> ReaderScreen(
                    item = current,
                    settings = settings,
                    articleRepository = articleRepository,
                    onSettingsChange = ::handleSettingsChange,
                    isSaved = current.link in savedLinks,
                    onToggleSaved = { toggleSaved(current) },
                    offlineContentLoader = {
                        withContext(Dispatchers.IO) {
                            offlineStore.load(current.link)
                        }
                    },
                    initialFractionLoader = {
                        withContext(Dispatchers.IO) {
                            positionStore.loadReaderFraction(current.link)
                        }
                    },
                    onFractionChange = { fraction ->
                        scope.launch(Dispatchers.IO) {
                            positionStore.saveReaderFraction(current.link, fraction)
                        }
                    },
                    onContentLoaded = { content ->
                        onReaderContentLoaded(current, content)
                    }
                )

                // Com feed salvo, a lista aparece mesmo enquanto as
                // listas secundárias ainda carregam em background.
                !initialDataLoaded && result == null -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }

                tab == AppTab.INICIO -> HomeScreen(
                    result = result,
                    loading = loading,
                    refreshing = refreshing,
                    query = query,
                    onQueryChange = { query = it },
                    searchPeriod = searchPeriod,
                    onSearchPeriodChange = { searchPeriod = it },
                    onlyUnread = onlyUnread,
                    onOnlyUnreadChange = { onlyUnread = it },
                    categoryFilter = categoryFilter,
                    onCategoryChange = { categoryFilter = it },
                    sourceFilter = sourceFilter,
                    onSourceChange = { sourceFilter = it },
                    sourceNames = activeSourceNames,
                    savedLinks = savedLinks,
                    readLinks = readLinks,
                    onToggleSaved = ::toggleSaved,
                    onMarkUnread = ::markUnread,
                    onOpen = ::open,
                    onRetry = { refresh(force = true) },
                    listState = feedListState,
                    keywords = keywords,
                    followingOnly = followingOnly,
                    onFollowingChange = { followingOnly = it },
                    downloadedLinks = downloadedLinks,
                    refreshProgress = refreshProgress,
                    initialVisibleCount = maxOf(
                        60, initialFeedPosition.first + 40
                    ),
                    hideRead = settings.hideReadOnHome,
                    onHideReadChange = { hide ->
                        handleSettingsChange(settings.copy(hideReadOnHome = hide))
                    },
                    onOpenSourceHealth = { tab = AppTab.CONFIGURACOES }
                )

                tab == AppTab.LER_MAIS_TARDE -> SavedListScreen(
                    title = "Ler mais tarde",
                    emptyMessage = "Nada salvo ainda. Toque no marcador de uma notícia para ler depois.",
                    items = saved,
                    savedLinks = savedLinks,
                    readLinks = readLinks,
                    onToggleSaved = ::toggleSaved,
                    onMarkUnread = ::markUnread,
                    onOpen = ::open,
                    downloadedLinks = downloadedLinks,
                    keywords = keywords
                )

                tab == AppTab.LIDAS -> SavedListScreen(
                    title = "Lidas",
                    emptyMessage = "Você ainda não leu nenhuma notícia por aqui.",
                    items = readItems,
                    savedLinks = savedLinks,
                    readLinks = readLinks,
                    onToggleSaved = ::toggleSaved,
                    onMarkUnread = ::markUnread,
                    onOpen = ::open,
                    downloadedLinks = downloadedLinks,
                    keywords = keywords
                )

                else -> SettingsScreen(
                    settings = settings,
                    onSettingsChange = ::handleSettingsChange,
                    customSources = customSources,
                    onCustomSourcesChange = ::updateCustomSources,
                    keywords = keywords,
                    onKeywordsChange = ::updateKeywords,
                    sourceNames = activeSourceNames,
                    sourceHealth = sourceHealth,
                    feedCountsBySource = feedCountsBySource,
                    refreshing = refreshing || loading,
                    onRefreshSources = { refresh(force = true) }
                )
            }
        }
    }
}

private data class HomeDerived(
    val groups: List<NewsGroup>,
    val briefing: List<BriefingEntry>,
    val sourceCounts: Map<String, Int>,
    val filteredCount: Int,
    val visibleCount: Int,
    val followedKeywordByPrimary: Map<String, String>
)

/**
 * Filtro + agrupamento + briefing + contagens do feed inteiro. Roda em
 * Dispatchers.Default: fazer isso na composição (até ~960 itens, com
 * normalização de texto por item) era a principal causa do travamento.
 */
private fun computeHomeDerived(
    result: NewsResult?,
    query: String,
    searchPeriod: SearchPeriod,
    onlyUnread: Boolean,
    categoryFilter: CategoryFilter,
    sourceFilter: String?,
    readLinks: Set<String>,
    keywords: List<String>,
    followingOnly: Boolean,
    hideRead: Boolean
): HomeDerived {
    val items = result?.items.orEmpty()
    val terms = searchTerms(query)
    val periodFilter = SearchPeriodFilter(searchPeriod)
    val keywordMatcher = KeywordMatcher(keywords)
    val filtered = items.filter { item ->
        val categoryOk = categoryFilter.category == null ||
            item.category == categoryFilter.category
        val sourceOk = sourceFilter == null || item.sourceName == sourceFilter
        val queryOk = matchesSearchTerms(item, terms)
        val periodOk = periodFilter.matches(item)
        val unreadOk = !onlyUnread || item.link !in readLinks
        val followingOk = !followingOnly || keywordMatcher.match(item) != null
        categoryOk && sourceOk && queryOk && periodOk && unreadOk && followingOk
    }
    // Ocultar lidas só afeta a tela inicial; a aba Lidas mantém o histórico.
    val visible = if (hideRead) {
        filtered.filterNot { it.link in readLinks }
    } else {
        filtered
    }
    // Mesma notícia em fontes diferentes vira um card só, com "+N fontes".
    val groups = groupSimilarNews(visible, readLinks)
    // Briefing do dia: só na tela inicial sem busca/filtros, para não
    // poluir resultado de busca. Reusa os grupos já calculados em vez de
    // reagrupar o feed inteiro uma segunda vez.
    val briefingActive = query.isBlank() && !followingOnly && !onlyUnread &&
        searchPeriod == SearchPeriod.TUDO &&
        categoryFilter == CategoryFilter.TODAS && sourceFilter == null
    val briefing = if (!briefingActive) {
        emptyList()
    } else {
        buildDailyBriefing(
            items = visible,
            keywords = keywords,
            readLinks = readLinks,
            hideRead = false,
            precomputedGroups = groups
        )
    }
    val followedKeywordByPrimary = if (keywordMatcher.isEmpty) {
        emptyMap()
    } else {
        groups.mapNotNull { group ->
            group.all.firstNotNullOfOrNull { keywordMatcher.match(it) }
                ?.let { group.primary.link to it }
        }.toMap()
    }
    return HomeDerived(
        groups = groups,
        briefing = briefing,
        sourceCounts = items.groupingBy { it.sourceName }.eachCount(),
        filteredCount = filtered.size,
        visibleCount = visible.size,
        followedKeywordByPrimary = followedKeywordByPrimary
    )
}

/**
 * Filtro de fontes recolhido: um chip compacto com a fonte selecionada
 * (na cor dela) que expande um menu com Todas + cada fonte, cor e
 * contagem. Selecionar fecha o menu. Antes eram 13 chips sempre visíveis
 * ocupando uma faixa inteira da tela.
 */
@Composable
private fun SourceFilterMenu(
    sourceNames: List<String>,
    sourceCounts: Map<String, Int>,
    totalCount: Int,
    selectedSource: String?,
    onSourceChange: (String?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val brand = selectedSource?.let { sourceBrandColor(it) }
    Box {
        FilterChip(
            selected = selectedSource != null,
            onClick = { expanded = true },
            leadingIcon = if (brand != null) {
                {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(brand, CircleShape)
                    )
                }
            } else {
                null
            },
            trailingIcon = {
                Icon(
                    imageVector = if (expanded) {
                        Icons.Filled.ExpandLess
                    } else {
                        Icons.Filled.ExpandMore
                    },
                    contentDescription = "Escolher fonte",
                    modifier = Modifier.size(18.dp)
                )
            },
            colors = if (brand != null) {
                FilterChipDefaults.filterChipColors(
                    containerColor = brand.copy(alpha = 0.14f),
                    labelColor = brand,
                    selectedContainerColor = brand.copy(alpha = 0.22f),
                    selectedLabelColor = brand
                )
            } else {
                FilterChipDefaults.filterChipColors()
            },
            label = {
                Text(
                    text = if (selectedSource == null) {
                        "Fontes: Todas ($totalCount)"
                    } else {
                        "Fonte: $selectedSource (${sourceCounts[selectedSource] ?: 0})"
                    },
                    maxLines = 1
                )
            }
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 264.dp, max = 340.dp)
        ) {
            DropdownMenuItem(
                text = { Text("Todas as fontes ($totalCount)") },
                leadingIcon = {
                    if (selectedSource == null) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Spacer(Modifier.size(18.dp))
                    }
                },
                onClick = {
                    onSourceChange(null)
                    expanded = false
                }
            )
            sourceNames.forEach { name ->
                val sourceBrand = sourceBrandColor(name)
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(
                                        sourceBrand
                                            ?: MaterialTheme.colorScheme.primary,
                                        CircleShape
                                    )
                            )
                            Text(
                                text = name,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = sourceBrand
                                    ?: MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (selectedSource == name) {
                                    FontWeight.Bold
                                } else {
                                    FontWeight.Normal
                                }
                            )
                            Text(
                                text = "${sourceCounts[name] ?: 0}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    leadingIcon = {
                        if (selectedSource == name) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Spacer(Modifier.size(18.dp))
                        }
                    },
                    onClick = {
                        onSourceChange(name)
                        expanded = false
                    }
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
    searchPeriod: SearchPeriod,
    onSearchPeriodChange: (SearchPeriod) -> Unit,
    onlyUnread: Boolean,
    onOnlyUnreadChange: (Boolean) -> Unit,
    categoryFilter: CategoryFilter,
    onCategoryChange: (CategoryFilter) -> Unit,
    sourceFilter: String?,
    onSourceChange: (String?) -> Unit,
    sourceNames: List<String>,
    savedLinks: Set<String>,
    readLinks: Set<String>,
    onToggleSaved: (NewsItem) -> Unit,
    onMarkUnread: (NewsItem) -> Unit,
    onOpen: (NewsItem) -> Unit,
    onRetry: () -> Unit,
    listState: LazyListState,
    keywords: List<String>,
    followingOnly: Boolean,
    onFollowingChange: (Boolean) -> Unit,
    downloadedLinks: Set<String>,
    refreshProgress: RefreshProgress? = null,
    initialVisibleCount: Int = 60,
    hideRead: Boolean = false,
    onHideReadChange: (Boolean) -> Unit = {},
    onOpenSourceHealth: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val searchHistoryStore = remember { SearchHistoryStore(context) }
    var searchHistory by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(searchHistoryStore) {
        searchHistory = withContext(Dispatchers.IO) { searchHistoryStore.load() }
    }

    fun recordSearchHistory() {
        if (query.isBlank()) return
        val snapshot = query
        scope.launch(Dispatchers.IO) {
            searchHistory = searchHistoryStore.add(snapshot)
        }
    }

    // Derivado em background; enquanto recalcula, a lista anterior fica na
    // tela em vez de travar ou piscar vazia.
    var derived by remember { mutableStateOf<HomeDerived?>(null) }
    LaunchedEffect(
        result, query, searchPeriod, onlyUnread, categoryFilter,
        sourceFilter, readLinks, keywords, followingOnly, hideRead
    ) {
        if (query.isNotBlank()) delay(180L)
        derived = withContext(Dispatchers.Default) {
            computeHomeDerived(
                result = result,
                query = query,
                searchPeriod = searchPeriod,
                onlyUnread = onlyUnread,
                categoryFilter = categoryFilter,
                sourceFilter = sourceFilter,
                readLinks = readLinks,
                keywords = keywords,
                followingOnly = followingOnly,
                hideRead = hideRead
            )
        }
    }
    // Antes do agrupamento/briefing em background terminar, a lista
    // salva já aparece simples, na ordem do cache. O derivado completo
    // substitui esta prévia sem tela vazia/carregando por cima.
    val immediateDerived = remember(result) {
        result?.takeIf { it.items.isNotEmpty() }?.let { savedResult ->
            HomeDerived(
                groups = savedResult.items.map { NewsGroup(it) },
                briefing = emptyList(),
                sourceCounts = savedResult.items
                    .groupingBy { it.sourceName }.eachCount(),
                filteredCount = savedResult.items.size,
                visibleCount = savedResult.items.size,
                followedKeywordByPrimary = emptyMap()
            )
        }
    }
    val currentDerived = derived ?: immediateDerived
    val groups = currentDerived?.groups.orEmpty()
    val briefing = currentDerived?.briefing.orEmpty()
    val sourceCounts = currentDerived?.sourceCounts.orEmpty()

    // Paginação visual: todos os itens continuam acessíveis rolando, mas a
    // LazyColumn só compõe/mede em lotes em vez de montar ~960 cards.
    val filterSignature = remember(
        query, searchPeriod, onlyUnread, categoryFilter,
        sourceFilter, followingOnly, hideRead
    ) {
        listOf(
            query, searchPeriod.name, onlyUnread, categoryFilter.name,
            sourceFilter.orEmpty(), followingOnly, hideRead
        ).joinToString("|")
    }
    var visibleGroupCount by remember(filterSignature) {
        mutableStateOf(initialVisibleCount.coerceAtLeast(40))
    }
    var lastFilterSignature by remember { mutableStateOf(filterSignature) }
    LaunchedEffect(filterSignature) {
        if (lastFilterSignature != filterSignature) {
            lastFilterSignature = filterSignature
            visibleGroupCount = 60
            listState.scrollToItem(0)
        }
    }
    LaunchedEffect(listState, groups.size, visibleGroupCount) {
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        }.collect { lastVisibleIndex ->
            if (lastVisibleIndex >= visibleGroupCount - 8 &&
                visibleGroupCount < groups.size
            ) {
                visibleGroupCount += 40
            }
        }
    }
    val shownGroups = remember(groups, visibleGroupCount) {
        groups.take(visibleGroupCount)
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
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = Color.Transparent
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { recordSearchHistory() })
        )

        if (query.isBlank() && searchHistory.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item(key = "historico-label") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.History,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "  Recentes",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(searchHistory, key = { "historico-$it" }) { entry ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            onQueryChange(entry)
                            scope.launch(Dispatchers.IO) {
                                searchHistory = searchHistoryStore.add(entry)
                            }
                        },
                        label = { Text(entry, maxLines = 1) }
                    )
                }
                item(key = "historico-limpar") {
                    TextButton(onClick = {
                        searchHistory = emptyList()
                        scope.launch(Dispatchers.IO) { searchHistoryStore.clear() }
                    }) {
                        Text("Limpar")
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }

        // Uma faixa só de filtros: fontes recolhidas num menu expansível,
        // categoria/período/toggles rolando na horizontal.
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item(key = "filtro-fontes") {
                SourceFilterMenu(
                    sourceNames = sourceNames,
                    sourceCounts = sourceCounts,
                    totalCount = result?.items?.size ?: 0,
                    selectedSource = sourceFilter,
                    onSourceChange = onSourceChange
                )
            }
            items(CategoryFilter.entries, key = { "categoria-${it.name}" }) { filter ->
                FilterChip(
                    selected = categoryFilter == filter,
                    onClick = { onCategoryChange(filter) },
                    label = { Text(filter.label) }
                )
            }
            item(key = "filtro-seguindo") {
                FilterChip(
                    selected = followingOnly,
                    onClick = { onFollowingChange(!followingOnly) },
                    label = { Text("★ Seguindo") }
                )
            }
            item(key = "filtro-ocultar-lidas") {
                FilterChip(
                    selected = hideRead,
                    onClick = { onHideReadChange(!hideRead) },
                    label = { Text("Ocultar lidas") }
                )
            }
            items(SearchPeriod.entries, key = { "periodo-${it.name}" }) { period ->
                FilterChip(
                    selected = searchPeriod == period,
                    onClick = { onSearchPeriodChange(period) },
                    label = { Text(period.label) }
                )
            }
            item(key = "filtro-nao-lidas") {
                FilterChip(
                    selected = onlyUnread,
                    onClick = { onOnlyUnreadChange(!onlyUnread) },
                    label = { Text("Só não lidas") }
                )
            }
        }

        if (refreshing) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                val progress = refreshProgress
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = if (progress != null && progress.totalSources > 0) {
                            "  Atualizando fontes: " +
                                "${progress.completedSources} de " +
                                "${progress.totalSources}" +
                                (progress.lastSourceName?.let { " · $it" } ?: "")
                        } else {
                            "  Atualizando…"
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (progress != null && progress.totalSources > 0) {
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { progress.fraction },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        when {
            loading && result == null -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(
                            if (refreshProgress != null &&
                                refreshProgress.totalSources > 0
                            ) {
                                "Varrendo as páginas iniciais… " +
                                    "${refreshProgress.completedSources} de " +
                                    "${refreshProgress.totalSources} fontes"
                            } else {
                                "Varrendo as páginas iniciais…"
                            }
                        )
                    }
                }
            }

            result != null && result.items.isEmpty() -> {
                ErrorState(
                    message = "Não foi possível carregar as notícias. Verifique sua conexão e tente de novo.",
                    details = result.failureWarning().orEmpty(),
                    onRetry = onRetry
                )
            }

            currentDerived == null -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            currentDerived.visibleCount == 0 -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (hideRead && currentDerived.filteredCount > 0) {
                            "Nenhuma notícia não lida neste filtro. " +
                                "Desative \"Ocultar lidas\" para ver as já lidas."
                        } else if (followingOnly && keywords.isEmpty()) {
                            "Você ainda não segue nenhuma palavra. " +
                                "Adicione em Configurações, em Palavras seguidas."
                        } else if (query.isNotBlank()) {
                            "Nada encontrado para \"$query\" neste filtro."
                        } else if (searchPeriod != SearchPeriod.TUDO) {
                            "Nenhuma notícia com horário verificado neste " +
                                "período. Notícias sem horário confirmado " +
                                "aparecem em \"Tudo\"."
                        } else if (onlyUnread) {
                            "Nenhuma notícia não lida neste filtro."
                        } else {
                            "Nenhuma notícia neste filtro."
                        },
                        modifier = Modifier.padding(24.dp)
                    )
                }
            }

            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val warning = if (refreshing) {
                        null
                    } else {
                        result?.failureWarning()
                    }
                    if (!warning.isNullOrBlank()) {
                        item(key = "aviso-fontes", contentType = "aviso") {
                            Card(
                                modifier = Modifier.clickable(
                                    onClick = onOpenSourceHealth
                                ),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                                )
                            ) {
                                Text(
                                    text = "$warning Toque para ver a " +
                                        "saúde das fontes.",
                                    modifier = Modifier.padding(12.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                    if (briefing.isNotEmpty()) {
                        item(key = "briefing-do-dia", contentType = "briefing") {
                            DailyBriefingCard(
                                entries = briefing,
                                readLinks = readLinks,
                                onOpen = onOpen
                            )
                        }
                    }
                    itemsIndexed(
                        shownGroups,
                        key = { _, group -> group.primary.link },
                        contentType = { _, _ -> "noticia" }
                    ) { index, group ->
                        val item = group.primary
                        NewsCard(
                            featured = index == 0 && query.isBlank() &&
                                !item.imageUrl.isNullOrBlank(),
                            item = item,
                            isSaved = item.link in savedLinks,
                            isRead = item.link in readLinks,
                            onToggleSaved = { onToggleSaved(item) },
                            onMarkUnread = { onMarkUnread(item) },
                            onOpen = {
                                recordSearchHistory()
                                onOpen(item)
                            },
                            groupOthers = group.others,
                            savedLinks = savedLinks,
                            readLinks = readLinks,
                            onOpenOther = { other ->
                                recordSearchHistory()
                                onOpen(other)
                            },
                            onToggleSavedOther = onToggleSaved,
                            followedKeyword =
                                currentDerived.followedKeywordByPrimary[item.link],
                            isDownloaded = item.link in downloadedLinks
                        )
                    }
                    if (shownGroups.size < groups.size) {
                        item(key = "carregando-mais", contentType = "rodape") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    text = "  Mostrando ${shownGroups.size} de " +
                                        "${groups.size} notícias",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Cor de marca da fonte, ajustada para continuar legível no tema e na
 * paleta atuais. Null para fonte personalizada (usa a cor primária).
 */
@Composable
private fun sourceBrandColor(sourceName: String): Color? {
    val surface = MaterialTheme.colorScheme.surface
    return remember(sourceName, surface) {
        sourceBrandColorArgb(sourceName)?.let { argb ->
            readableSiteColor(Color(argb), surface)
        }
    }
}

/** Cor da fonte esmaecida para notícia lida, sem virar cinza total. */
@Composable
private fun mutedSourceColor(sourceName: String): Color {
    val brand = sourceBrandColor(sourceName)
        ?: return MaterialTheme.colorScheme.onSurfaceVariant
    val gray = MaterialTheme.colorScheme.onSurfaceVariant
    return remember(brand, gray) {
        Color(
            red = brand.red * 0.45f + gray.red * 0.55f,
            green = brand.green * 0.45f + gray.green * 0.55f,
            blue = brand.blue * 0.45f + gray.blue * 0.55f,
            alpha = 1f
        )
    }
}

/**
 * Selo com ponto + nome da fonte na cor característica do portal.
 * O fundo tingido deixa a cor visível mesmo quando o nome colorido
 * sozinho pareceria a cor primária do app. Fonte personalizada usa a
 * cor primária; notícia lida usa a cor esmaecida.
 */
@Composable
private fun SourceNameLabel(
    sourceName: String,
    modifier: Modifier = Modifier,
    isRead: Boolean = false,
    style: TextStyle = MaterialTheme.typography.labelMedium
) {
    val brand = sourceBrandColor(sourceName)
    val accent = when {
        isRead -> mutedSourceColor(sourceName)
        brand != null -> brand
        else -> MaterialTheme.colorScheme.primary
    }
    Row(
        modifier = modifier
            .background(accent.copy(alpha = if (isRead) 0.06f else 0.10f), RoundedCornerShape(999.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(accent, CircleShape)
        )
        Text(
            text = sourceName,
            style = style,
            color = accent,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Preto ou branco, o que tiver mais contraste sobre [background]. */
private fun readableOnColor(background: Color): Color =
    if (contrastRatio(Color.Black, background) >=
        contrastRatio(Color.White, background)
    ) {
        Color.Black
    } else {
        Color.White
    }


/**
 * Coil configurado para foto de notícia: cache de memória/disco, crossfade
 * curto e timeouts. Sem isso, cada card baixava/decodificava a foto no
 * tamanho original do portal e a rolagem travava; sem User-Agent/Accept,
 * parte dos CDNs recusava a imagem.
 */
private fun buildImageLoader(context: android.content.Context): ImageLoader {
    val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header(
                    "User-Agent",
                    "NoticiasHoje/0.6.6 (prototipo Android; leitor nativo com atribuicao da fonte)"
                )
                .header(
                    "Accept",
                    "image/avif,image/webp,image/apng,image/*,*/*;q=0.8"
                )
                .build()
            chain.proceed(request)
        }
        .build()
    return ImageLoader.Builder(context)
        .okHttpClient(httpClient)
        .memoryCache {
            MemoryCache.Builder(context)
                .maxSizePercent(0.18)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(context.cacheDir.resolve("image_cache"))
                .maxSizeBytes(128L * 1024 * 1024)
                .build()
        }
        .crossfade(150)
        // Foto de matéria tem URL estável; respeitar header de expiração
        // curto de CDN fazia baixar a mesma foto toda hora.
        .respectCacheHeaders(false)
        .build()
}

/**
 * Foto de card/leitor com tamanho-alvo de decodificação, placeholder
 * discreto na proporção final (sem salto de layout) e erro escondendo a
 * área inteira em vez de deixar espaço quebrado. [referer] é a URL da
 * matéria, como o navegador mandaria, para CDN com proteção anti-hotlink.
 */
@Composable
private fun NewsImage(
    url: String?,
    referer: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    targetWidthPx: Int = 900,
    targetHeightPx: Int = 506,
    aspectRatio: Float? = 16f / 9f,
    dynamicAspectRatio: Boolean = false,
    alpha: Float = 1f,
    colorFilter: ColorFilter? = null,
    caption: String? = null,
    captionHorizontalPadding: Dp = 0.dp
) {
    val context = LocalContext.current
    val normalizedUrl = remember(url, referer) {
        normalizeImageUrl(url, referer)
    }
    var failed by remember(normalizedUrl) { mutableStateOf(false) }
    var loadedAspectRatio by remember(normalizedUrl, aspectRatio) {
        mutableStateOf(aspectRatio ?: 1.6f)
    }
    val request = remember(
        context, normalizedUrl, referer, targetWidthPx, targetHeightPx
    ) {
        normalizedUrl?.let { imageUrl ->
            ImageRequest.Builder(context)
                .data(imageUrl)
                .size(targetWidthPx, targetHeightPx)
                .precision(Precision.INEXACT)
                .scale(Scale.FILL)
                .crossfade(150)
                .diskCacheKey(imageUrl)
                .memoryCacheKey("$imageUrl|${targetWidthPx}x$targetHeightPx")
                .apply {
                    if (!referer.isNullOrBlank() && referer.startsWith("http")) {
                        setHeader("Referer", referer)
                    }
                }
                .build()
        }
    }
    if (normalizedUrl == null || request == null || failed) return
    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(loadedAspectRatio.coerceIn(0.72f, 1.91f))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(alpha),
                contentScale = ContentScale.Crop,
                colorFilter = colorFilter,
                onSuccess = { state ->
                    if (dynamicAspectRatio) {
                        val size = state.painter.intrinsicSize
                        if (size.width > 0f && size.height > 0f) {
                            val ratio = (size.width / size.height)
                                .coerceIn(0.72f, 1.91f)
                            if (abs(ratio - loadedAspectRatio) > 0.02f) {
                                loadedAspectRatio = ratio
                            }
                        }
                    }
                },
                onError = { failed = true }
            )
        }
        caption?.takeIf { it.isNotBlank() }?.let { text ->
            Text(
                text = text,
                modifier = Modifier.padding(
                    horizontal = captionHorizontalPadding,
                    vertical = 8.dp
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Briefing do dia no topo do Início: as notícias mais importantes do
 * feed atual, agrupadas por editoria. Tocar abre no leitor nativo;
 * lida aparece em cinza, como nos cards.
 */
@Composable
private fun DailyBriefingCard(
    entries: List<BriefingEntry>,
    readLinks: Set<String>,
    onOpen: (NewsItem) -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        border = BorderStroke(1.dp, primary.copy(alpha = 0.25f))
    ) {
        Box(
            modifier = Modifier.background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        MaterialTheme.colorScheme.surfaceContainerLow
                    )
                )
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(primary, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.WbSunny,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Briefing do dia",
                            style = MaterialTheme.typography.titleLarge,
                            fontFamily = HeadlineFont,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Destaques, histórias em várias fontes e " +
                                "suas palavras seguidas.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                val bySection = remember(entries) { entries.groupBy { it.section } }
                bySection.forEach { (section, sectionEntries) ->
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .height(14.dp)
                                .background(primary, RoundedCornerShape(2.dp))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = section.label.uppercase(Locale("pt", "BR")),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.sp,
                            color = primary
                        )
                    }
                    sectionEntries.forEachIndexed { index, entry ->
                        val item = entry.item
                        val isRead = item.link in readLinks
                        if (index > 0) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant
                                    .copy(alpha = 0.45f)
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpen(item) }
                                .padding(vertical = 9.dp)
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontFamily = HeadlineFont,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isRead) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SourceNameLabel(
                                    sourceName = item.sourceName,
                                    isRead = isRead
                                )
                                val details = listOfNotNull(
                                    formatTime(
                                        item.publishedAtMillis,
                                        item.publishedAtVerified
                                    ),
                                    if (entry.group.sourceCount > 1) {
                                        "${entry.group.sourceCount} fontes"
                                    } else {
                                        null
                                    },
                                    entry.followedKeyword?.let { "★ $it" },
                                    if (isRead) "lida" else null
                                ).joinToString(" • ")
                                if (details.isNotBlank()) {
                                    Text(
                                        text = " • $details",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedListScreen(
    title: String,
    emptyMessage: String,
    items: List<NewsItem>,
    savedLinks: Set<String>,
    readLinks: Set<String>,
    onToggleSaved: (NewsItem) -> Unit,
    onMarkUnread: (NewsItem) -> Unit,
    onOpen: (NewsItem) -> Unit,
    downloadedLinks: Set<String> = emptySet(),
    keywords: List<String> = emptyList()
) {
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .background(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (title == "Lidas") {
                            Icons.Filled.DoneAll
                        } else {
                            Icons.Filled.Bookmark
                        },
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = HeadlineFont,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    emptyMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }
    var followedByLink by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(items, keywords) {
        followedByLink = withContext(Dispatchers.Default) {
            val matcher = KeywordMatcher(keywords)
            if (matcher.isEmpty) {
                emptyMap()
            } else {
                items.mapNotNull { item ->
                    matcher.match(item)?.let { item.link to it }
                }.toMap()
            }
        }
    }
    val listState = rememberLazyListState()
    var visibleCount by remember(title) { mutableStateOf(60) }
    LaunchedEffect(listState, items.size, visibleCount) {
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        }.collect { lastVisibleIndex ->
            if (lastVisibleIndex >= visibleCount - 8 &&
                visibleCount < items.size
            ) {
                visibleCount += 40
            }
        }
    }
    val shownItems = remember(items, visibleCount) { items.take(visibleCount) }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "titulo-lista", contentType = "titulo") {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = HeadlineFont,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (items.size == 1) "1 notícia" else "${items.size} notícias",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
        }
        items(
            shownItems,
            key = { it.link },
            contentType = { "noticia" }
        ) { item ->
            NewsCard(
                item = item,
                isSaved = item.link in savedLinks,
                isRead = item.link in readLinks,
                onToggleSaved = { onToggleSaved(item) },
                onMarkUnread = { onMarkUnread(item) },
                onOpen = { onOpen(item) },
                followedKeyword = followedByLink[item.link],
                isDownloaded = item.link in downloadedLinks
            )
        }
    }
}

private val readImageColorFilter: ColorFilter =
    ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.12f) })

@Composable
private fun NewsCard(
    item: NewsItem,
    isSaved: Boolean,
    isRead: Boolean,
    onToggleSaved: () -> Unit,
    onMarkUnread: () -> Unit,
    onOpen: () -> Unit,
    groupOthers: List<NewsItem> = emptyList(),
    savedLinks: Set<String> = emptySet(),
    readLinks: Set<String> = emptySet(),
    onOpenOther: (NewsItem) -> Unit = {},
    onToggleSavedOther: (NewsItem) -> Unit = {},
    followedKeyword: String? = null,
    isDownloaded: Boolean = false,
    featured: Boolean = false
) {
    var groupExpanded by remember(item.link) { mutableStateOf(false) }
    // Notícia lida fica em cinza: textos esmaecidos e imagem dessaturada.
    val titleColor = if (isRead) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant
        .copy(alpha = if (isRead) 0.65f else 1f)
    // Nome da fonte em selo na cor de marca do portal (ajustada ao
    // tema); notícia lida usa a mesma cor esmaecida.

    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(
            1.dp,
            if (followedKeyword != null && !isRead) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            }
        ),
        colors = if (followedKeyword != null && !isRead) {
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer
            )
        } else {
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        }
    ) {
        Column {
            if (!item.imageUrl.isNullOrBlank()) {
                NewsImage(
                    url = item.imageUrl,
                    referer = item.link,
                    contentDescription = null,
                    modifier = Modifier.fillMaxWidth(),
                    targetWidthPx = if (featured) 1200 else 900,
                    targetHeightPx = if (featured) 675 else 506,
                    aspectRatio = if (featured) 3f / 2f else 16f / 9f,
                    alpha = if (isRead) 0.72f else 1f,
                    colorFilter = if (isRead) readImageColorFilter else null
                )
            }
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SourceNameLabel(
                        sourceName = item.sourceName,
                        isRead = isRead,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.weight(1f))
                    if (isRead) {
                        IconButton(onClick = onMarkUnread, modifier = Modifier.size(36.dp)) {
                            Icon(
                                Icons.Filled.MarkEmailUnread,
                                contentDescription = "Marcar como não lida",
                                tint = secondaryColor
                            )
                        }
                    }
                    IconButton(onClick = onToggleSaved, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = if (isSaved) {
                                Icons.Filled.Bookmark
                            } else {
                                Icons.Filled.BookmarkBorder
                            },
                            contentDescription = if (isSaved) {
                                "Remover de Ler mais tarde"
                            } else {
                                "Salvar para ler mais tarde"
                            },
                            tint = if (isRead) secondaryColor else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Text(
                    text = item.title,
                    style = if (featured) {
                        MaterialTheme.typography.headlineSmall
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    fontFamily = HeadlineFont,
                    fontWeight = FontWeight.Bold,
                    lineHeight = if (featured) 32.sp else 24.sp,
                    color = titleColor
                )
                if (item.summary.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = item.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondaryColor,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(8.dp))
                val metaRest = remember(item, isRead) {
                    listOfNotNull(
                        formatTime(item.publishedAtMillis, item.publishedAtVerified),
                        if (item.fromFallback) "via fonte alternativa" else null,
                        if (isRead) "lida" else null
                    ).joinToString(" • ")
                }
                val categoryColor = if (isRead) {
                    secondaryColor
                } else {
                    MaterialTheme.colorScheme.primary
                }
                Text(
                    text = buildAnnotatedString {
                        withStyle(
                            SpanStyle(
                                color = categoryColor,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            )
                        ) {
                            append(item.category.label.uppercase(Locale("pt", "BR")))
                        }
                        if (metaRest.isNotEmpty()) append("   •   $metaRest")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryColor
                )
                if (followedKeyword != null || isDownloaded || groupOthers.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (followedKeyword != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.Star,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = " $followedKeyword",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (isDownloaded) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = secondaryColor
                                )
                                Text(
                                    text = " baixado",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = secondaryColor
                                )
                            }
                        }
                        if (groupOthers.isNotEmpty()) {
                            TextButton(
                                onClick = { groupExpanded = !groupExpanded },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    if (groupExpanded) {
                                        "Ocultar fontes"
                                    } else {
                                        "+${groupOthers.size} fontes"
                                    }
                                )
                                Icon(
                                    imageVector = if (groupExpanded) {
                                        Icons.Filled.ExpandLess
                                    } else {
                                        Icons.Filled.ExpandMore
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                if (groupExpanded && groupOthers.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider()
                    groupOthers.forEach { other ->
                        val otherRead = other.link in readLinks
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenOther(other) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                SourceNameLabel(
                                    sourceName = other.sourceName,
                                    isRead = otherRead
                                )
                                Text(
                                    text = other.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (otherRead) {
                                        secondaryColor
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                formatTime(other.publishedAtMillis, other.publishedAtVerified)?.let { time ->
                                    Text(
                                        text = if (otherRead) "$time • lida" else time,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = secondaryColor
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onToggleSavedOther(other) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (other.link in savedLinks) {
                                        Icons.Filled.Bookmark
                                    } else {
                                        Icons.Filled.BookmarkBorder
                                    },
                                    contentDescription = "Salvar ${other.sourceName} para ler mais tarde",
                                    tint = secondaryColor
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SettingsScreen(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    customSources: List<CustomSource>,
    onCustomSourcesChange: (List<CustomSource>) -> Unit,
    keywords: List<String>,
    onKeywordsChange: (List<String>) -> Unit,
    sourceNames: List<String> = NewsSources.all.map { it.name },
    sourceHealth: List<SourceHealth> = emptyList(),
    feedCountsBySource: Map<String, Int> = emptyMap(),
    refreshing: Boolean = false,
    onRefreshSources: () -> Unit = {}
) {
    var newKeyword by remember { mutableStateOf("") }
    var keywordError by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    var alertPermissionError by remember { mutableStateOf<String?>(null) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            alertPermissionError = null
            onSettingsChange(settings.copy(keywordAlertsEnabled = true))
        } else {
            alertPermissionError =
                "Sem a permissão de notificações, os alertas não podem avisar."
        }
    }
    var newSourceName by remember { mutableStateOf("") }
    var newSourceUrl by remember { mutableStateOf("") }
    var sourceError by remember { mutableStateOf<String?>(null) }

    fun addSource() {
        val normalized = normalizeHomepageUrl(newSourceUrl)
        if (normalized == null) {
            sourceError = "Endereço inválido. Exemplo: exemplo.com ou https://exemplo.com/noticias"
            return
        }
        val duplicate = customSources.any { it.homepageUrl == normalized } ||
            NewsSources.all.any { it.homepageUrl == normalized }
        if (duplicate) {
            sourceError = "Essa fonte já está na lista."
            return
        }
        val name = newSourceName.trim().ifBlank { suggestedSourceName(normalized) }
        if (customSources.any { it.name.equals(name, ignoreCase = true) } ||
            NewsSources.all.any { it.name.equals(name, ignoreCase = true) }
        ) {
            sourceError = "Já existe uma fonte com esse nome. Escolha outro nome."
            return
        }
        sourceError = null
        newSourceName = ""
        newSourceUrl = ""
        onCustomSourcesChange(customSources + CustomSource(name, normalized, enabled = true))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "Configurações",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        SettingsSectionTitle("Tema")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ThemeMode.entries) { mode ->
                FilterChip(
                    selected = settings.themeMode == mode,
                    onClick = { onSettingsChange(settings.copy(themeMode = mode)) },
                    label = { Text(mode.label) }
                )
            }
        }

        SettingsSectionTitle("Cor do app")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ColorPalette.entries) { palette ->
                FilterChip(
                    selected = settings.colorPalette == palette,
                    onClick = { onSettingsChange(settings.copy(colorPalette = palette)) },
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .background(palettePreviewColor(palette), CircleShape)
                        )
                    },
                    label = { Text(palette.label) }
                )
            }
        }
        Text(
            text = "A cor vale para o app inteiro, no tema claro e no escuro.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        SettingsSectionTitle("Fonte do leitor")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ReaderFont.entries) { font ->
                FilterChip(
                    selected = settings.readerFont == font,
                    onClick = { onSettingsChange(settings.copy(readerFont = font)) },
                    label = { Text(font.label, fontFamily = font.family) }
                )
            }
        }

        SettingsSectionTitle(
            "Tamanho do texto do leitor: ${(settings.readerFontScale * 100).roundToInt()}%"
        )
        Slider(
            value = settings.readerFontScale,
            onValueChange = { onSettingsChange(settings.copy(readerFontScale = it)) },
            valueRange = 0.85f..1.5f,
            steps = 12
        )
        Card {
            Text(
                text = "Exemplo de leitura: a notícia aparece assim, no tamanho e na fonte escolhidos.",
                modifier = Modifier.padding(14.dp),
                fontFamily = settings.readerFont.family,
                fontSize = (19 * settings.readerFontScale).sp,
                lineHeight = (32 * settings.readerFontScale).sp
            )
        }

        HorizontalDivider()
        SettingsSectionTitle("Palavras seguidas")
        Text(
            text = "Notícias com essas palavras no título ou resumo ganham " +
                "destaque na lista e aparecem no filtro ★ Seguindo.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = newKeyword,
                onValueChange = { newKeyword = it },
                modifier = Modifier.weight(1f),
                label = { Text("Palavra ou frase") },
                placeholder = { Text("Ex.: Flamengo, tecnologia") },
                singleLine = true,
                isError = keywordError != null,
                supportingText = {
                    if (keywordError != null) Text(keywordError!!)
                }
            )
            Button(onClick = {
                val keyword = newKeyword.trim()
                when {
                    keyword.length < 2 ->
                        keywordError = "Digite pelo menos 2 letras."
                    keywords.any { it.equals(keyword, ignoreCase = true) } ->
                        keywordError = "Você já segue essa palavra."
                    keywords.size >= KeywordStore.MAX_KEYWORDS ->
                        keywordError = "Limite de ${KeywordStore.MAX_KEYWORDS} palavras."
                    else -> {
                        keywordError = null
                        newKeyword = ""
                        onKeywordsChange(keywords + keyword)
                    }
                }
            }) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("  Seguir")
            }
        }
        if (keywords.isEmpty()) {
            Text(
                "Nenhuma palavra seguida ainda.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(keywords) { keyword ->
                    FilterChip(
                        selected = true,
                        onClick = {
                            onKeywordsChange(keywords.filterNot { it == keyword })
                        },
                        label = { Text("★ $keyword  ✕") }
                    )
                }
            }
            Text(
                "Toque numa palavra para deixar de seguir.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Alertas de palavras seguidas",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = "Uma notificação quando aparecer notícia nova com " +
                        "uma palavra seguida. Desligado por padrão.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = settings.keywordAlertsEnabled,
                onCheckedChange = { enabled ->
                    when {
                        !enabled -> {
                            alertPermissionError = null
                            onSettingsChange(
                                settings.copy(keywordAlertsEnabled = false)
                            )
                        }
                        canPostNotifications(context) -> {
                            alertPermissionError = null
                            onSettingsChange(
                                settings.copy(keywordAlertsEnabled = true)
                            )
                        }
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                            notificationPermissionLauncher.launch(
                                Manifest.permission.POST_NOTIFICATIONS
                            )
                        else -> onSettingsChange(
                            settings.copy(keywordAlertsEnabled = true)
                        )
                    }
                }
            )
        }
        if (alertPermissionError != null) {
            Text(
                alertPermissionError!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        HorizontalDivider()
        SettingsSectionTitle("Lista inicial")
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Ocultar notícias já lidas",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = "Some da tela inicial, mas continua na aba Lidas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = settings.hideReadOnHome,
                onCheckedChange = { hide ->
                    onSettingsChange(settings.copy(hideReadOnHome = hide))
                }
            )
        }
        HorizontalDivider()
        SourceHealthSection(
            sourceNames = sourceNames,
            sourceHealth = sourceHealth,
            feedCountsBySource = feedCountsBySource,
            refreshing = refreshing,
            onRefresh = onRefreshSources
        )

        HorizontalDivider()
        SettingsSectionTitle("Minhas fontes")
        Text(
            text = "Adicione qualquer site de notícias: o app varre a página inicial dele " +
                "e as manchetes entram no feed e no filtro por fonte.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = newSourceName,
            onValueChange = { newSourceName = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Nome da fonte (opcional)") },
            placeholder = { Text("Ex.: Meu Jornal") },
            singleLine = true
        )
        OutlinedTextField(
            value = newSourceUrl,
            onValueChange = { newSourceUrl = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Endereço do site") },
            placeholder = { Text("Ex.: exemplo.com ou https://exemplo.com/noticias") },
            singleLine = true,
            isError = sourceError != null,
            supportingText = {
                if (sourceError != null) Text(sourceError!!)
            }
        )
        Button(onClick = ::addSource, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("  Adicionar fonte")
        }

        if (customSources.isEmpty()) {
            Text(
                "Nenhuma fonte personalizada ainda.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            customSources.forEach { source ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            SourceNameLabel(
                                sourceName = source.name,
                                isRead = !source.enabled,
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                source.homepageUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = source.enabled,
                            onCheckedChange = { enabled ->
                                onCustomSourcesChange(
                                    customSources.map {
                                        if (it.homepageUrl == source.homepageUrl) {
                                            it.copy(enabled = enabled)
                                        } else {
                                            it
                                        }
                                    }
                                )
                            }
                        )
                        IconButton(
                            onClick = {
                                onCustomSourcesChange(
                                    customSources.filterNot {
                                        it.homepageUrl == source.homepageUrl
                                    }
                                )
                            }
                        ) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = "Remover fonte ${source.name}"
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider()
        SettingsSectionTitle("Fontes do app")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NewsSources.all.forEach { source ->
                SourceNameLabel(sourceName = source.name)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/**
 * Saúde das fontes: último estado conhecido de cada fonte ativa
 * (inclusive personalizadas), com problemas primeiro. Abrir a seção
 * não dispara varredura; "Atualizar agora" reaproveita a atualização
 * normal do feed.
 */
@Composable
private fun SourceHealthSection(
    sourceNames: List<String>,
    sourceHealth: List<SourceHealth>,
    feedCountsBySource: Map<String, Int>,
    refreshing: Boolean,
    onRefresh: () -> Unit
) {
    val healthByName = remember(sourceHealth) {
        sourceHealth.associateBy { it.sourceName }
    }
    val rows = remember(sourceNames, healthByName) {
        sourceNames.map { name ->
            healthByName[name] ?: SourceHealth(sourceName = name)
        }.sortedWith(
            compareBy<SourceHealth> { health ->
                when (health.status) {
                    SourceHealthStatus.FAILED -> 0
                    SourceHealthStatus.NOT_UPDATED -> 1
                    SourceHealthStatus.FALLBACK -> 2
                    SourceHealthStatus.OK -> 3
                }
            }.thenBy { sourceNames.indexOf(it.sourceName) }
        )
    }
    val okCount = rows.count {
        it.status == SourceHealthStatus.OK ||
            it.status == SourceHealthStatus.FALLBACK
    }
    val failedCount = rows.count { it.status == SourceHealthStatus.FAILED }

    SettingsSectionTitle("Saúde das fontes")
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = when {
                rows.isEmpty() -> "Nenhuma fonte ativa."
                failedCount > 0 ->
                    "$okCount de ${rows.size} fontes atualizaram · " +
                        "$failedCount com problema"
                okCount == rows.size ->
                    "${rows.size} de ${rows.size} fontes ok"
                else -> "$okCount de ${rows.size} fontes atualizaram"
            },
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(onClick = onRefresh, enabled = !refreshing) {
            if (refreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp
                )
                Text("  Atualizando…")
            } else {
                Icon(
                    Icons.Filled.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Text("  Atualizar agora")
            }
        }
    }
    rows.forEach { health ->
        val statusText = when (health.status) {
            SourceHealthStatus.OK -> "Ok"
            SourceHealthStatus.FALLBACK -> "Via fonte alternativa"
            SourceHealthStatus.FAILED -> "Falhou"
            SourceHealthStatus.NOT_UPDATED -> "Ainda não atualizou"
        }
        val statusColor = when (health.status) {
            SourceHealthStatus.OK -> MaterialTheme.colorScheme.primary
            SourceHealthStatus.FALLBACK -> MaterialTheme.colorScheme.tertiary
            SourceHealthStatus.FAILED -> MaterialTheme.colorScheme.error
            SourceHealthStatus.NOT_UPDATED ->
                MaterialTheme.colorScheme.onSurfaceVariant
        }
        val feedCount = feedCountsBySource[health.sourceName] ?: 0
        val countsText = if (health.fetchedItemCount != null) {
            "Trouxe ${health.fetchedItemCount} na última varredura · " +
                "$feedCount no feed"
        } else {
            "$feedCount no feed"
        }
        val successText = health.lastSuccessAtMillis?.let { millis ->
            formatTime(millis, verified = true)?.let { "Último sucesso $it" }
        }
        val attemptText = if (
            health.status == SourceHealthStatus.FAILED
        ) {
            health.lastAttemptAtMillis?.let { millis ->
                formatTime(millis, verified = true)
                    ?.let { "Tentativa $it" }
            }
        } else {
            null
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SourceNameLabel(
                        sourceName = health.sourceName,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                }
                Text(
                    text = listOfNotNull(countsText, successText, attemptText)
                        .joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val scan = ScanDiagnostics.get(health.sourceName)
                if (scan != null) {
                    var showIgnored by remember(health.sourceName) {
                        mutableStateOf(false)
                    }
                    Text(
                        text = "Homepage: ${scan.linksRead} links lidos • " +
                            "${scan.accepted} notícias aceitas • " +
                            "${scan.ignoredHeadlineLike} com cara de manchete " +
                            "ignorados",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (scan.ignoredSamples.isNotEmpty()) {
                        TextButton(onClick = { showIgnored = !showIgnored }) {
                            Text(
                                if (showIgnored) {
                                    "Ocultar amostra"
                                } else {
                                    "Ver amostra do que foi ignorado"
                                }
                            )
                        }
                        if (showIgnored) {
                            scan.ignoredSamples.forEach { (headline, path) ->
                                Text(
                                    text = "• $headline\n   $path",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                if (health.status == SourceHealthStatus.FAILED &&
                    !health.failureMessage.isNullOrBlank()
                ) {
                    Text(
                        text = health.failureMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold
    )
}

private sealed interface ReaderState {
    data object Loading : ReaderState
    data class Success(val content: ArticleContent) : ReaderState
    data class Error(val message: String) : ReaderState
}

@Composable
private fun ReaderScreen(
    item: NewsItem,
    settings: AppSettings,
    articleRepository: ArticleRepository,
    onSettingsChange: (AppSettings) -> Unit = {},
    isSaved: Boolean,
    onToggleSaved: () -> Unit,
    offlineContentLoader: suspend () -> ArticleContent? = { null },
    initialFractionLoader: suspend () -> Float = { 0f },
    onFractionChange: (Float) -> Unit = {},
    onContentLoaded: (ArticleContent) -> Unit = {}
) {
    val context = LocalContext.current
    var retryKey by remember(item.link) { mutableStateOf(0) }
    var state by remember(item.link) { mutableStateOf<ReaderState>(ReaderState.Loading) }
    var initialFraction by remember(item.link) { mutableStateOf(0f) }

    LaunchedEffect(item.link, retryKey) {
        // Falha ao ler posição/offline do aparelho não pode impedir a
        // matéria de abrir: cai para o começo e busca na rede.
        initialFraction = try {
            initialFractionLoader()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            0f
        }
        // Item baixado para ler mais tarde abre do aparelho, sem internet.
        // A leitura do artigo offline (JSON grande) roda fora da thread
        // principal, dentro do loader.
        val offlineContent = if (retryKey == 0) {
            try {
                offlineContentLoader()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        if (offlineContent != null) {
            state = ReaderState.Success(offlineContent)
            return@LaunchedEffect
        }
        state = ReaderState.Loading
        state = try {
            val content = articleRepository.load(item, forceRefresh = retryKey > 0)
            // Guardar offline é acessório: falha ali não transforma
            // matéria carregada em tela de erro.
            runCatching { onContentLoaded(content) }
            ReaderState.Success(content)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ReaderState.Error(
                // Só mensagens já preparadas em pt-BR pelo extrator; nunca
                // a mensagem crua da exceção de rede.
                (e as? ArticleExtractionException)?.message
                    ?: "Não foi possível carregar esta matéria no leitor. " +
                    "Tente de novo ou abra o original."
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
                ReaderHeader(item.sourceName, item.title, null, settings)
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
                ReaderHeader(item.sourceName, item.title, item.summary, settings)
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
                    Text("  Ver original em ")
                    SourceNameLabel(sourceName = item.sourceName)
                }
            }
        }

        is ReaderState.Success -> {
            ArticleReader(
                item = item,
                content = current.content,
                settings = settings,
                onSettingsChange = onSettingsChange,
                isSaved = isSaved,
                onToggleSaved = onToggleSaved,
                onShare = ::share,
                onOpenOriginal = ::openOriginal,
                initialFraction = initialFraction,
                onFractionChange = onFractionChange
            )
        }
    }
}

@Composable
private fun ReaderHeader(
    sourceName: String,
    title: String,
    subtitle: String?,
    settings: AppSettings
) {
    SourceNameLabel(sourceName = sourceName)
    Spacer(Modifier.height(10.dp))
    Text(
        text = title,
        style = MaterialTheme.typography.headlineMedium,
        fontFamily = settings.readerFont.family,
        fontWeight = FontWeight.ExtraBold,
        fontSize = (30 * settings.readerFontScale).sp,
        lineHeight = (38 * settings.readerFontScale).sp
    )
    subtitle?.takeIf { it.isNotBlank() }?.let {
        Spacer(Modifier.height(12.dp))
        Text(
            text = it,
            style = MaterialTheme.typography.bodyLarge,
            fontFamily = settings.readerFont.family,
            fontSize = (19 * settings.readerFontScale).sp,
            lineHeight = (29 * settings.readerFontScale).sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ArticleReader(
    item: NewsItem,
    content: ArticleContent,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit = {},
    isSaved: Boolean,
    onToggleSaved: () -> Unit,
    onShare: () -> Unit,
    onOpenOriginal: () -> Unit,
    initialFraction: Float = 0f,
    onFractionChange: (Float) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val translationCache = remember { TranslationCacheStore(context) }
    var translated by remember(item.link) { mutableStateOf<ArticleContent?>(null) }
    var showingTranslated by remember(item.link) { mutableStateOf(false) }
    var translating by remember(item.link) { mutableStateOf(false) }
    var translateStatus by remember(item.link) { mutableStateOf<String?>(null) }
    var translateError by remember(item.link) { mutableStateOf<String?>(null) }

    val displayed = if (showingTranslated) translated ?: content else content
    // Resumo/tempo/idioma varrem o texto inteiro: background, não a
    // composição. Enquanto calcula, o cabeçalho já aparece.
    var english by remember(item.link) { mutableStateOf(false) }
    var summaryBullets by remember(item.link) {
        mutableStateOf<List<String>>(emptyList())
    }
    var readingMinutes by remember(item.link) { mutableStateOf(1) }
    LaunchedEffect(item.link, content) {
        english = runCatching {
            withContext(Dispatchers.Default) {
                looksEnglish(item, content)
            }
        }.getOrDefault(false)
    }
    LaunchedEffect(displayed) {
        // Resumo/tempo são acessórios do cabeçalho: se falharem, a
        // matéria continua aberta sem eles.
        val computed = runCatching {
            withContext(Dispatchers.Default) {
                ArticleSummaryGenerator.generate(displayed) to
                    ArticleSummaryGenerator.readingMinutes(displayed)
            }
        }.getOrNull()
        if (computed != null) {
            summaryBullets = computed.first
            readingMinutes = computed.second
        }
    }

    fun translate() {
        if (translated != null) {
            showingTranslated = true
            return
        }
        scope.launch {
            translating = true
            translateError = null
            try {
                val cached = withContext(Dispatchers.IO) {
                    translationCache.load(item.link)
                }
                val result = cached ?: ArticleTranslator().translate(content) { status ->
                    translateStatus = status
                }.also { translatedContent ->
                    withContext(Dispatchers.IO) {
                        translationCache.save(item.link, translatedContent)
                    }
                }
                translated = result
                showingTranslated = true
            } catch (e: Exception) {
                translateError =
                    "Não foi possível traduzir agora. Verifique a conexão para baixar o modelo e tente de novo."
            } finally {
                translating = false
                translateStatus = null
            }
        }
    }

    // Leitor em LazyColumn: só os blocos visíveis são compostos/medidos.
    // Antes, uma Column com rolagem compunha a matéria inteira de uma vez
    // e travava ao abrir/rolar texto longo.
    val listState = rememberLazyListState()
    val surfaceColor = MaterialTheme.colorScheme.surface
    val portalLinkColor = remember(displayed.sourceName, surfaceColor) {
        sourceLinkColorArgb(displayed.sourceName)?.let {
            readableSiteColor(Color(it), surfaceColor)
        }
    }

    // Restaura onde parou, pela fração lida (vale mesmo se o tamanho da
    // fonte tiver mudado desde a última leitura).
    var positionRestored by remember(item.link) { mutableStateOf(false) }
    LaunchedEffect(item.link, initialFraction, displayed.blocks.size) {
        if (!positionRestored) {
            val totalItems = snapshotFlow {
                listState.layoutInfo.totalItemsCount
            }.first { it > 1 }
            if (initialFraction > 0f) {
                listState.scrollToItem(
                    ((totalItems - 1) * initialFraction).roundToInt()
                        .coerceIn(0, totalItems - 1)
                )
            }
            positionRestored = true
        }
    }
    LaunchedEffect(listState, item.link) {
        var lastSaved = initialFraction
        snapshotFlow { listState.readerFraction() }.collectLatest { fraction ->
            // Grava só quando a rolagem assenta, não a cada bloco.
            delay(700L)
            if (abs(fraction - lastSaved) >= 0.01f) {
                lastSaved = fraction
                onFractionChange(fraction)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ReaderProgressBar(listState)
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 48.dp)
        ) {
          item(key = "cabecalho-leitor", contentType = "cabecalho") {
            Column(
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 26.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SourceNameLabel(sourceName = displayed.sourceName)
                Text(
                    text = displayed.title,
                    style = MaterialTheme.typography.displaySmall,
                    fontFamily = settings.readerFont.family,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = (34 * settings.readerFontScale).sp,
                    lineHeight = (40 * settings.readerFontScale).sp
                )
                displayed.subtitle?.takeIf { it.isNotBlank() }?.let { subtitle ->
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = settings.readerFont.family,
                        fontSize = (20 * settings.readerFontScale).sp,
                        lineHeight = (28 * settings.readerFontScale).sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val byline = listOfNotNull(
                    displayed.author?.takeIf { it.isNotBlank() }?.let { "Por $it" },
                    formatTime(displayed.publishedAtMillis, displayed.publishedAtVerified),
                    "$readingMinutes min de leitura"
                ).joinToString(" • ")
                if (byline.isNotBlank()) {
                    Text(
                        text = byline,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                displayed.note?.let { note ->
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
                if (summaryBullets.isNotEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Resumo rápido",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            summaryBullets.forEach { bullet ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "•",
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = settings.readerFont.family,
                                        fontSize = (16 * settings.readerFontScale).sp,
                                        lineHeight = (24 * settings.readerFontScale).sp
                                    )
                                    Text(
                                        text = bullet,
                                        fontFamily = settings.readerFont.family,
                                        fontSize = (16 * settings.readerFontScale).sp,
                                        lineHeight = (24 * settings.readerFontScale).sp
                                    )
                                }
                            }
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = onToggleSaved) {
                        Icon(
                            imageVector = if (isSaved) {
                                Icons.Filled.Bookmark
                            } else {
                                Icons.Filled.BookmarkBorder
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(if (isSaved) "  Salvo" else "  Ler mais tarde")
                    }
                    OutlinedButton(onClick = onShare) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Compartilhar")
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showingTranslated) {
                        OutlinedButton(onClick = { showingTranslated = false }) {
                            Icon(
                                Icons.Filled.Translate,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text("  Ver texto original")
                        }
                    } else if (english) {
                        Button(onClick = ::translate, enabled = !translating) {
                            Icon(
                                Icons.Filled.Translate,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text("  Traduzir para português")
                        }
                    } else {
                        TextButton(onClick = ::translate, enabled = !translating) {
                            Icon(
                                Icons.Filled.Translate,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Text("  Traduzir mesmo assim")
                        }
                    }
                    if (translating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Text(
                            translateStatus ?: "Traduzindo…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                translateError?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                SpeechControls(
                    content = displayed,
                    settings = settings,
                    onSettingsChange = onSettingsChange
                )
            }
          }

            if (!displayed.imageUrl.isNullOrBlank()) {
              item(key = "imagem-principal", contentType = "imagem") {
                Column {
                    NewsImage(
                        url = displayed.imageUrl,
                        referer = displayed.originalUrl,
                        contentDescription = displayed.imageCaption
                            ?: displayed.title,
                        modifier = Modifier.fillMaxWidth(),
                        targetWidthPx = 1200,
                        targetHeightPx = 900,
                        aspectRatio = 16f / 10f,
                        dynamicAspectRatio = true,
                        caption = displayed.imageCaption,
                        captionHorizontalPadding = 22.dp
                    )
                    Spacer(Modifier.height(10.dp))
                }
              }
            }

            itemsIndexed(
                displayed.blocks,
                key = { index, block ->
                    "bloco-$index-${block::class.simpleName}"
                },
                contentType = { _, block -> block::class.simpleName }
            ) { _, block ->
                ReaderBlock(
                    block = block,
                    scale = settings.readerFontScale,
                    fontFamily = settings.readerFont.family,
                    referer = displayed.originalUrl,
                    portalLinkColor = portalLinkColor
                )
            }

          item(key = "rodape-leitor", contentType = "rodape") {
            Column(
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HorizontalDivider()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Fonte:",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    SourceNameLabel(sourceName = displayed.sourceName)
                }
                TextButton(onClick = onOpenOriginal) {
                    Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("  Ver original")
                }
            }
          }
        }
    }
}

/** Fração lida aproximada da LazyColumn do leitor (0..1). */
private fun LazyListState.readerFraction(): Float {
    val layout = layoutInfo
    val total = layout.totalItemsCount
    if (total <= 1) return 1f
    val visible = layout.visibleItemsInfo
    if (visible.isEmpty()) return 0f
    val last = visible.last()
    if (last.index >= total - 1 &&
        last.offset + last.size <= layout.viewportEndOffset + 1
    ) {
        return 1f
    }
    val first = visible.first()
    val itemFraction = if (first.size > 0) {
        (-first.offset).toFloat() / first.size.toFloat()
    } else {
        0f
    }.coerceIn(0f, 1f)
    return ((first.index + itemFraction) / (total - 1).toFloat())
        .coerceIn(0f, 1f)
}

/**
 * Barra de progresso isolada: só ela recompõe durante a rolagem, não a
 * matéria inteira.
 */
@Composable
private fun ReaderProgressBar(listState: LazyListState) {
    val progress by remember(listState) {
        derivedStateOf { listState.readerFraction() }
    }
    LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
    )
}

/**
 * Ouvir a notícia: botão discreto recolhido que expande um painel
 * compacto. Lê título + texto exibido (inclusive traduzido) com a voz
 * pt-BR do aparelho. Pausar guarda o bloco atual; parar volta ao início;
 * sair do leitor ou trocar o texto exibido interrompe a fala. Falando ou
 * pausado, os controles rápidos continuam visíveis fora do painel.
 * Velocidade de 0,75x a 1,5x, persistente nas configurações.
 */
@Composable
private fun SpeechControls(
    content: ArticleContent,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit
) {
    val context = LocalContext.current
    var speechState by remember(content.originalUrl) {
        mutableStateOf(SpeechState.IDLE)
    }
    var speechError by remember(content.originalUrl) {
        mutableStateOf<String?>(null)
    }
    var rate by remember { mutableStateOf(settings.speechRate) }
    // Recolhido ao abrir a notícia: só o botão discreto "Ouvir" aparece.
    var expanded by remember(content.originalUrl) { mutableStateOf(false) }
    val speaker = remember(content.originalUrl) {
        ArticleSpeaker(context) { state, message ->
            speechState = state
            speechError = message
        }
    }
    // Trocar o texto exibido (ex.: traduzir) para a fala do texto antigo.
    LaunchedEffect(content) {
        speaker.stop()
        speechState = SpeechState.IDLE
        speechError = null
    }
    DisposableEffect(speaker) {
        onDispose { speaker.shutdown() }
    }

    val active = speechState == SpeechState.SPEAKING ||
        speechState == SpeechState.PAUSED ||
        speechState == SpeechState.PREPARING
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = { expanded = !expanded }) {
                Icon(
                    Icons.Filled.VolumeUp,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    when (speechState) {
                        SpeechState.SPEAKING -> "  Ouvindo"
                        SpeechState.PAUSED -> "  Pausado"
                        SpeechState.PREPARING -> "  Preparando voz…"
                        else -> "  Ouvir"
                    }
                )
                Icon(
                    imageVector = if (expanded) {
                        Icons.Filled.ExpandLess
                    } else {
                        Icons.Filled.ExpandMore
                    },
                    contentDescription = if (expanded) {
                        "Recolher controles de voz"
                    } else {
                        "Expandir controles de voz"
                    },
                    modifier = Modifier.size(18.dp)
                )
            }
            // Falando/pausado, pausar/continuar e parar ficam visíveis
            // mesmo com o painel recolhido.
            if (active) {
                IconButton(
                    onClick = {
                        when (speechState) {
                            SpeechState.SPEAKING -> speaker.pause()
                            SpeechState.PAUSED -> speaker.resume(rate)
                            else -> Unit
                        }
                    },
                    enabled = speechState != SpeechState.PREPARING
                ) {
                    Icon(
                        imageVector = if (speechState == SpeechState.PAUSED) {
                            Icons.Filled.PlayArrow
                        } else {
                            Icons.Filled.Pause
                        },
                        contentDescription = if (
                            speechState == SpeechState.PAUSED
                        ) {
                            "Continuar leitura em voz alta"
                        } else {
                            "Pausar leitura em voz alta"
                        }
                    )
                }
                IconButton(onClick = { speaker.stop() }) {
                    Icon(
                        Icons.Filled.Stop,
                        contentDescription = "Parar leitura em voz alta"
                    )
                }
            }
        }
        if (expanded) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        when (speechState) {
                            SpeechState.SPEAKING -> Button(
                                onClick = { speaker.pause() }
                            ) {
                                Icon(
                                    Icons.Filled.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text("  Pausar")
                            }

                            SpeechState.PAUSED -> Button(
                                onClick = { speaker.resume(rate) }
                            ) {
                                Icon(
                                    Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text("  Continuar")
                            }

                            SpeechState.PREPARING -> Button(
                                onClick = {},
                                enabled = false
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Text("  Preparando voz…")
                            }

                            else -> Button(
                                onClick = { speaker.speak(content, rate) }
                            ) {
                                Icon(
                                    Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text("  Ouvir a notícia")
                            }
                        }
                        if (active) {
                            OutlinedButton(onClick = { speaker.stop() }) {
                                Icon(
                                    Icons.Filled.Stop,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text("  Parar")
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Velocidade: " + String.format(
                                Locale("pt", "BR"), "%.2fx", rate
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = rate,
                            onValueChange = { value ->
                                rate = value
                                speaker.setRate(value)
                            },
                            onValueChangeFinished = {
                                onSettingsChange(
                                    settings.copy(speechRate = rate)
                                )
                            },
                            valueRange = ArticleSpeaker.MIN_RATE..
                                ArticleSpeaker.MAX_RATE,
                            steps = 14,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        speechError?.let { error ->
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

/**
 * Texto do leitor com a formatação inline da matéria (negrito, itálico,
 * cor, sublinhado/tachado e links clicáveis), respeitando fonte e tamanho
 * escolhidos. A cor vinda do site é ajustada quando ficaria ilegível no
 * tema atual, preservando a intenção sem esconder o texto.
 */
@Composable
private fun FormattedReaderText(
    text: String,
    spans: List<InlineTextSpan>,
    style: TextStyle,
    fontFamily: FontFamily,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
    boldWeight: FontWeight = FontWeight.Bold,
    fontStyle: FontStyle? = null,
    prefix: String = "",
    suffix: String = "",
    // Cor de link característica do portal; null usa a cor primária.
    // Cor explícita do site no trecho continua mandando sobre esta.
    portalLinkColor: Color? = null
) {
    val context = LocalContext.current
    val background = MaterialTheme.colorScheme.surface
    val linkColor = portalLinkColor ?: MaterialTheme.colorScheme.primary
    val annotated = remember(text, spans, prefix, suffix, background, linkColor, boldWeight) {
        buildAnnotatedString {
            append(prefix)
            append(text)
            append(suffix)
            for (span in spans) {
                val start = (prefix.length + span.start).coerceIn(0, length)
                val end = (prefix.length + span.end).coerceIn(0, length)
                if (start >= end || !span.hasStyle) continue
                val decorations = buildList {
                    if (span.underline || span.link || !span.linkUrl.isNullOrBlank()) {
                        add(TextDecoration.Underline)
                    }
                    if (span.strikethrough) add(TextDecoration.LineThrough)
                }
                addStyle(
                    SpanStyle(
                        color = when {
                            // Cor saturada definida pelo site manda. Cor
                            // neutra (preto/cinza) num link costuma ser a
                            // cor do corpo herdada na extração antiga, então
                            // a cor de link do portal aparece para todas
                            // as fontes, não só onde o HTML é limpo.
                            span.colorArgb != null &&
                                (!span.link && span.linkUrl.isNullOrBlank() ||
                                    !isNearNeutralColor(Color(span.colorArgb))) ->
                                readableSiteColor(
                                    Color(span.colorArgb),
                                    background
                                )
                            span.link || !span.linkUrl.isNullOrBlank() -> linkColor
                            else -> Color.Unspecified
                        },
                        fontWeight = if (span.bold) boldWeight else null,
                        fontStyle = if (span.italic) FontStyle.Italic else null,
                        textDecoration = when (decorations.size) {
                            0 -> null
                            1 -> decorations.first()
                            else -> TextDecoration.combine(decorations)
                        }
                    ),
                    start,
                    end
                )
                span.linkUrl?.takeIf { it.isNotBlank() }?.let { url ->
                    addStringAnnotation(LINK_ANNOTATION_TAG, url, start, end)
                }
            }
        }
    }
    var layoutResult by remember(annotated) { mutableStateOf<TextLayoutResult?>(null) }
    val hasLinks = remember(spans) { spans.any { !it.linkUrl.isNullOrBlank() } }
    Text(
        text = annotated,
        modifier = if (hasLinks) {
            modifier.pointerInput(annotated) {
                detectTapGestures { offset ->
                    val position = layoutResult?.getOffsetForPosition(offset)
                        ?: return@detectTapGestures
                    val rangeStart = position.coerceIn(0, annotated.length)
                    val rangeEnd = (rangeStart + 1).coerceAtMost(annotated.length)
                    annotated.getStringAnnotations(
                        LINK_ANNOTATION_TAG,
                        if (rangeStart == rangeEnd && rangeStart > 0) {
                            rangeStart - 1
                        } else {
                            rangeStart
                        },
                        rangeEnd
                    ).firstOrNull()?.let { annotation ->
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(annotation.item))
                            )
                        }
                    }
                }
            }
        } else {
            modifier
        },
        style = style,
        fontFamily = fontFamily,
        fontWeight = fontWeight,
        fontStyle = fontStyle,
        fontSize = fontSize,
        lineHeight = lineHeight,
        onTextLayout = if (hasLinks) {
            { layoutResult = it }
        } else {
            {}
        }
    )
}

private const val LINK_ANNOTATION_TAG = "inline-link"

/**
 * Ajusta a cor do site só o necessário para leitura no fundo atual,
 * mexendo na luminosidade e preservando matiz/saturação. Misturar com
 * preto/branco lavava laranja, verde e roxo até parecer cinza; aqui a
 * cor continua reconhecível no claro e no escuro.
 */
private fun readableSiteColor(siteColor: Color, background: Color): Color {
    val opaque = siteColor.copy(alpha = 1f)
    if (contrastRatio(opaque, background) >= MIN_TEXT_CONTRAST) return opaque
    val hsl = rgbToHsl(opaque)
    val darken = contrastRatio(Color.Black, background) >=
        contrastRatio(Color.White, background)
    var best = opaque
    for (step in 1..40) {
        val lightness = if (darken) {
            (hsl[2] - step * 0.02f).coerceAtLeast(0.04f)
        } else {
            (hsl[2] + step * 0.02f).coerceAtMost(0.96f)
        }
        // Saturação mínima para a cor não virar cinza no ajuste.
        val saturation = max(hsl[1], 0.55f)
        val adjusted = hslToColor(hsl[0], saturation, lightness)
        best = adjusted
        if (contrastRatio(adjusted, background) >= MIN_TEXT_CONTRAST) {
            return adjusted
        }
        if (lightness <= 0.04f || lightness >= 0.96f) break
    }
    return best
}

private const val MIN_TEXT_CONTRAST = 4.5

/** Preto/cinza/branco: pouca saturação, sem identidade de cor. */
private fun isNearNeutralColor(color: Color): Boolean {
    val maxComponent = max(color.red, max(color.green, color.blue))
    val minComponent = min(color.red, min(color.green, color.blue))
    return maxComponent - minComponent < 0.08f
}

/** RGB -> [matiz 0..360, saturação 0..1, luminosidade 0..1]. */
private fun rgbToHsl(color: Color): FloatArray {
    val maxComponent = max(color.red, max(color.green, color.blue))
    val minComponent = min(color.red, min(color.green, color.blue))
    val lightness = (maxComponent + minComponent) / 2f
    val delta = maxComponent - minComponent
    if (delta < 0.0001f) return floatArrayOf(0f, 0f, lightness)
    val saturation = if (lightness > 0.5f) {
        delta / (2f - maxComponent - minComponent)
    } else {
        delta / (maxComponent + minComponent)
    }
    val hue = when (maxComponent) {
        color.red -> 60f * (((color.green - color.blue) / delta) % 6f)
        color.green -> 60f * ((color.blue - color.red) / delta + 2f)
        else -> 60f * ((color.red - color.green) / delta + 4f)
    }
    return floatArrayOf(
        (hue + 360f) % 360f,
        saturation.coerceIn(0f, 1f),
        lightness.coerceIn(0f, 1f)
    )
}

private fun hslToColor(hue: Float, saturation: Float, lightness: Float): Color {
    val chroma = (1f - abs(2f * lightness - 1f)) * saturation
    val x = chroma * (1f - abs((hue / 60f) % 2f - 1f))
    val match = lightness - chroma / 2f
    val (red, green, blue) = when {
        hue < 60f -> Triple(chroma, x, 0f)
        hue < 120f -> Triple(x, chroma, 0f)
        hue < 180f -> Triple(0f, chroma, x)
        hue < 240f -> Triple(0f, x, chroma)
        hue < 300f -> Triple(x, 0f, chroma)
        else -> Triple(chroma, 0f, x)
    }
    return Color(
        red = (red + match).coerceIn(0f, 1f),
        green = (green + match).coerceIn(0f, 1f),
        blue = (blue + match).coerceIn(0f, 1f),
        alpha = 1f
    )
}

private fun contrastRatio(first: Color, second: Color): Double {
    val firstLuminance = relativeLuminance(first)
    val secondLuminance = relativeLuminance(second)
    return (max(firstLuminance, secondLuminance) + 0.05) /
        (min(firstLuminance, secondLuminance) + 0.05)
}

private fun relativeLuminance(color: Color): Double {
    fun linear(component: Float): Double {
        val value = component.toDouble()
        return if (value <= 0.03928) {
            value / 12.92
        } else {
            ((value + 0.055) / 1.055).pow(2.4)
        }
    }
    return 0.2126 * linear(color.red) +
        0.7152 * linear(color.green) +
        0.0722 * linear(color.blue)
}

@Composable
private fun ReaderBlock(
    block: ArticleBlock,
    scale: Float,
    fontFamily: FontFamily,
    referer: String,
    portalLinkColor: Color? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when (block) {
            is ArticleBlock.Paragraph -> FormattedReaderText(
                text = block.text,
                spans = block.spans,
                style = MaterialTheme.typography.bodyLarge,
                fontFamily = fontFamily,
                fontSize = (19 * scale).sp,
                lineHeight = (32 * scale).sp,
                portalLinkColor = portalLinkColor
            )

            is ArticleBlock.Heading -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.height(12.dp))
                FormattedReaderText(
                    text = block.text,
                    spans = block.spans,
                    style = if (block.level <= 2) {
                        MaterialTheme.typography.headlineSmall
                    } else {
                        MaterialTheme.typography.titleLarge
                    },
                    fontFamily = fontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    boldWeight = FontWeight.ExtraBold,
                    fontSize = ((if (block.level <= 2) 24 else 21) * scale).sp,
                    lineHeight = (32 * scale).sp,
                    portalLinkColor = portalLinkColor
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
                FormattedReaderText(
                    text = block.text,
                    spans = block.spans,
                    prefix = "“",
                    suffix = "”",
                    modifier = Modifier.padding(start = 16.dp),
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = fontFamily,
                    fontStyle = FontStyle.Italic,
                    fontSize = (20 * scale).sp,
                    lineHeight = (30 * scale).sp,
                    portalLinkColor = portalLinkColor
                )
            }

            is ArticleBlock.ListBlock -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                block.items.forEachIndexed { index, text ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = if (block.ordered) "${index + 1}." else "•",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            fontSize = (19 * scale).sp,
                            lineHeight = (31 * scale).sp
                        )
                        FormattedReaderText(
                            text = text,
                            spans = block.itemSpans.getOrNull(index).orEmpty(),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge,
                            fontFamily = fontFamily,
                            fontSize = (19 * scale).sp,
                            lineHeight = (31 * scale).sp,
                            portalLinkColor = portalLinkColor
                        )
                    }
                }
            }

            is ArticleBlock.Image -> NewsImage(
                url = block.url,
                referer = referer,
                contentDescription = block.caption,
                modifier = Modifier.fillMaxWidth(),
                targetWidthPx = 1080,
                targetHeightPx = 810,
                aspectRatio = 16f / 10f,
                dynamicAspectRatio = true,
                caption = block.caption
            )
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

private fun formatTime(millis: Long?, verified: Boolean): String? {
    // Sem provenance confiável, não mostra nada: melhor omitir do que
    // apresentar coleta/cache/atualização como horário de postagem.
    if (!verified || millis == null || millis <= 0) return null
    val now = System.currentTimeMillis()
    if (millis > now + 15 * 60_000L) return null
    val diffMinutes = ((now - millis) / 60_000).coerceAtLeast(0)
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
            SimpleDateFormat(pattern, Locale("pt", "BR")).apply {
                timeZone = TimeZone.getDefault()
            }.format(Date(millis))
        }
    }
}
