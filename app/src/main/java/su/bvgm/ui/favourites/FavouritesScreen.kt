package su.bvgm.ui.favourites

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import su.bvgm.R
import su.bvgm.data.db.FavouriteEntity
import su.bvgm.data.db.PlaylistEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavouritesScreen(
    title: String,
    isRoot: Boolean,
    playlists: List<PlaylistEntity>,
    favourites: List<FavouriteEntity>,
    allPlaylists: List<PlaylistEntity>,
    onPlay: (FavouriteEntity) -> Unit,
    onAddToQueue: (FavouriteEntity) -> Unit,
    onRemove: (FavouriteEntity) -> Unit,
    onDownload: (FavouriteEntity) -> Unit,
    onClear: () -> Unit,
    onBackClick: () -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (PlaylistEntity, String) -> Unit,
    onDeletePlaylist: (PlaylistEntity) -> Unit,
    onOpenPlaylist: (PlaylistEntity) -> Unit,
    onMoveToPlaylist: (FavouriteEntity, Long?) -> Unit,
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<PlaylistEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<PlaylistEntity?>(null) }
    var moveTarget by remember { mutableStateOf<FavouriteEntity?>(null) }

    if (showCreateDialog) {
        NameDialog(
            title = stringResource(R.string.new_playlist),
            confirmText = stringResource(R.string.create),
            initial = "",
            onDismiss = { showCreateDialog = false },
            onConfirm = { showCreateDialog = false; onCreatePlaylist(it) }
        )
    }
    renameTarget?.let { pl ->
        NameDialog(
            title = stringResource(R.string.rename_playlist),
            confirmText = stringResource(R.string.rename),
            initial = pl.name,
            onDismiss = { renameTarget = null },
            onConfirm = { renameTarget = null; onRenamePlaylist(pl, it) }
        )
    }
    deleteTarget?.let { pl ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.delete_playlist)) },
            text = { Text(stringResource(R.string.delete_playlist_confirm)) },
            confirmButton = {
                TextButton(onClick = { deleteTarget = null; onDeletePlaylist(pl) }) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
    moveTarget?.let { fav ->
        AlertDialog(
            onDismissRequest = { moveTarget = null },
            title = { Text(stringResource(R.string.move_to_playlist)) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        onClick = { moveTarget = null; onMoveToPlaylist(fav, null) },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            stringResource(R.string.no_playlist),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                        )
                    }
                    allPlaylists.forEach { pl ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            onClick = { moveTarget = null; onMoveToPlaylist(fav, pl.id) },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                pl.name,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { moveTarget = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = title) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(id = R.string.back)
                        )
                    }
                },
                actions = {
                    if (isRoot) {
                        IconButton(onClick = { showCreateDialog = true }) {
                            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.new_playlist))
                        }
                    }
                    if (favourites.isNotEmpty()) {
                        IconButton(onClick = onClear) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(id = R.string.clear_list))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        val isEmpty = playlists.isEmpty() && favourites.isEmpty()
        if (isEmpty) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(id = R.string.list_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 12.dp)
            ) {
                if (isRoot && playlists.isNotEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.playlists),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                        )
                    }
                    items(playlists, key = { "pl-${it.id}" }) { pl ->
                        PlaylistItemCard(
                            playlist = pl,
                            onOpen = { onOpenPlaylist(pl) },
                            onRename = { renameTarget = pl },
                            onDelete = { deleteTarget = pl }
                        )
                    }
                    if (favourites.isNotEmpty()) {
                        item { Spacer(Modifier.height(8.dp)) }
                    }
                }
                items(favourites, key = { "fav-${it.id}" }) { fav ->
                    FavouriteItemCard(
                        fav = fav,
                        onPlay = { onPlay(fav) },
                        onAddToQueue = { onAddToQueue(fav) },
                        onRemove = { onRemove(fav) },
                        onDownload = { onDownload(fav) },
                        onMoveToPlaylist = { moveTarget = fav }
                    )
                }
            }
        }
    }
}

@Composable
private fun NameDialog(
    title: String,
    confirmText: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.playlist_name)) }
            )
        },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank()) onConfirm(name.trim()) }, enabled = name.isNotBlank()) {
                Text(confirmText)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistItemCard(
    playlist: PlaylistEntity,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onOpen, onLongClick = { showMenu = true }).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(modifier = Modifier.size(40.dp), shape = RoundedCornerShape(4.dp), color = MaterialTheme.colorScheme.primary) {
                Box(contentAlignment = Alignment.Center) {
                    Text("PL", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp), color = MaterialTheme.colorScheme.onPrimary)
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, onClick = { showMenu = false; onRename() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.delete_playlist)) }, onClick = { showMenu = false; onDelete() })
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FavouriteItemCard(
    fav: FavouriteEntity,
    onPlay: () -> Unit,
    onAddToQueue: () -> Unit,
    onRemove: () -> Unit,
    onDownload: () -> Unit,
    onMoveToPlaylist: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onPlay, onLongClick = { showMenu = true }).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(modifier = Modifier.size(40.dp), shape = RoundedCornerShape(4.dp), color = MaterialTheme.colorScheme.secondary) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = if (fav.isCollection) "COL" else "MP3",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSecondary
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = fav.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (fav.isCollection) stringResource(id = R.string.collection) else formatMs(fav.durationMs),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(text = { Text(text = stringResource(id = R.string.play)) }, onClick = { showMenu = false; onPlay() })
                    DropdownMenuItem(text = { Text(text = stringResource(id = R.string.add_to_queue)) }, onClick = { showMenu = false; onAddToQueue() })
                    if (!fav.isCollection && fav.fileUrl.isNotEmpty()) {
                        val downloaded = fav.localPath.isNotEmpty()
                        DropdownMenuItem(
                            text = { Text(text = stringResource(id = if (downloaded) R.string.downloaded else R.string.download)) },
                            enabled = !downloaded,
                            onClick = { showMenu = false; onDownload() }
                        )
                    }
                    DropdownMenuItem(text = { Text(text = stringResource(id = R.string.move_to_playlist)) }, onClick = { showMenu = false; onMoveToPlaylist() })
                    DropdownMenuItem(text = { Text(text = stringResource(id = R.string.remove_from_favourites)) }, onClick = { showMenu = false; onRemove() })
                }
            }
        }
    }
}

private fun formatMs(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}
