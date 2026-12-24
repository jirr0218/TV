package com.shieldstream.tv.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.shieldstream.tv.domain.CatalogRepository
import com.shieldstream.tv.domain.NewEpisodes
import com.shieldstream.tv.domain.NextEpisode
import com.shieldstream.tv.domain.SelectedContentHolder
import com.shieldstream.tv.domain.SettingsRepository
import com.shieldstream.tv.domain.WatchProgressRepository
import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.model.Episode
import com.shieldstream.tv.model.MediaType
import com.shieldstream.tv.model.WatchProgress
import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.localizedStringResource
import com.shieldstream.tv.strings.rememberTexts
import com.shieldstream.tv.ui.component.formatEpisodeDate
import com.shieldstream.tv.ui.component.tvClickable
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Lo que enseña el panel: las temporadas y los capítulos de la desplegada ([season]; 0 = todas recogidas). */
data class EpisodePanelState(
    val loading: Boolean = true,
    val error: Boolean = false,
    val seasons: List<Int> = emptyList(),
    val season: Int = 0,
    val episodes: List<Episode> = emptyList(),
)

/**
 * Panel «Episodios» del reproductor. Solo vive en series (la clave de progreso es `tv:id:temporada:capítulo`) y
 * no pide nada hasta que se abre. Elegir otro capítulo no reproduce aquí: usa el mismo camino que «Siguiente»
 * (el reproductor se cierra y la ficha busca la fuente y empieza ese capítulo), así se respeta la política de
 * fuentes y el punto por donde ibas en él.
 */
