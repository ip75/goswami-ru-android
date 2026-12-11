package su.bvgm.ui.main

import android.graphics.BitmapFactory
import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import su.bvgm.R
import su.bvgm.data.db.NOTE_COLORS
import su.bvgm.data.db.TrackNoteEntity
import su.bvgm.player.PlayerState
import su.bvgm.ui.navigation.NavRoute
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
    onSearch: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var selectedNote by remember { mutableStateOf<TrackNoteEntity?>(null) }
    var editingNote by remember { mutableStateOf<TrackNoteEntity?>(null) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val copiedMessage = stringResource(R.string.note_copied)
    var coverBitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(playerState.currentImageBase64) {
        coverBitmap = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            decodeCover(playerState.currentImageBase64)?.asImageBitmap()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.background,
                drawerContentColor = MaterialTheme.colorScheme.onBackground
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_goswami_logo),
                        contentDescription = stringResource(id = R.string.site_name),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(id = R.string.site_name),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f))
                Spacer(modifier = Modifier.height(12.dp))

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

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f))
                Spacer(modifier = Modifier.height(12.dp))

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
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text(text = stringResource(id = R.string.search_hint), fontSize = 14.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { onSearch(searchQuery) }),
                                modifier = Modifier.weight(1f).height(50.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            IconButton(onClick = { onSearch(searchQuery) }) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = stringResource(id = R.string.search),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(imageVector = Icons.Default.Menu, contentDescription = stringResource(R.string.back), tint = MaterialTheme.colorScheme.onSurface)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
                )
            },
            containerColor = MaterialTheme.colorScheme.background
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Stickers are pinned to the cover only; the controls below stay full width.
                Box(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        modifier = Modifier.align(Alignment.TopCenter).size(220.dp).clip(RoundedCornerShape(8.dp)),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Box(contentAlignment = Alignment.Center) {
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
                                    modifier = Modifier.size(140.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    if (notes.isNotEmpty()) {
                        StickerRail(
                            notes = notes,
                            onNoteClick = { selectedNote = it },
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .height(220.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = playerState.currentTitle.ifEmpty { stringResource(id = R.string.no_track_selected) },
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 18.sp),
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(24.dp))

                val totalDuration = playerState.currentDurationMs.coerceAtLeast(1)
                Slider(
                    value = currentPosMs.coerceIn(0, totalDuration).toFloat(),
                    onValueChange = { onSeek(it.toLong()) },
                    valueRange = 0f..totalDuration.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = formatMs(currentPosMs),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = formatMs(playerState.currentDurationMs),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                    IconButton(onClick = onSkipBack, modifier = Modifier.size(56.dp)) {
                        Icon(painter = painterResource(id = R.drawable.ic_replay_15), contentDescription = stringResource(id = R.string.skip_back), tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(32.dp))
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier.size(72.dp).background(color = MaterialTheme.colorScheme.secondary, shape = CircleShape)
                    ) {
                        Icon(
                            painter = painterResource(id = if (playerState.isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                            contentDescription = stringResource(id = R.string.play_pause),
                            tint = MaterialTheme.colorScheme.onSecondary,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    IconButton(onClick = onSkipForward, modifier = Modifier.size(56.dp)) {
                        Icon(painter = painterResource(id = R.drawable.ic_forward_15), contentDescription = stringResource(id = R.string.skip_forward), tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(32.dp))
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedButton(onClick = onAddNoteClick) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(id = R.string.add_note))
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
            Box(
                modifier = Modifier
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

private fun decodeCover(base64: String): android.graphics.Bitmap? {
    if (base64.isBlank()) return null
    return runCatching {
        val raw = base64.substringAfterLast(',', base64)
        val bytes = Base64.decode(raw, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()
}
