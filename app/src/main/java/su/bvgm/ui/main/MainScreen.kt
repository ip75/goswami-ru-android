package su.bvgm.ui.main

import android.Manifest
import android.graphics.BitmapFactory
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.text.HtmlCompat
import android.widget.TextView
import kotlinx.coroutines.launch
import su.bvgm.R
import su.bvgm.data.db.NOTE_COLORS
import su.bvgm.data.db.TrackNoteEntity
import su.bvgm.player.PlayerState
import su.bvgm.ui.navigation.NavRoute
import su.bvgm.ui.search.rememberVoiceRecognizer
import su.bvgm.ui.theme.BvgmTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    playerState: PlayerState,
    currentPosMs: Long,
    notes: List<TrackNoteEntity>,
    onSeek: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipBack: () -> Unit,
    onSkipForward: () -> Unit,
    onAddNoteClick: () -> Unit,
    onSeekToNote: (Long) -> Unit,
    onUpdateNote: (TrackNoteEntity) -> Unit,
    onDeleteNote: (Long) -> Unit,
    onNavigate: (NavRoute) -> Unit,
    onVoiceSearch: (String) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenFavourites: () -> Unit,
    onShareClip: (startMs: Long, endMs: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val voice = rememberVoiceRecognizer(onVoiceSearch)
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) voice.start() else voice.onPermissionDenied()
    }
    fun startVoice() {
        voice.clearError()
        if (voice.hasPermission()) voice.start()
        else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
    var selectedNote by remember { mutableStateOf<TrackNoteEntity?>(null) }
    var editingNote by remember { mutableStateOf<TrackNoteEntity?>(null) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val copiedMessage = stringResource(R.string.note_copied)
    var coverBitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var clipStartMs by remember(playerState.currentMediaId) { mutableLongStateOf(-1L) }
    val isRecordingClip = clipStartMs >= 0L
    LaunchedEffect(playerState.currentImageBase64) {
        coverBitmap = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            decodeCover(playerState.currentImageBase64)?.asImageBitmap()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surface,
                drawerContentColor = MaterialTheme.colorScheme.onSurface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_goswami_logo),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = stringResource(id = R.string.site_name),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(id = R.string.app_name),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider()
                Spacer(modifier = Modifier.height(8.dp))

                DrawerItem(R.string.search, R.drawable.ic_search) {
                    scope.launch { drawerState.close() }; onNavigate(NavRoute.Search)
                }
                DrawerItem(R.string.favourites, R.drawable.ic_favorite) {
                    scope.launch { drawerState.close() }; onNavigate(NavRoute.Favourites)
                }
                DrawerItem(R.string.queue, R.drawable.ic_queue) {
                    scope.launch { drawerState.close() }; onNavigate(NavRoute.Queue)
                }
                DrawerItem(R.string.track_notes, R.drawable.ic_note) {
                    scope.launch { drawerState.close() }; onNavigate(NavRoute.TrackNotes)
                }

                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(8.dp))

                DrawerItem(R.string.settings, R.drawable.ic_settings) {
                    scope.launch { drawerState.close() }; onNavigate(NavRoute.Settings)
                }
                DrawerItem(R.string.about, R.drawable.ic_info) {
                    scope.launch { drawerState.close() }; onNavigate(NavRoute.About)
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = stringResource(id = R.string.site_name),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(
                                imageVector = Icons.Default.Menu,
                                contentDescription = stringResource(R.string.back)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            containerColor = MaterialTheme.colorScheme.background
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    MainVoiceSearchBar(voice = voice, onMicClick = { startVoice() }, modifier = Modifier.fillMaxWidth())
                    voice.errorRes?.let { errRes ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(errRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = { onNavigate(NavRoute.Search) }) {
                            Text(text = stringResource(R.string.open_search))
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Stickers overlay the carousel so they stay in place while swiping cover/description.
                        val hasDescription = playerState.currentDescription.isNotBlank()
                        val pagerState = rememberPagerState(pageCount = { if (hasDescription) 2 else 1 })
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(20.dp))
                        ) {
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.fillMaxSize()
                            ) { page ->
                                when (page) {
                                    0 -> Surface(
                                        modifier = Modifier.fillMaxSize(),
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Box(modifier = Modifier.fillMaxSize()) {
                                            val cover = coverBitmap
                                            if (cover != null) {
                                                Image(
                                                    bitmap = cover,
                                                    contentDescription = null,
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Crop
                                                )
                                            } else {
                                                Icon(
                                                    painter = painterResource(id = R.drawable.ic_goswami_logo),
                                                    contentDescription = null,
                                                    modifier = Modifier
                                                        .size(120.dp)
                                                        .align(Alignment.Center),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                                )
                                            }
                                        }
                                    }
                                    else -> Surface(
                                        modifier = Modifier.fillMaxSize(),
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        DescriptionPage(html = playerState.currentDescription)
                                    }
                                }
                            }

                            if (notes.isNotEmpty()) {
                                StickerRail(
                                    notes = notes,
                                    onNoteClick = { selectedNote = it },
                                    collapsed = hasDescription && pagerState.currentPage != 0,
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .fillMaxHeight()
                                        .padding(vertical = 12.dp, horizontal = 8.dp)
                                )
                            }
                        }
                        if (hasDescription) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                repeat(2) { i ->
                                    val active = pagerState.currentPage == i
                                    Box(
                                        modifier = Modifier
                                            .size(if (active) 8.dp else 6.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (active) MaterialTheme.colorScheme.secondary
                                                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                                            )
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        Text(
                            text = playerState.currentTitle.ifEmpty { stringResource(id = R.string.no_track_selected) },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )

                        val meta = listOfNotNull(
                            formatDate(playerState.currentOccurrenceDateMs),
                            playerState.currentLocationName.takeIf { it.isNotBlank() }
                        ).joinToString(" • ")
                        if (meta.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (playerState.currentTags.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                playerState.currentTags.forEach { tag ->
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = tag.name,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        val totalDuration = playerState.currentDurationMs.coerceAtLeast(1)
                        Slider(
                            value = currentPosMs.coerceIn(0, totalDuration).toFloat(),
                            onValueChange = { onSeek(it.toLong()) },
                            valueRange = 0f..totalDuration.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.secondary,
                                activeTrackColor = MaterialTheme.colorScheme.secondary,
                                inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = formatMs(currentPosMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = formatMs(playerState.currentDurationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (isRecordingClip) {
                            Text(
                                text = "REC " + formatMs((currentPosMs - clipStartMs).coerceAtLeast(0L)),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        } else {
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(onClick = onOpenQueue) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_queue),
                                        contentDescription = stringResource(id = R.string.queue)
                                    )
                                }
                                IconButton(onClick = onOpenFavourites) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_favorite),
                                        contentDescription = stringResource(id = R.string.favourites)
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
                            ) {
                                FilledTonalIconButton(
                                    onClick = onSkipBack,
                                    modifier = Modifier.size(52.dp),
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                                    )
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_replay_15),
                                        contentDescription = stringResource(id = R.string.skip_back),
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(96.dp)) {
                                    CircularProgressIndicator(
                                        progress = { currentPosMs.coerceIn(0, totalDuration).toFloat() / totalDuration },
                                        modifier = Modifier.fillMaxSize(),
                                        color = MaterialTheme.colorScheme.secondary,
                                        trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                                        strokeWidth = 4.dp
                                    )
                                    FilledIconButton(
                                        onClick = onTogglePlayPause,
                                        modifier = Modifier.size(80.dp),
                                        colors = IconButtonDefaults.filledIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.secondary,
                                            contentColor = MaterialTheme.colorScheme.onSecondary
                                        )
                                    ) {
                                        Icon(
                                            painter = painterResource(id = if (playerState.isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                                            contentDescription = stringResource(id = R.string.play_pause),
                                            modifier = Modifier.size(38.dp)
                                        )
                                    }
                                }
                                FilledTonalIconButton(
                                    onClick = onSkipForward,
                                    modifier = Modifier.size(52.dp),
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                                    )
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_forward_15),
                                        contentDescription = stringResource(id = R.string.skip_forward),
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(
                                    onClick = {
                                        clipStartMs = if (isRecordingClip) -1L else currentPosMs
                                    },
                                    enabled = playerState.currentMediaId != 0L
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_fiber_manual_record),
                                        contentDescription = stringResource(
                                            if (isRecordingClip) R.string.clip_record_stop else R.string.clip_record_start
                                        ),
                                        tint = if (isRecordingClip) Color(0xFFD32F2F)
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val start = clipStartMs
                                        val end = currentPosMs
                                        clipStartMs = -1L
                                        if (end > start && start >= 0L) onShareClip(start, end)
                                    },
                                    enabled = isRecordingClip
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_content_cut),
                                        contentDescription = stringResource(id = R.string.clip_cut_share)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        OutlinedButton(
                            onClick = onAddNoteClick,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(id = R.string.add_note))
                        }
                    }
                }

                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }

    val note = selectedNote
    if (note != null) {
        val current = notes.find { it.id == note.id } ?: note
        NoteCardDialog(
            note = current,
            onDismiss = { selectedNote = null },
            onPlay = { onSeekToNote(current.audioPosition); selectedNote = null },
            onCopy = {
                clipboard.setText(AnnotatedString(current.text))
                Toast.makeText(context, copiedMessage, Toast.LENGTH_SHORT).show()
            },
            onEdit = { editingNote = current; selectedNote = null },
            onDelete = { onDeleteNote(current.id); selectedNote = null }
        )
    }

    val edit = editingNote
    if (edit != null) {
        EditNoteDialog(
            note = edit,
            onDismiss = { editingNote = null },
            onSave = { updated -> onUpdateNote(updated); editingNote = null }
        )
    }
}

