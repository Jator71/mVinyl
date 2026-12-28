package com.msuite.mvinyl.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.msuite.mvinyl.AppViewModel
import com.msuite.mvinyl.Page
import com.msuite.mvinyl.core.Album
import com.msuite.mvinyl.core.Artist
import com.msuite.mvinyl.core.MusicServer
import com.msuite.mvinyl.core.Playlist
import com.msuite.mvinyl.core.SearchResult
import com.msuite.mvinyl.core.Song

private val covers = GridCells.Adaptive(150.dp)
private val around = PaddingValues(horizontal = 10.dp, vertical = 8.dp)

@Composable
private fun PlayEverything(vm: AppViewModel) {
    val busy = vm.fetching == "everything"
    FilledTonalButton(vm::playEverything, Modifier.fillMaxWidth().padding(6.dp), enabled = !busy) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else IconLabel(Icons.Random, "Play everything at random")
    }
}

private fun Album.page() = Page.OneAlbum(id, name, artist, imageUrl, year)
private fun Playlist.page() = Page.OnePlaylist(id, name, imageUrl)

@Composable
fun ArtistsPage(vm: AppViewModel) = Loaded(vm, "artists", { artists() }, { it.isEmpty() }, "This server has no music for you.") { artists ->
    LazyColumn(Modifier.fillMaxSize(), contentPadding = around) {
        item { PlayEverything(vm) }
        items(artists, { it.id }) { ArtistRow(vm, it) }
    }
}

