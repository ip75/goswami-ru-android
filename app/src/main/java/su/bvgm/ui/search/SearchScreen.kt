package su.bvgm.ui.search

import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.protobuf.Timestamp
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import su.bvgm.Direction
import su.bvgm.MediaFilter
import su.bvgm.MediaType
import su.bvgm.OrderBy
import su.bvgm.R
import su.bvgm.data.model.SearchResultItem
import su.bvgm.data.repository.MediaRepository
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    initialQuery: String,
    initialSemantic: Boolean = false,
    uiState: StateFlow<SearchUiState>,
    tagState: StateFlow<TagSuggestionsState>,
    collections: List<Pair<Long, String>>,
    onStartSearch: (MediaFilter) -> Unit,
    onLoadNextPage: () -> Unit,
    onTagQueryChange: (String) -> Unit,
    onLoadMoreTags: () -> Unit,
    onAddTag: (su.bvgm.data.model.TagItem) -> Unit,
    onRemoveTag: (su.bvgm.data.model.TagItem) -> Unit,
    onPlay: (SearchResultItem) -> Unit,
    onAddToQueue: (SearchResultItem) -> Unit,
    onAddToFavourites: (SearchResultItem) -> Unit,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val tags by tagState.collectAsStateWithLifecycle()
    var isFiltersExpanded by remember { mutableStateOf(initialQuery.isEmpty()) }
    var title by remember { mutableStateOf(if (initialSemantic) "" else initialQuery) }
    var semanticQuery by rememberSaveable { mutableStateOf(if (initialSemantic) initialQuery else "") }
    var selectedCollectionId by remember { mutableLongStateOf(0L) }
    var withVideo by remember { mutableStateOf(false) }

    var dateFromText by remember { mutableStateOf("") }
    var dateToText by remember { mutableStateOf("") }
    var showDateFromPicker by remember { mutableStateOf(false) }
    var showDateToPicker by remember { mutableStateOf(false) }

    var selectedOrderBy by remember { mutableStateOf(OrderBy.none) }
    var selectedDirection by remember { mutableStateOf(Direction.ASC) }

    val dateFmt = remember {
        java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault()).apply {
            isLenient = false
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
    }
    fun parseDateSec(text: String): Long? = text.trim().takeIf { it.isNotEmpty() }?.let {
        runCatching { dateFmt.parse(it)?.time?.div(1000) }.getOrNull()
    }

    val runSearch: (String, Boolean) -> Unit = { queryText, voice ->
        isFiltersExpanded = false
        val selectedTagIds = tags.selected.map { it.id }

        val builder = MediaFilter.newBuilder()
            .setTitle(if (voice) "" else queryText.trim())
            .setSemanticQuery(if (voice) queryText.trim() else semanticQuery.trim())
            .setType(MediaType.audio)
            .setOrderBy(selectedOrderBy)
            .setDirection(selectedDirection)
            .setWithVideo(withVideo)

        if (selectedCollectionId > 0L) builder.collectionId = selectedCollectionId
        if (selectedTagIds.isNotEmpty()) builder.addAllTags(selectedTagIds)
        val fromSec = parseDateSec(dateFromText)
        val toSec = parseDateSec(dateToText)
        val (fromS, toS) = if (fromSec != null && toSec != null && fromSec > toSec) toSec to fromSec else fromSec to toSec
        fromS?.let { builder.dateFrom = Timestamp.newBuilder().setSeconds(it).build() }
        toS?.let { builder.dateTo = Timestamp.newBuilder().setSeconds(it).build() }

        onStartSearch(builder.build())
    }

    LaunchedEffect(initialQuery, initialSemantic) {
        if (initialQuery.isNotEmpty()) {
            title = if (initialSemantic) "" else initialQuery
            semanticQuery = if (initialSemantic) initialQuery else ""
            runSearch(initialQuery, initialSemantic)
        }
    }

    LaunchedEffect(Unit) {
        if (tags.items.isEmpty() && tags.selected.isEmpty()) onTagQueryChange("")
    }

    val activeQuery = if (semanticQuery.isNotEmpty()) semanticQuery else title
    val activeIsVoice = semanticQuery.isNotEmpty()
    val displayQuery = title.ifEmpty { semanticQuery.trim() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (displayQuery.isEmpty()) stringResource(id = R.string.search)
                        else stringResource(id = R.string.search_results_for, displayQuery)
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(id = R.string.back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { isFiltersExpanded = !isFiltersExpanded }
                            .padding(12.dp)
                    ) {
                        Text(
                            text = stringResource(id = R.string.search_filters_toggle),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (isFiltersExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    AnimatedVisibility(visible = isFiltersExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            VoiceSearchControl(
                                value = if (semanticQuery.isNotEmpty()) semanticQuery else title,
                                isVoice = semanticQuery.isNotEmpty(),
                                onValueChange = {
                                    semanticQuery = ""
                                    title = it
                                },
                                onVoiceResult = {
                                    title = ""
                                    semanticQuery = it
                                },
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            var collectionExpanded by remember { mutableStateOf(false) }
                            val selectedCollectionName = collections.firstOrNull { it.first == selectedCollectionId }?.second ?: stringResource(id = R.string.search_any)

                            ExposedDropdownMenuBox(
                                expanded = collectionExpanded,
                                onExpandedChange = { collectionExpanded = !collectionExpanded }
                            ) {
                                OutlinedTextField(
                                    value = selectedCollectionName,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text(text = stringResource(id = R.string.search_collection)) },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = collectionExpanded) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                )
                                ExposedDropdownMenu(
                                    expanded = collectionExpanded,
                                    onDismissRequest = { collectionExpanded = false }
                                ) {
                                    collections.forEach { (id, name) ->
                                        DropdownMenuItem(
                                            text = { Text(text = name) },
                                            onClick = {
                                                selectedCollectionId = id
                                                collectionExpanded = false
                                            }
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = stringResource(id = R.string.search_tags),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (tags.selected.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    tags.selected.forEach { tag ->
                                        FilterChip(
                                            selected = true,
                                            onClick = { onRemoveTag(tag) },
                                            label = { Text(tag.name) }
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedTextField(
                                value = tags.query,
                                onValueChange = onTagQueryChange,
                                label = { Text(text = stringResource(id = R.string.search_tags_hint)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            val suggestions = tags.items.filter { s -> tags.selected.none { it.id == s.id } }
                            if (suggestions.isNotEmpty() || tags.isLoading) {
                                Spacer(modifier = Modifier.height(6.dp))
                                val tagListState = rememberLazyListState()
                                val shouldLoadMoreTags by remember {
                                    derivedStateOf {
                                        val last = tagListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                        last >= suggestions.lastIndex - 2 && suggestions.isNotEmpty()
                                    }
                                }
                                LaunchedEffect(shouldLoadMoreTags, tags.hasMore, tags.isLoading) {
                                    if (shouldLoadMoreTags && tags.hasMore && !tags.isLoading) onLoadMoreTags()
                                }
                                LazyColumn(
                                    state = tagListState,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 180.dp)
                                ) {
                                    items(suggestions, key = { it.id }) { tag ->
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onAddTag(tag) },
                                            color = MaterialTheme.colorScheme.surface
                                        ) {
                                            Text(
                                                text = tag.name,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                        }
                                    }
                                    if (tags.isLoading) {
                                        item {
                                            Box(modifier = Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Row(modifier = Modifier.fillMaxWidth()) {
                                Box(modifier = Modifier.weight(1f)) {
                                    OutlinedTextField(
                                        value = dateFromText,
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text(text = stringResource(id = R.string.search_date_from)) },
                                        placeholder = { Text(text = stringResource(id = R.string.search_date_hint)) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = false,
                                        colors = OutlinedTextFieldDefaults.colors(
                                            disabledTextColor = MaterialTheme.colorScheme.onSurface,
                                            disabledBorderColor = MaterialTheme.colorScheme.outline,
                                            disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            disabledPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    )
                                    Box(modifier = Modifier.matchParentSize().clickable { showDateFromPicker = true })
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(modifier = Modifier.weight(1f)) {
                                    OutlinedTextField(
                                        value = dateToText,
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text(text = stringResource(id = R.string.search_date_to)) },
                                        placeholder = { Text(text = stringResource(id = R.string.search_date_hint)) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = false,
                                        colors = OutlinedTextFieldDefaults.colors(
                                            disabledTextColor = MaterialTheme.colorScheme.onSurface,
                                            disabledBorderColor = MaterialTheme.colorScheme.outline,
                                            disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            disabledPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    )
                                    Box(modifier = Modifier.matchParentSize().clickable { showDateToPicker = true })
                                }
                            }

                            if (showDateFromPicker) {
                                val initial = parseDateSec(dateFromText)?.times(1000)
                                val pickerState = rememberDatePickerState(
                                    initialSelectedDateMillis = initial,
                                    initialDisplayedMonthMillis = initial
                                )
                                DatePickerDialog(
                                    onDismissRequest = { showDateFromPicker = false },
                                    confirmButton = {
                                        TextButton(onClick = {
                                            pickerState.selectedDateMillis?.let { dateFromText = dateFmt.format(java.util.Date(it)) }
                                            showDateFromPicker = false
                                        }) { Text(stringResource(android.R.string.ok)) }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { dateFromText = ""; showDateFromPicker = false }) {
                                            Text(stringResource(R.string.search_date_clear))
                                        }
                                    }
                                ) { DatePicker(state = pickerState) }
                            }
                            if (showDateToPicker) {
                                val initial = parseDateSec(dateToText)?.times(1000)
                                val pickerState = rememberDatePickerState(
                                    initialSelectedDateMillis = initial,
                                    initialDisplayedMonthMillis = initial
                                )
                                DatePickerDialog(
                                    onDismissRequest = { showDateToPicker = false },
                                    confirmButton = {
                                        TextButton(onClick = {
                                            pickerState.selectedDateMillis?.let { dateToText = dateFmt.format(java.util.Date(it)) }
                                            showDateToPicker = false
                                        }) { Text(stringResource(android.R.string.ok)) }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { dateToText = ""; showDateToPicker = false }) {
                                            Text(stringResource(R.string.search_date_clear))
                                        }
                                    }
                                ) { DatePicker(state = pickerState) }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Checkbox(
                                    checked = withVideo,
                                    onCheckedChange = { withVideo = it }
                                )
                                Text(
                                    text = stringResource(id = R.string.search_with_video),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Button(
                                onClick = { runSearch(activeQuery, activeIsVoice) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(text = stringResource(id = R.string.search_apply))
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
            ) {
                val uiStateValue = uiState.collectAsStateWithLifecycle().value
                when (uiStateValue) {
                    is SearchUiState.Idle -> {}
                    is SearchUiState.Loading -> {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    }
                    is SearchUiState.Error -> {
                        Card(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            )
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(20.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(40.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = if (uiStateValue.isServerUnavailable) {
                                        stringResource(id = R.string.server_unavailable)
                                    } else {
                                        uiStateValue.message
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    textAlign = TextAlign.Center
                                )
                                if (uiStateValue.isServerUnavailable) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = stringResource(id = R.string.server_unavailable_hint),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        textAlign = TextAlign.Center
                                    )
                                }
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(onClick = { runSearch(activeQuery, activeIsVoice) }) {
                                    Text(text = stringResource(id = R.string.retry))
                                }
                            }
                        }
                    }
                    is SearchUiState.Success -> {
                        if (uiStateValue.items.isEmpty()) {
                            Text(
                                text = stringResource(id = R.string.no_results),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                                modifier = Modifier.align(Alignment.Center)
                            )
                        } else {
                            val listState = rememberLazyListState()

                            val shouldLoadMore by remember {
                                derivedStateOf {
                                    val layoutInfo = listState.layoutInfo
                                    val totalItems = layoutInfo.totalItemsCount
                                    val lastVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                    totalItems > 0 && lastVisibleItem >= totalItems - 3
                                }
                            }

                            LaunchedEffect(shouldLoadMore) {
                                if (shouldLoadMore && uiStateValue.hasMore && uiStateValue.loadMoreError == null) {
                                    onLoadNextPage()
                                }
                            }

                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 12.dp)
                            ) {
                                items(uiStateValue.items) { item ->
                                    SearchResultItemCard(
                                        item = item,
                                        onPlay = { onPlay(item) },
                                        onAddToQueue = { onAddToQueue(item) },
                                        onAddToFavourites = { onAddToFavourites(item) }
                                    )
                                }
                                if (uiStateValue.loadMoreError != null) {
                                    item {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = stringResource(id = R.string.search_load_more_failed),
                                                color = MaterialTheme.colorScheme.error,
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            OutlinedButton(onClick = onLoadNextPage) {
                                                Text(text = stringResource(id = R.string.retry))
                                            }
                                        }
                                    }
                                } else if (uiStateValue.hasMore) {
                                    item {
                                        Box(
                                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchResultItemCard(
    item: SearchResultItem,
    onPlay: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToFavourites: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }

    val (title, teaser, badge) = when (item) {
        is SearchResultItem.AudioFile -> Triple(item.title, item.teaser, "MP3")
        is SearchResultItem.AudioCollection -> Triple(item.shortName, item.annotation, "COL")
    }
    val dateText = (item as? SearchResultItem.AudioFile)?.occurrenceDateMs
        ?.takeIf { it > 0L }
        ?.let { java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(it)) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = { showMenu = true },
                    onLongClick = { showMenu = true }
                )
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(4.dp),
                color = MaterialTheme.colorScheme.secondary
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        ),
                        color = MaterialTheme.colorScheme.onSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (dateText != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                        maxLines = 1
                    )
                }
                if (teaser.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = teaser,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(text = stringResource(id = R.string.play)) },
                        onClick = {
                            showMenu = false
                            onPlay()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(text = stringResource(id = R.string.add_to_queue)) },
                        onClick = {
                            showMenu = false
                            onAddToQueue()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(text = stringResource(id = R.string.add_to_favourites)) },
                        onClick = {
                            showMenu = false
                            onAddToFavourites()
                        }
                    )
                }
            }
        }
    }
}