@Composable
private fun DrawerItem(@androidx.annotation.StringRes labelRes: Int, iconRes: Int, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(text = stringResource(id = labelRes)) },
        selected = false,
        icon = { Icon(painter = painterResource(id = iconRes), contentDescription = null) },
        onClick = onClick,
        colors = NavigationDrawerItemDefaults.colors(
            unselectedContainerColor = Color.Transparent,
            unselectedIconColor = MaterialTheme.colorScheme.onBackground,
            unselectedTextColor = MaterialTheme.colorScheme.onBackground
        )
    )
}

@Composable
fun StickerRail(
    notes: List<TrackNoteEntity>,
    onNoteClick: (TrackNoteEntity) -> Unit,
    modifier: Modifier = Modifier,
    collapsed: Boolean = false,
) {
    if (notes.isEmpty()) {
        Spacer(modifier = modifier)
        return
    }
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        notes.sortedBy { it.audioPosition }.forEach { note ->
            val bg = Color(note.color)
            val shift by androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (collapsed) 1f else 0f,
                label = "stickerShift"
            )
            Box(
                modifier = Modifier
                    .graphicsLayer { translationX = shift * (size.width - 14.dp.toPx()).coerceAtLeast(0f) }
                    .minimumInteractiveComponentSize()
                    .height(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(bg)
                    .clickable { onNoteClick(note) }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = formatHms(note.audioPosition),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (bg.luminance() > 0.5f) Color.Black else Color.White,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun NoteCardDialog(
    note: TrackNoteEntity,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val bg = Color(note.color)
    val contentColor = if (bg.luminance() > 0.5f) Color.Black else Color.White
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = bg,
        titleContentColor = contentColor,
        textContentColor = contentColor,
        title = { Text(text = formatHms(note.audioPosition), fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(text = note.text, style = MaterialTheme.typography.bodyMedium, color = contentColor)
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = onPlay) {
                        Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.play_from_timestamp), tint = contentColor)
                    }
                    IconButton(onClick = onCopy) {
                        Icon(Icons.Default.Share, contentDescription = stringResource(R.string.note_copy), tint = contentColor)
                    }
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Create, contentDescription = stringResource(R.string.note_edit), tint = contentColor)
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete), tint = contentColor)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = contentColor) }
        }
    )
}