@Composable
private fun ArtistRow(vm: AppViewModel, artist: Artist) = Row(
    Modifier.fillMaxWidth().clickable { vm.open(Page.OneArtist(artist.id, artist.name)) }.padding(start = 6.dp, top = 6.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Cover(artist.imageUrl, Modifier.size(52.dp), 200, CircleShape, Icons.Person)
    Text(artist.name, Modifier.weight(1f).padding(horizontal = 16.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    IconButton({ vm.playArtist(artist, false) }, enabled = vm.fetching == null) {
        if (vm.fetching == "artist-${artist.id}") CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(Icons.Play, "Play ${artist.name}", tint = Palette.Muted)
    }
}

@Composable
fun AlbumsPage(vm: AppViewModel) = Loaded(vm, "albums", { albums() }, { it.isEmpty() }, "This server has no music for you.") { albums ->
    LazyVerticalGrid(covers, Modifier.fillMaxSize(), contentPadding = around) {
        item(span = { GridItemSpan(maxLineSpan) }) { PlayEverything(vm) }
        items(albums, { it.id }) { AlbumCard(vm, it, it.artist) }
    }
}

@Composable
private fun AlbumCard(vm: AppViewModel, album: Album, detail: String) = CoverCard(album.name, detail, album.imageUrl) { vm.open(album.page()) }

@Composable
fun PlaylistsPage(vm: AppViewModel) = Loaded(vm, "playlists", { playlists() }, { false }, "") { playlists ->
    LazyVerticalGrid(covers, Modifier.fillMaxSize(), contentPadding = around) {
        item(span = { GridItemSpan(maxLineSpan) }) { PlayEverything(vm) }
        if (vm.canFavorite) item { CoverCard("Favorites", "Songs with a heart", null, empty = Icons.Heart) { vm.open(Page.Favorites) } }
        items(playlists, { it.id }) { PlaylistCard(vm, it) }
        if (playlists.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("There are no playlists on ${vm.server?.session?.name} yet.", Modifier.padding(16.dp), color = Palette.Muted)
        }
    }
}

@Composable
private fun PlaylistCard(vm: AppViewModel, playlist: Playlist) =
    CoverCard(playlist.name, playlist.songCount?.let(::songs) ?: "Playlist", playlist.imageUrl, empty = Icons.Queue) { vm.open(playlist.page()) }

@Composable
fun ArtistPage(vm: AppViewModel, page: Page.OneArtist) = Loaded(vm, page.key, { albumsOf(page.id) }, { it.isEmpty() }, "There are no albums by ${page.name}.") { albums ->
    LazyVerticalGrid(covers, Modifier.fillMaxSize(), contentPadding = around) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            PlayButtons({ vm.playArtist(page.id, false) }, { vm.playArtist(page.id, true) }, vm.fetching != null, Modifier.padding(6.dp))
        }
        items(albums, { it.id }) { AlbumCard(vm, it, listOfNotNull(it.year?.toString(), it.songCount?.let(::songs)).joinToString(" · ")) }
    }
}

/** An album, a playlist or the favorites. */
@Composable
fun SongsPage(vm: AppViewModel, key: String, name: String, album: Page.OneAlbum?, imageUrl: String?, get: suspend MusicServer.() -> List<Song>) =
    Loaded(vm, key, get, { it.isEmpty() }, "There are no songs in $name.") { list ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Row(Modifier.padding(16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    Cover(imageUrl ?: list.firstNotNullOfOrNull { it.imageUrl }, Modifier.size(140.dp), 600)
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        if (album != null) {
                            val by = list.firstNotNullOfOrNull { it.albumArtist }
                            Text(album.artist, if (by == null) Modifier else Modifier.clickable { vm.open(Page.OneArtist(by.id, by.name)) }.padding(vertical = 4.dp), color = Palette.Cyan)
                        }
                        Text(listOfNotNull(album?.year?.toString(), songs(list.size), clock(list.sumOf { it.durationMs })).joinToString(" · "), color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
                PlayButtons({ vm.playback.play(list, random = false) }, { vm.playback.play(list, list.indices.random(), random = true) }, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
            }
            val discs = album != null && list.mapNotNull { it.disc }.distinct().size > 1
            itemsIndexed(list) { i, song ->
                if (discs && song.disc != list.getOrNull(i - 1)?.disc) Text("Disc ${song.disc ?: 1}", Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp), color = Palette.Cyan, style = MaterialTheme.typography.labelLarge)
                if (album != null) SongRow(vm, song, song.track?.toString() ?: "–", detail = song.artist.takeIf { it != album.artist }) { vm.playback.play(list, i) }
                else SongRow(vm, song) { vm.playback.play(list, i) }
            }
        }
    }

@Composable
fun SearchField(vm: AppViewModel) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { if (vm.searchText.isEmpty()) focus.requestFocus() }
    TextField(
        vm.searchText, vm::search, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
        placeholder = { Text("Artist, album, song or playlist") },
        trailingIcon = { if (vm.searchText.isNotEmpty()) IconButton({ vm.search(""); focus.requestFocus() }) { Icon(Icons.Close, "Clear") } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent),
    )
}

@Composable
fun SearchPage(vm: AppViewModel) {
    if (vm.searchText.isBlank()) return
    val load = vm.loaded<SearchResult>(AppViewModel.SEARCH)
    val found = load.value
    when {
        found == null -> if (load.error == null) Waiting() else Problem(load.error) { vm.search(vm.searchText) }
        found.isEmpty -> if (load.loading) Waiting() else Problem("Nothing found for “${vm.searchText.trim()}”.")
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            fun heading(text: String) = item { Text(text, Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp), color = Palette.Cyan, style = MaterialTheme.typography.labelLarge) }
            if (found.artists.isNotEmpty()) {
                heading("Artists")
                items(found.artists) { Column(Modifier.padding(horizontal = 10.dp)) { ArtistRow(vm, it) } }
            }
            if (found.albums.isNotEmpty()) {
                heading("Albums")
                items(found.albums) { FoundRow(it.name, listOfNotNull(it.artist, it.year?.toString()).joinToString(" · "), it.imageUrl) { vm.open(it.page()) } }
            }
            if (found.playlists.isNotEmpty()) {
                heading("Playlists")
                items(found.playlists) { FoundRow(it.name, it.songCount?.let(::songs) ?: "Playlist", it.imageUrl) { vm.open(it.page()) } }
            }
            if (found.songs.isNotEmpty()) {
                heading("Songs")
                itemsIndexed(found.songs) { i, song -> SongRow(vm, song, detail = "${song.artist} · ${song.album}") { vm.playback.play(found.songs, i) } }
            }
        }
    }
}

@Composable
private fun FoundRow(name: String, detail: String, imageUrl: String?, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Cover(imageUrl, Modifier.size(52.dp), 200)
    Column(Modifier.padding(start = 16.dp)) {
        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
    }
}
