package su.bvgm.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import su.bvgm.Direction
import su.bvgm.MediaFilter
import su.bvgm.MediaType
import su.bvgm.OrderBy
import su.bvgm.data.model.SearchResultItem
import su.bvgm.data.repository.MediaRepository
import com.google.protobuf.Timestamp
import io.grpc.Status
import io.grpc.StatusException

sealed interface SearchUiState {
    object Idle : SearchUiState
    object Loading : SearchUiState
    data class Success(
        val items: List<SearchResultItem>,
        val hasMore: Boolean = false,
        val isAppending: Boolean = false,
        val loadMoreError: String? = null
    ) : SearchUiState
    data class Error(val message: String, val isServerUnavailable: Boolean = false) : SearchUiState
}

class SearchViewModel(private val repo: MediaRepository) : ViewModel() {

    private val _uiState = MutableStateFlow<SearchUiState>(SearchUiState.Idle)
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var baseFilter: MediaFilter? = null
    private var currentPage = 0
    private var isEndReached = false
    private var isFetchingPage = false
    private val currentItems = mutableListOf<SearchResultItem>()
    private var searchJob: Job? = null

    fun startNewSearch(filter: MediaFilter) {
        searchJob?.cancel()
        currentPage = 0
        isEndReached = false
        isFetchingPage = false
        currentItems.clear()
        baseFilter = filter

        fetchPage(0, isInitial = true)
    }

    fun loadNextPage() {
        if (isFetchingPage || isEndReached || baseFilter == null) return
        val nextPage = currentPage + 1
        fetchPage(nextPage, isInitial = false)
    }

    private fun fetchPage(page: Int, isInitial: Boolean) {
        val filter = baseFilter ?: return
        isFetchingPage = true

        val pagedFilter = filter.toBuilder()
            .setPageNumber(page)
            .setPageSize(20)
            .build()

        searchJob = viewModelScope.launch {
            if (isInitial) {
                _uiState.value = SearchUiState.Loading
            }

            try {
                val newItems = mutableListOf<SearchResultItem>()
                repo.searchMedia(pagedFilter).collect { newItems.add(it) }

                currentPage = page
                if (newItems.size < 20) {
                    isEndReached = true
                }

                currentItems.addAll(newItems)
                _uiState.value = SearchUiState.Success(
                    items = currentItems.toList(),
                    hasMore = !isEndReached,
                    isAppending = !isInitial
                )
            } catch (e: Exception) {
                if (e !is CancellationException) {
                    val code = (e as? StatusException)?.status?.code
                    val msg = e.message ?: "Error searching media"
                    val unavailable = code == Status.Code.UNAVAILABLE || code == Status.Code.DEADLINE_EXCEEDED
                    _uiState.value = if (!isInitial && currentItems.isNotEmpty()) {
                        SearchUiState.Success(
                            items = currentItems.toList(),
                            hasMore = !isEndReached,
                            loadMoreError = msg
                        )
                    } else {
                        SearchUiState.Error(message = msg, isServerUnavailable = unavailable)
                    }
                }
            } finally {
                isFetchingPage = false
            }
        }
    }

    class Factory(private val repo: MediaRepository) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            @Suppress("UNCHECKED_CAST") return SearchViewModel(repo) as T
        }
    }
}