@Composable
fun EditNoteDialog(
    note: TrackNoteEntity,
    onDismiss: () -> Unit,
    onSave: (TrackNoteEntity) -> Unit,
) {
    var text by remember(note.id) { mutableStateOf(note.text) }
    var numberText by remember(note.id) { mutableStateOf(note.number.toString()) }
    var color by remember(note.id) { mutableStateOf(note.color) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.edit_note)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.note_text)) },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = numberText,
                    onValueChange = { numberText = it.filter { c -> c.isDigit() } },
                    label = { Text(stringResource(R.string.note_number)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(text = stringResource(R.string.note_color), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    NOTE_COLORS.forEach { c ->
                        val selected = c == color
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(c))
                                .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                .clickable { color = c }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val n = numberText.toIntOrNull() ?: 0
                val t = text.trim()
                if (t.isNotEmpty() && n > 0) onSave(note.copy(text = t, number = n, color = color))
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

// Sticker labels always carry the hour part, so the column reads uniformly.
private fun formatHms(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d:%02d".format(totalSec / 3600, (totalSec % 3600) / 60, totalSec % 60)
}

@Preview(showBackground = true)
@Composable
private fun StickerRailPreview() {
    BvgmTheme {
        StickerRail(
            notes = listOf(
                TrackNoteEntity(id = 1, mediaId = 1, mediaTitle = "L", number = 1, color = NOTE_COLORS[0], audioPosition = 10_000, text = "Note one"),
                TrackNoteEntity(id = 2, mediaId = 1, mediaTitle = "L", number = 2, color = NOTE_COLORS[1], audioPosition = 65_000, text = "Note two")
            ),
            onNoteClick = {},
            modifier = Modifier.height(200.dp)
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun NoteCardPreview() {
    BvgmTheme {
        NoteCardDialog(
            note = TrackNoteEntity(id = 1, mediaId = 1, mediaTitle = "L", number = 1, color = NOTE_COLORS[0], audioPosition = 65_000, text = "Example note text"),
            onDismiss = {}, onPlay = {}, onCopy = {}, onEdit = {}, onDelete = {}
        )
    }
}

@Composable
private fun DescriptionPage(html: String, modifier: Modifier = Modifier) {
    val textColor = MaterialTheme.colorScheme.onSurface
    val linkColor = MaterialTheme.colorScheme.secondary
    val scroll = rememberScrollState()
    Box(
        modifier = modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp)
    ) {
        AndroidView(
            factory = { ctx ->
                TextView(ctx).apply {
                    textSize = 14f
                    setLineSpacing(0f, 1.3f)
                    setTextIsSelectable(true)
                }
            },
            update = { tv ->
                tv.setTextColor(textColor.toArgb())
                tv.setLinkTextColor(linkColor.toArgb())
                tv.text = HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_COMPACT)
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun formatDate(ms: Long): String? {
    if (ms <= 0) return null
    val fmt = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault())
    fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
    return runCatching { fmt.format(java.util.Date(ms)) }.getOrNull()
}

private fun decodeCover(base64: String): android.graphics.Bitmap? {
    if (base64.isBlank()) return null
    return runCatching {
        val raw = base64.substringAfterLast(',', base64)
        val bytes = Base64.decode(raw, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()
}
