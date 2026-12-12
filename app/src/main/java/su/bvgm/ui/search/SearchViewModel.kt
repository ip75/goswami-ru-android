package su.bvgm.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import su.bvgm.Direction
import su.bvgm.MediaFilter
import su.bvgm.MediaType
import su.bvgm.OrderBy
import su.bvgm.data.model.SearchResultItem
import su.bvgm.data.model.TagItem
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

data class TagSuggestionsState(
    val query: String = "",
    val items: List<TagItem> = emptyList(),
    val selected: List<TagItem> = emptyList(),
    val hasMore: Boolean = false,
    val isLoading: Boolean = false
)

class SearchViewModel(private val repo: MediaRepository) : ViewModel() {

    private val _uiState = MutableStateFlow<SearchUiState>(SearchUiState.Idle)
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val _tagState = MutableStateFlow(TagSuggestionsState())
    val tagState: StateFlow<TagSuggestionsState> = _tagState.asStateFlow()

    private var baseFilter: MediaFilter? = null
    private var currentPage = 0
    private var isEndReached = false
    private var isFetchingPage = false
    private val currentItems = mutableListOf<SearchResultItem>()
    private var searchJob: Job? = null

    private var tagJob: Job? = null
    private var tagPage = 0
    private var tagEndReached = false
    private var tagFetching = false
    private val tagItems = mutableListOf<TagItem>()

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

    fun onTagQueryChange(query: String) {
        _tagState.value = _tagState.value.copy(query = query)
        tagJob?.cancel()
        tagJob = viewModelScope.launch {
            delay(300)
            fetchTagsPage(reset = true)
        }
    }

    fun loadMoreTags() {
        if (tagFetching || tagEndReached) return
        tagJob?.cancel()
        tagJob = viewModelScope.launch { fetchTagsPage(reset = false) }
    }

    private suspend fun fetchTagsPage(reset: Boolean) {
        if (tagFetching) return
        val tokens = _tagState.value.query.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (reset) {
            tagPage = 0
            tagEndReached = false
            tagItems.clear()
        }
        val page = if (reset) 0 else tagPage + 1
        tagFetching = true
        _tagState.value = _tagState.value.copy(isLoading = true)
        try {
            val newItems = mutableListOf<TagItem>()
            repo.searchTags(tokens, page, TAG_PAGE_SIZE).collect { newItems.add(it) }
            if (reset) tagItems.clear()
            tagPage = page
            if (newItems.size < TAG_PAGE_SIZE) tagEndReached = true
            val selectedIds = _tagState.value.selected.map { it.id }.toSet()
            tagItems.addAll(newItems.filter { it.id !in selectedIds && tagItems.none { t -> t.id == it.id } })
            _tagState.value = _tagState.value.copy(
                items = tagItems.toList(),
                hasMore = !tagEndReached,
                isLoading = false
            )
        } catch (e: Exception) {
            if (e !is CancellationException) {
                _tagState.value = _tagState.value.copy(isLoading = false, hasMore = !tagEndReached)
            }
        } finally {
            tagFetching = false
        }
    }

    fun addTag(tag: TagItem) {
        val cur = _tagState.value
        if (cur.selected.any { it.id == tag.id }) return
        tagItems.removeAll { it.id == tag.id }
        _tagState.value = cur.copy(
            selected = cur.selected + tag,
            items = tagItems.toList(),
            query = ""
        )
        onTagQueryChange("")
    }

    fun removeTag(tag: TagItem) {
        val cur = _tagState.value
        _tagState.value = cur.copy(selected = cur.selected.filterNot { it.id == tag.id })
    }

    fun selectedTagIds(): List<Long> = _tagState.value.selected.map { it.id }

    private companion object {
        const val TAG_PAGE_SIZE = 30
    }

    class Factory(private val repo: MediaRepository) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            @Suppress("UNCHECKED_CAST") return SearchViewModel(repo) as T
        }
    }
}