@HiltViewModel
class EpisodePanelViewModel @Inject constructor(
    private val holder: SelectedContentHolder,
    private val catalog: CatalogRepository,
    private val watchProgress: WatchProgressRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val item: CatalogItem? = holder.details.value?.item?.takeIf { it.type == MediaType.TV }
    private val parts = holder.playback.value?.progressKey?.split(':')?.takeIf { it.size == 4 && it[0] == "tv" }
    val currentSeason: Int = parts?.get(2)?.toIntOrNull() ?: 0
    val currentEpisode: Int = parts?.get(3)?.toIntOrNull() ?: 0

    /** Hay serie y capítulo actual: sin eso (películas, series sueltas) la opción no se ofrece. */
    val available: Boolean = item != null && currentSeason > 0 && currentEpisode > 0

    /** Con «Interfaz ligera» el panel se dibuja opaco, sin transparencias. */
    val glass: StateFlow<Boolean> = settings.lightweightUi.map { !it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private val _state = MutableStateFlow(EpisodePanelState())
    val state: StateFlow<EpisodePanelState> = _state.asStateFlow()
    private var opened = false

    /** Al abrirse, siempre desplegada la temporada que se está viendo, aunque antes se mirase otra. */
    fun open() {
        if (!available) return
        val s = _state.value
        if (opened && s.seasons.isEmpty()) return // La primera carga sigue en marcha.
        if (s.seasons.isNotEmpty()) {
            if (s.season != currentSeason || s.error) expand(s.seasons, homeSeason(s.seasons))
            return
        }
        opened = true
        viewModelScope.launch {
            val show = item ?: return@launch
            val seasons = runCatching { catalog.getShowAiring(show.id)?.seasons.orEmpty() }
                .getOrDefault(emptyList())
                .map { it.number }
                .filter { it > 0 }
                .ifEmpty { listOf(currentSeason) }
            loadSeason(seasons, homeSeason(seasons))
        }
    }

    private fun homeSeason(seasons: List<Int>) = currentSeason.takeIf { it in seasons } ?: seasons.first()

    /** Despliega [season] y recoge la que hubiera; si ya estaba desplegada, la recoge. */
    fun toggleSeason(season: Int) {
        val s = _state.value
        if (season == s.season && !s.error) {
            _state.value = EpisodePanelState(loading = false, seasons = s.seasons)
        } else {
            expand(s.seasons, season)
        }
    }

    private fun expand(seasons: List<Int>, season: Int) {
        viewModelScope.launch { loadSeason(seasons, season) }
    }

    private suspend fun loadSeason(seasons: List<Int>, season: Int) {
        val show = item ?: return
        val request = EpisodePanelState(loading = true, seasons = seasons, season = season)
        _state.value = request
        val episodes = runCatching { catalog.getEpisodes(show, season) }
        // Mientras cargaba se recogió o se desplegó otra: manda lo último.
        if (_state.value !== request) return
        _state.value = request.copy(
            loading = false,
            error = episodes.isFailure || episodes.getOrNull().isNullOrEmpty(),
            episodes = episodes.getOrDefault(emptyList()),
        )
    }

    /** Con «Ocultar spoilers», la miniatura de lo que aún no se ha empezado no se enseña. */
    fun hidesStill(e: Episode, p: WatchProgress?): Boolean =
        settings.currentExtras.hideSpoilers && !isCurrent(e) && p?.isWatched != true && (p?.fraction ?: 0f) < 0.01f

    fun isCurrent(e: Episode) = e.season == currentSeason && e.number == currentEpisode

    fun progress(e: Episode): WatchProgress? =
        item?.let { watchProgress.get(WatchProgress.episodeKey(it.id, e.season, e.number)) }

    fun nextEpisodeFor(e: Episode): NextEpisode? =
        item?.let { NextEpisode(it.id, e.season, e.number, "T${e.season} · E${e.number} · ${e.title}") }
}

private val GlassFill = Color(0xFF141822).copy(alpha = 0.62f)
private val OpaqueFill = Color(0xFF121212)
private val PanelWidth = 380.dp

@Composable
internal fun EpisodePanel(
    viewModel: EpisodePanelViewModel,
    onPick: (NextEpisode) -> Unit,
    onClose: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val glass by viewModel.glass.collectAsStateWithLifecycle()
    Box(
        Modifier
            .fillMaxSize()
            // ◀ ▶ no hacen nada aquí: así el foco no se sale del panel ni se mueve el vídeo.
            .onPreviewKeyEvent { event ->
                event.type == KeyEventType.KeyDown && (event.key == Key.DirectionLeft || event.key == Key.DirectionRight)
            },
    ) {
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(vertical = 16.dp, horizontal = 16.dp)
                .width(PanelWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(18.dp))
                .background(if (glass) GlassFill else OpaqueFill)
                .border(1.dp, Color.White.copy(alpha = if (glass) 0.25f else 0.10f), RoundedCornerShape(18.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                localizedStringResource(StringsR.string.player_episodes),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(horizontal = 6.dp),
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (state.seasons.isEmpty()) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
                }
                SeasonAccordion(state, viewModel, glass, onPick, onClose)
            }
            Text(
                localizedStringResource(StringsR.string.player_episodes_hint),
                color = Color.White.copy(alpha = 0.6f),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
    }
}

/** Temporadas una debajo de otra; la desplegada enseña sus capítulos justo debajo de su cabecera. */
@Composable
private fun SeasonAccordion(
    state: EpisodePanelState,
    viewModel: EpisodePanelViewModel,
    glass: Boolean,
    onPick: (NextEpisode) -> Unit,
    onClose: () -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val headerFocus = remember(state.seasons) { state.seasons.associateWith { FocusRequester() } }
    val currentHeaderFocus by rememberUpdatedState(headerFocus)
    val episodeFocus = remember { FocusRequester() }
    val today = remember { NewEpisodes.dateWindow(System.currentTimeMillis()).second }

    // Al abrir el panel: foco en el capítulo que se está viendo (o en su temporada si no se ha podido cargar).
    LaunchedEffect(Unit) {
        viewModel.open()
        val ready = viewModel.state.first { it.seasons.isNotEmpty() && !it.loading }
        withFrameNanos { }
        val seasonIndex = ready.seasons.indexOf(ready.season).coerceAtLeast(0)
        val episodeIndex = ready.episodes.indexOfFirst { viewModel.isCurrent(it) }
        // Una fila de margen por arriba, para que se vea que hay algo antes.
        listState.scrollToItem((seasonIndex + episodeIndex).coerceAtLeast(0))
        withFrameNanos { }
        runCatching {
            if (episodeIndex >= 0) episodeFocus.requestFocus() else currentHeaderFocus[ready.season]?.requestFocus()
        }
    }

    fun toggle(season: Int) {
        viewModel.toggleSeason(season)
        // Al recogerse otra temporada la lista cambia de largo: la cabecera pulsada sigue a la vista y con el foco.
        scope.launch {
            withFrameNanos { }
            listState.scrollToItem((state.seasons.indexOf(season) - 1).coerceAtLeast(0))
            withFrameNanos { }
            runCatching { currentHeaderFocus[season]?.requestFocus() }
        }
    }

    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        state.seasons.forEachIndexed { index, season ->
            val expanded = season == state.season
            item(key = "season:$season", contentType = "season") {
                SeasonHeader(
                    season = season,
                    expanded = expanded,
                    playing = season == viewModel.currentSeason,
                    glass = glass,
                    first = index == 0,
                    onClick = { toggle(season) },
                    modifier = headerFocus[season]?.let { Modifier.focusRequester(it) } ?: Modifier,
                )
            }
            if (!expanded) return@forEachIndexed
            when {
                state.loading -> item(key = "loading", contentType = "status") {
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.White)
                    }
                }
                state.error -> item(key = "error", contentType = "status") {
                    Text(
                        localizedStringResource(StringsR.string.player_episodes_error),
                        color = Color.White.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                else -> items(
                    items = state.episodes,
                    key = { "episode:${it.season}:${it.number}" },
                    contentType = { "episode" },
                ) { episode ->
                    val current = viewModel.isCurrent(episode)
                    val upcoming = !current && NewEpisodes.isUpcoming(episode, today)
                    val progress = viewModel.progress(episode)
                    EpisodeRow(
                        episode = episode,
                        current = current,
                        upcoming = upcoming,
                        progress = progress,
                        hideStill = viewModel.hidesStill(episode, progress),
                        glass = glass,
                        onClick = {
                            when {
                                current -> onClose()
                                upcoming -> Unit // Sin estrenar: todavía no hay nada que reproducir.
                                else -> viewModel.nextEpisodeFor(episode)?.let(onPick)
                            }
                        },
                        modifier = Modifier
                            .padding(start = 10.dp)
                            .then(if (current) Modifier.focusRequester(episodeFocus) else Modifier),
                    )
                }
            }
        }
    }
}

/** Cabecera de una temporada: OK la despliega o la recoge. */
@Composable
private fun SeasonHeader(
    season: Int,
    expanded: Boolean,
    playing: Boolean,
    glass: Boolean,
    first: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = rememberTexts()
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val textColor = if (!glass && focused) Color.Black else Color.White
    Row(
        modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            // En lo primero del panel, ▲ no debe sacar el foco de él.
            .onPreviewKeyEvent { first && it.type == KeyEventType.KeyDown && it.key == Key.DirectionUp }
            .clip(shape)
            .background(rowFill(glass, focused, selected = expanded))
            .border(rowBorder(glass, focused, selected = expanded), shape)
            .tvClickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = texts.get(StringsR.string.player_episodes_season, season),
            color = textColor,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.weight(1f),
        )
        if (playing && !expanded) {
            Text(
                text = localizedStringResource(StringsR.string.player_episodes_playing),
                color = textColor.copy(alpha = 0.75f),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(end = 10.dp),
            )
        }
        Text(text = if (expanded) "▲" else "▼", color = textColor)
    }
}

