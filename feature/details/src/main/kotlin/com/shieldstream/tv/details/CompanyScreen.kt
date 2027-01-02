package com.shieldstream.tv.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.shieldstream.tv.domain.CatalogRepository
import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.model.CompanyDetails
import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.localizedStringResource
import com.shieldstream.tv.ui.component.CardFacts
import com.shieldstream.tv.ui.component.ProvideMinimalScroll
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface CompanyUiState {
    data object Loading : CompanyUiState
    data object Error : CompanyUiState
    data class Ready(val details: CompanyDetails) : CompanyUiState
}

@HiltViewModel
class CompanyViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val catalog: CatalogRepository,
) : ViewModel() {
    internal val cardFacts = CardFacts { catalog.titleFacts(it) }
    private val id: Int = savedState.get<String>("id")?.toIntOrNull() ?: 0
    private val _state = MutableStateFlow<CompanyUiState>(CompanyUiState.Loading)
    val state: StateFlow<CompanyUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            _state.value = runCatching { catalog.getCompany(id) }
                .map { CompanyUiState.Ready(it) }
                .getOrDefault(CompanyUiState.Error)
        }
    }
}

/** Ficha de una productora: su logo y sus películas y series más populares. */
@Composable
fun CompanyScreen(
    onOpenItem: (CatalogItem) -> Unit,
    viewModel: CompanyViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when (val s = state) {
            CompanyUiState.Loading -> CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
            CompanyUiState.Error -> Text(
                localizedStringResource(StringsR.string.company_error),
                color = Color.White,
                modifier = Modifier.align(Alignment.Center),
            )
            is CompanyUiState.Ready -> CompanyContent(s.details, viewModel.cardFacts, onOpenItem)
        }
    }
}

@Composable
private fun CompanyContent(details: CompanyDetails, facts: CardFacts, onOpenItem: (CatalogItem) -> Unit) {
    val firstRow = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { firstRow.requestFocus() }
    }
    ProvideMinimalScroll(margin = 72.dp) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = 56.dp, bottom = 56.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 56.dp)) {
                val logo = details.logoUrl
                if (logo != null) {
                    // Los logos de TMDB suelen ser blancos o transparentes: se ponen sobre un recuadro claro para que se vean.
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(width = 220.dp, height = 110.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .padding(16.dp),
                    ) {
                        AsyncImage(logo, details.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.width(32.dp))
                }
                Text(
                    details.name,
                    color = Color.White,
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(32.dp))
            if (details.movies.isNotEmpty()) {
                SectionTitle(localizedStringResource(StringsR.string.person_movies))
                PosterStrip(details.movies, facts, onOpenItem, modifier = Modifier.focusRequester(firstRow))
                Spacer(Modifier.height(16.dp))
            }
            if (details.shows.isNotEmpty()) {
                SectionTitle(localizedStringResource(StringsR.string.person_shows))
                PosterStrip(details.shows, facts, onOpenItem, modifier = if (details.movies.isEmpty()) Modifier.focusRequester(firstRow) else Modifier)
            }
            if (details.movies.isEmpty() && details.shows.isEmpty()) {
                Text(
                    localizedStringResource(StringsR.string.person_no_titles),
                    color = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.padding(start = 56.dp),
                )
            }
        }
    }
}