/** Cristal: relleno blanco translúcido. Opaco: como el resto de paneles (blanco al enfocar). */
private fun rowFill(glass: Boolean, focused: Boolean, selected: Boolean): Color = when {
    glass && focused -> Color.White.copy(alpha = 0.28f)
    glass && selected -> Color.White.copy(alpha = 0.14f)
    !glass && focused -> Color.White
    !glass && selected -> Color.White.copy(alpha = 0.12f)
    else -> Color.Transparent
}

private fun rowBorder(glass: Boolean, focused: Boolean, selected: Boolean) = BorderStroke(
    1.dp,
    Color.White.copy(
        alpha = when {
            focused -> if (glass) 0.7f else 1f
            selected -> 0.45f
            else -> 0.12f
        },
    ),
)

@Composable
private fun EpisodeRow(
    episode: Episode,
    current: Boolean,
    upcoming: Boolean,
    progress: WatchProgress?,
    hideStill: Boolean,
    glass: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = rememberTexts()
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val textColor = (if (!glass && focused) Color.Black else Color.White).copy(alpha = if (upcoming) 0.6f else 1f)
    val subColor = if (!glass && focused) Color.Black.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.75f)
    val watched = progress?.isWatched == true
    val minutes = episode.runtimeMinutes
    Row(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(rowFill(glass, focused, selected = current))
            .border(rowBorder(glass, focused, selected = current), shape)
            .tvClickable(onClick = onClick)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(104.dp)
                .height(58.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White.copy(alpha = 0.14f)),
        ) {
            episode.stillUrl?.takeUnless { hideStill }?.let {
                AsyncImage(
                    model = it,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            val fraction = if (watched) 1f else progress?.fraction ?: 0f
            if (fraction > 0.02f) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(fraction)
                        .height(3.dp)
                        .background(Color.White),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = "${episode.number} · ${episode.title}",
                color = textColor,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = when {
                    current -> localizedStringResource(StringsR.string.player_episodes_playing)
                    upcoming -> texts.get(
                        StringsR.string.player_episodes_airs,
                        formatEpisodeDate(episode.airDate, includeYear = true),
                    )
                    watched -> localizedStringResource(StringsR.string.player_episodes_watched)
                    minutes != null -> texts.get(StringsR.string.player_episodes_minutes, minutes)
                    else -> ""
                },
                color = subColor,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
            )
        }
    }
}
